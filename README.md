# Contractor & Labour Platform

Attendance, work, payroll (hisaab) and payments for contractors and their labourers. Hindi + English. Free-tier only.
No product name yet.

| Folder | What it is | Status |
|---|---|---|
| `apps/api` | Backend: Cloudflare Worker + D1 database (TypeScript, Hono) | Milestone 0 done and tested |
| `apps/web` | Contractor dashboard (React, served by the same Worker) | not started |
| `apps/android` | Android app (Kotlin, Jetpack Compose) | not started |
| `docs` | Decisions, API, design direction, location model, free-tier budget, status | kept up to date |

Start with [`docs/STATUS.md`](docs/STATUS.md) (what works, what is next) and [`docs/DECISIONS.md`](docs/DECISIONS.md) (why things are the way they are).

## Running the backend tests

```
cd apps/api
npm ci
npm test
```
