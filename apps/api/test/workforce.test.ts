import { describe, expect, it } from "vitest";
import { addDays, istToday } from "../src/lib/validate";
import { call, db, inviteAndClaim, orgWithOwner } from "./helpers";

async function setup(name: string) {
  const { orgId, owner } = await orgWithOwner(name);
  const base = `/v1/orgs/${orgId}`;
  const project = await call("POST", `${base}/projects`, { token: owner.access, body: { name: "Tower A", client_name: "Mehta Builders" } });
  const site = await call("POST", `${base}/sites`, {
    token: owner.access,
    body: { project_id: project.json.project.id, name: "Block 1", latitude: 28.6139, longitude: 77.209, radius_m: 150 },
  });
  return { orgId, owner, base, projectId: project.json.project.id as string, siteId: site.json.site.id as string };
}

async function addWorker(base: string, token: string, name: string, extra: Record<string, unknown> = {}) {
  const r = await call("POST", `${base}/workers`, { token, body: { full_name: name, ...extra } });
  if (r.status !== 201) throw new Error(`addWorker failed ${r.status} ${JSON.stringify(r.json)}`);
  return r.json.worker as { id: string; worker_code: string };
}

describe("workers", () => {
  it("gives each worker a friendly code and keeps them in order", async () => {
    const s = await setup("Codes");
    const a = await addWorker(s.base, s.owner.access, "Ramesh Kumar", { phone: "+91 98765 43210", skill: "Mason", site_id: s.siteId });
    const b = await addWorker(s.base, s.owner.access, "Sita Devi");
    expect(a.worker_code).toBe("W-0001");
    expect(b.worker_code).toBe("W-0002");
    const list = await call("GET", `${s.base}/workers`, { token: s.owner.access });
    expect(list.json.workers.map((w: any) => w.worker_code)).toEqual(["W-0001", "W-0002"]);
    expect(list.json.workers[0]).toMatchObject({ phone: "9876543210", skill: "Mason", site_name: "Block 1", has_app: false });
  });

  it("accepts workers with no phone at all", async () => {
    const s = await setup("No phone");
    const w = await addWorker(s.base, s.owner.access, "Bholu");
    const got = await call("GET", `${s.base}/workers/${w.id}`, { token: s.owner.access });
    expect(got.json.worker.phone).toBeNull();
  });

  it("does not create a second worker when the phone retries the same request", async () => {
    const s = await setup("Retry");
    const headers = { "idempotency-key": "retry-key-0001" };
    const first = await call("POST", `${s.base}/workers`, { token: s.owner.access, headers, body: { full_name: "Once Only" } });
    const again = await call("POST", `${s.base}/workers`, { token: s.owner.access, headers, body: { full_name: "Once Only" } });
    expect(first.status).toBe(201);
    expect(again.status).toBe(201);
    expect(again.json.worker.id).toBe(first.json.worker.id);
    const list = await call("GET", `${s.base}/workers`, { token: s.owner.access });
    expect(list.json.workers).toHaveLength(1);
  });

  it("adds a pasted list in one go and numbers them in sequence", async () => {
    const s = await setup("Bulk");
    await addWorker(s.base, s.owner.access, "First");
    const r = await call("POST", `${s.base}/workers/bulk`, {
      token: s.owner.access,
      body: { site_id: s.siteId, workers: [{ full_name: "A One", phone: "9000000001" }, { full_name: "B Two", skill: "Helper" }, { full_name: "C Three" }] },
    });
    expect(r.status).toBe(201);
    expect(r.json).toMatchObject({ created: 3, first_code: "W-0002", last_code: "W-0004" });
    const list = await call("GET", `${s.base}/workers?site_id=${s.siteId}`, { token: s.owner.access });
    expect(list.json.workers.map((w: any) => w.full_name)).toEqual(["A One", "B Two", "C Three"]);
  });

  it("names the row when one line of a pasted list is wrong, and adds nobody", async () => {
    const s = await setup("Bulk bad");
    const r = await call("POST", `${s.base}/workers/bulk`, { token: s.owner.access, body: { workers: [{ full_name: "Good" }, { full_name: "Bad", phone: "123" }] } });
    expect(r.status).toBe(400);
    expect(r.json.error.message).toContain("Row 2");
    const list = await call("GET", `${s.base}/workers`, { token: s.owner.access });
    expect(list.json.workers).toHaveLength(0);
  });

  it("searches, filters and edits", async () => {
    const s = await setup("Edit");
    const a = await addWorker(s.base, s.owner.access, "Mohan Lal", { phone: "9123456780" });
    await addWorker(s.base, s.owner.access, "Geeta");
    const q = await call("GET", `${s.base}/workers?q=moh`, { token: s.owner.access });
    expect(q.json.workers.map((w: any) => w.full_name)).toEqual(["Mohan Lal"]);
    const byPhone = await call("GET", `${s.base}/workers?q=91234`, { token: s.owner.access });
    expect(byPhone.json.workers).toHaveLength(1);

    const moved = await call("PATCH", `${s.base}/workers/${a.id}`, { token: s.owner.access, body: { site_id: s.siteId, skill: "Painter" } });
    expect(moved.json.worker).toMatchObject({ current_site_id: s.siteId, skill: "Painter" });
    const off = await call("PATCH", `${s.base}/workers/${a.id}`, { token: s.owner.access, body: { status: "inactive" } });
    expect(off.json.worker.status).toBe("inactive");
    expect((await call("GET", `${s.base}/workers`, { token: s.owner.access })).json.workers).toHaveLength(1);
    expect((await call("GET", `${s.base}/workers?status=all`, { token: s.owner.access })).json.workers).toHaveLength(2);
    const log = await call("GET", `${s.base}/audit-log`, { token: s.owner.access });
    const actions = log.json.items.map((i: any) => i.action);
    expect(actions).toContain("worker.transferred");
    expect(actions).toContain("worker.deactivated");
  });

  it("rejects bad input with a field name", async () => {
    const s = await setup("Validation");
    const noName = await call("POST", `${s.base}/workers`, { token: s.owner.access, body: { skill: "Mason" } });
    expect(noName.status).toBe(400);
    expect(noName.json.error.details.field).toBe("full_name");
    const badPhone = await call("POST", `${s.base}/workers`, { token: s.owner.access, body: { full_name: "X", phone: "12345" } });
    expect(badPhone.json.error.details.field).toBe("phone");
    const badSite = await call("POST", `${s.base}/workers`, { token: s.owner.access, body: { full_name: "X", site_id: "nope" } });
    expect(badSite.json.error.code).toBe("site_not_found");
  });
});

