import { Hono } from "hono";
import { requirePermission } from "../auth/middleware";
import { can } from "../auth/permissions";
import { auditStatement } from "../lib/audit";
import { ApiError, badRequest, notFound, oneOf, readJson } from "../lib/http";
import { withIdempotency } from "../lib/idempotency";
import { nowIso, uuidv7 } from "../lib/ids";
import { addDays, dateValue, has, istToday, numberValue, phoneValue, requiredText, textValue } from "../lib/validate";
import type { AppEnv } from "../types";

/** Workers, projects, sites and the daily attendance register. Mounted inside the tenant gate (see orgs.ts). */
export const workforceRoutes = new Hono<AppEnv>();

const siteNotFound = () => new ApiError(404, "site_not_found", "That site was not found.");
const workerNotFound = (id?: string) => new ApiError(404, "worker_not_found", "That worker was not found.", id ? { worker_id: id } : undefined);

// ---------------------------------------------------------------- workers

const WORKER_SELECT = `SELECT w.id, w.worker_code, w.full_name, w.phone, w.skill, w.notes, w.status, w.joined_on,
       w.current_site_id, s.name AS site_name, (w.user_id IS NOT NULL) AS has_app
  FROM org_workers w LEFT JOIN sites s ON s.org_id = w.org_id AND s.id = w.current_site_id`;

type WorkerRow = { id: string; worker_code: string; full_name: string; phone: string | null; skill: string | null; notes: string | null; status: string; joined_on: string | null; current_site_id: string | null; site_name: string | null; has_app: number };
const shapeWorker = (r: WorkerRow) => ({ ...r, has_app: r.has_app === 1 });

async function loadWorker(db: D1Database, orgId: string, id: string) {
  const row = await db.prepare(`${WORKER_SELECT} WHERE w.org_id = ?1 AND w.id = ?2`).bind(orgId, id).first<WorkerRow>();
  return row ? shapeWorker(row) : null;
}

async function assertSite(db: D1Database, orgId: string, siteId: string): Promise<void> {
  const row = await db.prepare("SELECT 1 AS x FROM sites WHERE org_id = ?1 AND id = ?2 AND status = 'active'").bind(orgId, siteId).first();
  if (!row) throw siteNotFound();
}

/** Reserves `n` consecutive worker codes for this organisation: W-0001, W-0002, ... */
async function allocateCodes(db: D1Database, orgId: string, n: number): Promise<string[]> {
  const row = await db
    .prepare(
      `INSERT INTO org_counters (org_id, name, value) VALUES (?1, 'worker', ?2)
       ON CONFLICT (org_id, name) DO UPDATE SET value = value + ?2 RETURNING value`,
    )
    .bind(orgId, n)
    .first<{ value: number }>();
  const last = row!.value;
  return Array.from({ length: n }, (_, i) => `W-${String(last - n + 1 + i).padStart(4, "0")}`);
}

interface WorkerFields { full_name?: string; phone?: string | null; skill?: string | null; notes?: string | null; joined_on?: string | null; site_id?: string | null }

function parseWorkerFields(body: Record<string, unknown>, creating: boolean): WorkerFields {
  const out: WorkerFields = {};
  if (creating || has(body, "full_name")) out.full_name = requiredText(body.full_name, "full_name", 80);
  if (has(body, "phone")) out.phone = phoneValue(body.phone, "phone");
  if (has(body, "skill")) out.skill = textValue(body.skill, "skill", 40);
  if (has(body, "notes")) out.notes = textValue(body.notes, "notes", 300);
  if (has(body, "joined_on")) out.joined_on = body.joined_on === null ? null : dateValue(body.joined_on, "joined_on");
  if (has(body, "site_id")) out.site_id = body.site_id === null ? null : requiredText(body.site_id, "site_id", 60);
  return out;
}

