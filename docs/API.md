# API (milestone 0)

Base URL (live): `https://labour-api.lazydevs.workers.dev`. JSON everywhere. Errors look like
`{ "error": { "code": "...", "message": "...", "details": {...} } }`. Every response carries `Cache-Control: no-store`.
Authenticated routes need `Authorization: Bearer <access_token>`. Money is always integer paise (from milestone 3).
Create-requests accept an `Idempotency-Key` header (8-100 characters) so a retry never creates a duplicate.

## Public
| Method | Path | Purpose |
|---|---|---|
| GET | `/health` | Is the service up |
| POST | `/v1/auth/claim` | Join with an invite code. New person: `{code, display_name, language?, device:{label, platform, app_version?}}` -> 201 with tokens. Already signed in (send the token): `{code}` -> 200 with updated memberships |
| POST | `/v1/auth/refresh` | `{device_id, refresh_token}` -> new access token (and a new refresh token about once a week) |
| POST | `/v1/auth/web-codes/redeem` | Computer: `{code, device:{label}}` -> 201 with a browser session |
| POST | `/v1/platform/orgs` | Platform owner only (needs the admin secret; switched off while no secret is set): `{name}` -> org id + owner invite code |

## Signed in
| Method | Path | Purpose |
|---|---|---|
| GET / PATCH | `/v1/auth/me` | Profile and memberships; change own name/language |
| POST | `/v1/auth/logout` | Sign this device out |
| POST | `/v1/auth/web-codes` | Phone: make a 5-minute code to sign in on a computer |
| GET / DELETE | `/v1/auth/devices`, `/v1/auth/devices/:id` | See and revoke signed-in devices |

## Inside one organisation (`/v1/orgs/:orgId/...`, caller must be an active member, otherwise 404)
| Method | Path | Needs permission | Purpose |
|---|---|---|---|
| GET | `/` | org.read | Organisation, my role, my permissions |
| GET | `/members` | members.read | Staff list |
| PATCH | `/members/:id` | members.manage | Change role or suspend; only over lower ranks, never the owner |
| GET / POST | `/invites` | members.invite | List (never shows codes) / create (code shown once) |
| DELETE | `/invites/:id` | members.invite | Revoke an unused invite |
| GET | `/audit-log?limit&before` | audit.read | Append-only history, newest first |

Roles: owner, admin, manager, supervisor, accountant. Permissions per role: `apps/api/src/auth/permissions.ts`.
