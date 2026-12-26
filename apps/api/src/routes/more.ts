import { Hono } from "hono";
import { requirePermission } from "../auth/middleware";
import { auditStatement } from "../lib/audit";
import { badRequest, notFound, oneOf, readJson } from "../lib/http";
import { withIdempotency } from "../lib/idempotency";
import { nowIso, uuidv7 } from "../lib/ids";
import { addDays, dateValue, istToday, numberValue, requiredText, textValue } from "../lib/validate";
import { MONEY_PER_WORKER, monthValue } from "../lib/work";
import type { AppEnv } from "../types";

/** Payments overview, approvals, moving workers between sites, expenses, notices and a worker's route. */
export const moreRoutes = new Hono<AppEnv>();

moreRoutes.get("/money", requirePermission("payroll.view"), async (c) => {
  const { orgId } = c.get("org");
  const db = c.env.DB;
  const month = istToday().slice(0, 7);
  const [people, paid, recent] = await Promise.all([
    db.prepare(`${MONEY_PER_WORKER} ORDER BY w.full_name COLLATE NOCASE`).bind(orgId).all<Record<string, any>>(),
    db.prepare("SELECT COALESCE(SUM(amount_paise), 0) AS n FROM money_entries WHERE org_id = ?1 AND kind IN ('payment', 'advance') AND voided_at IS NULL AND entry_date BETWEEN ?2 AND ?3").bind(orgId, `${month}-01`, `${month}-31`).first<{ n: number }>(),
    db
      .prepare(
        `SELECT m.id, m.org_worker_id AS worker_id, w.full_name, m.kind, m.amount_paise, m.method, m.entry_date, m.voided_at
           FROM money_entries m JOIN org_workers w ON w.org_id = m.org_id AND w.id = m.org_worker_id WHERE m.org_id = ?1 ORDER BY m.created_at DESC LIMIT 60`,
      )
      .bind(orgId)
      .all(),
  ]);
  const workers = people.results
    .map((w) => ({ id: w.id, full_name: w.full_name, worker_code: w.worker_code, upi_id: w.upi_id, status: w.status, daily_paise: w.daily_paise, balance_paise: w.earned_paise + w.adjust_paise }))
    .filter((w) => w.status === "active" || w.balance_paise !== 0);
  return c.json({
    due_paise: workers.reduce((n, w) => n + Math.max(w.balance_paise, 0), 0),
    ahead_paise: workers.reduce((n, w) => n + Math.max(-w.balance_paise, 0), 0),
    paid_month_paise: paid?.n ?? 0,
    workers,
    recent: recent.results,
  });
});

/** Days a worker has spoken for that the contractor has not agreed with yet. */
export const OPEN_REPORTS = `SELECT r.id, r.org_worker_id AS worker_id, w.full_name, r.work_date AS date, r.status AS self_status, r.note, a.status AS mark
  FROM self_reports r JOIN org_workers w ON w.org_id = r.org_id AND w.id = r.org_worker_id
  LEFT JOIN attendance_days a ON a.org_id = r.org_id AND a.org_worker_id = r.org_worker_id AND a.work_date = r.work_date
 WHERE r.org_id = ?1 AND r.resolution = 'pending' AND r.work_date >= ?2 AND (a.status IS NULL OR a.status != r.status)
 ORDER BY r.work_date DESC, w.full_name COLLATE NOCASE LIMIT 300`;

moreRoutes.get("/approvals", requirePermission("attendance.read"), async (c) => {
  const { results } = await c.env.DB.prepare(OPEN_REPORTS).bind(c.get("org").orgId, addDays(istToday(), -30)).all();
  return c.json({ approvals: results });
});

