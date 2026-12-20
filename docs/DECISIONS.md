# Decisions

Every choice that shaped the product, with the reason. Newest at the bottom. "v0.1" is the architecture document;
this file records where the plan changed after the owner's answers on 20 Dec 2026.

## Rules from the owner
- **Everything must be free.** No paid plans, no paid services. If something needs a card on file, it waits for an explicit yes.
- **PDF salary slips are English only.** The app itself is Hindi + English.
- **The app must not look like generic AI output.** See `DESIGN.md`.
- **Location:** on site, one fix every 30 or 45 minutes. While travelling, record the route. When the trip ends, delete the live tracking points and keep only the route and the places where the worker stopped. See `LOCATION.md`.

## ADR-001: D1 (SQLite) instead of Postgres  *(reverses a v0.1 recommendation)*
v0.1 recommended managed Postgres. Every free Postgres host either pauses the database when idle, sleeps and wakes slowly,
or sits far from India. D1 is free, always on, in the same account as the backend, and set to the Asia-Pacific region.
**Costs of this choice**
- No row-level security (the database cannot enforce tenant walls by itself). Replaced by: one tenant gate that every
  organisation route must pass, `org_id` on every tenant table, composite keys, and automated tests that try to cross the wall
  and must fail (`apps/api/test/orgs.test.ts`). I broke the gate on purpose once to confirm the tests catch it.
- Free plan limits (see `FREE_TIER.md`): 500 MB per database, 100,000 rows written per day. Detailed location data is therefore
  pruned after 90 days and the write budget is tracked.
- Money stays safe because balances are sums of append-only ledger rows (no read-modify-write races) and D1 runs one query at a time.
- The schema uses plain SQL types so it can move to Postgres later if the product outgrows the free tier.

## ADR-002: Sign-in without SMS or email
SMS OTP costs money and needs DLT registration; free email-sending needs a paid domain. Instead:
- Staff and workers join with a **one-time invite code** (50 bits, expires in 72 h, stored only as a hash). The phone then holds a
  device-bound session. Changing phone = the contractor issues a new code (this also solves "worker lost their SIM").
- Computer sign-in: the phone app makes a 5-minute single-use code that the browser exchanges for a session.
- No passwords exist anywhere. (Password hashing would also exceed the 10 ms CPU limit of the free Workers plan.)

## ADR-003: Free-tier technology choices
| Area | v0.1 plan | Now | Why |
|---|---|---|---|
| Database | Postgres | D1 | ADR-001 |
| Login | Phone OTP | Invite code + device sessions | ADR-002 |
| Files (photos, selfies) | R2 | **Deferred** | R2 may need a card on file even inside the free allowance. Photos wait for your explicit yes. |
| Salary slip PDFs | Browser Rendering | Generated on the phone / in the browser | Free, no server CPU, English only |
| Maps | Google Maps | MapLibre + free OpenStreetMap-based tiles | No billing account; no satellite view. Site boundary = stand on the site, tap "mark site here", pick a radius |
| Payments | Razorpay payouts | UPI payment link prefilled, contractor pays in their own UPI app, we record the reference | Payout fees; no merchant account needed |
| Push notifications | FCM | **Deferred**; in-app notices at sync | Needs a Firebase project |
| WhatsApp | Meta API | Dropped | Paid per message |
| Crash reporting | Sentry | Workers logs + audit log | Free |
| App distribution | Play Store | APK from GitHub Releases | Play costs a one-time US$25; sideloading also avoids Play's background-location review |
| Queues | Cloudflare Queues | Not used yet | Free plan allows only 10,000 operations a day; cron + database outbox instead |
| API docs | Generated OpenAPI | Hand-written `API.md` for now | Not needed until two clients exist |

## ADR-004: Access tokens last 1 hour, refresh tokens rotate weekly
Every database write counts against a free daily budget. Short tokens that rotate on every use would burn it.
A stolen phone is handled by device revocation (instant), not by short token life.

## ADR-005: Attendance is supervisor-first
Unchanged from v0.1: many workers have no smartphone. Worker self check-in comes second.
