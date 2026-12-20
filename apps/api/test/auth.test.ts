import { describe, expect, it } from "vitest";
import { call, claim, createOrg, db, orgWithOwner } from "./helpers";

describe("health", () => {
  it("answers without signing in", async () => {
    const r = await call("GET", "/health");
    expect(r.status).toBe(200);
    expect(r.json.ok).toBe(true);
    expect(r.headers.get("cache-control")).toBe("no-store");
  });
});

describe("platform organisation creation", () => {
  it("needs the admin token", async () => {
    expect((await call("POST", "/v1/platform/orgs", { body: { name: "X" } })).status).toBe(401);
    expect((await call("POST", "/v1/platform/orgs", { token: "wrong", body: { name: "X" } })).status).toBe(401);
  });
});

describe("claiming an invite", () => {
  it("creates the owner account, a signed-in device and a membership", async () => {
    const { orgId, ownerCode } = await createOrg("Sharma Constructions");
    const s = await claim(ownerCode.toLowerCase().replace("-", " "), "Ramesh Sharma"); // sloppy typing still works
    const me = await call("GET", "/v1/auth/me", { token: s.access });
    expect(me.status).toBe(200);
    expect(me.json.user.display_name).toBe("Ramesh Sharma");
    expect(me.json.memberships).toEqual([expect.objectContaining({ org_id: orgId, role: "owner" })]);
  });

  it("works only once", async () => {
    const { ownerCode } = await createOrg("Once Ltd");
    await claim(ownerCode, "First");
    const again = await call("POST", "/v1/auth/claim", { body: { code: ownerCode, display_name: "Second", device: { label: "x", platform: "android" } } });
    expect(again.status).toBe(410);
    expect(again.json.error.code).toBe("code_invalid");
  });

  it("lets only one of two simultaneous claims win", async () => {
    const { ownerCode } = await createOrg("Race Ltd");
    const attempt = (n: string) =>
      call("POST", "/v1/auth/claim", { body: { code: ownerCode, display_name: n, device: { label: n, platform: "android" } } });
    const [a, b] = await Promise.all([attempt("A"), attempt("B")]);
    expect([a.status, b.status].sort()).toEqual([201, 410]);
    const users = await db().prepare("SELECT COUNT(*) AS n FROM users WHERE display_name IN ('A','B')").first<{ n: number }>();
    expect(users!.n).toBe(1); // the loser leaves no half-created account behind
  });

  it("rejects garbage and unknown codes with the same answer", async () => {
    const bad = await call("POST", "/v1/auth/claim", { body: { code: "nonsense", display_name: "x", device: { label: "x", platform: "android" } } });
    const unknown = await call("POST", "/v1/auth/claim", { body: { code: "ABCDE-FGHJK", display_name: "x", device: { label: "x", platform: "android" } } });
    expect(bad.status).toBe(410);
    expect(unknown.status).toBe(410);
    expect(bad.json).toEqual(unknown.json);
  });

  it("refuses expired and revoked codes", async () => {
    const { orgId, owner } = await orgWithOwner("Expiry Ltd");
    const inv = await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, body: { role: "manager" } });
    await db().prepare("UPDATE invites SET expires_at = '2000-01-01T00:00:00.000Z' WHERE id = ?1").bind(inv.json.invite.id).run();
    const expired = await call("POST", "/v1/auth/claim", { body: { code: inv.json.code, display_name: "Late", device: { label: "x", platform: "android" } } });
    expect(expired.status).toBe(410);

    const inv2 = await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, body: { role: "manager" } });
    expect((await call("DELETE", `/v1/orgs/${orgId}/invites/${inv2.json.invite.id}`, { token: owner.access })).status).toBe(204);
    const revoked = await call("POST", "/v1/auth/claim", { body: { code: inv2.json.code, display_name: "Revoked", device: { label: "x", platform: "android" } } });
    expect(revoked.status).toBe(410);
  });

  it("never stores the plain code", async () => {
    const { ownerCode } = await createOrg("Hash Ltd");
    const rows = await db().prepare("SELECT code_hash FROM invites").all<{ code_hash: string }>();
    for (const r of rows.results) expect(r.code_hash).not.toContain(ownerCode.replace("-", ""));
  });
});

