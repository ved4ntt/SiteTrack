import { Hono } from "hono";
import { authenticate, requireOrg, requirePermission } from "../auth/middleware";
import { ALL_PERMISSIONS, ROLES, ROLE_PERMISSIONS, canAssignRole, canManageMember, type Role } from "../auth/permissions";
import { auditStatement } from "../lib/audit";
import { formatCode, randomCode, sha256Hex } from "../lib/crypto";
import { ApiError, badRequest, notFound, readJson, str } from "../lib/http";
import { withIdempotency } from "../lib/idempotency";
import { nowIso, uuidv7 } from "../lib/ids";
import type { AppEnv } from "../types";
import { featureRoutes } from "./features";
import { moreRoutes } from "./more";
import { workforceRoutes } from "./workforce";

export const orgRoutes = new Hono<AppEnv>();

// Every route below is inside one organisation. `requireOrg` proves the caller belongs to it,
// and every query below filters by that organisation's id taken from the gate, never from the request body.
orgRoutes.use("/:orgId/*", authenticate, requireOrg);

// Workers, projects, sites and attendance live inside the same tenant gate.
orgRoutes.route("/:orgId", workforceRoutes);
orgRoutes.route("/:orgId", featureRoutes);
orgRoutes.route("/:orgId", moreRoutes);

orgRoutes.get("/:orgId", requirePermission("org.read"), (c) => {
  const org = c.get("org");
  return c.json({
    org: { id: org.orgId, name: org.orgName },
    my_role: org.role,
    my_permissions: ALL_PERMISSIONS.filter((p) => ROLE_PERMISSIONS[org.role].has(p)),
  });
});

orgRoutes.get("/:orgId/members", requirePermission("members.read"), async (c) => {
  const org = c.get("org");
  const { results } = await c.env.DB.prepare(
    `SELECT m.id, m.role, m.status, m.created_at, u.id AS user_id, u.display_name
       FROM memberships m JOIN users u ON u.id = m.user_id
      WHERE m.org_id = ?1 AND m.status != 'removed' ORDER BY m.created_at`,
  )
    .bind(org.orgId)
    .all();
  return c.json({ members: results });
});

orgRoutes.patch("/:orgId/members/:memberId", requirePermission("members.manage"), async (c) => {
  const org = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const target = await c.env.DB.prepare("SELECT id, user_id, role, status FROM memberships WHERE org_id = ?1 AND id = ?2")
    .bind(org.orgId, c.req.param("memberId"))
    .first<{ id: string; user_id: string; role: Role; status: string }>();
  if (!target) throw notFound("Member not found.");
  if (target.user_id === auth.userId) throw new ApiError(403, "forbidden", "You cannot change your own access.");

  let nextRole: Role | undefined;
  if ("role" in body) {
    if (typeof body.role !== "string" || !(ROLES as readonly string[]).includes(body.role)) throw badRequest("invalid_field", "role is not valid.", { field: "role" });
    nextRole = body.role as Role;
  }
  let nextStatus: string | undefined;
  if ("status" in body) {
    if (body.status !== "active" && body.status !== "suspended" && body.status !== "removed") throw badRequest("invalid_field", "status is not valid.", { field: "status" });
    nextStatus = body.status;
  }
  if (nextRole === undefined && nextStatus === undefined) throw badRequest("nothing_to_change", "Send a role or a status.");
  if (!canManageMember(org.role, target.role, nextRole)) throw new ApiError(403, "forbidden", "You cannot make this change.");

  const role = nextRole ?? target.role;
  const status = nextStatus ?? target.status;
  await c.env.DB.batch([
    c.env.DB.prepare("UPDATE memberships SET role = ?1, status = ?2, updated_at = ?3 WHERE org_id = ?4 AND id = ?5").bind(role, status, nowIso(), org.orgId, target.id),
    auditStatement(c.env.DB, {
      orgId: org.orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "member.updated",
      entityType: "membership", entityId: target.id, meta: { from: { role: target.role, status: target.status }, to: { role, status } },
    }),
  ]);
  return c.json({ member: { id: target.id, role, status } });
});

