// Small, dependency-free crypto helpers built on the Workers Web Crypto API.
const enc = new TextEncoder();

export function bytesToBase64Url(bytes: Uint8Array): string {
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function base64UrlToBytes(s: string): Uint8Array {
  const pad = s.length % 4 === 0 ? "" : "=".repeat(4 - (s.length % 4));
  const bin = atob(s.replace(/-/g, "+").replace(/_/g, "/") + pad);
  return Uint8Array.from(bin, (c) => c.charCodeAt(0));
}

/** Unguessable token for refresh sessions (256 bits). */
export function randomToken(bytes = 32): string {
  const b = new Uint8Array(bytes);
  crypto.getRandomValues(b);
  return bytesToBase64Url(b);
}

export async function sha256Hex(input: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", enc.encode(input));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

// Invite / sign-in codes: Crockford base32 (no I, L, O, U) so they survive being read aloud or typed.
const ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

export function randomCode(length = 10): string {
  const b = new Uint8Array(length);
  crypto.getRandomValues(b);
  // 256 is a multiple of 32, so masking keeps the distribution uniform.
  return [...b].map((x) => ALPHABET[x & 31]).join("");
}

export function normaliseCode(input: string): string {
  return input
    .toUpperCase()
    .replace(/[^0-9A-Z]/g, "")
    .replace(/[IL]/g, "1")
    .replace(/O/g, "0");
}

export function formatCode(code: string): string {
  return code.length === 10 ? `${code.slice(0, 5)}-${code.slice(5)}` : code;
}

export function isWellFormedCode(code: string, length = 10): boolean {
  return code.length === length && [...code].every((c) => ALPHABET.includes(c));
}

/** Constant-time string comparison (hash both sides first so length does not leak). */
export async function safeEqual(a: string, b: string): Promise<boolean> {
  const [ha, hb] = await Promise.all([
    crypto.subtle.digest("SHA-256", enc.encode(a)),
    crypto.subtle.digest("SHA-256", enc.encode(b)),
  ]);
  return crypto.subtle.timingSafeEqual(ha, hb);
}

async function hmacKey(secret: string, usage: "sign" | "verify"): Promise<CryptoKey> {
  return crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, [usage]);
}

export interface AccessClaims {
  sub: string; // user id
  did: string; // device id
  iat: number;
  exp: number;
}

export async function signAccessToken(claims: AccessClaims, secret: string): Promise<string> {
  const header = bytesToBase64Url(enc.encode(JSON.stringify({ alg: "HS256", typ: "JWT" })));
  const body = bytesToBase64Url(enc.encode(JSON.stringify(claims)));
  const sig = await crypto.subtle.sign("HMAC", await hmacKey(secret, "sign"), enc.encode(`${header}.${body}`));
  return `${header}.${body}.${bytesToBase64Url(new Uint8Array(sig))}`;
}

export async function verifyAccessToken(token: string, secret: string, nowSeconds: number): Promise<AccessClaims | null> {
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  const [header, body, sig] = parts as [string, string, string];
  try {
    const ok = await crypto.subtle.verify(
      "HMAC",
      await hmacKey(secret, "verify"),
      base64UrlToBytes(sig),
      enc.encode(`${header}.${body}`),
    );
    if (!ok) return null;
    const hdr = JSON.parse(new TextDecoder().decode(base64UrlToBytes(header)));
    if (hdr.alg !== "HS256") return null;
    const claims = JSON.parse(new TextDecoder().decode(base64UrlToBytes(body))) as AccessClaims;
    if (typeof claims.sub !== "string" || typeof claims.did !== "string") return null;
    if (typeof claims.exp !== "number" || claims.exp <= nowSeconds) return null;
    return claims;
  } catch {
    return null;
  }
}
