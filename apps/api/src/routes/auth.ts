import { Hono } from "hono";
import { authenticate, tryAuthenticate } from "../auth/middleware";
import { auditStatement } from "../lib/audit";
import { formatCode, isWellFormedCode, normaliseCode, randomCode, randomToken, sha256Hex } from "../lib/crypto";
import { ApiError, badRequest, notFound, oneOf, readJson, str, unauthorized } from "../lib/http";
import { nowIso, uuidv7 } from "../lib/ids";
import {
  REFRESH_GRACE_MS, REFRESH_ROTATE_AFTER_MS, REFRESH_TTL_MS,
  mintAccessToken, prepareSession, type DeviceInfo,
} from "../lib/session";
import type { AppEnv } from "../types";

export const authRoutes = new Hono<AppEnv>();

const INVALID_CODE = () => new ApiError(410, "code_invalid", "This code is not valid or has expired.");
const WEB_CODE_TTL_MS = 5 * 60 * 1000;

function parseDevice(raw: unknown, forcePlatform?: "web"): DeviceInfo {
  const d = (raw && typeof raw === "object" ? raw : {}) as Record<string, unknown>;
  const label = str(d, "label", { max: 80 });
  const platform = forcePlatform ?? oneOf(d, "platform", ["android", "web"] as const);
  const appVersion = typeof d.app_version === "string" ? d.app_version.slice(0, 20) : undefined;
  return { label, platform, appVersion };
}

async function membershipsOf(db: D1Database, userId: string) {
  const { results } = await db
    .prepare(
      `SELECT m.org_id, o.name AS org_name, m.role, m.status
         FROM memberships m JOIN organisations o ON o.id = m.org_id
        WHERE m.user_id = ?1 AND m.status = 'active' AND o.status = 'active' ORDER BY m.created_at`,
    )
    .bind(userId)
    .all<{ org_id: string; org_name: string; role: string; status: string }>();
  return results;
}

async function sessionResponse(c: { env: Env }, userId: string, deviceId: string, refreshToken: string) {
  const user = await c.env.DB.prepare("SELECT id, display_name, language FROM users WHERE id = ?1")
    .bind(userId)
    .first<{ id: string; display_name: string; language: string }>();
  const access = await mintAccessToken(c.env.JWT_SECRET, userId, deviceId);
  return {
    access_token: access.token,
    access_expires_at: access.expiresAt,
    refresh_token: refreshToken,
    device_id: deviceId,
    user,
    memberships: await membershipsOf(c.env.DB, userId),
  };
}

/**
 * Join an organisation with a one-time invite code. A new person (no token) gets an account and a signed-in device;
 * someone who is already signed in simply gains the new membership.
 */
authRoutes.post("/claim", async (c) => {
  const body = await readJson(c);
  const code = normaliseCode(str(body, "code", { max: 40 }));
  if (!isWellFormedCode(code)) throw INVALID_CODE();
  const existing = await tryAuthenticate(c);
  const db = c.env.DB;

  const invite = await db
    .prepare(
      `SELECT i.id, i.org_id, i.role, i.expires_at, i.used_at, i.revoked_at, o.status AS org_status
         FROM invites i JOIN organisations o ON o.id = i.org_id WHERE i.code_hash = ?1`,
    )
    .bind(await sha256Hex(code))
    .first<{ id: string; org_id: string; role: string; expires_at: string; used_at: string | null; revoked_at: string | null; org_status: string }>();
  const now = nowIso();
  if (!invite || invite.used_at || invite.revoked_at || invite.expires_at <= now || invite.org_status !== "active") throw INVALID_CODE();

  const userId = existing?.userId ?? uuidv7();
  if (existing) {
    const already = await db.prepare("SELECT 1 AS x FROM memberships WHERE org_id = ?1 AND user_id = ?2").bind(invite.org_id, userId).first();
    if (already) throw new ApiError(409, "already_member", "You are already a member of this organisation.");
  }
  const displayName = existing ? "" : str(body, "display_name", { max: 80 });
  const language = existing ? "en" : oneOf(body, "language", ["en", "hi"] as const, "en");
  const device = existing ? null : parseDevice(body.device);

  // The invite is consumed by the first statement; every later statement only runs if this request won that race.
  const consumed = (offset: number) => ({
    sql: `EXISTS (SELECT 1 FROM invites WHERE id = ?${offset + 1} AND used_by_user_id = ?${offset + 2})`,
    params: [invite.id, userId],
  });
  const statements: D1PreparedStatement[] = [
    db
      .prepare("UPDATE invites SET used_at = ?1, used_by_user_id = ?2 WHERE id = ?3 AND used_at IS NULL AND revoked_at IS NULL AND expires_at > ?1")
      .bind(now, userId, invite.id),
  ];
  if (!existing) {
    statements.push(
      db
        .prepare(
          `INSERT INTO users (id, display_name, language, created_at, updated_at)
           SELECT ?1, ?2, ?3, ?4, ?4 WHERE EXISTS (SELECT 1 FROM invites WHERE id = ?5 AND used_by_user_id = ?1)`,
        )
        .bind(userId, displayName, language, now, invite.id),
    );
  }
  const membershipId = uuidv7();
  statements.push(
    db
      .prepare(
        `INSERT INTO memberships (id, org_id, user_id, role, created_at, updated_at)
         SELECT ?1, ?2, ?3, ?4, ?5, ?5 WHERE EXISTS (SELECT 1 FROM invites WHERE id = ?6 AND used_by_user_id = ?3)`,
      )
      .bind(membershipId, invite.org_id, userId, invite.role, now, invite.id),
  );
  let session: Awaited<ReturnType<typeof prepareSession>> | null = null;
  if (device) {
    session = await prepareSession(db, userId, device, consumed);
    statements.push(...session.statements);
  }
  statements.push(
    db
      .prepare(
        `INSERT INTO audit_log (id, org_id, actor_user_id, actor_device_id, action, entity_type, entity_id, meta, created_at)
         SELECT ?1, ?2, ?3, ?4, 'invite.claimed', 'membership', ?5, ?6, ?7
          WHERE EXISTS (SELECT 1 FROM memberships WHERE id = ?5)`,
      )
      .bind(uuidv7(), invite.org_id, userId, session?.deviceId ?? existing?.deviceId ?? null, membershipId, JSON.stringify({ role: invite.role, invite_id: invite.id }), now),
  );
  await db.batch(statements);

  const joined = await db.prepare("SELECT 1 AS x FROM memberships WHERE id = ?1").bind(membershipId).first();
  if (!joined) throw INVALID_CODE(); // someone else claimed it first

  if (!session) {
    return c.json({ user: { id: userId, display_name: existing!.displayName, language: existing!.language }, memberships: await membershipsOf(db, userId) }, 200);
  }
  return c.json(await sessionResponse(c, userId, session.deviceId, session.refreshToken), 201);
});

