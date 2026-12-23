import { Hono } from "hono";
import { auditStatement } from "../lib/audit";
import { badRequest, notFound, oneOf, readJson, str } from "../lib/http";
import { nowIso, uuidv7 } from "../lib/ids";
import { mintAccessToken, prepareSession } from "../lib/session";
import { phoneValue, textValue } from "../lib/validate";
import type { AppEnv } from "../types";

/**
 * TESTING ONLY: sign in with a name and phone number, with no code or OTP. The number is NOT verified, so anyone
 * who knows it can sign in as that person. Set OPEN_SIGNIN to "false" in wrangler.jsonc before real users.
 */
export const openSigninRoutes = new Hono<AppEnv>();

export const openSigninOn = (env: Env): boolean => (env as { OPEN_SIGNIN?: string }).OPEN_SIGNIN === "true";

openSigninRoutes.post("/open-signin", async (c) => {
  if (!openSigninOn(c.env)) throw notFound();
  const body = await readJson(c);
  const phone = phoneValue(body.phone, "phone");
  if (!phone) throw badRequest("invalid_field", "phone is required.", { field: "phone" });
  const name = str(body, "display_name", { max: 80 });
  const as = oneOf(body, "as", ["contractor", "labour"] as const);
  const language = oneOf(body, "language", ["en", "hi"] as const, "en");
  const d = (body.device && typeof body.device === "object" ? body.device : {}) as Record<string, unknown>;
  const device = { label: str(d, "label", { max: 80 }), platform: "android" as const, appVersion: typeof d.app_version === "string" ? d.app_version.slice(0, 20) : undefined };
  const businessName = textValue(body.business_name, "business_name", 120);
  const db = c.env.DB;
  const now = nowIso();

  const existing = await db.prepare("SELECT id, status FROM users WHERE phone = ?1").bind(phone).first<{ id: string; status: string }>();
  if (existing && existing.status !== "active") throw notFound();
  const userId = existing?.id ?? uuidv7();
  const hasBusiness = existing
    ? await db.prepare("SELECT 1 AS x FROM memberships WHERE user_id = ?1 AND status = 'active'").bind(userId).first()
    : null;
  if (as === "contractor" && !hasBusiness && !businessName) {
    throw badRequest("business_name_needed", "Please type your business name.", { field: "business_name" });
  }

  const statements: D1PreparedStatement[] = [];
  if (!existing) {
    statements.push(db.prepare("INSERT INTO users (id, display_name, language, phone, created_at, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?5)").bind(userId, name, language, phone, now));
  } else {
    statements.push(db.prepare("UPDATE users SET language = ?1, updated_at = ?2 WHERE id = ?3").bind(language, now, userId));
  }
  if (as === "contractor" && !hasBusiness) {
    const orgId = uuidv7();
    statements.push(
      db.prepare("INSERT INTO organisations (id, name, created_at, updated_at) VALUES (?1, ?2, ?3, ?3)").bind(orgId, businessName, now),
      db.prepare("INSERT INTO memberships (id, org_id, user_id, role, created_at, updated_at) VALUES (?1, ?2, ?3, 'owner', ?4, ?4)").bind(uuidv7(), orgId, userId, now),
      auditStatement(db, { orgId, actorUserId: userId, action: "org.created", entityType: "organisation", entityId: orgId, meta: { name: businessName, via: "open_signin" } }),
    );
  }
  const session = await prepareSession(db, userId, device);
  statements.push(...session.statements);
  await db.batch(statements);

  const user = await db.prepare("SELECT id, display_name, language FROM users WHERE id = ?1").bind(userId).first();
  const access = await mintAccessToken(c.env.JWT_SECRET, userId, session.deviceId);
  return c.json({ access_token: access.token, access_expires_at: access.expiresAt, refresh_token: session.refreshToken, device_id: session.deviceId, user }, 201);
});
