
## Milestone 1: workers, projects, sites, attendance (all under `/v1/orgs/:orgId`)
| Method | Path | Needs permission | Purpose |
|---|---|---|---|
| GET | `/workers?status=active\|inactive\|all&q=&site_id=&after=&limit=` | workers.read | List (ordered by worker code; `next_after` for more). `q` searches name, code, phone |
| GET | `/workers/:id` | workers.read | One worker |
| POST | `/workers` | workers.write | `{full_name, phone?, skill?, notes?, joined_on?, site_id?}` -> 201, gets the next code (W-0001...). Phone is an Indian mobile number; `+91` and spaces are accepted |
| POST | `/workers/bulk` | workers.write | `{workers:[{full_name, phone?, skill?}], site_id?}` up to 100; if one row is wrong nobody is added and the message names the row |
| PATCH | `/workers/:id` | workers.write | Change fields; `status: active\|inactive`; `site_id` (or `null`) moves the worker |
| GET / POST | `/projects` | projects.read / projects.write | `{name, client_name?, address?, start_date?, expected_end_date?}` |
| GET / PATCH | `/projects/:id` | projects.read / projects.write | `status: active\|on_hold\|completed` |
| GET / POST | `/sites?project_id=` | projects.read / projects.write | `{project_id, name, address?, latitude, longitude, radius_m? (30-1000, default 150)}` |
| PATCH | `/sites/:id` | projects.write | Change name, spot, radius, `status: active\|closed` |
| GET | `/attendance?date=YYYY-MM-DD&site_id=` | attendance.read | The register for one day: every active worker with their mark (or null) plus a summary |
| PUT | `/attendance/:date` | attendance.mark | `{marks:[{worker_id, status: present\|half\|absent\|none, note?}], site_id?}` up to 100. `none` clears a mark. Only real changes are written. Rules: not a future date; a supervisor can change the last 30 days, a manager or above any day; locked days answer 409 |
| GET | `/summary/today` | attendance.read | Counts for today (India date): present, half, absent, not marked, active projects and sites |

New error codes: `site_not_found`, `worker_not_found`, `worker_inactive`, `attendance_locked`, `date_in_future`, `date_too_old`.
