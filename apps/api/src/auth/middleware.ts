import { createMiddleware } from "hono/factory";
import { verifyAccessToken } from "../lib/crypto";
import { forbidden, notFound, unauthorized } from "../lib/http";
import type { AppEnv, AuthContext } from "../types";
import { can, type Permission, type Role } from "./permissions";

/** Returns the signed-in user, or null when there is no valid token. Never throws for a missing token. */
export async function tryAuthenticate(c: { req: { header(name: string): string | undefined }; env: Env }): Promise<AuthContext | null> {
  const header = c.req.header("authorization");
  if (!header?.startsWith("Bearer ")) return null;
  const claims = await verifyAccessToken(header.slice(7), c.env.JWT_SECRET, Math.floor(Date.now() / 1000));
  if (!claims) return null;
  const row = await c.env.DB.prepare(
    `SELECT d.id AS device_id, d.user_id, d.revoked_at, u.status, u.display_name, u.language
       FROM devices d JOIN users u ON u.id = d.user_id WHERE d.id = ?1`,
  )
    .bind(claims.did)
    .first<{ device_id: string; user_id: string; revoked_at: string | null; status: string; display_name: string; language: "en" | "hi" }>();
  if (!row || row.revoked_at || row.user_id !== claims.sub || row.status !== "active") return null;
  return { userId: row.user_id, deviceId: row.device_id, displayName: row.display_name, language: row.language };
}

export const authenticate = createMiddleware<AppEnv>(async (c, next) => {
  const auth = await tryAuthenticate(c);
  if (!auth) throw unauthorized();
  c.set("auth", auth);
  await next();
});

/**
 * Tenant gate for every /v1/orgs/:orgId/... route. A caller who is not an active member gets a plain
 * "not found", so one organisation can never learn that another exists.
 */
export const requireOrg = createMiddleware<AppEnv>(async (c, next) => {
  const orgId = c.req.param("orgId");
  const auth = c.get("auth");
  const m = await c.env.DB.prepare(
    `SELECT m.id AS membership_id, m.role, m.status, o.name AS org_name, o.status AS org_status
       FROM memberships m JOIN organisations o ON o.id = m.org_id
      WHERE m.org_id = ?1 AND m.user_id = ?2`,
  )
    .bind(orgId, auth.userId)
    .first<{ membership_id: string; role: Role; status: string; org_name: string; org_status: string }>();
  if (!m || m.status !== "active" || m.org_status !== "active") throw notFound("Organisation not found.");
  c.set("org", { orgId: orgId!, orgName: m.org_name, membershipId: m.membership_id, role: m.role });
  await next();
});

export const requirePermission = (permission: Permission) =>
  createMiddleware<AppEnv>(async (c, next) => {
    if (!can(c.get("org").role, permission)) throw forbidden();
    await next();
  });
