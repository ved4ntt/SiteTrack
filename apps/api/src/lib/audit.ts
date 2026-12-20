import { nowIso, uuidv7 } from "./ids";

export interface AuditEvent {
  orgId: string | null;
  actorUserId: string | null;
  actorDeviceId?: string | null;
  action: string;
  entityType?: string;
  entityId?: string;
  meta?: Record<string, unknown>;
}

/** Returns a statement to include in a db.batch() so the audit row commits together with the change it describes. */
export function auditStatement(db: D1Database, e: AuditEvent): D1PreparedStatement {
  return db
    .prepare(
      `INSERT INTO audit_log (id, org_id, actor_user_id, actor_device_id, action, entity_type, entity_id, meta, created_at)
       VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)`,
    )
    .bind(
      uuidv7(), e.orgId, e.actorUserId, e.actorDeviceId ?? null, e.action,
      e.entityType ?? null, e.entityId ?? null, e.meta ? JSON.stringify(e.meta) : null, nowIso(),
    );
}
