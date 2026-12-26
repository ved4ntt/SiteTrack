import { Hono } from "hono";
import { requirePermission } from "../auth/middleware";
import { auditStatement } from "../lib/audit";
import { ApiError, badRequest, notFound, oneOf, readJson } from "../lib/http";
import { withIdempotency } from "../lib/idempotency";
import { nowIso, uuidv7 } from "../lib/ids";
import { addDays, dateValue, has, istToday, numberValue, requiredText, textValue } from "../lib/validate";
import { OPEN_REPORTS } from "./more";
import { CHECKS_FOR_DAY, EARNED, MONEY_PER_WORKER, lastDays, monthValue, nowHm, workerSummary, type Checks } from "../lib/work";
import type { AppEnv } from "../types";

/** Dashboard, wages and payments, reports, requests, tasks, live location and photos. Mounted inside the tenant gate. */
export const featureRoutes = new Hono<AppEnv>();

async function assertWorker(db: D1Database, orgId: string, id: string) {
  const w = await db.prepare("SELECT 1 AS x FROM org_workers WHERE org_id = ?1 AND id = ?2").bind(orgId, id).first();
  if (!w) throw notFound("Worker not found.");
}

/** Active workers with what each is doing today. */
async function roster(db: D1Database, orgId: string) {
  const today = istToday();
  const [workers, checks, days, money] = await Promise.all([
    db
      .prepare(
        `SELECT w.id, w.full_name, w.worker_code, w.phone, w.skill, w.current_site_id AS site_id, s.name AS site_name, s.shift_end
           FROM org_workers w LEFT JOIN sites s ON s.org_id = w.org_id AND s.id = w.current_site_id
          WHERE w.org_id = ?1 AND w.status = 'active' ORDER BY w.full_name COLLATE NOCASE LIMIT 500`,
      )
      .bind(orgId)
      .all<{ id: string; full_name: string; shift_end: string | null }>(),
    db.prepare(CHECKS_FOR_DAY).bind(orgId, today).all<Checks>(),
    db.prepare("SELECT org_worker_id, status, ot_minutes FROM attendance_days WHERE org_id = ?1 AND work_date = ?2").bind(orgId, today).all<{ org_worker_id: string; status: string; ot_minutes: number }>(),
    db.prepare(MONEY_PER_WORKER).bind(orgId).all<{ id: string; earned_paise: number; adjust_paise: number }>(),
  ]);
  const now = nowHm();
  return workers.results.map((w) => {
    const k = checks.results.find((x) => x.org_worker_id === w.id);
    const d = days.results.find((x) => x.org_worker_id === w.id);
    const m = money.results.find((x) => x.id === w.id);
    let state = d?.status ?? "none";
    if (d?.status !== "absent") {
      if (k?.in_at && !k.out_at) state = w.shift_end && now > w.shift_end ? "overtime" : "working";
      else if (k?.out_at) state = "checked_out";
    }
    return { ...w, state, mark: d?.status ?? null, ot_minutes: d?.ot_minutes ?? 0, balance_paise: (m?.earned_paise ?? 0) + (m?.adjust_paise ?? 0) };
  });
}

