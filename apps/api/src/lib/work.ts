import { notFound } from "./http";
import { addDays, istToday } from "./validate";

/** What one attendance day earned, in paise. `d` is attendance_days, `w` is org_workers. */
export const EARNED = `CAST(ROUND((CASE d.status WHEN 'present' THEN 1.0 WHEN 'half' THEN 0.5 ELSE 0 END) * COALESCE(NULLIF(d.rate_paise, 0), w.daily_paise)
  + d.ot_minutes / 60.0 * COALESCE(NULLIF(d.ot_rate_paise, 0), w.ot_hour_paise)) AS INTEGER)`;

/** Everything earned and given, per worker. Balance is what the contractor still has to pay. */
export const MONEY_PER_WORKER = `SELECT w.id, w.full_name, w.worker_code, w.phone, w.upi_id, w.daily_paise, w.ot_hour_paise, w.status,
  (SELECT COALESCE(SUM(${EARNED}), 0) FROM attendance_days d WHERE d.org_id = w.org_id AND d.org_worker_id = w.id) AS earned_paise,
  (SELECT COALESCE(SUM(CASE WHEN m.kind IN ('bonus', 'reimbursement') THEN m.amount_paise ELSE -m.amount_paise END), 0)
     FROM money_entries m WHERE m.org_id = w.org_id AND m.org_worker_id = w.id AND m.voided_at IS NULL) AS adjust_paise
  FROM org_workers w WHERE w.org_id = ?1`;

export const nowHm = () => new Date(Date.now() + 5.5 * 3600_000).toISOString().slice(11, 16);
export const monthValue = (v: string | undefined) => (v && /^\d{4}-(0[1-9]|1[0-2])$/.test(v) ? v : istToday().slice(0, 7));

export type Checks = { org_worker_id: string; in_at: string | null; out_at: string | null };
/** First inside check-in and the check-out per worker for one day. */
export const CHECKS_FOR_DAY = `SELECT org_worker_id, MIN(CASE WHEN kind = 'in' AND inside = 1 THEN at END) AS in_at, MAX(CASE WHEN kind = 'out' THEN at END) AS out_at
  FROM self_checks WHERE org_id = ?1 AND work_date = ?2 GROUP BY org_worker_id`;

export const workedMinutes = (inAt: string | null, outAt: string | null) =>
  inAt ? Math.max(0, Math.round(((outAt ? Date.parse(outAt) : Date.now()) - Date.parse(inAt)) / 60000)) : 0;

/** One worker's month: days, hours, money. Used by the contractor's worker page and the worker's own earnings. */
export async function workerSummary(db: D1Database, orgId: string, workerId: string, month: string) {
  const worker = await db
    .prepare(
      `SELECT x.*, s.id AS current_site_id, s.name AS site_name, s.shift_start, s.shift_end, o.name AS org_name FROM (${MONEY_PER_WORKER}) x
         JOIN org_workers w2 ON w2.id = x.id JOIN organisations o ON o.id = w2.org_id
         LEFT JOIN sites s ON s.org_id = w2.org_id AND s.id = w2.current_site_id WHERE x.id = ?2`,
    )
    .bind(orgId, workerId)
    .first<Record<string, any>>();
  if (!worker) throw notFound("Worker not found.");
  const from = `${month}-01`;
  const to = `${month}-31`;
  const [days, checks, entries] = await Promise.all([
    db
      .prepare(
        `SELECT d.work_date AS date, d.status AS mark, d.ot_minutes, ${EARNED} AS earned_paise,
                COALESCE(NULLIF(d.ot_rate_paise, 0), w.ot_hour_paise) AS ot_rate_paise
           FROM attendance_days d JOIN org_workers w ON w.org_id = d.org_id AND w.id = d.org_worker_id
          WHERE d.org_id = ?1 AND d.org_worker_id = ?2 AND d.work_date BETWEEN ?3 AND ?4 ORDER BY d.work_date DESC`,
      )
      .bind(orgId, workerId, from, to)
      .all<{ date: string; mark: string; ot_minutes: number; earned_paise: number; ot_rate_paise: number }>(),
    db
      .prepare(
        `SELECT work_date AS date, MIN(CASE WHEN kind = 'in' AND inside = 1 THEN at END) AS in_at, MAX(CASE WHEN kind = 'out' THEN at END) AS out_at
           FROM self_checks WHERE org_id = ?1 AND org_worker_id = ?2 AND work_date BETWEEN ?3 AND ?4 GROUP BY work_date`,
      )
      .bind(orgId, workerId, from, to)
      .all<{ date: string; in_at: string | null; out_at: string | null }>(),
    db
      .prepare(
        `SELECT id, kind, amount_paise, method, note, entry_date, voided_at FROM money_entries
          WHERE org_id = ?1 AND org_worker_id = ?2 AND entry_date BETWEEN ?3 AND ?4 ORDER BY created_at DESC`,
      )
      .bind(orgId, workerId, from, to)
      .all<{ id: string; kind: string; amount_paise: number; method: string | null; note: string | null; entry_date: string; voided_at: string | null }>(),
  ]);
  const byDate = new Map(checks.results.map((x) => [x.date, x]));
  const dates = new Set([...days.results.map((d) => d.date), ...byDate.keys()]);
  const list = [...dates].sort().reverse().map((date) => {
    const d = days.results.find((x) => x.date === date);
    const k = byDate.get(date);
    return { date, mark: d?.mark ?? null, ot_minutes: d?.ot_minutes ?? 0, earned_paise: d?.earned_paise ?? 0, in_at: k?.in_at ?? null, out_at: k?.out_at ?? null };
  });
  const sum = (kind: string) => entries.results.filter((e) => e.kind === kind && !e.voided_at).reduce((n, e) => n + e.amount_paise, 0);
  const count = (m: string) => days.results.filter((d) => d.mark === m).length;
  const otMinutes = days.results.reduce((n, d) => n + d.ot_minutes, 0);
  const earned = days.results.reduce((n, d) => n + d.earned_paise, 0);
  const otPay = days.results.reduce((n, d) => n + Math.round((d.ot_minutes / 60) * d.ot_rate_paise), 0);
  const shift = worker.shift_start && worker.shift_end ? minutesOfDay(worker.shift_end) - minutesOfDay(worker.shift_start) : 480;
  return {
    month,
    worker: { ...worker, balance_paise: worker.earned_paise + worker.adjust_paise },
    totals: {
      present: count("present"), half: count("half"), absent: count("absent"), ot_minutes: otMinutes,
      normal_minutes: Math.round((count("present") + count("half") / 2) * Math.max(shift, 0)),
      earned_paise: earned, ot_paise: otPay, bonus_paise: sum("bonus"), reimbursement_paise: sum("reimbursement"),
      advance_paise: sum("advance"), deduction_paise: sum("deduction"), paid_paise: sum("payment"),
    },
    days: list,
    entries: entries.results,
  };
}

export const minutesOfDay = (hm: string) => Number(hm.slice(0, 2)) * 60 + Number(hm.slice(3, 5));
export const lastDays = (n: number) => Array.from({ length: n }, (_, i) => addDays(istToday(), i - n + 1));