/** Trade a refresh token for a fresh access token. The refresh token itself only rotates weekly. */
authRoutes.post("/refresh", async (c) => {
  const body = await readJson(c);
  const deviceId = str(body, "device_id", { max: 60 });
  const token = str(body, "refresh_token", { max: 100 });
  const db = c.env.DB;
  const s = await db
    .prepare(
      `SELECT s.user_id, s.token_hash, s.prev_token_hash, s.rotated_at, s.expires_at, d.revoked_at, d.last_seen_at, u.status
         FROM refresh_sessions s JOIN devices d ON d.id = s.device_id JOIN users u ON u.id = s.user_id
        WHERE s.device_id = ?1`,
    )
    .bind(deviceId)
    .first<{ user_id: string; token_hash: string; prev_token_hash: string | null; rotated_at: string; expires_at: string; revoked_at: string | null; last_seen_at: string; status: string }>();
  const now = Date.now();
  if (!s || s.revoked_at || s.status !== "active" || Date.parse(s.expires_at) <= now) throw unauthorized();

  const hash = await sha256Hex(token);
  const rotatedAt = Date.parse(s.rotated_at);
  const isCurrent = hash === s.token_hash;
  const isRecentPrevious = s.prev_token_hash !== null && hash === s.prev_token_hash && now - rotatedAt < REFRESH_GRACE_MS;
  if (!isCurrent && !isRecentPrevious) throw unauthorized();

  let newRefresh: string | undefined;
  if (isRecentPrevious || now - rotatedAt > REFRESH_ROTATE_AFTER_MS) {
    newRefresh = randomToken();
    await db.batch([
      db
        .prepare("UPDATE refresh_sessions SET prev_token_hash = ?1, token_hash = ?2, rotated_at = ?3, expires_at = ?4 WHERE device_id = ?5")
        .bind(s.token_hash, await sha256Hex(newRefresh), nowIso(), new Date(now + REFRESH_TTL_MS).toISOString(), deviceId),
      db.prepare("UPDATE devices SET last_seen_at = ?1 WHERE id = ?2").bind(nowIso(), deviceId),
    ]);
  } else if (now - Date.parse(s.last_seen_at) > 6 * 60 * 60 * 1000) {
    await db.prepare("UPDATE devices SET last_seen_at = ?1 WHERE id = ?2").bind(nowIso(), deviceId).run();
  }
  const access = await mintAccessToken(c.env.JWT_SECRET, s.user_id, deviceId);
  return c.json({ access_token: access.token, access_expires_at: access.expiresAt, ...(newRefresh ? { refresh_token: newRefresh } : {}) });
});

authRoutes.post("/logout", authenticate, async (c) => {
  const auth = c.get("auth");
  await c.env.DB.batch([
    c.env.DB.prepare("UPDATE devices SET revoked_at = ?1 WHERE id = ?2").bind(nowIso(), auth.deviceId),
    c.env.DB.prepare("DELETE FROM refresh_sessions WHERE device_id = ?1").bind(auth.deviceId),
    auditStatement(c.env.DB, { orgId: null, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "device.logout", entityType: "device", entityId: auth.deviceId }),
  ]);
  return c.body(null, 204);
});

