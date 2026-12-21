import { badRequest } from "./http";

/** Today's date in India (IST, UTC+5:30), as YYYY-MM-DD. All registers are kept in Indian calendar days. */
export function istToday(now: number = Date.now()): string {
  return new Date(now + 5.5 * 3600_000).toISOString().slice(0, 10);
}

export function isRealDate(s: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(s)) return false;
  const d = new Date(`${s}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === s;
}

export function addDays(date: string, days: number): string {
  return new Date(Date.parse(`${date}T00:00:00Z`) + days * 86400_000).toISOString().slice(0, 10);
}

export function dateValue(v: unknown, field: string): string {
  if (typeof v !== "string" || !isRealDate(v)) throw badRequest("invalid_field", `${field} must be a real date like 2026-12-20.`, { field });
  return v;
}

/** Indian mobile number: accepts +91 / 0 prefixes, spaces and dashes; stores 10 digits. */
export function phoneValue(v: unknown, field: string): string | null {
  if (v === undefined || v === null || v === "") return null;
  if (typeof v !== "string") throw badRequest("invalid_field", `${field} must be text.`, { field });
  let d = v.replace(/[\s\-()]/g, "");
  if (d.startsWith("+91")) d = d.slice(3);
  else if (d.startsWith("91") && d.length === 12) d = d.slice(2);
  else if (d.startsWith("0") && d.length === 11) d = d.slice(1);
  if (!/^[6-9]\d{9}$/.test(d)) throw badRequest("invalid_field", `${field} must be a 10-digit mobile number.`, { field });
  return d;
}

export function textValue(v: unknown, field: string, max: number): string | null {
  if (v === undefined || v === null) return null;
  if (typeof v !== "string") throw badRequest("invalid_field", `${field} must be text.`, { field });
  const t = v.trim();
  if (t.length > max) throw badRequest("invalid_field", `${field} is too long.`, { field });
  return t === "" ? null : t;
}

export function requiredText(v: unknown, field: string, max: number): string {
  const t = textValue(v, field, max);
  if (t === null) throw badRequest("invalid_field", `${field} is required.`, { field });
  return t;
}

export function numberValue(v: unknown, field: string, min: number, max: number, integer = false): number {
  if (typeof v !== "number" || !Number.isFinite(v) || v < min || v > max || (integer && !Number.isInteger(v))) {
    throw badRequest("invalid_field", `${field} must be a${integer ? " whole" : ""} number between ${min} and ${max}.`, { field });
  }
  return v;
}

export const has = (body: Record<string, unknown>, field: string): boolean => Object.prototype.hasOwnProperty.call(body, field);
