// Optional secret that Wrangler cannot declare as optional. When it is not set, the platform-admin route stays switched off.
interface Env {
  ADMIN_TOKEN?: string;
}