/** From the phone: make a short-lived code to sign in on a computer. */
authRoutes.post("/web-codes", authenticate, async (c) => {
  const auth = c.get("auth");
  const db = c.env.DB;
  const now = nowIso();
  const active = await db
    .prepare("SELECT COUNT(*) AS n FROM web_codes WHERE user_id = ?1 AND used_at IS NULL AND expires_at > ?2")
    .bind(auth.userId, now)
    .first<{ n: number }>();
  if ((active?.n ?? 0) >= 5) throw new ApiError(429, "too_many_codes", "Please wait a few minutes before making another code.");
  const code = randomCode(10);
  const expiresAt = new Date(Date.now() + WEB_CODE_TTL_MS).toISOString();
  await db
    .prepare("INSERT INTO web_codes (id, user_id, code_hash, created_at, expires_at) VALUES (?1, ?2, ?3, ?4, ?5)")
    .bind(uuidv7(), auth.userId, await sha256Hex(code), now, expiresAt)
    .run();
  return c.json({ code: formatCode(code), expires_at: expiresAt }, 201);
});

/** From the computer: exchange the code for a signed-in browser session. */
authRoutes.post("/web-codes/redeem", async (c) => {
  const body = await readJson(c);
  const code = normaliseCode(str(body, "code", { max: 40 }));
  if (!isWellFormedCode(code)) throw INVALID_CODE();
  const device = parseDevice({ ...(typeof body.device === "object" && body.device ? body.device : {}), platform: "web" }, "web");
  const db = c.env.DB;
  const row = await db
    .prepare("SELECT id, user_id, expires_at, used_at FROM web_codes WHERE code_hash = ?1")
    .bind(await sha256Hex(code))
    .first<{ id: string; user_id: string; expires_at: string; used_at: string | null }>();
  const now = nowIso();
  if (!row || row.used_at || row.expires_at <= now) throw INVALID_CODE();

  const marker = uuidv7(); // unique to this request, so only the winner of a race passes the guards below
  const guard = (offset: number) => ({
    sql: `EXISTS (SELECT 1 FROM web_codes WHERE id = ?${offset + 1} AND used_device_id = ?${offset + 2})`,
    params: [row.id, marker],
  });
  const session = await prepareSession(db, row.user_id, device, guard);
  await db.batch([
    db
      .prepare("UPDATE web_codes SET used_at = ?1, used_device_id = ?2 WHERE id = ?3 AND used_at IS NULL AND expires_at > ?1")
      .bind(now, marker, row.id),
    ...session.statements.map((s) => s),
  ]);
  const created = await db.prepare("SELECT 1 AS x FROM devices WHERE id = ?1").bind(session.deviceId).first();
  if (!created) throw INVALID_CODE();
  await db.batch([auditStatement(db, { orgId: null, actorUserId: row.user_id, actorDeviceId: session.deviceId, action: "device.web_login", entityType: "device", entityId: session.deviceId, meta: { label: device.label } })]);
  return c.json(await sessionResponse(c, row.user_id, session.deviceId, session.refreshToken), 201);
});

authRoutes.get("/me", authenticate, async (c) => {
  const auth = c.get("auth");
  return c.json({
    user: { id: auth.userId, display_name: auth.displayName, language: auth.language },
    device_id: auth.deviceId,
    memberships: await membershipsOf(c.env.DB, auth.userId),
  });
});

authRoutes.patch("/me", authenticate, async (c) => {
  const auth = c.get("auth");
  const body = await readJson(c);
  const name = "display_name" in body ? str(body, "display_name", { max: 80 }) : auth.displayName;
  const language = "language" in body ? oneOf(body, "language", ["en", "hi"] as const) : auth.language;
  await c.env.DB.prepare("UPDATE users SET display_name = ?1, language = ?2, updated_at = ?3 WHERE id = ?4").bind(name, language, nowIso(), auth.userId).run();
  return c.json({ user: { id: auth.userId, display_name: name, language } });
});

authRoutes.get("/devices", authenticate, async (c) => {
  const auth = c.get("auth");
  const { results } = await c.env.DB.prepare(
    "SELECT id, label, platform, app_version, created_at, last_seen_at FROM devices WHERE user_id = ?1 AND revoked_at IS NULL ORDER BY last_seen_at DESC",
  )
    .bind(auth.userId)
    .all();
  return c.json({ devices: results, current_device_id: auth.deviceId });
});

authRoutes.delete("/devices/:deviceId", authenticate, async (c) => {
  const auth = c.get("auth");
  const id = c.req.param("deviceId");
  const own = await c.env.DB.prepare("SELECT 1 AS x FROM devices WHERE id = ?1 AND user_id = ?2 AND revoked_at IS NULL").bind(id, auth.userId).first();
  if (!own) throw notFound("Device not found.");
  await c.env.DB.batch([
    c.env.DB.prepare("UPDATE devices SET revoked_at = ?1 WHERE id = ?2").bind(nowIso(), id),
    c.env.DB.prepare("DELETE FROM refresh_sessions WHERE device_id = ?1").bind(id),
    auditStatement(c.env.DB, { orgId: null, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "device.revoked", entityType: "device", entityId: id }),
  ]);
  return c.body(null, 204);
});

void badRequest;
