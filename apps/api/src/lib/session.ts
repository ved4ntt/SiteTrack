import { randomToken, sha256Hex, signAccessToken } from "./crypto";
import { nowIso, uuidv7 } from "./ids";

export const ACCESS_TTL_SECONDS = 60 * 60; // 1 hour
export const REFRESH_TTL_MS = 180 * 24 * 60 * 60 * 1000; // 180 days
export const REFRESH_ROTATE_AFTER_MS = 7 * 24 * 60 * 60 * 1000; // rotate weekly: far fewer database writes
export const REFRESH_GRACE_MS = 10 * 60 * 1000; // a retry with the previous token still works for 10 minutes

export interface DeviceInfo {
  label: string;
  platform: "android" | "web";
  appVersion?: string;
}

export interface NewSession {
  deviceId: string;
  refreshToken: string;
  /** Statements that create the device and its refresh session. Add them to a db.batch(). */
  statements: D1PreparedStatement[];
}

/**
 * A condition that must hold for the inserts to happen, e.g. "this one-time code was consumed by this request".
 * `build(offset)` receives how many parameters the statement already uses and returns SQL numbered after them.
 */
export type Guard = (offset: number) => { sql: string; params: unknown[] };

/**
 * Prepares (does not run) the statements that create a signed-in device. Callers add them to a db.batch() so the
 * device, session and whatever else changed commit together.
 */
export async function prepareSession(db: D1Database, userId: string, device: DeviceInfo, guard?: Guard): Promise<NewSession> {
  const deviceId = uuidv7();
  const refreshToken = randomToken();
  const refreshHash = await sha256Hex(refreshToken);
  const now = nowIso();
  const expires = new Date(Date.now() + REFRESH_TTL_MS).toISOString();

  const g1 = guard?.(6);
  const dev = db
    .prepare(
      `INSERT INTO devices (id, user_id, label, platform, app_version, created_at, last_seen_at)
       SELECT ?1, ?2, ?3, ?4, ?5, ?6, ?6${g1 ? ` WHERE ${g1.sql}` : ""}`,
    )
    .bind(deviceId, userId, device.label, device.platform, device.appVersion ?? null, now, ...(g1?.params ?? []));

  const g2 = guard?.(5);
  const ses = db
    .prepare(
      `INSERT INTO refresh_sessions (device_id, user_id, token_hash, prev_token_hash, rotated_at, expires_at)
       SELECT ?1, ?2, ?3, NULL, ?4, ?5${g2 ? ` WHERE ${g2.sql}` : ""}`,
    )
    .bind(deviceId, userId, refreshHash, now, expires, ...(g2?.params ?? []));
  return { deviceId, refreshToken, statements: [dev, ses] };
}

export async function mintAccessToken(secret: string, userId: string, deviceId: string): Promise<{ token: string; expiresAt: string }> {
  const iat = Math.floor(Date.now() / 1000);
  const exp = iat + ACCESS_TTL_SECONDS;
  return { token: await signAccessToken({ sub: userId, did: deviceId, iat, exp }, secret), expiresAt: new Date(exp * 1000).toISOString() };
}