workforceRoutes.get("/workers", requirePermission("workers.read"), async (c) => {
  const org = c.get("org");
  const status = c.req.query("status") ?? "active";
  if (!["active", "inactive", "all"].includes(status)) throw badRequest("invalid_field", "status must be active, inactive or all.", { field: "status" });
  const limit = Math.min(Math.max(Number(c.req.query("limit") ?? 200) || 200, 1), 500);
  const where = ["w.org_id = ?"];
  const binds: unknown[] = [org.orgId];
  if (status !== "all") { where.push("w.status = ?"); binds.push(status); }
  const siteId = c.req.query("site_id");
  if (siteId) { where.push("w.current_site_id = ?"); binds.push(siteId); }
  const after = c.req.query("after");
  if (after) { where.push("w.worker_code > ?"); binds.push(after); }
  const q = c.req.query("q")?.trim();
  if (q) {
    const like = `%${q.replace(/[\\%_]/g, "\\$&")}%`;
    where.push("(w.full_name LIKE ? ESCAPE '\\' OR w.worker_code LIKE ? ESCAPE '\\' OR w.phone LIKE ? ESCAPE '\\')");
    binds.push(like, like, like);
  }
  const { results } = await c.env.DB.prepare(`${WORKER_SELECT} WHERE ${where.join(" AND ")} ORDER BY w.worker_code LIMIT ?`)
    .bind(...binds, limit)
    .all<WorkerRow>();
  const workers = results.map(shapeWorker);
  return c.json({ workers, next_after: workers.length === limit ? workers[workers.length - 1]!.worker_code : null });
});

workforceRoutes.get("/workers/:id", requirePermission("workers.read"), async (c) => {
  const w = await loadWorker(c.env.DB, c.get("org").orgId, c.req.param("id"));
  if (!w) throw workerNotFound();
  return c.json({ worker: w });
});

workforceRoutes.post("/workers", requirePermission("workers.write"), async (c) => {
  const org = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const f = parseWorkerFields(body, true);
  if (f.site_id) await assertSite(c.env.DB, org.orgId, f.site_id);
  return withIdempotency(c, auth.userId, body, async () => {
    const [code] = await allocateCodes(c.env.DB, org.orgId, 1);
    const id = uuidv7();
    const now = nowIso();
    await c.env.DB.batch([
      c.env.DB
        .prepare(
          `INSERT INTO org_workers (id, org_id, worker_code, full_name, phone, skill, notes, joined_on, current_site_id, created_at, updated_at)
           VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?10)`,
        )
        .bind(id, org.orgId, code, f.full_name, f.phone ?? null, f.skill ?? null, f.notes ?? null, f.joined_on ?? null, f.site_id ?? null, now),
      auditStatement(c.env.DB, { orgId: org.orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "worker.created", entityType: "worker", entityId: id, meta: { worker_code: code } }),
    ]);
    return { status: 201, body: { worker: await loadWorker(c.env.DB, org.orgId, id) } };
  });
});

/** Add many workers at once (pasted from a WhatsApp list or a spreadsheet). Up to 100 per request. */
workforceRoutes.post("/workers/bulk", requirePermission("workers.write"), async (c) => {
  const org = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  if (!Array.isArray(body.workers) || body.workers.length < 1 || body.workers.length > 100) {
    throw badRequest("invalid_field", "workers must be a list of 1 to 100 people.", { field: "workers" });
  }
  const siteId = body.site_id === undefined || body.site_id === null ? null : requiredText(body.site_id, "site_id", 60);
  if (siteId) await assertSite(c.env.DB, org.orgId, siteId);
  const rows = (body.workers as unknown[]).map((w, i) => {
    if (!w || typeof w !== "object") throw badRequest("invalid_field", `workers[${i}] must be an object.`, { field: `workers[${i}]` });
    try {
      return parseWorkerFields(w as Record<string, unknown>, true);
    } catch (e) {
      if (e instanceof ApiError) throw new ApiError(400, e.code, `Row ${i + 1}: ${e.message}`, { row: i + 1, ...(e.details as object | undefined) });
      throw e;
    }
  });
  return withIdempotency(c, auth.userId, body, async () => {
    const codes = await allocateCodes(c.env.DB, org.orgId, rows.length);
    const now = nowIso();
    const ids = rows.map(() => uuidv7());
    const statements = rows.map((f, i) =>
      c.env.DB
        .prepare(
          `INSERT INTO org_workers (id, org_id, worker_code, full_name, phone, skill, notes, joined_on, current_site_id, created_at, updated_at)
           VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?10)`,
        )
        .bind(ids[i], org.orgId, codes[i], f.full_name, f.phone ?? null, f.skill ?? null, f.notes ?? null, f.joined_on ?? null, siteId, now),
    );
    statements.push(auditStatement(c.env.DB, { orgId: org.orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "worker.bulk_created", meta: { count: rows.length, first: codes[0], last: codes[codes.length - 1] } }));
    await c.env.DB.batch(statements);
    return { status: 201, body: { created: rows.length, first_code: codes[0], last_code: codes[codes.length - 1] } };
  });
});