describe("projects and sites", () => {
  it("creates, lists and updates them", async () => {
    const s = await setup("Sites");
    await addWorker(s.base, s.owner.access, "On Site", { site_id: s.siteId });
    const sites = await call("GET", `${s.base}/sites`, { token: s.owner.access });
    expect(sites.json.sites[0]).toMatchObject({ name: "Block 1", project_name: "Tower A", worker_count: 1, radius_m: 150 });
    const projects = await call("GET", `${s.base}/projects`, { token: s.owner.access });
    expect(projects.json.projects[0].site_count).toBe(1);
    const upd = await call("PATCH", `${s.base}/sites/${s.siteId}`, { token: s.owner.access, body: { radius_m: 200 } });
    expect(upd.json.site.radius_m).toBe(200);
    const done = await call("PATCH", `${s.base}/projects/${s.projectId}`, { token: s.owner.access, body: { status: "completed" } });
    expect(done.json.project.status).toBe("completed");
  });

  it("checks coordinates and radius", async () => {
    const s = await setup("Geo");
    const body = (over: object) => ({ project_id: s.projectId, name: "S", latitude: 20, longitude: 70, ...over });
    expect((await call("POST", `${s.base}/sites`, { token: s.owner.access, body: body({ latitude: 95 }) })).status).toBe(400);
    expect((await call("POST", `${s.base}/sites`, { token: s.owner.access, body: body({ radius_m: 5 }) })).status).toBe(400);
    expect((await call("POST", `${s.base}/sites`, { token: s.owner.access, body: body({ radius_m: 150.5 }) })).status).toBe(400);
  });
});