featureRoutes.get("/dashboard", requirePermission("attendance.read"), async (c) => {
  const { orgId } = c.get("org");
  const db = c.env.DB;
  const month = monthValue(c.req.query("month"));
  const people = await roster(db, orgId);
  const week = lastDays(7);
  const [cost, weekRows, pending, tasks, activity] = await Promise.all([
    db
      .prepare(`SELECT COALESCE(SUM(${EARNED}), 0) AS n FROM attendance_days d JOIN org_workers w ON w.org_id = d.org_id AND w.id = d.org_worker_id WHERE d.org_id = ?1 AND d.work_date BETWEEN ?2 AND ?3`)
      .bind(orgId, `${month}-01`, `${month}-31`)
      .first<{ n: number }>(),
    db.prepare("SELECT work_date AS date, COUNT(*) AS n FROM attendance_days WHERE org_id = ?1 AND work_date >= ?2 AND status != 'absent' GROUP BY work_date").bind(orgId, week[0]).all<{ date: string; n: number }>(),
    db.prepare("SELECT COUNT(*) AS n, COALESCE(SUM(kind = 'sos'), 0) AS sos FROM requests WHERE org_id = ?1 AND status = 'pending'").bind(orgId).first<{ n: number; sos: number }>(),
    db.prepare("SELECT COUNT(*) AS n FROM tasks WHERE org_id = ?1 AND progress < 100").bind(orgId).first<{ n: number }>(),
    db
      .prepare(
        `SELECT * FROM (
           SELECT w.full_name AS name, k.kind AS action, k.inside, k.at FROM self_checks k JOIN org_workers w ON w.org_id = k.org_id AND w.id = k.org_worker_id WHERE k.org_id = ?1
           UNION ALL
           SELECT w.full_name, r.kind, 1, r.created_at FROM requests r JOIN org_workers w ON w.org_id = r.org_id AND w.id = r.org_worker_id WHERE r.org_id = ?1
         ) ORDER BY at DESC LIMIT 15`,
      )
      .bind(orgId)
      .all(),
  ]);
  const open = (await db.prepare(OPEN_REPORTS).bind(orgId, addDays(istToday(), -30)).all<{ mark: string | null }>()).results;
  const spent = await db.prepare("SELECT COALESCE(SUM(amount_paise), 0) AS n FROM expenses WHERE org_id = ?1 AND voided_at IS NULL AND spent_on BETWEEN ?2 AND ?3").bind(orgId, `${month}-01`, `${month}-31`).first<{ n: number }>();
  const setup = await db.prepare("SELECT (SELECT COUNT(*) FROM sites WHERE org_id = ?1 AND status = 'active') AS sites, (SELECT COUNT(*) FROM org_workers WHERE org_id = ?1 AND status = 'active' AND daily_paise > 0) AS waged").bind(orgId).first<{ sites: number; waged: number }>();
  return c.json({
    month,
    approvals: open.filter((r) => r.mark === null).length,
    clashes: open.filter((r) => r.mark !== null).length,
    expenses_month_paise: spent?.n ?? 0,
    sites: setup?.sites ?? 0,
    waged_workers: setup?.waged ?? 0,
    total_workers: people.length,
    present_today: people.filter((p) => p.mark === "present" || p.mark === "half").length,
    working_now: people.filter((p) => p.state === "working" || p.state === "overtime").length,
    on_overtime: people.filter((p) => p.state === "overtime" || p.ot_minutes > 0).length,
    month_cost_paise: cost?.n ?? 0,
    pending_paise: people.reduce((n, p) => n + Math.max(p.balance_paise, 0), 0),
    pending_requests: pending?.n ?? 0,
    sos: pending?.sos ?? 0,
    open_tasks: tasks?.n ?? 0,
    week: week.map((date) => ({ date, present: weekRows.results.find((r) => r.date === date)?.n ?? 0 })),
    activity: activity.results,
  });
});

featureRoutes.get("/roster", requirePermission("workers.read"), async (c) => c.json({ workers: await roster(c.env.DB, c.get("org").orgId) }));

featureRoutes.get("/workers/:id/summary", requirePermission("payroll.view"), async (c) =>
  c.json(await workerSummary(c.env.DB, c.get("org").orgId, c.req.param("id"), monthValue(c.req.query("month")))),
);

featureRoutes.put("/workers/:id/wage", requirePermission("payroll.prepare"), async (c) => {
  const { orgId } = c.get("org");
  const auth = c.get("auth");
  const id = c.req.param("id");
  const body = await readJson(c);
  const daily = numberValue(body.daily_paise, "daily_paise", 0, 10_000_000, true);
  const ot = numberValue(body.ot_hour_paise, "ot_hour_paise", 0, 1_000_000, true);
  const upi = textValue(body.upi_id, "upi_id", 80);
  await assertWorker(c.env.DB, orgId, id);
  await c.env.DB.batch([
    c.env.DB.prepare("UPDATE org_workers SET daily_paise = ?1, ot_hour_paise = ?2, upi_id = ?3, updated_at = ?4 WHERE org_id = ?5 AND id = ?6").bind(daily, ot, upi, nowIso(), orgId, id),
    auditStatement(c.env.DB, { orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "wage.changed", entityType: "worker", entityId: id, meta: { daily_paise: daily, ot_hour_paise: ot } }),
  ]);
  return c.json({ ok: true });
});

