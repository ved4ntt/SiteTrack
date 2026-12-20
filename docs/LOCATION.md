# Location: stops and trips

The owner's rule: *on site, update every 30 or 45 minutes. While travelling, follow the route. After the trip, delete the live
tracking points and keep only the route and the places where the worker stopped.*

The design below does exactly that, and it is also the cheapest possible design for the free database.

## Principle
**Raw GPS points never leave the phone and never reach the server.** The phone keeps them in a temporary buffer while a trip is in
progress, turns them into a short route plus stops, uploads only that summary, and then erases the buffer.
So there is no live tracking data on the server to delete afterwards.

## When tracking runs
Only between Check in and Check out (a "shift session"), with a permanent notification on the worker's phone.
Supervisor-marked attendance never starts tracking. Outside a session the app reads no location at all.

## On site (default)
- One location fix every **30 minutes** (the organisation can choose 45). Balanced-power accuracy, one fix, then the GPS sleeps.
- If the fix is inside the site boundary, the current **stop** is simply extended (`last_seen_at` moves forward).
  Several fixes are uploaded together, about every 2 hours, at check-out, or the moment the worker leaves.
- The contractor's map shows the worker's latest known position and how old it is (Live / Recent / Stale).

## Leaving the site -> travelling
- Detected by the phone's low-power activity recognition ("in a vehicle", "on a bike", "walking away") and, as a backup, by the next
  30-minute fix landing outside the boundary.
- While travelling: a fix about every **2 minutes or every 300 metres**, whichever comes first, kept **only in the phone's buffer**.
- The contractor still sees a latest position, refreshed about every **10 minutes** (one row that is overwritten, never a history).

## Arriving -> trip ends
- The trip ends when the worker has been still for about 5 minutes (or checks into a site).
- On the phone: the buffered points are simplified into a short route (Douglas-Peucker, about 25 m tolerance, at most 60 points),
  the distance is added up from the raw points, and the stop's centre and times are worked out.
- Uploaded: one **trip** (start, end, distance, route as an encoded line, how many fixes were used, integrity counters) and one
  **stop** (centre, radius, arrived, departed, matched site if any).
- **Then the raw buffer is erased from the phone.** Done.

## What the server stores (milestone 4 tables)
- `stops` (org_id, worker, session, site?, centre, arrived_at, departed_at, last_seen_at, flags)
- `trips` (org_id, worker, session, from_stop, to_stop, started_at, ended_at, distance_m, route, point_count, flags)
- `worker_last_location` (one row per worker, overwritten; removed at check-out so nobody appears "live" while off shift)
- Retention: stops and trips for 90 days, then rolled into a daily summary (distance, minutes on site, stop count).

## Integrity (flag, never punish)
Computed on the phone and re-checked on the server from the summary: mock-location counts, impossible speed between consecutive
stops, device-clock jumps, too-perfect accuracy, outside-boundary check-ins. Suspicious records go to a review list with the reason in
plain words. Nothing changes anyone's pay automatically.

## Cost to the free budget
About 30 + 25 rows written per worker per day (see `FREE_TIER.md`). No raw-point storage at all.