/** accept = take the worker's word; otherwise the contractor's mark stays. */
moreRoutes.post("/approvals", requirePermission("attendance.mark"), async (c) => {
  const { orgId } = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  if (!Array.isArray(body.ids) || body.ids.length < 1 || body.ids.length > 100) throw badRequest("invalid_field", "ids must list 1 to 100 reports.");
  const accept = body.accept === true;
  const now = nowIso();
  const db = c.env.DB;
  const statements: D1PreparedStatement[] = [];
  for (const raw of body.ids) {
    const r = await db
      .prepare("SELECT r.id, r.org_worker_id, r.work_date, r.status, w.current_site_id FROM self_reports r JOIN org_workers w ON w.org_id = r.org_id AND w.id = r.org_worker_id WHERE r.org_id = ?1 AND r.id = ?2 AND r.resolution = 'pending'")
      .bind(orgId, requiredText(raw, "ids", 60))
      .first<{ id: string; org_worker_id: string; work_date: string; status: string; current_site_id: string | null }>();
    if (!r) continue;
    statements.push(db.prepare("UPDATE self_reports SET resolution = ?1, resolved_at = ?2, resolved_by = ?3 WHERE id = ?4").bind(accept ? "accepted" : "rejected", now, auth.userId, r.id));
    if (!accept) continue;
    const old = await db.prepare("SELECT status, locked_at FROM attendance_days WHERE org_id = ?1 AND org_worker_id = ?2 AND work_date = ?3").bind(orgId, r.org_worker_id, r.work_date).first<{ status: string; locked_at: string | null }>();
    if (old?.locked_at) continue;
    statements.push(
      db
        .prepare(
          `INSERT INTO attendance_days (id, org_id, org_worker_id, work_date, status, site_id, source, marked_by_user_id, marked_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, 'self', ?7, ?8)
           ON CONFLICT (org_id, org_worker_id, work_date) DO UPDATE SET status = excluded.status, source = 'self', marked_by_user_id = excluded.marked_by_user_id, marked_at = excluded.marked_at,
             ot_minutes = CASE WHEN excluded.status = 'absent' THEN 0 ELSE ot_minutes END`,
        )
        .bind(uuidv7(), orgId, r.org_worker_id, r.work_date, r.status, r.current_site_id, auth.userId, now),
      db
        .prepare("INSERT INTO attendance_events (id, org_id, org_worker_id, work_date, from_status, to_status, site_id, source, actor_user_id, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, 'self', ?8, ?9)")
        .bind(uuidv7(), orgId, r.org_worker_id, r.work_date, old?.status ?? null, r.status, r.current_site_id, auth.userId, now),
    );
  }
  if (statements.length) await db.batch(statements);
  return c.json({ ok: true });
});

/** Moves workers to a site (or to none). Takes effect for today's check in and register. */
moreRoutes.put("/assign", requirePermission("workers.write"), async (c) => {
  const { orgId } = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  if (!Array.isArray(body.worker_ids) || body.worker_ids.length < 1 || body.worker_ids.length > 100) throw badRequest("invalid_field", "Choose 1 to 100 workers.");
  const siteId = body.site_id === null || body.site_id === undefined ? null : requiredText(body.site_id, "site_id", 60);
  if (siteId && !(await c.env.DB.prepare("SELECT 1 AS x FROM sites WHERE org_id = ?1 AND id = ?2 AND status = 'active'").bind(orgId, siteId).first())) throw notFound("That site was not found.");
  const ids = body.worker_ids.map((x) => requiredText(x, "worker_ids", 60));
  const now = nowIso();
  await c.env.DB.batch([
    ...ids.flatMap((id) => [
      c.env.DB.prepare("UPDATE org_workers SET current_site_id = ?1, updated_at = ?2 WHERE org_id = ?3 AND id = ?4").bind(siteId, now, orgId, id),
      c.env.DB.prepare("UPDATE attendance_days SET site_id = ?1 WHERE org_id = ?2 AND org_worker_id = ?3 AND work_date = ?4 AND locked_at IS NULL").bind(siteId, orgId, id, istToday()),
    ]),
    auditStatement(c.env.DB, { orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "worker.transferred", meta: { to_site: siteId, count: ids.length } }),
  ]);
  return c.json({ ok: true });
});

const CATEGORIES = ["material", "travel", "petrol", "food", "tools", "other"] as const;