featureRoutes.put("/workers/:id/overtime", requirePermission("attendance.mark"), async (c) => {
  const { orgId } = c.get("org");
  const auth = c.get("auth");
  const id = c.req.param("id");
  const body = await readJson(c);
  const date = dateValue(body.date, "date");
  const minutes = numberValue(body.minutes, "minutes", 0, 960, true);
  const res = await c.env.DB.prepare("UPDATE attendance_days SET ot_minutes = ?1 WHERE org_id = ?2 AND org_worker_id = ?3 AND work_date = ?4 AND status != 'absent' AND locked_at IS NULL")
    .bind(minutes, orgId, id, date)
    .run();
  if (!res.meta.changes) throw new ApiError(422, "mark_first", "Mark this worker present first.");
  await c.env.DB.batch([auditStatement(c.env.DB, { orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "overtime.set", entityType: "worker", entityId: id, meta: { date, minutes } })]);
  return c.json({ ok: true });
});

featureRoutes.post("/workers/:id/entries", requirePermission("payments.prepare"), async (c) => {
  const { orgId } = c.get("org");
  const auth = c.get("auth");
  const workerId = c.req.param("id");
  const body = await readJson(c);
  const kind = oneOf(body, "kind", ["advance", "payment", "bonus", "deduction"] as const);
  const amount = numberValue(body.amount_paise, "amount_paise", 1, 100_000_000, true);
  const method = has(body, "method") && body.method !== null ? oneOf(body, "method", ["cash", "upi", "bank"] as const) : null;
  const note = textValue(body.note, "note", 200);
  await assertWorker(c.env.DB, orgId, workerId);
  return withIdempotency(c, auth.userId, body, async () => {
    const id = uuidv7();
    await c.env.DB.batch([
      c.env.DB.prepare("INSERT INTO money_entries (id, org_id, org_worker_id, kind, amount_paise, method, note, entry_date, created_by, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10)")
        .bind(id, orgId, workerId, kind, amount, method, note, istToday(), auth.userId, nowIso()),
      auditStatement(c.env.DB, { orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: `money.${kind}`, entityType: "worker", entityId: workerId, meta: { amount_paise: amount, method } }),
    ]);
    return { status: 201, body: { id } };
  });
});

featureRoutes.post("/entries/:id/void", requirePermission("payments.release"), async (c) => {
  const { orgId } = c.get("org");
  const auth = c.get("auth");
  const id = c.req.param("id");
  const res = await c.env.DB.prepare("UPDATE money_entries SET voided_at = ?1 WHERE org_id = ?2 AND id = ?3 AND voided_at IS NULL").bind(nowIso(), orgId, id).run();
  if (!res.meta.changes) throw notFound("Entry not found.");
  await c.env.DB.batch([auditStatement(c.env.DB, { orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: "money.voided", entityType: "money", entityId: id })]);
  return c.json({ ok: true });
});

featureRoutes.get("/report", requirePermission("reports.view"), async (c) => {
  const { orgId } = c.get("org");
  const month = monthValue(c.req.query("month"));
  const db = c.env.DB;
  const [money, days, entries] = await Promise.all([
    db.prepare(`${MONEY_PER_WORKER} ORDER BY w.full_name COLLATE NOCASE`).bind(orgId).all<Record<string, any>>(),
    db
      .prepare(
        `SELECT d.org_worker_id AS id, SUM(d.status = 'present') AS present, SUM(d.status = 'half') AS half, SUM(d.status = 'absent') AS absent, SUM(d.ot_minutes) AS ot_minutes, SUM(${EARNED}) AS earned_paise
           FROM attendance_days d JOIN org_workers w ON w.org_id = d.org_id AND w.id = d.org_worker_id
          WHERE d.org_id = ?1 AND d.work_date BETWEEN ?2 AND ?3 GROUP BY d.org_worker_id`,
      )
      .bind(orgId, `${month}-01`, `${month}-31`)
      .all<Record<string, any>>(),
    db
      .prepare("SELECT org_worker_id AS id, SUM(CASE WHEN kind = 'advance' THEN amount_paise ELSE 0 END) AS advance_paise, SUM(CASE WHEN kind = 'payment' THEN amount_paise ELSE 0 END) AS paid_paise FROM money_entries WHERE org_id = ?1 AND voided_at IS NULL AND entry_date BETWEEN ?2 AND ?3 GROUP BY org_worker_id")
      .bind(orgId, `${month}-01`, `${month}-31`)
      .all<Record<string, any>>(),
  ]);
  const rows = money.results.map((w) => {
    const d = days.results.find((x) => x.id === w.id);
    const e = entries.results.find((x) => x.id === w.id);
    return {
      id: w.id, full_name: w.full_name, worker_code: w.worker_code, status: w.status,
      present: d?.present ?? 0, half: d?.half ?? 0, absent: d?.absent ?? 0, ot_minutes: d?.ot_minutes ?? 0, earned_paise: d?.earned_paise ?? 0,
      advance_paise: e?.advance_paise ?? 0, paid_paise: e?.paid_paise ?? 0, balance_paise: w.earned_paise + w.adjust_paise,
    };
  });
  return c.json({ month, rows: rows.filter((r) => r.status === "active" || r.present + r.half > 0 || r.balance_paise !== 0) });
});

