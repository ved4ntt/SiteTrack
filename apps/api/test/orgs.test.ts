import { describe, expect, it } from "vitest";
import { call, claim, db, inviteAndClaim, orgWithOwner } from "./helpers";

describe("tenant isolation: one contractor can never reach another", () => {
  it("returns 'not found' for every organisation route when the caller belongs to a different organisation", async () => {
    const a = await orgWithOwner("Org A", "Owner A");
    const b = await orgWithOwner("Org B", "Owner B");
    const memberA = await call("GET", `/v1/orgs/${a.orgId}/members`, { token: a.owner.access });
    const aMemberId = memberA.json.members[0].id;
    const inviteA = await call("POST", `/v1/orgs/${a.orgId}/invites`, { token: a.owner.access, body: { role: "manager" } });

    const attempts: Array<[string, string, unknown?]> = [
      ["GET", `/v1/orgs/${a.orgId}`],
      ["GET", `/v1/orgs/${a.orgId}/members`],
      ["PATCH", `/v1/orgs/${a.orgId}/members/${aMemberId}`, { role: "supervisor" }],
      ["GET", `/v1/orgs/${a.orgId}/invites`],
      ["POST", `/v1/orgs/${a.orgId}/invites`, { role: "manager" }],
      ["DELETE", `/v1/orgs/${a.orgId}/invites/${inviteA.json.invite.id}`],
      ["GET", `/v1/orgs/${a.orgId}/audit-log`],
    ];
    for (const [method, path, body] of attempts) {
      const r = await call(method, path, { token: b.owner.access, body });
      expect(r.status, `${method} ${path}`).toBe(404);
      expect(r.json.error.code).toBe("not_found");
    }
    // ...and Org A's data is untouched
    const still = await call("GET", `/v1/orgs/${a.orgId}/members`, { token: a.owner.access });
    expect(still.json.members).toHaveLength(1);
    expect(still.json.members[0].role).toBe("owner");
    const stillInvite = await call("GET", `/v1/orgs/${a.orgId}/invites`, { token: a.owner.access });
    expect(stillInvite.json.invites.find((i: any) => i.id === inviteA.json.invite.id).revoked_at).toBeNull();
  });

  it("answers identically for an organisation that does not exist and one the caller may not see", async () => {
    const a = await orgWithOwner("Org A2");
    const b = await orgWithOwner("Org B2");
    const real = await call("GET", `/v1/orgs/${a.orgId}`, { token: b.owner.access });
    const fake = await call("GET", `/v1/orgs/00000000-0000-7000-8000-000000000000`, { token: b.owner.access });
    expect(real.status).toBe(404);
    expect(real.json).toEqual(fake.json);
  });

  it("keeps each organisation's audit log to itself", async () => {
    const a = await orgWithOwner("Audit A");
    const b = await orgWithOwner("Audit B");
    await call("POST", `/v1/orgs/${a.orgId}/invites`, { token: a.owner.access, body: { role: "manager" } });
    const logB = await call("GET", `/v1/orgs/${b.orgId}/audit-log`, { token: b.owner.access });
    const actions = logB.json.items.map((i: any) => i.action);
    expect(actions).not.toContain("invite.created");
    const logA = await call("GET", `/v1/orgs/${a.orgId}/audit-log`, { token: a.owner.access });
    expect(logA.json.items.map((i: any) => i.action)).toContain("invite.created");
  });

  it("lets one person belong to two organisations while each sees only its own side", async () => {
    const a = await orgWithOwner("Shared A", "Priya");
    const b = await orgWithOwner("Shared B", "Other");
    const inv = await call("POST", `/v1/orgs/${b.orgId}/invites`, { token: b.owner.access, body: { role: "accountant" } });
    // Priya, already signed in from organisation A, accepts B's invite with her existing account
    const joined = await call("POST", "/v1/auth/claim", { token: a.owner.access, body: { code: inv.json.code } });
    expect(joined.status).toBe(200);
    expect(joined.json.memberships.map((m: any) => m.role).sort()).toEqual(["accountant", "owner"]);
    const asAccountantInB = await call("GET", `/v1/orgs/${b.orgId}`, { token: a.owner.access });
    expect(asAccountantInB.json.my_role).toBe("accountant");
    const asOwnerInA = await call("GET", `/v1/orgs/${a.orgId}`, { token: a.owner.access });
    expect(asOwnerInA.json.my_role).toBe("owner");
    // Org B's owner cannot see Org A
    expect((await call("GET", `/v1/orgs/${a.orgId}`, { token: b.owner.access })).status).toBe(404);
    // and joining twice is refused
    const inv2 = await call("POST", `/v1/orgs/${b.orgId}/invites`, { token: b.owner.access, body: { role: "manager" } });
    const twice = await call("POST", "/v1/auth/claim", { token: a.owner.access, body: { code: inv2.json.code } });
    expect(twice.status).toBe(409);
    // the refused code was not burned
    const ok = await call("POST", "/v1/auth/claim", { body: { code: inv2.json.code, display_name: "Fresh", device: { label: "x", platform: "android" } } });
    expect(ok.status).toBe(201);
  });
});