workforceRoutes.patch("/workers/:id", requirePermission("workers.write"), async (c) => {
  const org = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const current = await loadWorker(c.env.DB, org.orgId, c.req.param("id"));
  if (!current) throw workerNotFound();
  const f = parseWorkerFields(body, false);
  const status = has(body, "status") ? oneOf(body, "status", ["active", "inactive"] as const) : (current.status as "active" | "inactive");
  const siteId = has(body, "site_id") ? (f.site_id ?? null) : current.current_site_id;
  if (has(body, "site_id") && siteId) await assertSite(c.env.DB, org.orgId, siteId);

  const next = {
    full_name: f.full_name ?? current.full_name,
    phone: has(body, "phone") ? (f.phone ?? null) : current.phone,
    skill: has(body, "skill") ? (f.skill ?? null) : current.skill,
    notes: has(body, "notes") ? (f.notes ?? null) : current.notes,
    joined_on: has(body, "joined_on") ? (f.joined_on ?? null) : current.joined_on,
  };
  const changed = (Object.keys(next) as (keyof typeof next)[]).filter((k) => next[k] !== (current as any)[k]);
  if (status !== current.status) changed.push("status" as never);
  if (siteId !== current.current_site_id) changed.push("site" as never);
  if (changed.length === 0) return c.json({ worker: current });

  const statements = [
    c.env.DB
      .prepare(
        `UPDATE org_workers SET full_name = ?1, phone = ?2, skill = ?3, notes = ?4, joined_on = ?5, status = ?6, current_site_id = ?7, updated_at = ?8
          WHERE org_id = ?9 AND id = ?10`,
      )
      .bind(next.full_name, next.phone, next.skill, next.notes, next.joined_on, status, siteId, nowIso(), org.orgId, current.id),
    auditStatement(c.env.DB, {
      orgId: org.orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: status !== current.status ? (status === "inactive" ? "worker.deactivated" : "worker.activated") : siteId !== current.current_site_id ? "worker.transferred" : "worker.updated",
      entityType: "worker", entityId: current.id,
      meta: { fields: changed, ...(siteId !== current.current_site_id ? { from_site: current.current_site_id, to_site: siteId } : {}) },
    }),
  ];
  await c.env.DB.batch(statements);
  return c.json({ worker: await loadWorker(c.env.DB, org.orgId, current.id) });
});

// ---------------------------------------------------------------- projects

const PROJECT_STATUS = ["active", "on_hold", "completed"] as const;

async function loadProject(db: D1Database, orgId: string, id: string) {
  return db
    .prepare(
      `SELECT p.id, p.name, p.client_name, p.address, p.status, p.start_date, p.expected_end_date,
              (SELECT COUNT(*) FROM sites s WHERE s.org_id = p.org_id AND s.project_id = p.id AND s.status = 'active') AS site_count
         FROM projects p WHERE p.org_id = ?1 AND p.id = ?2`,
    )
    .bind(orgId, id)
    .first();
}

workforceRoutes.get("/projects", requirePermission("projects.read"), async (c) => {
  const { results } = await c.env.DB.prepare(
    `SELECT p.id, p.name, p.client_name, p.address, p.status, p.start_date, p.expected_end_date,
            (SELECT COUNT(*) FROM sites s WHERE s.org_id = p.org_id AND s.project_id = p.id AND s.status = 'active') AS site_count
       FROM projects p WHERE p.org_id = ?1 ORDER BY p.created_at DESC LIMIT 200`,
  )
    .bind(c.get("org").orgId)
    .all();
  return c.json({ projects: results });
});

workforceRoutes.get("/projects/:id", requirePermission("projects.read"), async (c) => {
  const p = await loadProject(c.env.DB, c.get("org").orgId, c.req.param("id"));
  if (!p) throw notFound("Project not found.");
  return c.json({ project: p });
});