describe("who can do what", () => {
  it("lets a supervisor run the register but not change the workforce", async () => {
    const s = await setup("Roles");
    const sup = await inviteAndClaim(s.orgId, s.owner, "supervisor", "Sup");
    const acct = await inviteAndClaim(s.orgId, s.owner, "accountant", "Acct");
    const mgr = await inviteAndClaim(s.orgId, s.owner, "manager", "Mgr");
    const w = await addWorker(s.base, s.owner.access, "Worker");
    const today = istToday();

    expect((await call("GET", `${s.base}/workers`, { token: sup.access })).status).toBe(200);
    expect((await call("POST", `${s.base}/workers`, { token: sup.access, body: { full_name: "Nope" } })).status).toBe(403);
    expect((await call("POST", `${s.base}/projects`, { token: sup.access, body: { name: "Nope" } })).status).toBe(403);
    const mark = { marks: [{ worker_id: w.id, status: "present" }] };
    expect((await call("PUT", `${s.base}/attendance/${today}`, { token: sup.access, body: mark })).status).toBe(200);

    expect((await call("GET", `${s.base}/attendance?date=${today}`, { token: acct.access })).status).toBe(200);
    expect((await call("PUT", `${s.base}/attendance/${today}`, { token: acct.access, body: mark })).status).toBe(403);
    expect((await call("POST", `${s.base}/workers`, { token: mgr.access, body: { full_name: "By Manager" } })).status).toBe(201);
  });
});

describe("tenant isolation for workers, sites and attendance", () => {
  it("returns 'not found' for every route when the caller belongs to another organisation", async () => {
    const a = await setup("Iso A");
    const b = await orgWithOwner("Iso B");
    const w = await addWorker(a.base, a.owner.access, "A Worker");
    const today = istToday();
    const attempts: Array<[string, string, unknown?]> = [
      ["GET", `${a.base}/workers`], ["GET", `${a.base}/workers/${w.id}`], ["POST", `${a.base}/workers`, { full_name: "x" }],
      ["POST", `${a.base}/workers/bulk`, { workers: [{ full_name: "x" }] }], ["PATCH", `${a.base}/workers/${w.id}`, { status: "inactive" }],
      ["GET", `${a.base}/projects`], ["GET", `${a.base}/projects/${a.projectId}`], ["POST", `${a.base}/projects`, { name: "x" }],
      ["PATCH", `${a.base}/projects/${a.projectId}`, { status: "completed" }], ["GET", `${a.base}/sites`],
      ["POST", `${a.base}/sites`, { project_id: a.projectId, name: "x", latitude: 1, longitude: 1 }], ["PATCH", `${a.base}/sites/${a.siteId}`, { radius_m: 300 }],
      ["GET", `${a.base}/attendance?date=${today}`], ["PUT", `${a.base}/attendance/${today}`, { marks: [{ worker_id: w.id, status: "present" }] }],
      ["GET", `${a.base}/summary/today`],
    ];
    for (const [method, path, body] of attempts) {
      const r = await call(method, path, { token: b.owner.access, body });
      expect(r.status, `${method} ${path}`).toBe(404);
    }
    const stillOne = await call("GET", `${a.base}/workers?status=all`, { token: a.owner.access });
    expect(stillOne.json.workers).toHaveLength(1);
    expect(stillOne.json.workers[0].status).toBe("active");
    expect((await call("GET", `${a.base}/attendance?date=${today}`, { token: a.owner.access })).json.summary.present).toBe(0);
  });

  it("refuses to link things across organisations even from inside your own", async () => {
    const a = await setup("Link A");
    const b = await setup("Link B");
    const aWorker = await addWorker(a.base, a.owner.access, "A Worker");
    const today = istToday();

    const siteInB = await call("POST", `${b.base}/sites`, { token: b.owner.access, body: { project_id: a.projectId, name: "Sneaky", latitude: 1, longitude: 1 } });
    expect(siteInB.status).toBe(404);
    const workerInB = await call("POST", `${b.base}/workers`, { token: b.owner.access, body: { full_name: "Sneaky", site_id: a.siteId } });
    expect(workerInB.json.error.code).toBe("site_not_found");
    const moveB = await addWorker(b.base, b.owner.access, "B Worker");
    const patch = await call("PATCH", `${b.base}/workers/${moveB.id}`, { token: b.owner.access, body: { site_id: a.siteId } });
    expect(patch.json.error.code).toBe("site_not_found");
    const mark = await call("PUT", `${b.base}/attendance/${today}`, { token: b.owner.access, body: { marks: [{ worker_id: aWorker.id, status: "present" }] } });
    expect(mark.json.error.code).toBe("worker_not_found");
    const markSite = await call("PUT", `${b.base}/attendance/${today}`, { token: b.owner.access, body: { site_id: a.siteId, marks: [{ worker_id: moveB.id, status: "present" }] } });
    expect(markSite.json.error.code).toBe("site_not_found");

    const rows = await db().prepare("SELECT COUNT(*) AS n FROM attendance_days WHERE org_id = ?1").bind(a.orgId).first<{ n: number }>();
    expect(rows!.n).toBe(0);
  });

  it("is enforced by the database too: a site cannot point at another organisation's project", async () => {
    const a = await setup("Fk A");
    const b = await orgWithOwner("Fk B");
    const insert = db()
      .prepare("INSERT INTO sites (id, org_id, project_id, name, latitude, longitude, created_at, updated_at) VALUES ('x1', ?1, ?2, 'Bad', 1, 1, 'now', 'now')")
      .bind(b.orgId, a.projectId);
    await expect(insert.run()).rejects.toThrow();
  });
});