describe("roles and permissions", () => {
  it("applies each role's permissions", async () => {
    const { orgId, owner } = await orgWithOwner("Roles Ltd");
    const admin = await inviteAndClaim(orgId, owner, "admin", "Admin");
    const manager = await inviteAndClaim(orgId, owner, "manager", "Manager");
    const supervisor = await inviteAndClaim(orgId, owner, "supervisor", "Supervisor");
    const accountant = await inviteAndClaim(orgId, owner, "accountant", "Accountant");

    const members = (s: { access: string }) => call("GET", `/v1/orgs/${orgId}/members`, { token: s.access });
    expect((await members(owner)).status).toBe(200);
    expect((await members(admin)).status).toBe(200);
    expect((await members(manager)).status).toBe(200);
    expect((await members(supervisor)).status).toBe(403);
    expect((await members(accountant)).status).toBe(403);

    const invite = (s: { access: string }) => call("POST", `/v1/orgs/${orgId}/invites`, { token: s.access, body: { role: "supervisor" } });
    expect((await invite(manager)).status).toBe(403);
    expect((await invite(supervisor)).status).toBe(403);
    expect((await invite(accountant)).status).toBe(403);
    expect((await invite(admin)).status).toBe(201);

    const audit = (s: { access: string }) => call("GET", `/v1/orgs/${orgId}/audit-log`, { token: s.access });
    expect((await audit(owner)).status).toBe(200);
    expect((await audit(manager)).status).toBe(403);

    const me = await call("GET", `/v1/orgs/${orgId}`, { token: supervisor.access });
    expect(me.json.my_permissions).toContain("attendance.mark");
    expect(me.json.my_permissions).not.toContain("payments.release");
  });

  it("stops people granting or changing roles above their own", async () => {
    const { orgId, owner } = await orgWithOwner("Ranks Ltd");
    const admin = await inviteAndClaim(orgId, owner, "admin", "Admin");
    const manager = await inviteAndClaim(orgId, owner, "manager", "Manager");
    const list = await call("GET", `/v1/orgs/${orgId}/members`, { token: owner.access });
    const idOf = (name: string) => list.json.members.find((m: any) => m.display_name === name).id;

    expect((await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, body: { role: "owner" } })).status).toBe(403);
    expect((await call("POST", `/v1/orgs/${orgId}/invites`, { token: admin.access, body: { role: "admin" } })).status).toBe(403);
    expect((await call("POST", `/v1/orgs/${orgId}/invites`, { token: admin.access, body: { role: "manager" } })).status).toBe(201);

    // an admin cannot touch the owner, promote beyond their level, or change themselves
    expect((await call("PATCH", `/v1/orgs/${orgId}/members/${idOf("Owner")}`, { token: admin.access, body: { status: "suspended" } })).status).toBe(403);
    expect((await call("PATCH", `/v1/orgs/${orgId}/members/${idOf("Manager")}`, { token: admin.access, body: { role: "admin" } })).status).toBe(403);
    expect((await call("PATCH", `/v1/orgs/${orgId}/members/${idOf("Admin")}`, { token: admin.access, body: { role: "manager" } })).status).toBe(403);
    // the owner cannot be changed by anyone, including themselves
    expect((await call("PATCH", `/v1/orgs/${orgId}/members/${idOf("Owner")}`, { token: owner.access, body: { role: "manager" } })).status).toBe(403);
    // a legitimate change works and is audited
    const ok = await call("PATCH", `/v1/orgs/${orgId}/members/${idOf("Manager")}`, { token: admin.access, body: { role: "supervisor" } });
    expect(ok.status).toBe(200);
    const log = await call("GET", `/v1/orgs/${orgId}/audit-log`, { token: owner.access });
    expect(log.json.items.map((i: any) => i.action)).toContain("member.updated");
    expect((await call("GET", `/v1/orgs/${orgId}/members`, { token: manager.access })).status).toBe(403); // demoted: lost manager access
  });

  it("cuts off a suspended member straight away, without signing them out of other organisations", async () => {
    const { orgId, owner } = await orgWithOwner("Suspend Ltd");
    const other = await orgWithOwner("Other Ltd");
    const staff = await inviteAndClaim(orgId, owner, "manager", "Staff");
    // Staff also belongs to Other Ltd
    const inv = await call("POST", `/v1/orgs/${other.orgId}/invites`, { token: other.owner.access, body: { role: "supervisor" } });
    await call("POST", "/v1/auth/claim", { token: staff.access, body: { code: inv.json.code } });

    const list = await call("GET", `/v1/orgs/${orgId}/members`, { token: owner.access });
    const staffId = list.json.members.find((m: any) => m.display_name === "Staff").id;
    expect((await call("PATCH", `/v1/orgs/${orgId}/members/${staffId}`, { token: owner.access, body: { status: "suspended" } })).status).toBe(200);
    expect((await call("GET", `/v1/orgs/${orgId}`, { token: staff.access })).status).toBe(404);
    expect((await call("GET", `/v1/orgs/${other.orgId}`, { token: staff.access })).status).toBe(200);
  });
});

