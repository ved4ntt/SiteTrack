# Status  (updated 26 Dec 2026)

## 0.5.0: polish, dark mode and two-way attendance
- New logo and launcher icon; light and dark looks (More -> Look, or the sun/moon button); animations and skeleton loading.
- Glass dock: tap, or press and slide. Real blur on Android 12+, frosted tint below that.
- Attendance: Present / Half day / Absent buttons per worker, mark everyone, same as the day before, share the day,
  "extra hours" instead of "OT", change a worker's site from the register.
- Workers report their own day; the contractor approves or keeps their own mark; clashes are flagged (Approvals).
- Payments screen with number pad; redesigned salary slip and A4 PDF; expenses; notices to workers.
- Live map: everyone on it at once, who has not checked in, today's route (every 3 min while travelling).
- Backend 52 tests pass; app type-checked against stand-in libraries, first real build is on GitHub.

## 0.4.0: new design and most of the daily features
- **Contractor:** home dashboard, attendance with overtime, worker list and worker page (wage, advance, payment, bonus,
  deduction, month view, salary slip PDF), sites with map picker and shift times, live location, tasks, requests
  (leave, advance, material, expense, SOS), work photos, monthly report with CSV export.
- **Labour:** home with work timer, check in / out, history, earnings and salary slip, tasks, requests, SOS, work photos.
- Location is shared only between check in and check out (about every 30 minutes, with a notification); cleared after 2 days.
- Money: rate is copied onto each day when marked; money entries are voided, never deleted.
- Backend: 51 automated tests pass. App: type-checked against stand-in libraries, first real build is on GitHub.
- **Not built:** web dashboard, GST client invoices, Razorpay subscription, push notifications, travel route with stops,
  offline queue, QR cards, pay-period locking, document storage (waits for verified sign-in), vendor/supplier role.

## Testing round: no-code sign-in, labour home, new look (0.3.0)
- Flow: language, then Contractor or Labour, then name and mobile number. No code.
- **Testing only:** the number is not verified. Before real users set `OPEN_SIGNIN` to "false" in `apps/api/wrangler.jsonc`,
  clear the test data, and put a verified sign-in (invite code or OTP) back in the app.
- Labour: a worker is linked to a contractor's record by the same phone number; check in / out with one location read; 14-day history.
- Contractor register shows who checked in themselves, and attempts made away from the site.
- Team invites and computer sign-in are hidden in the app for now (they need codes).
- Backend: 49 automated tests pass. Android: syntax checked only, not yet compiled.
- Part of M2 is now done (self check-in). Still open: offline queue, QR cards.

## Milestone 0: Foundation  (done, backend and Android shell)
- Organisations, staff roles (owner, admin, manager, supervisor, accountant) with fine-grained permissions
- Sign-in by one-time invite code; device-bound sessions; sign out / revoke a device; sign in on a computer with a phone-made code
- Tenant wall: a contractor can never read or change another contractor's data (tested route by route)
- Append-only audit log (the database itself refuses edits and deletes), safe retries (idempotency keys), daily cleanup job
- Free-tier friendly: no passwords, 1-hour tokens, weekly refresh rotation

## Milestone 1: Workforce, sites and the attendance register  (code written; backend tested, Android not yet run on a phone)
**Backend (tested: 47 automated tests, all passing):**
- Workers with friendly codes (W-0001...), including workers with no phone; edit, deactivate, move between sites; search; paste a whole list at once (up to 100 per request)
- Projects and sites (a site is a GPS spot plus a radius); sites always belong to a project of the same organisation (enforced by the database as well as the code)
- Daily attendance register: present / half day / absent, per worker per date, with a note; every change kept in an append-only history; date rules (no future days; a supervisor can change the last 30 days, a manager any day); days can be locked later by payroll
- "Today at a glance" summary
- Tenant wall extended to every new route and tested, including attempts to link things across organisations

**Android app (SiteTrack 0.2.0, Kotlin + Jetpack Compose, Hindi and English):**
- First screen: language choice, then join with the code from the owner
- Attendance register (tap a line to cycle present / half / absent, running totals, site filter, mark everyone present, date arrows, unsaved marks stay visible and can be retried)
- Workers (search, add, edit, deactivate, assign site, add many by pasting a list), Sites (projects, sites with "use my current location" and radius)
- More: language, team invites with a share button, sign in on a computer, signed-in devices, sign out
- Design follows `DESIGN.md`: paper and ink, hairline rules, status stamps, Mukta font (free, Hindi and English)

**Honest limits:** the Android code has been checked for syntax but not yet built or run (the build happens on GitHub the first time).
Expect a first round of small fixes after the first build. Screens have not been reviewed on a real phone yet.

## Decisions taken in this step
- Worker-to-site history is kept in the audit log (who moved whom, when) instead of a separate table; a worker has one current site.
- The attendance register has two tables: today's state (`attendance_days`) and an append-only history (`attendance_events`).
- Free plan budget: about 7 database writes for a first mark and 3 for a change; a 300-worker day uses a small fraction of the 100,000 daily writes.
- Android build versions are pinned to a stable, well-known set (Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Compose 2024.12.01) so the first build is predictable. They can be upgraded later.
- The installable app is built by GitHub and published on the repository's Releases page. No Play Store account (that costs money) is needed for the pilot.

## Next
1. You: follow `SETUP.md` (push, two secrets, install the app) and tell me what you see.
2. M1 rest: printable worker QR cards, web dashboard sign-in and attendance view.
3. M2: worker app (join by code, self check-in with a single location check, offline queue).
4. M3: wage rules, ledger, advances, payroll runs, English PDF salary slips, UPI payment recording.
5. M4: stops-and-trips location (`LOCATION.md`) and live map.
6. M5+: tasks and quantities, expenses and invoices, hardening.

## Needs the owner
- `SETUP.md` steps A to C (one time).
- Later, only if wanted: a card on file for photo storage (R2), a Firebase project for push notifications.

## Known limits
- Free plan caps: see `FREE_TIER.md`.