workforceRoutes.post("/projects", requirePermission("projects.write"), async (c) => {
  const org = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const name = requiredText(body.name, "name", 120);
  const client = textValue(body.client_name, "client_name", 120);
  const address = textValue(body.address, "address", 300);
  const start = has(body, "start_date") && body.start_date !== null ? dateValue(body.start_date, "start_date") : null;
  const end = has(body, "expected_end_date") && body.expected_end_date !== null ? dateValue(body.expected_end_date, "expected_end_date") : null;
  return withIdempotency(c, auth.userId, body, async () => {
    const id = uuidv7();
    const now = nowIso();
    await c.env.DB.batch([
      c.env.DB
        .prepare("INSERT INTO projects (id, org_id, name, client_name, address, start_date, expected_end_date, created_at, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?8)")
        .bind(id, org.orgId, name, client, address, start, end, now),
      auditStatement(c.env.DB, { orgId: org.orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "project.created", entityType: "project", entityId: id, meta: { name } }),
    ]);
    return { status: 201, body: { project: await loadProject(c.env.DB, org.orgId, id) } };
  });
});

workforceRoutes.patch("/projects/:id", requirePermission("projects.write"), async (c) => {
  const org = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const cur = (await loadProject(c.env.DB, org.orgId, c.req.param("id"))) as Record<string, any> | null;
  if (!cur) throw notFound("Project not found.");
  const next = {
    name: has(body, "name") ? requiredText(body.name, "name", 120) : cur.name,
    client_name: has(body, "client_name") ? textValue(body.client_name, "client_name", 120) : cur.client_name,
    address: has(body, "address") ? textValue(body.address, "address", 300) : cur.address,
    status: has(body, "status") ? oneOf(body, "status", PROJECT_STATUS) : cur.status,
    start_date: has(body, "start_date") ? (body.start_date === null ? null : dateValue(body.start_date, "start_date")) : cur.start_date,
    expected_end_date: has(body, "expected_end_date") ? (body.expected_end_date === null ? null : dateValue(body.expected_end_date, "expected_end_date")) : cur.expected_end_date,
  };
  await c.env.DB.batch([
    c.env.DB
      .prepare("UPDATE projects SET name = ?1, client_name = ?2, address = ?3, status = ?4, start_date = ?5, expected_end_date = ?6, updated_at = ?7 WHERE org_id = ?8 AND id = ?9")
      .bind(next.name, next.client_name, next.address, next.status, next.start_date, next.expected_end_date, nowIso(), org.orgId, cur.id),
    auditStatement(c.env.DB, { orgId: org.orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "project.updated", entityType: "project", entityId: cur.id, meta: { status: next.status } }),
  ]);
  return c.json({ project: await loadProject(c.env.DB, org.orgId, cur.id) });
});

// ---------------------------------------------------------------- sites

const SITE_SELECT = `SELECT s.id, s.project_id, p.name AS project_name, s.name, s.address, s.client_name, s.shift_start, s.shift_end, s.latitude, s.longitude, s.radius_m, s.status,
       (SELECT COUNT(*) FROM org_workers w WHERE w.org_id = s.org_id AND w.current_site_id = s.id AND w.status = 'active') AS worker_count
  FROM sites s JOIN projects p ON p.org_id = s.org_id AND p.id = s.project_id`;

workforceRoutes.get("/sites", requirePermission("projects.read"), async (c) => {
  const org = c.get("org");
  const projectId = c.req.query("project_id");
  const { results } = await c.env.DB.prepare(`${SITE_SELECT} WHERE s.org_id = ?1 AND (?2 IS NULL OR s.project_id = ?2) ORDER BY s.created_at DESC LIMIT 300`)
    .bind(org.orgId, projectId ?? null)
    .all();
  return c.json({ sites: results });
});

