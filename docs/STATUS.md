# Status  (updated 20 Dec 2026)

## Milestone 0: Foundation, backend part
**Done and tested (28 automated tests, all passing):**
- Organisations, staff roles (owner, admin, manager, supervisor, accountant) with fine-grained permissions
- Sign-in by one-time invite code; device-bound sessions; sign out / revoke a device; sign in on a computer with a phone-made code
- Tenant wall: a contractor can never read or change another contractor's data (tested route by route; the test was proven to fail when the wall is removed)
- Append-only audit log (the database itself refuses edits and deletes)
- Safe retries (idempotency keys), daily cleanup job
- Free-tier friendly: no passwords, 1-hour tokens, weekly refresh rotation

**Live on Cloudflare:** the free database `labour-db` (Asia-Pacific, all tables created) and the backend slot
`https://labour-api.lazydevs.workers.dev` with its login secret. It currently shows a "waiting for first deploy" notice;
the real code goes live when the GitHub repository is connected (see "Needs you").

**Not done in milestone 0 yet:** web sign-in screen, Android app shell, Hindi/English string files, app design system.

## Next
1. M0 finish: Android shell + web shell with the design system (`DESIGN.md`), sign-in screens, Hindi/English.
2. M1: workers (including no-phone workers), projects, sites (mark on site + radius), teams, CSV import, daily attendance sheet, printable QR cards.
3. M2: worker app, invite-and-link, self check-in, offline queue.
4. M3: wage rules, ledger, advances, payroll runs, English PDF salary slips, UPI payment recording.
5. M4: stops-and-trips location (`LOCATION.md`) and live map.
6. M5+: tasks and quantities, expenses and invoices, hardening.

## Needs the owner
- A private GitHub repository for this project, and a fine-grained access token for it, so builds and deploys run automatically
  (details given in chat).
- Later, only if wanted: a card on file for photo storage (R2), a Firebase project for push notifications.

## Known limits
- Not yet run on a real phone; the Android app does not exist yet.
- Free plan caps: see `FREE_TIER.md`.
