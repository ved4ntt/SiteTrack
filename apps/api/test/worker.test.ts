import { describe, expect, it } from "vitest";
import { call } from "./helpers";

const signIn = (phone: string, as: string, extra: Record<string, unknown> = {}) =>
  call("POST", "/v1/auth/open-signin", { body: { phone, display_name: "Test", as, language: "en", device: { label: "phone" }, ...extra } });

describe("testing sign-in and worker check in", () => {
  it("lets a contractor in with a business name and returns to the same business", async () => {
    expect((await signIn("9876500001", "contractor")).json.error.code).toBe("business_name_needed");
    const first = await signIn("9876500001", "contractor", { business_name: "Verma Builders" });
    expect(first.status).toBe(201);
    const again = await signIn("+91 98765 00001", "contractor");
    const me = await call("GET", "/v1/auth/me", { token: again.json.access_token });
    expect(me.json.memberships).toHaveLength(1);
  });

  it("links a worker by phone, checks in and out, and flags a far-away attempt", async () => {
    const boss = (await signIn("9876500002", "contractor", { business_name: "Rao Works" })).json.access_token;
    const orgId = (await call("GET", "/v1/auth/me", { token: boss })).json.memberships[0].org_id;
    const project = (await call("POST", `/v1/orgs/${orgId}/projects`, { token: boss, body: { name: "P" } })).json.project;
    const site = (await call("POST", `/v1/orgs/${orgId}/sites`, { token: boss, body: { project_id: project.id, name: "Gate", latitude: 28.6, longitude: 77.2, radius_m: 100 } })).json.site;
    await call("POST", `/v1/orgs/${orgId}/workers`, { token: boss, body: { full_name: "Ramesh", phone: "9876500003", site_id: site.id } });

    const worker = (await signIn("9876500003", "labour")).json.access_token;
    const work = await call("GET", "/v1/me/work", { token: worker });
    expect(work.json.links[0].site.name).toBe("Gate");

    const check = (kind: string, latitude: number) =>
      call("POST", "/v1/me/checks", { token: worker, body: { org_id: orgId, kind, latitude, longitude: 77.2, accuracy_m: 10 } });
    expect((await check("out", 28.6)).json.error.code).toBe("not_checked_in");
    expect((await check("in", 28.62)).json.inside).toBe(false);
    let register = await call("GET", `/v1/orgs/${orgId}/attendance`, { token: boss });
    expect(register.json.workers[0]).toMatchObject({ mark: null, self_in_inside: 0 });
    expect((await check("in", 28.6001)).json.inside).toBe(true);
    register = await call("GET", `/v1/orgs/${orgId}/attendance`, { token: boss });
    expect(register.json.workers[0]).toMatchObject({ mark: "present", self_in_inside: 1 });
    expect((await check("in", 28.6)).status).toBe(409);
    expect((await check("out", 28.6)).status).toBe(201);
    const after = await call("GET", "/v1/me/work", { token: worker });
    expect(after.json.links[0].history[0]).toMatchObject({ mark: "present", in: { inside: true }, out: { inside: true } });
  });
});
