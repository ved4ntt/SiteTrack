import { describe, expect, it } from "vitest";
import { call } from "./helpers";

const signIn = async (phone: string, as: string, extra: Record<string, unknown> = {}) =>
  (await call("POST", "/v1/auth/open-signin", { body: { phone, display_name: "Test", as, language: "en", device: { label: "phone" }, ...extra } })).json.access_token as string;

describe("approvals, moving sites, expenses, notices and payments", () => {
  it("lets the contractor settle a clash and move workers", async () => {
    const boss = await signIn("9876500021", "contractor", { business_name: "Gupta & Sons" });
    const orgId = (await call("GET", "/v1/auth/me", { token: boss })).json.memberships[0].org_id;
    const org = `/v1/orgs/${orgId}`;
    const site = async (name: string) => (await call("POST", `${org}/sites`, { token: boss, body: { name, latitude: 28.5, longitude: 77.1 } })).json.site.id as string;
    const [a, b] = [await site("Alpha"), await site("Beta")];
    const worker = (await call("POST", `${org}/workers`, { token: boss, body: { full_name: "Sonu", phone: "9876500022", site_id: a } })).json.worker;
    await call("PUT", `${org}/workers/${worker.id}/wage`, { token: boss, body: { daily_paise: 60000, ot_hour_paise: 10000, upi_id: null } });
    const labour = await signIn("9876500022", "labour");
    await call("GET", "/v1/me/work", { token: labour });

    const today = new Date(Date.now() + 5.5 * 3600_000).toISOString().slice(0, 10);
    await call("PUT", `${org}/attendance/${today}`, { token: boss, body: { marks: [{ worker_id: worker.id, status: "absent" }] } });
    expect((await call("POST", "/v1/me/attendance", { token: labour, body: { org_id: orgId, status: "present" } })).status).toBe(201);
    expect((await call("GET", `${org}/dashboard`, { token: boss })).json).toMatchObject({ clashes: 1, approvals: 0, sites: 2, waged_workers: 1 });
    const open = (await call("GET", `${org}/approvals`, { token: boss })).json.approvals;
    expect(open[0]).toMatchObject({ self_status: "present", mark: "absent" });
    await call("POST", `${org}/approvals`, { token: boss, body: { ids: [open[0].id], accept: true } });
    const row = (await call("GET", `${org}/attendance`, { token: boss })).json.workers[0];
    expect(row).toMatchObject({ mark: "present", report_resolution: "accepted", site_name: "Alpha" });
    expect((await call("POST", "/v1/me/attendance", { token: labour, body: { org_id: orgId, status: "absent" } })).status).toBe(409);

    expect((await call("PUT", `${org}/assign`, { token: boss, body: { worker_ids: [worker.id], site_id: b } })).status).toBe(200);
    expect((await call("GET", "/v1/me/work", { token: labour })).json.links[0].site.name).toBe("Beta");

    await call("POST", `${org}/workers/${worker.id}/entries`, { token: boss, body: { kind: "payment", amount_paise: 20000, method: "upi" } });
    expect((await call("GET", `${org}/money`, { token: boss })).json).toMatchObject({ due_paise: 40000, paid_month_paise: 20000 });
    await call("POST", `${org}/expenses`, { token: boss, body: { category: "petrol", amount_paise: 15000 } });
    expect((await call("GET", `${org}/expenses`, { token: boss })).json.total_paise).toBe(15000);
    await call("POST", `${org}/notices`, { token: boss, body: { message: "Holiday on Sunday" } });
    expect((await call("GET", `/v1/me/notices?org_id=${orgId}`, { token: labour })).json.notices).toHaveLength(1);
    await call("POST", "/v1/me/checks", { token: labour, body: { org_id: orgId, kind: "in", latitude: 28.5, longitude: 77.1, accuracy_m: 5 } });
    const live = (await call("GET", `${org}/live`, { token: boss })).json;
    expect(live.workers[0]).toMatchObject({ state: "working" });
    expect((await call("GET", `${org}/live/${worker.id}/trail`, { token: boss })).json.points.length).toBeGreaterThan(0);
  });
});