describe("sessions", () => {
  it("refreshes an access token and rejects a wrong refresh token", async () => {
    const { owner } = await orgWithOwner("Refresh Ltd");
    const ok = await call("POST", "/v1/auth/refresh", { body: { device_id: owner.deviceId, refresh_token: owner.refresh } });
    expect(ok.status).toBe(200);
    expect(ok.json.access_token).toBeTruthy();
    expect(ok.json.refresh_token).toBeUndefined(); // not rotated yet: saves database writes
    const bad = await call("POST", "/v1/auth/refresh", { body: { device_id: owner.deviceId, refresh_token: "x".repeat(43) } });
    expect(bad.status).toBe(401);
  });

  it("rotates an old refresh token and still accepts the previous one briefly", async () => {
    const { owner } = await orgWithOwner("Rotate Ltd");
    await db().prepare("UPDATE refresh_sessions SET rotated_at = '2000-01-01T00:00:00.000Z' WHERE device_id = ?1").bind(owner.deviceId).run();
    const first = await call("POST", "/v1/auth/refresh", { body: { device_id: owner.deviceId, refresh_token: owner.refresh } });
    expect(first.status).toBe(200);
    expect(first.json.refresh_token).toBeTruthy();
    // phone lost the reply and retries with the old token: still fine inside the grace window
    const retry = await call("POST", "/v1/auth/refresh", { body: { device_id: owner.deviceId, refresh_token: owner.refresh } });
    expect(retry.status).toBe(200);
    // the newest token also works
    const next = await call("POST", "/v1/auth/refresh", { body: { device_id: owner.deviceId, refresh_token: retry.json.refresh_token } });
    expect(next.status).toBe(200);
  });

  it("logout and device revocation stop access immediately", async () => {
    const { owner } = await orgWithOwner("Logout Ltd");
    expect((await call("GET", "/v1/auth/me", { token: owner.access })).status).toBe(200);
    expect((await call("POST", "/v1/auth/logout", { token: owner.access })).status).toBe(204);
    expect((await call("GET", "/v1/auth/me", { token: owner.access })).status).toBe(401);
    const refresh = await call("POST", "/v1/auth/refresh", { body: { device_id: owner.deviceId, refresh_token: owner.refresh } });
    expect(refresh.status).toBe(401);
  });

  it("rejects tampered and missing tokens", async () => {
    const { owner } = await orgWithOwner("Tamper Ltd");
    expect((await call("GET", "/v1/auth/me")).status).toBe(401);
    const parts = owner.access.split(".");
    const tampered = `${parts[0]}.${parts[1]}x.${parts[2]}`;
    expect((await call("GET", "/v1/auth/me", { token: tampered })).status).toBe(401);
  });
});

describe("sign in on a computer", () => {
  it("turns a phone-made code into a web session, once", async () => {
    const { owner } = await orgWithOwner("Web Ltd");
    const made = await call("POST", "/v1/auth/web-codes", { token: owner.access });
    expect(made.status).toBe(201);
    const redeem = () => call("POST", "/v1/auth/web-codes/redeem", { body: { code: made.json.code, device: { label: "Office computer" } } });
    const first = await redeem();
    expect(first.status).toBe(201);
    const me = await call("GET", "/v1/auth/me", { token: first.json.access_token });
    expect(me.json.user.id).toBe(owner.userId);
    expect((await redeem()).status).toBe(410);
    const devices = await call("GET", "/v1/auth/devices", { token: owner.access });
    expect(devices.json.devices.map((d: any) => d.platform).sort()).toEqual(["android", "web"]);
  });

  it("does not accept expired codes", async () => {
    const { owner } = await orgWithOwner("Web Expiry Ltd");
    const made = await call("POST", "/v1/auth/web-codes", { token: owner.access });
    await db().prepare("UPDATE web_codes SET expires_at = '2000-01-01T00:00:00.000Z'").run();
    const r = await call("POST", "/v1/auth/web-codes/redeem", { body: { code: made.json.code, device: { label: "x" } } });
    expect(r.status).toBe(410);
  });

  it("limits how many codes can be open at once", async () => {
    const { owner } = await orgWithOwner("Web Limit Ltd");
    for (let i = 0; i < 5; i++) expect((await call("POST", "/v1/auth/web-codes", { token: owner.access })).status).toBe(201);
    expect((await call("POST", "/v1/auth/web-codes", { token: owner.access })).status).toBe(429);
  });
});