workforceRoutes.post("/sites", requirePermission("projects.write"), async (c) => {
  const org = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const givenProject = textValue(body.project_id, "project_id", 60);
  const clientName = textValue(body.client_name, "client_name", 120);
  const hm = (v: unknown, fallback: string) => {
    if (v === undefined || v === null || v === "") return fallback;
    if (typeof v !== "string" || !/^([01]\d|2[0-3]):[0-5]\d$/.test(v)) throw badRequest("invalid_field", "Shift time must look like 09:00.");
    return v;
  };
  const shiftStart = hm(body.shift_start, "09:00");
  const shiftEnd = hm(body.shift_end, "18:00");
  const name = requiredText(body.name, "name", 120);
  const address = textValue(body.address, "address", 300);
  const lat = numberValue(body.latitude, "latitude", -90, 90);
  const lng = numberValue(body.longitude, "longitude", -180, 180);
  const radius = has(body, "radius_m") ? numberValue(body.radius_m, "radius_m", 30, 1000, true) : 150;
  if (givenProject) {
    const project = await c.env.DB.prepare("SELECT 1 AS x FROM projects WHERE org_id = ?1 AND id = ?2").bind(org.orgId, givenProject).first();
    if (!project) throw notFound("Project not found.");
  }
  return withIdempotency(c, auth.userId, body, async () => {
    const id = uuidv7();
    const now = nowIso();
    const projectName = clientName ?? name;
    const found = givenProject ?? (await c.env.DB.prepare("SELECT id FROM projects WHERE org_id = ?1 AND name = ?2 LIMIT 1").bind(org.orgId, projectName).first<{ id: string }>())?.id;
    const projectId = found ?? uuidv7();
    await c.env.DB.batch([
      ...(found ? [] : [c.env.DB.prepare("INSERT INTO projects (id, org_id, name, client_name, created_at, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?5)").bind(projectId, org.orgId, projectName, clientName, now)]),
      c.env.DB
        .prepare("INSERT INTO sites (id, org_id, project_id, name, address, latitude, longitude, radius_m, created_at, updated_at, client_name, shift_start, shift_end) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?9, ?10, ?11, ?12)")
        .bind(id, org.orgId, projectId, name, address, lat, lng, radius, now, clientName, shiftStart, shiftEnd),
      auditStatement(c.env.DB, { orgId: org.orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "site.created", entityType: "site", entityId: id, meta: { name, project_id: projectId } }),
    ]);
    const site = await c.env.DB.prepare(`${SITE_SELECT} WHERE s.org_id = ?1 AND s.id = ?2`).bind(org.orgId, id).first();
    return { status: 201, body: { site } };
  });
});

workforceRoutes.patch("/sites/:id", requirePermission("projects.write"), async (c) => {
  const org = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const cur = await c.env.DB.prepare(`${SITE_SELECT} WHERE s.org_id = ?1 AND s.id = ?2`).bind(org.orgId, c.req.param("id")).first<Record<string, any>>();
  if (!cur) throw siteNotFound();
  const next = {
    name: has(body, "name") ? requiredText(body.name, "name", 120) : cur.name,
    address: has(body, "address") ? textValue(body.address, "address", 300) : cur.address,
    latitude: has(body, "latitude") ? numberValue(body.latitude, "latitude", -90, 90) : cur.latitude,
    longitude: has(body, "longitude") ? numberValue(body.longitude, "longitude", -180, 180) : cur.longitude,
    radius_m: has(body, "radius_m") ? numberValue(body.radius_m, "radius_m", 30, 1000, true) : cur.radius_m,
    status: has(body, "status") ? oneOf(body, "status", ["active", "closed"] as const) : cur.status,
  };
  await c.env.DB.batch([
    c.env.DB
      .prepare("UPDATE sites SET name = ?1, address = ?2, latitude = ?3, longitude = ?4, radius_m = ?5, status = ?6, updated_at = ?7 WHERE org_id = ?8 AND id = ?9")
      .bind(next.name, next.address, next.latitude, next.longitude, next.radius_m, next.status, nowIso(), org.orgId, cur.id),
    auditStatement(c.env.DB, { orgId: org.orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "site.updated", entityType: "site", entityId: cur.id }),
  ]);
  const site = await c.env.DB.prepare(`${SITE_SELECT} WHERE s.org_id = ?1 AND s.id = ?2`).bind(org.orgId, cur.id).first();
  return c.json({ site });
});

// ---------------------------------------------------------------- attendance register

type Mark = "present" | "half" | "absent";

