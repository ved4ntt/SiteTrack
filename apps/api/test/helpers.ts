import { createExecutionContext, waitOnExecutionContext } from "cloudflare:test";
import { env } from "cloudflare:workers";
import worker from "../src/index";

export interface Session {
  access: string;
  refresh: string;
  deviceId: string;
  userId: string;
}

export async function call(method: string, path: string, opts: { token?: string; body?: unknown; headers?: Record<string, string> } = {}) {
  const headers: Record<string, string> = { ...(opts.headers ?? {}) };
  if (opts.token) headers.authorization = `Bearer ${opts.token}`;
  if (opts.body !== undefined) headers["content-type"] = "application/json";
  const ctx = createExecutionContext();
  const res = await worker.fetch(
    new Request(`https://api.test${path}`, { method, headers, body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined }),
    env,
    ctx,
  );
  await waitOnExecutionContext(ctx);
  const text = await res.text();
  let json: any = null;
  try { json = text ? JSON.parse(text) : null; } catch { /* not json */ }
  return { status: res.status, json, headers: res.headers };
}

/** Creates an organisation the way the platform owner would, returning the owner's invite code. */
export async function createOrg(name: string): Promise<{ orgId: string; ownerCode: string }> {
  const r = await call("POST", "/v1/platform/orgs", { token: "test-admin-token", body: { name } });
  if (r.status !== 201) throw new Error(`createOrg failed: ${r.status} ${JSON.stringify(r.json)}`);
  return { orgId: r.json.org_id, ownerCode: r.json.owner_invite_code };
}

export async function claim(code: string, displayName: string, token?: string): Promise<Session & { raw: any }> {
  const r = await call("POST", "/v1/auth/claim", {
    token,
    body: { code, display_name: displayName, language: "en", device: { label: `${displayName}'s phone`, platform: "android", app_version: "0.1.0" } },
  });
  if (r.status !== 201) throw new Error(`claim failed: ${r.status} ${JSON.stringify(r.json)}`);
  return { access: r.json.access_token, refresh: r.json.refresh_token, deviceId: r.json.device_id, userId: r.json.user.id, raw: r.json };
}

/** An organisation plus its owner, signed in. */
export async function orgWithOwner(name: string, ownerName = "Owner") {
  const { orgId, ownerCode } = await createOrg(name);
  const owner = await claim(ownerCode, ownerName);
  return { orgId, owner };
}

export async function inviteAndClaim(orgId: string, inviter: Session, role: string, displayName: string): Promise<Session> {
  const inv = await call("POST", `/v1/orgs/${orgId}/invites`, { token: inviter.access, body: { role } });
  if (inv.status !== 201) throw new Error(`invite failed: ${inv.status} ${JSON.stringify(inv.json)}`);
  return claim(inv.json.code, displayName);
}

export const db = () => env.DB;
