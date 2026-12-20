import { Hono } from "hono";
import { auditStatement } from "../lib/audit";
import { formatCode, randomCode, safeEqual, sha256Hex } from "../lib/crypto";
import { notFound, readJson, str, unauthorized } from "../lib/http";
import { nowIso, uuidv7 } from "../lib/ids";
import type { AppEnv } from "../types";

/** Platform-owner operations (creating a contractor's organisation). Disabled unless an ADMIN_TOKEN secret is set. */
export const platformRoutes = new Hono<AppEnv>();

platformRoutes.post("/orgs", async (c) => {
  if (!c.env.ADMIN_TOKEN) throw notFound();
  const header = c.req.header("authorization") ?? "";
  if (!header.startsWith("Bearer ") || !(await safeEqual(header.slice(7), c.env.ADMIN_TOKEN))) throw unauthorized();

  const body = await readJson(c);
  const name = str(body, "name", { max: 120 });
  const orgId = uuidv7();
  const inviteId = uuidv7();
  const code = randomCode(10);
  const now = nowIso();
  await c.env.DB.batch([
    c.env.DB.prepare("INSERT INTO organisations (id, name, created_at, updated_at) VALUES (?1, ?2, ?3, ?3)").bind(orgId, name, now),
    c.env.DB
      .prepare("INSERT INTO invites (id, org_id, role, code_hash, note, created_at, expires_at) VALUES (?1, ?2, 'owner', ?3, 'Owner invite', ?4, ?5)")
      .bind(inviteId, orgId, await sha256Hex(code), now, new Date(Date.now() + 7 * 24 * 3600_000).toISOString()),
    auditStatement(c.env.DB, { orgId, actorUserId: null, action: "org.created", entityType: "organisation", entityId: orgId, meta: { name } }),
  ]);
  return c.json({ org_id: orgId, owner_invite_code: formatCode(code) }, 201);
});
