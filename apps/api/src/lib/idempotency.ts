import type { Context } from "hono";
import { ApiError } from "./http";
import { nowIso } from "./ids";
import { sha256Hex } from "./crypto";

/**
 * Makes "create" requests safe to retry. The phone sends an Idempotency-Key header; if the same key arrives
 * again with the same request, the first result is returned instead of creating a second record.
 * `redact` lists response fields that must never be stored (for example one-time codes).
 */
export async function withIdempotency(
  c: Context,
  userId: string,
  rawBody: unknown,
  run: () => Promise<{ status: number; body: Record<string, unknown> }>,
  redact: string[] = [],
): Promise<Response> {
  const key = c.req.header("idempotency-key");
  if (!key) return respond(c, await run());
  if (key.length < 8 || key.length > 100) throw new ApiError(400, "invalid_idempotency_key", "Idempotency-Key must be 8 to 100 characters.");

  const db = (c.env as Env).DB;
  const requestHash = await sha256Hex(`${c.req.method} ${new URL(c.req.url).pathname} ${JSON.stringify(rawBody)}`);
  const stored = await db
    .prepare("SELECT request_hash, response_status, response_body FROM idempotency_keys WHERE user_id = ?1 AND key = ?2")
    .bind(userId, key)
    .first<{ request_hash: string; response_status: number; response_body: string }>();
  if (stored) {
    if (stored.request_hash !== requestHash) {
      throw new ApiError(422, "idempotency_key_reuse", "This Idempotency-Key was already used for a different request.");
    }
    c.header("Idempotent-Replayed", "true");
    return c.json(JSON.parse(stored.response_body), stored.response_status as 200);
  }

  const result = await run();
  const safe: Record<string, unknown> = { ...result.body };
  for (const field of redact) if (field in safe) safe[field] = null;
  await db
    .prepare(
      `INSERT OR IGNORE INTO idempotency_keys (user_id, key, request_hash, response_status, response_body, created_at)
       VALUES (?1, ?2, ?3, ?4, ?5, ?6)`,
    )
    .bind(userId, key, requestHash, result.status, JSON.stringify(safe), nowIso())
    .run();
  return respond(c, result);
}

function respond(c: Context, r: { status: number; body: Record<string, unknown> }): Response {
  return c.json(r.body, r.status as 200);
}