moreRoutes.get("/expenses", requirePermission("expenses.approve"), async (c) => {
  const month = monthValue(c.req.query("month"));
  const { results } = await c.env.DB.prepare(
    `SELECT e.id, e.category, e.amount_paise, e.note, e.spent_on, s.name AS site_name FROM expenses e LEFT JOIN sites s ON s.org_id = e.org_id AND s.id = e.site_id
      WHERE e.org_id = ?1 AND e.voided_at IS NULL AND e.spent_on BETWEEN ?2 AND ?3 ORDER BY e.spent_on DESC, e.created_at DESC LIMIT 300`,
  )
    .bind(c.get("org").orgId, `${month}-01`, `${month}-31`)
    .all<{ amount_paise: number }>();
  return c.json({ month, total_paise: results.reduce((n, e) => n + e.amount_paise, 0), expenses: results });
});

moreRoutes.post("/expenses", requirePermission("expenses.approve"), async (c) => {
  const { orgId } = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const category = oneOf(body, "category", CATEGORIES);
  const amount = numberValue(body.amount_paise, "amount_paise", 1, 1_000_000_000, true);
  const note = textValue(body.note, "note", 200);
  const siteId = textValue(body.site_id, "site_id", 60);
  const spentOn = body.spent_on ? dateValue(body.spent_on, "spent_on") : istToday();
  return withIdempotency(c, auth.userId, body, async () => {
    const id = uuidv7();
    await c.env.DB.prepare("INSERT INTO expenses (id, org_id, site_id, category, amount_paise, note, spent_on, created_by, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)")
      .bind(id, orgId, siteId, category, amount, note, spentOn, auth.userId, nowIso())
      .run();
    return { status: 201, body: { id } };
  });
});

moreRoutes.post("/expenses/:id/void", requirePermission("expenses.approve"), async (c) => {
  const res = await c.env.DB.prepare("UPDATE expenses SET voided_at = ?1 WHERE org_id = ?2 AND id = ?3 AND voided_at IS NULL").bind(nowIso(), c.get("org").orgId, c.req.param("id")).run();
  if (!res.meta.changes) throw notFound("Expense not found.");
  return c.json({ ok: true });
});

moreRoutes.get("/notices", requirePermission("attendance.read"), async (c) => {
  const { results } = await c.env.DB.prepare("SELECT id, message, created_at FROM notices WHERE org_id = ?1 ORDER BY created_at DESC LIMIT 30").bind(c.get("org").orgId).all();
  return c.json({ notices: results });
});

moreRoutes.post("/notices", requirePermission("workers.write"), async (c) => {
  const { orgId } = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const message = requiredText(body.message, "message", 300);
  return withIdempotency(c, auth.userId, body, async () => {
    const id = uuidv7();
    await c.env.DB.prepare("INSERT INTO notices (id, org_id, message, created_by, created_at) VALUES (?1, ?2, ?3, ?4, ?5)").bind(id, orgId, message, auth.userId, nowIso()).run();
    return { status: 201, body: { id } };
  });
});

moreRoutes.delete("/notices/:id", requirePermission("workers.write"), async (c) => {
  await c.env.DB.prepare("DELETE FROM notices WHERE org_id = ?1 AND id = ?2").bind(c.get("org").orgId, c.req.param("id")).run();
  return c.json({ ok: true });
});

/** Today's positions of one worker, oldest first: the route so far. */
moreRoutes.get("/live/:id/trail", requirePermission("location.view"), async (c) => {
  const { orgId } = c.get("org");
  const id = c.req.param("id");
  const since = `${addDays(istToday(), -1)}T18:30:00.000Z`; // midnight in India
  const { results } = await c.env.DB.prepare(
    `SELECT latitude, longitude, at FROM self_checks WHERE org_id = ?1 AND org_worker_id = ?2 AND at >= ?3
     UNION ALL SELECT latitude, longitude, at FROM pings WHERE org_id = ?1 AND org_worker_id = ?2 AND at >= ?3 ORDER BY at LIMIT 500`,
  )
    .bind(orgId, id, since)
    .all();
  return c.json({ points: results });
});
