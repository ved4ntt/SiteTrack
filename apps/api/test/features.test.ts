import { describe, expect, it } from "vitest";
import { call } from "./helpers";

const signIn = async (phone: string, as: string, extra: Record<string, unknown> = {}) =>
  (await call("POST", "/v1/auth/open-signin", { body: { phone, display_name: "Test", as, language: "en", device: { label: "phone" }, ...extra } })).json.access_token as string;

describe("wages, requests, tasks and live location", () => {
  it("runs a day of work from site to salary", async () => {
    const boss = await signIn("9876500011", "contractor", { business_name: "Sharma Infra" });
    const orgId = (await call("GET", "/v1/auth/me", { token: boss })).json.memberships[0].org_id;
    const org = `/v1/orgs/${orgId}`;
    const made = await call("POST", `${org}/sites`, { token: boss, body: { name: "Green City", client_name: "GC Pvt", latitude: 28.57, longitude: 77.32, radius_m: 150, shift_start: "09:00", shift_end: "18:00" } });
    expect(made.status).toBe(201);
    const site = made.json.site;
    const worker = (await call("POST", `${org}/workers`, { token: boss, body: { full_name: "Ramesh", phone: "9876500012", site_id: site.id } })).json.worker;
    expect((await call("PUT", `${org}/workers/${worker.id}/wage`, { token: boss, body: { daily_paise: 80000, ot_hour_paise: 20000, upi_id: null } })).status).toBe(200);

    const labour = await signIn("9876500012", "labour");
    await call("GET", "/v1/me/work", { token: labour });
    const ping = () => call("POST", "/v1/me/pings", { token: labour, body: { org_id: orgId, latitude: 28.57, longitude: 77.32, accuracy_m: 12, battery: 70 } });
    expect((await ping()).json.tracking).toBe(false);
    await call("POST", "/v1/me/checks", { token: labour, body: { org_id: orgId, kind: "in", latitude: 28.57, longitude: 77.32, accuracy_m: 10 } });
    expect((await ping()).json.tracking).toBe(true);
    const live = await call("GET", `${org}/live`, { token: boss });
    expect(live.json.workers[0]).toMatchObject({ full_name: "Ramesh", battery: 70 });

    const today = new Date(Date.now() + 5.5 * 3600_000).toISOString().slice(0, 10);
    expect((await call("PUT", `${org}/workers/${worker.id}/overtime`, { token: boss, body: { date: today, minutes: 90 } })).status).toBe(200);
    // Raising the wage must not change the day already worked.
    await call("PUT", `${org}/workers/${worker.id}/wage`, { token: boss, body: { daily_paise: 90000, ot_hour_paise: 20000, upi_id: "r@upi" } });

    await call("POST", "/v1/me/requests", { token: labour, body: { org_id: orgId, kind: "advance", amount_paise: 30000, note: "medicine" } });
    const req = (await call("GET", `${org}/requests`, { token: boss })).json.requests[0];
    expect((await call("POST", `${org}/requests/${req.id}`, { token: boss, body: { approve: true } })).json.status).toBe("approved");
    await call("POST", `${org}/workers/${worker.id}/entries`, { token: boss, body: { kind: "payment", amount_paise: 50000, method: "cash" } });

    const sum = (await call("GET", `${org}/workers/${worker.id}/summary`, { token: boss })).json;
    expect(sum.totals).toMatchObject({ present: 1, ot_minutes: 90, earned_paise: 110000, advance_paise: 30000, paid_paise: 50000 });
    expect(sum.worker.balance_paise).toBe(30000);
    const mine = (await call("GET", `/v1/me/summary?org_id=${orgId}`, { token: labour })).json;
    expect(mine.worker.balance_paise).toBe(30000);

    const dash = (await call("GET", `${org}/dashboard`, { token: boss })).json;
    expect(dash).toMatchObject({ total_workers: 1, present_today: 1, working_now: 1, month_cost_paise: 110000, pending_paise: 30000 });
    expect((await call("GET", `${org}/report`, { token: boss })).json.rows[0].balance_paise).toBe(30000);

    await call("POST", `${org}/tasks`, { token: boss, body: { title: "Fit panel", worker_id: worker.id } });
    const task = (await call("GET", `/v1/me/tasks?org_id=${orgId}`, { token: labour })).json.tasks[0];
    expect((await call("PATCH", `/v1/me/tasks/${task.id}`, { token: labour, body: { org_id: orgId, progress: 50 } })).status).toBe(200);
    expect((await call("POST", "/v1/me/photos", { token: labour, body: { org_id: orgId, data: "A".repeat(200), caption: "done" } })).status).toBe(201);
    expect((await call("GET", `${org}/photos`, { token: boss })).json.photos).toHaveLength(1);
  });

  it("keeps a worker away from another business", async () => {
    const stranger = await signIn("9876500013", "labour");
    expect((await call("GET", "/v1/me/summary?org_id=nope", { token: stranger })).status).toBe(404);
  });
});