async function daySummary(db: D1Database, orgId: string, date: string, siteId: string | null) {
  const { results } = await db
    .prepare(
      `SELECT a.status AS mark, COUNT(*) AS n
         FROM org_workers w LEFT JOIN attendance_days a ON a.org_id = w.org_id AND a.org_worker_id = w.id AND a.work_date = ?2
        WHERE w.org_id = ?1 AND (w.status = 'active' OR a.id IS NOT NULL) AND (?3 IS NULL OR w.current_site_id = ?3)
        GROUP BY a.status`,
    )
    .bind(orgId, date, siteId)
    .all<{ mark: Mark | null; n: number }>();
  const s = { present: 0, half: 0, absent: 0, unmarked: 0, total: 0 };
  for (const r of results) {
    if (r.mark) s[r.mark] += r.n; else s.unmarked += r.n;
    s.total += r.n;
  }
  return s;
}

workforceRoutes.get("/attendance", requirePermission("attendance.read"), async (c) => {
  const org = c.get("org");
  const date = c.req.query("date") ? dateValue(c.req.query("date"), "date") : istToday();
  const siteId = c.req.query("site_id") ?? null;
  const { results } = await c.env.DB.prepare(
    `SELECT w.id, w.worker_code, w.full_name, w.skill, w.current_site_id, w.status AS worker_status,
            a.status AS mark, a.note, a.site_id AS marked_site_id, a.marked_at, a.locked_at, u.display_name AS marked_by,
            k.at AS self_in_at, k.inside AS self_in_inside, k.distance_m AS self_in_distance, a.ot_minutes,
            (SELECT COUNT(*) FROM requests r WHERE r.org_id = w.org_id AND r.org_worker_id = w.id AND r.kind = 'leave' AND r.status = 'approved' AND ?2 BETWEEN r.from_date AND r.to_date) AS on_leave,
            r2.id AS report_id, r2.status AS report_status, r2.resolution AS report_resolution, w.current_site_id AS site_id,
            (SELECT name FROM sites WHERE org_id = w.org_id AND id = w.current_site_id) AS site_name
       FROM org_workers w
       LEFT JOIN attendance_days a ON a.org_id = w.org_id AND a.org_worker_id = w.id AND a.work_date = ?2
       LEFT JOIN users u ON u.id = a.marked_by_user_id
       LEFT JOIN self_reports r2 ON r2.org_id = w.org_id AND r2.org_worker_id = w.id AND r2.work_date = ?2
       LEFT JOIN self_checks k ON k.id = (SELECT id FROM self_checks WHERE org_id = w.org_id AND org_worker_id = w.id AND work_date = ?2 AND kind = 'in' ORDER BY inside DESC, at DESC LIMIT 1)
      WHERE w.org_id = ?1 AND (w.status = 'active' OR a.id IS NOT NULL) AND (?3 IS NULL OR w.current_site_id = ?3)
      ORDER BY w.full_name COLLATE NOCASE, w.worker_code LIMIT 500`,
  )
    .bind(org.orgId, date, siteId)
    .all();
  return c.json({ date, summary: await daySummary(c.env.DB, org.orgId, date, siteId), workers: results });
});