featureRoutes.get("/requests", requirePermission("expenses.approve"), async (c) => {
  const { results } = await c.env.DB.prepare(
    `SELECT r.id, r.kind, r.note, r.amount_paise, r.from_date, r.to_date, r.latitude, r.longitude, r.status, r.created_at, w.full_name, w.phone
       FROM requests r JOIN org_workers w ON w.org_id = r.org_id AND w.id = r.org_worker_id
      WHERE r.org_id = ?1 ORDER BY (r.status = 'pending') DESC, r.created_at DESC LIMIT 60`,
  )
    .bind(c.get("org").orgId)
    .all();
  return c.json({ requests: results });
});

featureRoutes.post("/requests/:id", requirePermission("expenses.approve"), async (c) => {
  const { orgId } = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const status = body.approve === true ? "approved" : "rejected";
  const r = await c.env.DB.prepare("SELECT id, kind, org_worker_id, amount_paise, note FROM requests WHERE org_id = ?1 AND id = ?2 AND status = 'pending'")
    .bind(orgId, c.req.param("id"))
    .first<{ id: string; kind: string; org_worker_id: string; amount_paise: number | null; note: string | null }>();
  if (!r) throw notFound("That request was already answered.");
  const now = nowIso();
  const statements = [
    c.env.DB.prepare("UPDATE requests SET status = ?1, decided_at = ?2, decided_by = ?3 WHERE id = ?4 AND status = 'pending'").bind(status, now, auth.userId, r.id),
    auditStatement(c.env.DB, { orgId, actorUserId: auth.userId, actorDeviceId: auth.deviceId, action: `request.${status}`, entityType: "request", entityId: r.id, meta: { kind: r.kind } }),
  ];
  // An approved advance or expense changes the worker's balance.
  if (status === "approved" && r.amount_paise && (r.kind === "advance" || r.kind === "expense")) {
    statements.push(
      c.env.DB.prepare("INSERT INTO money_entries (id, org_id, org_worker_id, kind, amount_paise, note, entry_date, created_by, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)")
        .bind(r.id, orgId, r.org_worker_id, r.kind === "advance" ? "advance" : "reimbursement", r.amount_paise, r.note, istToday(), auth.userId, now),
    );
  }
  await c.env.DB.batch(statements);
  return c.json({ status });
});

const TASKS = `SELECT t.id, t.title, t.note, t.due_date, t.progress, t.site_id, t.org_worker_id, s.name AS site_name, w.full_name AS worker_name
  FROM tasks t LEFT JOIN sites s ON s.org_id = t.org_id AND s.id = t.site_id LEFT JOIN org_workers w ON w.org_id = t.org_id AND w.id = t.org_worker_id`;

featureRoutes.get("/tasks", requirePermission("tasks.read"), async (c) => {
  const { results } = await c.env.DB.prepare(`${TASKS} WHERE t.org_id = ?1 ORDER BY (t.progress = 100), COALESCE(t.due_date, '9999'), t.created_at DESC LIMIT 200`).bind(c.get("org").orgId).all();
  return c.json({ today: istToday(), tasks: results });
});

featureRoutes.post("/tasks", requirePermission("tasks.write"), async (c) => {
  const { orgId } = c.get("org");
  const auth = c.get("auth");
  const body = await readJson(c);
  const title = requiredText(body.title, "title", 120);
  const note = textValue(body.note, "note", 300);
  const due = body.due_date ? dateValue(body.due_date, "due_date") : null;
  const workerId = textValue(body.worker_id, "worker_id", 60);
  const siteId = textValue(body.site_id, "site_id", 60);
  if (workerId) await assertWorker(c.env.DB, orgId, workerId);
  if (siteId && !(await c.env.DB.prepare("SELECT 1 AS x FROM sites WHERE org_id = ?1 AND id = ?2").bind(orgId, siteId).first())) throw badRequest("invalid_field", "Unknown site.");
  return withIdempotency(c, auth.userId, body, async () => {
    const id = uuidv7();
    await c.env.DB.prepare("INSERT INTO tasks (id, org_id, site_id, org_worker_id, title, note, due_date, created_at, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?8)")
      .bind(id, orgId, siteId, workerId, title, note, due, nowIso())
      .run();
    return { status: 201, body: { id } };
  });
});