describe("attendance register", () => {
  it("marks, changes and clears, and keeps a history", async () => {
    const s = await setup("Register");
    const w1 = await addWorker(s.base, s.owner.access, "Anil", { site_id: s.siteId });
    const w2 = await addWorker(s.base, s.owner.access, "Bimla", { site_id: s.siteId });
    const w3 = await addWorker(s.base, s.owner.access, "Chandu");
    const date = istToday();
    const put = (marks: unknown[], extra: object = {}) => call("PUT", `${s.base}/attendance/${date}`, { token: s.owner.access, body: { marks, ...extra } });

    const first = await put([{ worker_id: w1.id, status: "present" }, { worker_id: w2.id, status: "half", note: "left at lunch" }]);
    expect(first.status).toBe(200);
    expect(first.json.changed).toBe(2);
    expect(first.json.summary).toEqual({ present: 1, half: 1, absent: 0, unmarked: 1, total: 3 });

    const same = await put([{ worker_id: w1.id, status: "present" }]);
    expect(same.json.changed).toBe(0);

    const change = await put([{ worker_id: w1.id, status: "absent" }, { worker_id: w2.id, status: "none" }]);
    expect(change.json.changed).toBe(2);
    expect(change.json.summary).toMatchObject({ present: 0, absent: 1, unmarked: 2 });

    const sheet = await call("GET", `${s.base}/attendance?date=${date}`, { token: s.owner.access });
    const byName = Object.fromEntries(sheet.json.workers.map((w: any) => [w.full_name, w]));
    expect(byName.Anil.mark).toBe("absent");
    expect(byName.Anil.marked_by).toBe("Owner");
    expect(byName.Bimla.mark).toBeNull();
    expect(byName.Chandu.mark).toBeNull();

    const onlySite = await call("GET", `${s.base}/attendance?date=${date}&site_id=${s.siteId}`, { token: s.owner.access });
    expect(onlySite.json.workers).toHaveLength(2);

    const events = await db().prepare("SELECT from_status, to_status FROM attendance_events WHERE org_id = ?1 AND org_worker_id = ?2 ORDER BY id").bind(s.orgId, w1.id).all();
    expect(events.results).toEqual([{ from_status: null, to_status: "present" }, { from_status: "present", to_status: "absent" }]);
    const cleared = await db().prepare("SELECT from_status, to_status FROM attendance_events WHERE org_id = ?1 AND org_worker_id = ?2 ORDER BY id DESC LIMIT 1").bind(s.orgId, w2.id).first();
    expect(cleared).toEqual({ from_status: "half", to_status: "cleared" });
    void w3;
  });

  it("never lets the history be edited or deleted", async () => {
    const s = await setup("History");
    const w = await addWorker(s.base, s.owner.access, "Hist");
    await call("PUT", `${s.base}/attendance/${istToday()}`, { token: s.owner.access, body: { marks: [{ worker_id: w.id, status: "present" }] } });
    await expect(db().prepare("UPDATE attendance_events SET to_status = 'absent'").run()).rejects.toThrow(/append-only/);
    await expect(db().prepare("DELETE FROM attendance_events").run()).rejects.toThrow(/append-only/);
  });

  it("applies the date rules", async () => {
    const s = await setup("Dates");
    const sup = await inviteAndClaim(s.orgId, s.owner, "supervisor", "Sup");
    const w = await addWorker(s.base, s.owner.access, "Dated");
    const marks = { marks: [{ worker_id: w.id, status: "present" }] };
    const today = istToday();
    expect((await call("PUT", `${s.base}/attendance/${addDays(today, 1)}`, { token: s.owner.access, body: marks })).json.error.code).toBe("date_in_future");
    expect((await call("PUT", `${s.base}/attendance/2026-02-30`, { token: s.owner.access, body: marks })).status).toBe(400);
    const old = addDays(today, -31);
    const refused = await call("PUT", `${s.base}/attendance/${old}`, { token: sup.access, body: marks });
    expect(refused.status).toBe(403);
    expect(refused.json.error.code).toBe("date_too_old");
    expect((await call("PUT", `${s.base}/attendance/${old}`, { token: s.owner.access, body: marks })).status).toBe(200);
    expect((await call("PUT", `${s.base}/attendance/${addDays(today, -30)}`, { token: sup.access, body: marks })).status).toBe(200);
  });

  it("will not start a mark for an inactive worker, and respects locked days", async () => {
    const s = await setup("Inactive");
    const w = await addWorker(s.base, s.owner.access, "Gone");
    await call("PATCH", `${s.base}/workers/${w.id}`, { token: s.owner.access, body: { status: "inactive" } });
    const date = istToday();
    const r = await call("PUT", `${s.base}/attendance/${date}`, { token: s.owner.access, body: { marks: [{ worker_id: w.id, status: "present" }] } });
    expect(r.status).toBe(422);
    expect(r.json.error.code).toBe("worker_inactive");

    const w2 = await addWorker(s.base, s.owner.access, "Locked");
    await call("PUT", `${s.base}/attendance/${date}`, { token: s.owner.access, body: { marks: [{ worker_id: w2.id, status: "present" }] } });
    await db().prepare("UPDATE attendance_days SET locked_at = '2026-12-31T00:00:00Z' WHERE org_id = ?1").bind(s.orgId).run();
    const locked = await call("PUT", `${s.base}/attendance/${date}`, { token: s.owner.access, body: { marks: [{ worker_id: w2.id, status: "absent" }] } });
    expect(locked.status).toBe(409);
    expect(locked.json.error.code).toBe("attendance_locked");
  });

  it("validates the list of marks", async () => {
    const s = await setup("Marks");
    const date = istToday();
    const put = (body: unknown) => call("PUT", `${s.base}/attendance/${date}`, { token: s.owner.access, body });
    expect((await put({})).status).toBe(400);
    expect((await put({ marks: [] })).status).toBe(400);
    expect((await put({ marks: [{ worker_id: "x", status: "late" }] })).status).toBe(400);
  });

  it("shows today at a glance", async () => {
    const s = await setup("Glance");
    const a = await addWorker(s.base, s.owner.access, "One");
    await addWorker(s.base, s.owner.access, "Two");
    await call("PUT", `${s.base}/attendance/${istToday()}`, { token: s.owner.access, body: { marks: [{ worker_id: a.id, status: "present" }] } });
    const r = await call("GET", `${s.base}/summary/today`, { token: s.owner.access });
    expect(r.json).toMatchObject({ date: istToday(), attendance: { present: 1, unmarked: 1, total: 2 }, active_projects: 1, active_sites: 1 });
  });
});
