import { Hono } from "hono";
import { authenticate } from "../auth/middleware";
import { ApiError, badRequest, oneOf, readJson } from "../lib/http";
import { nowIso, uuidv7 } from "../lib/ids";
import { addDays, dateValue, istToday, numberValue, requiredText, textValue } from "../lib/validate";
import { monthValue, workerSummary } from "../lib/work";
import type { AppEnv } from "../types";
import { openSigninOn } from "./open-signin";

/** The worker's own side: the sites they work at, check in / check out, and their own recent days. */
export const meRoutes = new Hono<AppEnv>();
meRoutes.use("*", authenticate);

type Link = { worker_id: string; worker_code: string; org_id: string; org_name: string; site_id: string | null; site_name: string | null; latitude: number | null; longitude: number | null; radius_m: number | null; address: string | null; shift_start: string | null; shift_end: string | null; worker_name: string; boss_phone: string | null };

const LINKS = `SELECT w.id AS worker_id, w.worker_code, w.org_id, o.name AS org_name, s.id AS site_id, s.name AS site_name, s.latitude, s.longitude, s.radius_m, s.address, s.shift_start, s.shift_end, w.full_name AS worker_name,
  (SELECT u.phone FROM memberships m JOIN users u ON u.id = m.user_id WHERE m.org_id = w.org_id AND m.role = 'owner' LIMIT 1) AS boss_phone
  FROM org_workers w JOIN organisations o ON o.id = w.org_id
  LEFT JOIN sites s ON s.org_id = w.org_id AND s.id = w.current_site_id AND s.status = 'active'
 WHERE w.user_id = ?1 AND w.status = 'active' AND o.status = 'active'`;

export function metresBetween(aLat: number, aLng: number, bLat: number, bLng: number): number {
  const rad = Math.PI / 180;
  const h = Math.sin(((bLat - aLat) * rad) / 2) ** 2 + Math.cos(aLat * rad) * Math.cos(bLat * rad) * Math.sin(((bLng - aLng) * rad) / 2) ** 2;
  return Math.round(2 * 6371000 * Math.asin(Math.sqrt(h)));
}

meRoutes.get("/work", async (c) => {
  const { userId } = c.get("auth");
  const db = c.env.DB;
  const me = await db.prepare("SELECT phone FROM users WHERE id = ?1").bind(userId).first<{ phone: string | null }>();
  // While testing, a contractor's worker record with the same phone number belongs to this person (one per business).
  if (openSigninOn(c.env) && me?.phone) {
    await db
      .prepare(
        `UPDATE org_workers SET user_id = ?1 WHERE id IN (
           SELECT MIN(w.id) FROM org_workers w
            WHERE w.phone = ?2 AND w.user_id IS NULL AND w.status = 'active'
              AND NOT EXISTS (SELECT 1 FROM org_workers x WHERE x.org_id = w.org_id AND x.user_id = ?1)
            GROUP BY w.org_id)`,
      )
      .bind(userId, me.phone)
      .run();
  }
  const today = istToday();
  const since = addDays(today, -13);
  const { results } = await db.prepare(LINKS).bind(userId).all<Link>();
  const links = [];
  for (const l of results) {
    const days = await db
      .prepare("SELECT work_date, status FROM attendance_days WHERE org_id = ?1 AND org_worker_id = ?2 AND work_date >= ?3")
      .bind(l.org_id, l.worker_id, since)
      .all<{ work_date: string; status: string }>();
    const checks = await db
      .prepare("SELECT work_date, kind, at, inside, distance_m FROM self_checks WHERE org_id = ?1 AND org_worker_id = ?2 AND work_date >= ?3 ORDER BY at")
      .bind(l.org_id, l.worker_id, since)
      .all<{ work_date: string; kind: "in" | "out"; at: string; inside: number; distance_m: number }>();
    const reports = await db
      .prepare("SELECT work_date, status, resolution FROM self_reports WHERE org_id = ?1 AND org_worker_id = ?2 AND work_date >= ?3")
      .bind(l.org_id, l.worker_id, since)
      .all<{ work_date: string; status: string; resolution: string }>();
    const history = Array.from({ length: 14 }, (_, i) => {
      const date = addDays(today, -i);
      const mine = checks.results.filter((x) => x.work_date === date);
      // A check-in from inside the site counts over any earlier attempt from outside it.
      const inRow = mine.find((x) => x.kind === "in" && x.inside === 1) ?? mine.filter((x) => x.kind === "in").pop();
      const outRow = mine.find((x) => x.kind === "out");
      const shape = (x: typeof inRow) => (x ? { at: x.at, inside: x.inside === 1, distance_m: x.distance_m } : null);
      const report = reports.results.find((x) => x.work_date === date);
      return { date, mark: days.results.find((x) => x.work_date === date)?.status ?? null, in: shape(inRow), out: shape(outRow), report: report ? { status: report.status, resolution: report.resolution } : null };
    });
    links.push({
      org_id: l.org_id,
      org_name: l.org_name,
      worker_code: l.worker_code,
      worker_name: l.worker_name,
      boss_phone: l.boss_phone,
      site: l.site_id ? { name: l.site_name, address: l.address, latitude: l.latitude, longitude: l.longitude, radius_m: l.radius_m, shift_start: l.shift_start, shift_end: l.shift_end } : null,
      history,
    });
  }
  return c.json({ today, phone: me?.phone ?? null, links });
});