describe("invites", () => {
  it("shows the code once and replays safely when the phone retries", async () => {
    const { orgId, owner } = await orgWithOwner("Idem Ltd");
    const headers = { "idempotency-key": "retry-key-12345" };
    const first = await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, body: { role: "manager" }, headers });
    const second = await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, body: { role: "manager" }, headers });
    expect(first.status).toBe(201);
    expect(first.json.code).toMatch(/^[0-9A-Z]{5}-[0-9A-Z]{5}$/);
    expect(second.json.invite.id).toBe(first.json.invite.id);
    expect(second.json.code).toBeNull(); // the code is never stored, so a replay cannot show it again
    expect(second.headers.get("idempotent-replayed")).toBe("true");
    const count = await db().prepare("SELECT COUNT(*) AS n FROM invites WHERE org_id = ?1 AND role = 'manager'").bind(orgId).first<{ n: number }>();
    expect(count!.n).toBe(1);
    const reuse = await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, body: { role: "supervisor" }, headers });
    expect(reuse.status).toBe(422);
  });

  it("lists invites without ever returning a code", async () => {
    const { orgId, owner } = await orgWithOwner("List Ltd");
    await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, body: { role: "manager", note: "Site 1 manager" } });
    const list = await call("GET", `/v1/orgs/${orgId}/invites`, { token: owner.access });
    expect(list.json.invites).toHaveLength(2); // the owner invite and this one
    expect(JSON.stringify(list.json)).not.toMatch(/code/);
  });

  it("validates input", async () => {
    const { orgId, owner } = await orgWithOwner("Valid Ltd");
    expect((await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, body: { role: "janitor" } })).status).toBe(400);
    expect((await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, body: {} })).status).toBe(400);
    expect((await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, body: { role: "manager", expires_in_hours: 9999 } })).status).toBe(400);
    const notJson = await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, headers: { "content-type": "application/json" } });
    expect(notJson.status).toBe(400); // empty body means no role
  });
});

describe("audit log", () => {
  it("is append-only at the database level", async () => {
    const { orgId } = await orgWithOwner("Append Ltd");
    await expect(db().prepare("UPDATE audit_log SET action = 'tampered' WHERE org_id = ?1").bind(orgId).run()).rejects.toThrow(/append-only/);
    await expect(db().prepare("DELETE FROM audit_log WHERE org_id = ?1").bind(orgId).run()).rejects.toThrow(/append-only/);
  });

  it("records who did what, newest first, with paging", async () => {
    const { orgId, owner } = await orgWithOwner("Page Ltd");
    for (let i = 0; i < 4; i++) await call("POST", `/v1/orgs/${orgId}/invites`, { token: owner.access, body: { role: "manager" } });
    const p1 = await call("GET", `/v1/orgs/${orgId}/audit-log?limit=3`, { token: owner.access });
    expect(p1.json.items).toHaveLength(3);
    expect(p1.json.items[0].action).toBe("invite.created");
    expect(p1.json.items[0].actor_name).toBe("Owner");
    const p2 = await call("GET", `/v1/orgs/${orgId}/audit-log?limit=3&before=${p1.json.next_before}`, { token: owner.access });
    expect(p2.json.items.length).toBeGreaterThan(0);
    const ids = [...p1.json.items, ...p2.json.items].map((i: any) => i.id);
    expect(new Set(ids).size).toBe(ids.length);
  });
});

describe("profile", () => {
  it("lets a person change their own name and language only", async () => {
    const { owner } = await orgWithOwner("Profile Ltd");
    const r = await call("PATCH", "/v1/auth/me", { token: owner.access, body: { display_name: "रमेश शर्मा", language: "hi" } });
    expect(r.status).toBe(200);
    expect((await call("GET", "/v1/auth/me", { token: owner.access })).json.user.language).toBe("hi");
    expect((await call("PATCH", "/v1/auth/me", { token: owner.access, body: { language: "fr" } })).status).toBe(400);
  });
});

void claim;