orgRoutes.get("/:orgId/invites", requirePermission("members.invite"), async (c) => {
  const org = c.get("org");
  const { results } = await c.env.DB.prepare(
    `SELECT id, role, note, created_at, expires_at, used_at, revoked_at FROM invites
      WHERE org_id = ?1 ORDER BY created_at DESC LIMIT 50`,
  )
    .bind(org.orgId)
    .all();
  return c.json({ invites: results });
});

orgRoutes.post("/:orgId/invites", requirePermission("members.invite"), async (c) => {
  const org = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const role = str(body, "role", { max: 20 });
  if (!(ROLES as readonly string[]).includes(role)) throw badRequest("invalid_field", "role is not valid.", { field: "role" });
  if (!canAssignRole(org.role, role as Role)) throw new ApiError(403, "forbidden", "You cannot invite someone into this role.");
  const note = str(body, "note", { max: 120, optional: true });
  const hours = typeof body.expires_in_hours === "number" ? Math.floor(body.expires_in_hours) : 72;
  if (hours < 1 || hours > 168) throw badRequest("invalid_field", "expires_in_hours must be between 1 and 168.", { field: "expires_in_hours" });

  return withIdempotency(
    c, auth.userId, body,
    async () => {
      const id = uuidv7();
      const code = randomCode(10);
      const expiresAt = new Date(Date.now() + hours * 3600_000).toISOString();
      await c.env.DB.batch([
        c.env.DB
          .prepare("INSERT INTO invites (id, org_id, role, code_hash, note, created_by_user_id, created_at, expires_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)")
          .bind(id, org.orgId, role, await sha256Hex(code), note || null, auth.userId, nowIso(), expiresAt),
        auditStatement(c.env.DB, { orgId: org.orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "invite.created", entityType: "invite", entityId: id, meta: { role } }),
      ]);
      // The plain code is shown exactly once. Only its hash is stored.
      return { status: 201, body: { invite: { id, role, note: note || null, expires_at: expiresAt }, code: formatCode(code) } };
    },
    ["code"],
  );
});

orgRoutes.delete("/:orgId/invites/:inviteId", requirePermission("members.invite"), async (c) => {
  const org = c.get("org");
  const auth = c.get("auth");
  const inviteId = c.req.param("inviteId");
  const res = await c.env.DB.prepare("UPDATE invites SET revoked_at = ?1 WHERE org_id = ?2 AND id = ?3 AND used_at IS NULL AND revoked_at IS NULL")
    .bind(nowIso(), org.orgId, inviteId)
    .run();
  if (!res.meta.changes) throw notFound("Invite not found or already used.");
  await c.env.DB.batch([auditStatement(c.env.DB, { orgId: org.orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "invite.revoked", entityType: "invite", entityId: inviteId })]);
  return c.body(null, 204);
});

orgRoutes.get("/:orgId/audit-log", requirePermission("audit.read"), async (c) => {
  const org = c.get("org");
  const limit = Math.min(Math.max(Number(c.req.query("limit") ?? 50) || 50, 1), 100);
  const before = c.req.query("before");
  const { results } = await c.env.DB.prepare(
    `SELECT a.id, a.action, a.entity_type, a.entity_id, a.meta, a.created_at, u.display_name AS actor_name
       FROM audit_log a LEFT JOIN users u ON u.id = a.actor_user_id
      WHERE a.org_id = ?1 AND (?2 IS NULL OR a.id < ?2) ORDER BY a.id DESC LIMIT ?3`,
  )
    .bind(org.orgId, before ?? null, limit)
    .all<{ id: string; meta: string | null }>();
  const items = results.map((r) => ({ ...r, meta: r.meta ? JSON.parse(r.meta) : null }));
  return c.json({ items, next_before: items.length === limit ? items[items.length - 1]?.id : null });
});