meRoutes.post("/checks", async (c) => {
  const { userId, deviceId } = c.get("auth");
  const body = await readJson(c);
  const orgId = requiredText(body.org_id, "org_id", 60);
  const kind = oneOf(body, "kind", ["in", "out"] as const);
  const lat = numberValue(body.latitude, "latitude", -90, 90);
  const lng = numberValue(body.longitude, "longitude", -180, 180);
  const accuracy = Math.round(numberValue(body.accuracy_m, "accuracy_m", 0, 100000));
  const db = c.env.DB;

  const link = await db.prepare(`${LINKS} AND w.org_id = ?2`).bind(userId, orgId).first<Link>();
  if (!link) throw new ApiError(404, "not_linked", "You are not on this contractor's worker list.");
  if (!link.site_id) throw new ApiError(422, "no_site", "Your contractor has not given you a site yet.");

  const date = istToday();
  const { results: earlier } = await db
    .prepare("SELECT kind, inside FROM self_checks WHERE org_id = ?1 AND org_worker_id = ?2 AND work_date = ?3")
    .bind(orgId, link.worker_id, date)
    .all<{ kind: string; inside: number }>();
  const cameIn = earlier.some((x) => x.kind === "in" && x.inside === 1);
  if (kind === "in" && cameIn) throw new ApiError(409, "already_checked_in", "You have already checked in today.");
  if (kind === "out" && !cameIn) throw new ApiError(409, "not_checked_in", "Check in first.");
  if (kind === "out" && earlier.some((x) => x.kind === "out")) throw new ApiError(409, "already_checked_out", "You have already checked out today.");

  const distance = metresBetween(lat, lng, link.latitude!, link.longitude!);
  // Allow for GPS error, but only up to 50 m. Outside the site is saved for a supervisor to look at, not punished.
  const inside = distance <= link.radius_m! + Math.min(accuracy, 50);
  const now = nowIso();
  const statements: D1PreparedStatement[] = [
    db
      .prepare("INSERT INTO self_checks (id, org_id, org_worker_id, work_date, kind, site_id, latitude, longitude, accuracy_m, distance_m, inside, at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12)")
      .bind(uuidv7(), orgId, link.worker_id, date, kind, link.site_id, lat, lng, accuracy, distance, inside ? 1 : 0, now),
  ];
  if (kind === "in" && inside) {
    const marked = await db.prepare("SELECT 1 AS x FROM attendance_days WHERE org_id = ?1 AND org_worker_id = ?2 AND work_date = ?3").bind(orgId, link.worker_id, date).first();
    if (!marked) {
      // A mark the supervisor already made is never overwritten.
      statements.push(
        db
          .prepare("INSERT INTO attendance_days (id, org_id, org_worker_id, work_date, status, site_id, source, marked_by_user_id, marked_at) VALUES (?1, ?2, ?3, ?4, 'present', ?5, 'self', ?6, ?7) ON CONFLICT (org_id, org_worker_id, work_date) DO NOTHING")
          .bind(uuidv7(), orgId, link.worker_id, date, link.site_id, userId, now),
        db
          .prepare("INSERT INTO attendance_events (id, org_id, org_worker_id, work_date, from_status, to_status, site_id, source, actor_user_id, created_at) VALUES (?1, ?2, ?3, ?4, NULL, 'present', ?5, 'self', ?6, ?7)")
          .bind(uuidv7(), orgId, link.worker_id, date, link.site_id, userId, now),
      );
    }
  }
  await db.batch(statements);
  console.log(JSON.stringify({ level: "info", event: "self_check", kind, inside, deviceId }));
  return c.json({ kind, at: now, inside, distance_m: distance }, 201);
});

