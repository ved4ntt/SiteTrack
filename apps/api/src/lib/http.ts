import type { Context } from "hono";

export class ApiError extends Error {
  constructor(
    public status: 400 | 401 | 403 | 404 | 409 | 410 | 413 | 422 | 429 | 500,
    public code: string,
    message: string,
    public details?: unknown,
  ) {
    super(message);
  }
}

export const badRequest = (code: string, message: string, details?: unknown) => new ApiError(400, code, message, details);
export const unauthorized = (message = "Please sign in again.") => new ApiError(401, "unauthorized", message);
export const forbidden = (message = "You do not have permission to do this.") => new ApiError(403, "forbidden", message);
export const notFound = (message = "Not found.") => new ApiError(404, "not_found", message);

const MAX_JSON_BYTES = 16 * 1024;

/** Reads a small JSON body, refusing anything large or malformed. */
export async function readJson(c: Context): Promise<Record<string, unknown>> {
  const declared = Number(c.req.header("content-length") ?? "0");
  if (declared > MAX_JSON_BYTES) throw new ApiError(413, "payload_too_large", "Request is too large.");
  const text = await c.req.text();
  if (text.length > MAX_JSON_BYTES) throw new ApiError(413, "payload_too_large", "Request is too large.");
  if (text.trim() === "") return {};
  try {
    const value = JSON.parse(text);
    if (value === null || typeof value !== "object" || Array.isArray(value)) throw new Error("not an object");
    return value as Record<string, unknown>;
  } catch {
    throw badRequest("invalid_json", "Request body must be a JSON object.");
  }
}

// Tiny field validators; they throw a 400 with the field name so the apps can show a useful message.
export function str(body: Record<string, unknown>, field: string, opts: { min?: number; max?: number; optional?: boolean } = {}): string {
  const v = body[field];
  if (v === undefined || v === null) {
    if (opts.optional) return "";
    throw badRequest("invalid_field", `${field} is required.`, { field });
  }
  if (typeof v !== "string") throw badRequest("invalid_field", `${field} must be text.`, { field });
  const t = v.trim();
  const min = opts.min ?? (opts.optional ? 0 : 1);
  if (t.length < min || t.length > (opts.max ?? 200)) {
    throw badRequest("invalid_field", `${field} has an invalid length.`, { field });
  }
  return t;
}

export function oneOf<T extends string>(body: Record<string, unknown>, field: string, allowed: readonly T[], fallback?: T): T {
  const v = body[field];
  if ((v === undefined || v === null) && fallback !== undefined) return fallback;
  if (typeof v !== "string" || !(allowed as readonly string[]).includes(v)) {
    throw badRequest("invalid_field", `${field} must be one of: ${allowed.join(", ")}.`, { field });
  }
  return v as T;
}