featureRoutes.patch("/tasks/:id", requirePermission("tasks.write"), async (c) => {
  const body = await readJson(c);
  const progress = numberValue(body.progress, "progress", 0, 100, true);
  const res = await c.env.DB.prepare("UPDATE tasks SET progress = ?1, updated_at = ?2 WHERE org_id = ?3 AND id = ?4").bind(progress, nowIso(), c.get("org").orgId, c.req.param("id")).run();
  if (!res.meta.changes) throw notFound("Task not found.");
  return c.json({ ok: true });
});

featureRoutes.delete("/tasks/:id", requirePermission("tasks.write"), async (c) => {
  await c.env.DB.prepare("DELETE FROM tasks WHERE org_id = ?1 AND id = ?2").bind(c.get("org").orgId, c.req.param("id")).run();
  return c.json({ ok: true });
});

/** Where today's workers were last seen: on shift, left, or tried to check in away from the site. */
featureRoutes.get("/live", requirePermission("location.view"), async (c) => {
  const { orgId } = c.get("org");
  const db = c.env.DB;
  const today = istToday();
  const [sites, checks, pings, people] = await Promise.all([
    db.prepare("SELECT id, name, address, latitude, longitude, radius_m FROM sites WHERE org_id = ?1 AND status = 'active' LIMIT 100").bind(orgId).all(),
    db.prepare("SELECT org_worker_id, kind, inside, latitude, longitude, accuracy_m, at, site_id FROM self_checks WHERE org_id = ?1 AND work_date = ?2 ORDER BY at").bind(orgId, today).all<Record<string, any>>(),
    db.prepare("SELECT org_worker_id, latitude, longitude, accuracy_m, battery, at FROM pings WHERE org_id = ?1 AND at >= ?2 ORDER BY at").bind(orgId, `${addDays(today, -1)}T18:30:00.000Z`).all<Record<string, any>>(),
    db.prepare("SELECT w.id, w.full_name, w.phone, s.name AS site_name FROM org_workers w LEFT JOIN sites s ON s.org_id = w.org_id AND s.id = w.current_site_id WHERE w.org_id = ?1 AND w.status = 'active' ORDER BY w.full_name COLLATE NOCASE LIMIT 500").bind(orgId).all<Record<string, any>>(),
  ]);
  const workers: Record<string, unknown>[] = [];
  const missing: Record<string, unknown>[] = [];
  for (const w of people.results) {
    const mine = checks.results.filter((x) => x.org_worker_id === w.id);
    if (!mine.length) {
      missing.push({ id: w.id, full_name: w.full_name, phone: w.phone, site_name: w.site_name });
      continue;
    }
    const cameIn = mine.find((x) => x.kind === "in" && x.inside === 1);
    const left = mine.find((x) => x.kind === "out");
    const lastCheck = mine[mine.length - 1]!;
    const ping = pings.results.filter((p) => p.org_worker_id === w.id && p.at >= lastCheck.at).pop();
    const at = ping ?? lastCheck;
    workers.push({
      id: w.id, full_name: w.full_name, phone: w.phone, site_name: w.site_name,
      state: left ? "left" : cameIn ? "working" : "away",
      since: cameIn?.at ?? null, left_at: left?.at ?? null,
      latitude: at.latitude, longitude: at.longitude, accuracy_m: at.accuracy_m, battery: ping?.battery ?? null, seen_at: at.at,
    });
  }
  return c.json({ sites: sites.results, workers, missing });
});

featureRoutes.get("/photos", requirePermission("tasks.read"), async (c) => {
  const { results } = await c.env.DB.prepare(
    "SELECT p.id, p.caption, p.created_at, p.data, w.full_name FROM photos p JOIN org_workers w ON w.org_id = p.org_id AND w.id = p.org_worker_id WHERE p.org_id = ?1 ORDER BY p.created_at DESC LIMIT 20",
  )
    .bind(c.get("org").orgId)
    .all();
  return c.json({ photos: results });
});
