# Design direction

**Goal: it must not feel like generated software.** Every screen should look like it was designed for a site office and a labourer's
phone in bright sun, not for a startup landing page.

## The idea: a ledger book, not a dashboard
Indian contractors already keep a *hisaab* notebook: ruled lines, dates, amounts, a running balance. The product borrows that
discipline: **hairline rules instead of floating cards, numbers lined up in columns, status shown as a small stamp.**

## What we do
- **Colour (few, with jobs).** Paper `#F5F0E6` background, ink `#1C1B19` text, kiln-red `#B4421F` for the one primary action on a screen,
  green `#2E6B3F` only for "present / paid / done", ochre `#B98A1D` only for "waiting / needs attention", grey rules `#CFC7B6`.
  Dark theme inverts paper and ink, keeps the same three signal colours.
- **Type.** *Mukta* (free, designed for Hindi and English together) for everything, bundled in the app. Amounts use tabular figures so
  columns line up. Big, plain sizes: body 17-18 sp, worker-app primary text 20+ sp.
- **Shape.** Square-ish: 4 px corners, 1 px rules, 56 dp minimum touch targets in the worker app. No drop shadows on content.
- **Status as stamps.** HAZIR / PRESENT, PAID, PENDING: small caps, letter-spaced, thin outline. Not coloured pills with icons.
- **Worker app: three things on the first screen** (today's status, the one big button, balance). Icon **and** word on every button. Hindi/English switch on the first screen.
- **Contractor attendance sheet** behaves like the register: one row per worker, tap to cycle Present / Half / Absent, a running total at the top.
- **Empty states tell you what to do next in one plain sentence.** No mascots, no illustrations.
- **Motion** only where it explains a change (a row settling after you mark it, a sheet sliding up). Under 200 ms, no bounce.
- **Copy** is specific and short. "Ramesh marked present at 8:42" not "Success!". Hindi is written natively, not translated word-for-word
  (हाज़िरी, पेशगी, हिसाब, बकाया).

## What we avoid (the usual tells)
Purple/indigo gradients; glass blur; every block in a rounded card with a soft shadow; emoji or stock icon sets used as decoration;
big-number-plus-sparkline "KPI tiles" with no purpose; centred hero blocks; pill buttons everywhere; placeholder names like "John Doe".

## Rule for me
Before building any screen I check it against this file, and I look at the result rendered, not just the code.