// ---------------------------------------------------------------- earnings, requests, tasks, photos, location

/** The caller's own worker record in this business; everything below is limited to it. */
async function myLink(db: D1Database, userId: string, orgId: string): Promise<Link> {
  const link = await db.prepare(`${LINKS} AND w.org_id = ?2`).bind(userId, orgId).first<Link>();
  if (!link) throw new ApiError(404, "not_linked", "You are not on this contractor's worker list.");
  return link;
}

meRoutes.get("/summary", async (c) => {
  const link = await myLink(c.env.DB, c.get("auth").userId, c.req.query("org_id") ?? "");
  return c.json(await workerSummary(c.env.DB, link.org_id, link.worker_id, monthValue(c.req.query("month"))));
});

meRoutes.get("/requests", async (c) => {
  const link = await myLink(c.env.DB, c.get("auth").userId, c.req.query("org_id") ?? "");
  const { results } = await c.env.DB.prepare("SELECT id, kind, note, amount_paise, from_date, to_date, status, created_at FROM requests WHERE org_id = ?1 AND org_worker_id = ?2 ORDER BY created_at DESC LIMIT 30")
    .bind(link.org_id, link.worker_id)
    .all();
  return c.json({ requests: results });
});

meRoutes.post("/requests", async (c) => {
  const body = await readJson(c);
  const link = await myLink(c.env.DB, c.get("auth").userId, requiredText(body.org_id, "org_id", 60));
  const kind = oneOf(body, "kind", ["leave", "advance", "material", "expense", "sos"] as const);
  const note = textValue(body.note, "note", 300);
  const money = kind === "advance" || kind === "expense";
  const amount = money ? numberValue(body.amount_paise, "amount_paise", 1, 100_000_000, true) : null;
  const from = kind === "leave" ? dateValue(body.from_date, "from_date") : null;
  const to = kind === "leave" ? dateValue(body.to_date, "to_date") : null;
  if (from && to && to < from) throw badRequest("invalid_field", "The last day is before the first day.");
  if (kind === "material" && !note) throw badRequest("invalid_field", "Write what is needed.");
  const lat = kind === "sos" && typeof body.latitude === "number" ? numberValue(body.latitude, "latitude", -90, 90) : null;
  const lng = kind === "sos" && typeof body.longitude === "number" ? numberValue(body.longitude, "longitude", -180, 180) : null;
  const open = await c.env.DB.prepare("SELECT COUNT(*) AS n FROM requests WHERE org_id = ?1 AND org_worker_id = ?2 AND status = 'pending'").bind(link.org_id, link.worker_id).first<{ n: number }>();
  if (kind !== "sos" && (open?.n ?? 0) >= 10) throw new ApiError(429, "too_many", "You already have 10 requests waiting.");
  const id = uuidv7();
  await c.env.DB.prepare("INSERT INTO requests (id, org_id, org_worker_id, kind, note, amount_paise, from_date, to_date, latitude, longitude, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11)")
    .bind(id, link.org_id, link.worker_id, kind, note, amount, from, to, lat, lng, nowIso())
    .run();
  return c.json({ id }, 201);
});

meRoutes.get("/tasks", async (c) => {
  const link = await myLink(c.env.DB, c.get("auth").userId, c.req.query("org_id") ?? "");
  const { results } = await c.env.DB.prepare(
    `SELECT t.id, t.title, t.note, t.due_date, t.progress, s.name AS site_name FROM tasks t LEFT JOIN sites s ON s.org_id = t.org_id AND s.id = t.site_id
      WHERE t.org_id = ?1 AND (t.org_worker_id = ?2 OR (t.org_worker_id IS NULL AND (t.site_id IS NULL OR t.site_id = ?3))) ORDER BY (t.progress = 100), COALESCE(t.due_date, '9999') LIMIT 100`,
  )
    .bind(link.org_id, link.worker_id, link.site_id)
    .all();
  return c.json({ today: istToday(), tasks: results });
});

