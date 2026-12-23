import { Hono } from "hono";
import { authenticate } from "../auth/middleware";
import { ApiError, oneOf, readJson } from "../lib/http";
import { nowIso, uuidv7 } from "../lib/ids";
import { addDays, istToday, numberValue, requiredText } from "../lib/validate";
import type { AppEnv } from "../types";
import { openSigninOn } from "./open-signin";

/** The worker's own side: the sites they work at, check in / check out, and their own recent days. */
export const meRoutes = new Hono<AppEnv>();
meRoutes.use("*", authenticate);

type Link = { worker_id: string; worker_code: string; org_id: string; org_name: string; site_id: string | null; site_name: string | null; latitude: number | null; longitude: number | null; radius_m: number | null };

const LINKS = `SELECT w.id AS worker_id, w.worker_code, w.org_id, o.name AS org_name, s.id AS site_id, s.name AS site_name, s.latitude, s.longitude, s.radius_m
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
    const history = Array.from({ length: 14 }, (_, i) => {
      const date = addDays(today, -i);
      const mine = checks.results.filter((x) => x.work_date === date);
      // A check-in from inside the site counts over any earlier attempt from outside it.
      const inRow = mine.find((x) => x.kind === "in" && x.inside === 1) ?? mine.filter((x) => x.kind === "in").pop();
      const outRow = mine.find((x) => x.kind === "out");
      const shape = (x: typeof inRow) => (x ? { at: x.at, inside: x.inside === 1, distance_m: x.distance_m } : null);
      return { date, mark: days.results.find((x) => x.work_date === date)?.status ?? null, in: shape(inRow), out: shape(outRow) };
    });
    links.push({
      org_id: l.org_id,
      org_name: l.org_name,
      worker_code: l.worker_code,
      site: l.site_id ? { name: l.site_name, latitude: l.latitude, longitude: l.longitude, radius_m: l.radius_m } : null,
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
