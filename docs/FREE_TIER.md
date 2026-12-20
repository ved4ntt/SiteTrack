# Free-tier budget

Cloudflare Workers Free plan (checked against Cloudflare's pricing and limits pages, Dec 2026):

| Limit | Free allowance | What it means here |
|---|---|---|
| Requests | 100,000 / day, whole account | ~300 workers syncing every 30-45 min plus app opens stay far below |
| CPU per request | 10 ms | No password hashing, no PDF building, no heavy parsing on the server |
| D1 rows read | 5,000,000 / day | Every list query must use an index |
| D1 rows written | 100,000 / day (each index entry counts) | The number to watch. See below |
| D1 storage | 5 GB per account; 500 MB per database on the free plan (the per-database figure comes from an independent test, so I will confirm it on Cloudflare's D1 limits page) | Prune detailed location rows after 90 days |
| Cron triggers | included | One daily tidy-up job |

## Daily write budget (rough, per active worker)
| Action | Rows written (incl. index entries) |
|---|---|
| Check-in + check-out | ~8 |
| 30-minute on-site updates (one stop row extended in batches) | ~6 |
| Trips and stops (2-3 trips, 4-6 stops) | ~30 |
| Latest-position row (overwritten) | ~25 |
| Tasks, requests, misc. | ~10 |
| **Total** | **~80-100** |

So roughly **500-600 active workers a day** fit inside 100,000 writes. A pilot of 50-150 workers has a large safety margin.
If the product outgrows this, the Workers paid plan (US$5/month) raises every limit; that is your decision when it happens.

## Storage budget
Attendance, ledger and payments are small and kept forever (about 100 MB per 300 workers per year).
Stops and trips are kept 90 days, then rolled up into one daily summary row per worker (distance, time on site, number of stops).
