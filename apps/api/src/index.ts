import { Hono } from "hono";
import { ApiError } from "./lib/http";
import { authRoutes } from "./routes/auth";
import { meRoutes } from "./routes/me";
import { openSigninRoutes } from "./routes/open-signin";
import { orgRoutes } from "./routes/orgs";
import { platformRoutes } from "./routes/platform";
import type { AppEnv } from "./types";

const app = new Hono<AppEnv>();

// API responses carry personal data: never let a browser or proxy cache them.
app.use("*", async (c, next) => {
  await next();
  c.header("Cache-Control", "no-store");
  c.header("X-Content-Type-Options", "nosniff");
});

app.get("/health", (c) => c.json({ ok: true, service: "labour-api", time: new Date().toISOString() }));

app.route("/v1/auth", authRoutes);
app.route("/v1/auth", openSigninRoutes);
app.route("/v1/me", meRoutes);
app.route("/v1/orgs", orgRoutes);
app.route("/v1/platform", platformRoutes);

app.notFound((c) => c.json({ error: { code: "not_found", message: "Not found." } }, 404));

app.onError((err, c) => {
  if (err instanceof ApiError) {
    return c.json({ error: { code: err.code, message: err.message, ...(err.details ? { details: err.details } : {}) } }, err.status);
  }
  console.error(JSON.stringify({ level: "error", message: err instanceof Error ? err.message : String(err) }));
  return c.json({ error: { code: "internal_error", message: "Something went wrong on our side. Please try again." } }, 500);
});

export default {
  fetch: app.fetch,

  // Daily tidy-up (cron): remove expired short-lived rows so the free database stays small.
  async scheduled(_controller, env) {
    const now = new Date();
    const twoDaysAgo = new Date(now.getTime() - 2 * 24 * 3600_000).toISOString();
    const monthAgo = new Date(now.getTime() - 30 * 24 * 3600_000).toISOString();
    await env.DB.batch([
      env.DB.prepare("DELETE FROM idempotency_keys WHERE created_at < ?1").bind(twoDaysAgo),
      env.DB.prepare("DELETE FROM pings WHERE at < ?1").bind(twoDaysAgo),
      env.DB.prepare("DELETE FROM web_codes WHERE expires_at < ?1").bind(twoDaysAgo),
      env.DB.prepare("DELETE FROM invites WHERE expires_at < ?1 AND used_at IS NULL").bind(monthAgo),
    ]);
  },
} satisfies ExportedHandler<Env>;