meRoutes.patch("/tasks/:id", async (c) => {
  const body = await readJson(c);
  const link = await myLink(c.env.DB, c.get("auth").userId, requiredText(body.org_id, "org_id", 60));
  const progress = numberValue(body.progress, "progress", 0, 100, true);
  const res = await c.env.DB.prepare("UPDATE tasks SET progress = ?1, updated_at = ?2 WHERE org_id = ?3 AND id = ?4 AND (org_worker_id = ?5 OR (org_worker_id IS NULL AND (site_id IS NULL OR site_id = ?6)))")
    .bind(progress, nowIso(), link.org_id, c.req.param("id"), link.worker_id, link.site_id)
    .run();
  if (!res.meta.changes) throw new ApiError(404, "not_found", "Task not found.");
  return c.json({ ok: true });
});

const MAX_PHOTO = 200_000;
meRoutes.post("/photos", async (c) => {
  const text = await c.req.text();
  if (text.length > MAX_PHOTO + 2000) throw new ApiError(413, "payload_too_large", "The photo is too large.");
  let body: Record<string, unknown>;
  try {
    body = JSON.parse(text) as Record<string, unknown>;
  } catch {
    throw badRequest("invalid_json", "Request body must be a JSON object.");
  }
  const link = await myLink(c.env.DB, c.get("auth").userId, requiredText(body.org_id, "org_id", 60));
  const data = body.data;
  if (typeof data !== "string" || data.length < 100 || data.length > MAX_PHOTO || !/^[A-Za-z0-9+/=]+$/.test(data)) throw badRequest("invalid_field", "That is not a photo.");
  const id = uuidv7();
  await c.env.DB.prepare("INSERT INTO photos (id, org_id, org_worker_id, caption, data, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6)")
    .bind(id, link.org_id, link.worker_id, textValue(body.caption, "caption", 120), data, nowIso())
    .run();
  return c.json({ id }, 201);
});

meRoutes.post("/pings", async (c) => {
  const body = await readJson(c);
  const link = await myLink(c.env.DB, c.get("auth").userId, requiredText(body.org_id, "org_id", 60));
  const { results } = await c.env.DB.prepare("SELECT kind FROM self_checks WHERE org_id = ?1 AND org_worker_id = ?2 AND work_date = ?3 AND (kind = 'out' OR inside = 1)")
    .bind(link.org_id, link.worker_id, istToday())
    .all<{ kind: string }>();
  // Only while on shift: once checked out (or before checking in) nothing is stored, and the phone is told to stop.
  if (!results.some((r) => r.kind === "in") || results.some((r) => r.kind === "out")) return c.json({ tracking: false });
  await c.env.DB.prepare("INSERT INTO pings (id, org_id, org_worker_id, latitude, longitude, accuracy_m, battery, at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)")
    .bind(
      uuidv7(), link.org_id, link.worker_id, numberValue(body.latitude, "latitude", -90, 90), numberValue(body.longitude, "longitude", -180, 180),
      Math.round(numberValue(body.accuracy_m, "accuracy_m", 0, 100000)), typeof body.battery === "number" ? Math.round(body.battery) : null, nowIso(),
    )
    .run();
  return c.json({ tracking: true });
});

/** The worker's own say about today; the contractor approves it or keeps their own mark. */
meRoutes.post("/attendance", async (c) => {
  const body = await readJson(c);
  const link = await myLink(c.env.DB, c.get("auth").userId, requiredText(body.org_id, "org_id", 60));
  const status = oneOf(body, "status", ["present", "half", "absent"] as const);
  const date = istToday();
  const old = await c.env.DB.prepare("SELECT resolution FROM self_reports WHERE org_id = ?1 AND org_worker_id = ?2 AND work_date = ?3").bind(link.org_id, link.worker_id, date).first<{ resolution: string }>();
  if (old && old.resolution !== "pending") throw new ApiError(409, "already_answered", "Your contractor has already answered for today.");
  await c.env.DB.prepare(
    `INSERT INTO self_reports (id, org_id, org_worker_id, work_date, status, note, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)
     ON CONFLICT (org_id, org_worker_id, work_date) DO UPDATE SET status = excluded.status, note = excluded.note, created_at = excluded.created_at`,
  )
    .bind(uuidv7(), link.org_id, link.worker_id, date, status, textValue(body.note, "note", 200), nowIso())
    .run();
  return c.json({ ok: true }, 201);
});

meRoutes.get("/notices", async (c) => {
  const link = await myLink(c.env.DB, c.get("auth").userId, c.req.query("org_id") ?? "");
  const { results } = await c.env.DB.prepare("SELECT id, message, created_at FROM notices WHERE org_id = ?1 ORDER BY created_at DESC LIMIT 5").bind(link.org_id).all();
  return c.json({ notices: results });
});