workforceRoutes.put("/attendance/:date", requirePermission("attendance.mark"), async (c) => {
  const org = c.get("org");
  const auth = c.get("auth");
  const date = dateValue(c.req.param("date"), "date");
  const today = istToday();
  if (date > today) throw badRequest("date_in_future", "Attendance cannot be marked for a future date.");
  if (date < addDays(today, -30) && !can(org.role, "attendance.approve")) {
    throw new ApiError(403, "date_too_old", "Only a manager or above can change attendance older than 30 days.");
  }
  const body = await readJson(c);
  if (!Array.isArray(body.marks) || body.marks.length < 1 || body.marks.length > 100) {
    throw badRequest("invalid_field", "marks must be a list of 1 to 100 entries.", { field: "marks" });
  }
  const siteOverride = body.site_id === undefined || body.site_id === null ? null : requiredText(body.site_id, "site_id", 60);
  if (siteOverride) await assertSite(c.env.DB, org.orgId, siteOverride);

  // Last entry for a worker wins.
  const wanted = new Map<string, { status: Mark | "none"; note: string | null }>();
  for (const [i, m] of (body.marks as unknown[]).entries()) {
    if (!m || typeof m !== "object") throw badRequest("invalid_field", `marks[${i}] must be an object.`, { field: `marks[${i}]` });
    const mm = m as Record<string, unknown>;
    const wid = requiredText(mm.worker_id, "worker_id", 60);
    const status = oneOf(mm, "status", ["present", "half", "absent", "none"] as const);
    wanted.set(wid, { status, note: textValue(mm.note, "note", 200) });
  }

  const { results } = await c.env.DB.prepare(
    `SELECT w.id, w.status AS worker_status, w.current_site_id, a.status AS mark, a.note, a.locked_at
       FROM org_workers w LEFT JOIN attendance_days a ON a.org_id = w.org_id AND a.org_worker_id = w.id AND a.work_date = ?2
      WHERE w.org_id = ?1`,
  )
    .bind(org.orgId, date)
    .all<{ id: string; worker_status: string; current_site_id: string | null; mark: Mark | null; note: string | null; locked_at: string | null }>();
  const known = new Map(results.map((r) => [r.id, r]));

  const now = nowIso();
  const statements: D1PreparedStatement[] = [];
  let changed = 0;
  for (const [wid, want] of wanted) {
    const cur = known.get(wid);
    if (!cur) throw workerNotFound(wid);
    if (cur.locked_at) throw new ApiError(409, "attendance_locked", "This day is already used in payroll and can no longer be changed.", { worker_id: wid });
    if (want.status !== "none" && cur.worker_status !== "active" && !cur.mark) {
      throw new ApiError(422, "worker_inactive", "This worker is inactive.", { worker_id: wid });
    }
    const siteId = siteOverride ?? cur.current_site_id;
    const sameStatus = (cur.mark ?? "none") === want.status;
    if (sameStatus && (want.status === "none" || (cur.note ?? null) === want.note)) continue;
    changed++;
    if (want.status === "none") {
      statements.push(c.env.DB.prepare("DELETE FROM attendance_days WHERE org_id = ?1 AND org_worker_id = ?2 AND work_date = ?3 AND locked_at IS NULL").bind(org.orgId, wid, date));
    } else {
      statements.push(
        c.env.DB
          .prepare(
            `INSERT INTO attendance_days (id, org_id, org_worker_id, work_date, status, site_id, note, source, marked_by_user_id, marked_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, 'supervisor', ?8, ?9)
             ON CONFLICT (org_id, org_worker_id, work_date) DO UPDATE SET
               status = excluded.status, site_id = excluded.site_id, note = excluded.note, source = excluded.source, ot_minutes = CASE WHEN excluded.status = 'absent' THEN 0 ELSE ot_minutes END,
               marked_by_user_id = excluded.marked_by_user_id, marked_at = excluded.marked_at
             WHERE attendance_days.locked_at IS NULL`,
          )
          .bind(uuidv7(), org.orgId, wid, date, want.status, siteId, want.note, auth.userId, now),
      );
    }
    statements.push(
      c.env.DB
        .prepare(
          `INSERT INTO attendance_events (id, org_id, org_worker_id, work_date, from_status, to_status, site_id, note, source, actor_user_id, created_at)
           VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, 'supervisor', ?9, ?10)`,
        )
        .bind(uuidv7(), org.orgId, wid, date, cur.mark, want.status === "none" ? "cleared" : want.status, siteId, want.note, auth.userId, now),
    );
  }
  if (changed > 0) {
    statements.push(auditStatement(c.env.DB, { orgId: org.orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "attendance.marked", entityType: "attendance", entityId: date, meta: { date, changed } }));
    await c.env.DB.batch(statements);
  }
  return c.json({ date, changed, summary: await daySummary(c.env.DB, org.orgId, date, null) });
});

// ---------------------------------------------------------------- today at a glance

workforceRoutes.get("/summary/today", requirePermission("attendance.read"), async (c) => {
  const org = c.get("org");
  const date = istToday();
  const [attendance, projects, sites] = await Promise.all([
    daySummary(c.env.DB, org.orgId, date, null),
    c.env.DB.prepare("SELECT COUNT(*) AS n FROM projects WHERE org_id = ?1 AND status = 'active'").bind(org.orgId).first<{ n: number }>(),
    c.env.DB.prepare("SELECT COUNT(*) AS n FROM sites WHERE org_id = ?1 AND status = 'active'").bind(org.orgId).first<{ n: number }>(),
  ]);
  return c.json({ date, attendance, active_projects: projects?.n ?? 0, active_sites: sites?.n ?? 0 });
});
