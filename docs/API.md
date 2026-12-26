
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

## Testing sign-in (only while `OPEN_SIGNIN` is "true")
`POST /v1/auth/open-signin` with `{ phone, display_name, as: "contractor"|"labour", business_name?, language, device }`.
Returns the same session as `claim`. A contractor with no business gets one (`business_name_needed` if the name is missing).
The phone number is **not verified**.

## Worker's own side (signed in)
- `GET /v1/me/work`: `{ today, phone, links: [{ org_id, org_name, worker_code, site, history (14 days, newest first) }] }`.
- `POST /v1/me/checks` with `{ org_id, kind: "in"|"out", latitude, longitude, accuracy_m }`: returns `{ kind, at, inside, distance_m }`.
  Inside = within the site radius, allowing up to 50 m of GPS error. An inside check-in marks the day present unless a mark already exists.
  Outside attempts are saved for the supervisor and mark nothing. Errors: `not_linked`, `no_site`, `already_checked_in`, `not_checked_in`, `already_checked_out`.

The register (`GET .../attendance`) also returns `self_in_at`, `self_in_inside`, `self_in_distance` per worker.

## Added in 0.4 (contractor, under `/v1/orgs/:orgId`)
`GET dashboard`, `GET roster`, `GET workers/:id/summary?month=`, `PUT workers/:id/wage`, `PUT workers/:id/overtime`,
`POST workers/:id/entries`, `POST entries/:id/void`, `GET report?month=`, `GET requests`, `POST requests/:id {approve}`,
`GET|POST tasks`, `PATCH|DELETE tasks/:id`, `GET live`, `GET photos`. `POST sites` no longer needs `project_id`.

## Added in 0.4 (worker, under `/v1/me`)
`GET summary?org_id&month`, `GET|POST requests`, `GET tasks`, `PATCH tasks/:id`, `POST photos`, `POST pings`
(stored only while checked in). Money is in paise everywhere.

## Added in 0.5
Contractor: `GET money`, `GET|POST approvals {ids, accept}`, `PUT assign {worker_ids, site_id|null}`, `GET|POST expenses`,
`POST expenses/:id/void`, `GET|POST notices`, `DELETE notices/:id`, `GET live/:workerId/trail`.
`GET attendance` rows now include `report_id`, `report_status`, `report_resolution`, `site_id`, `site_name`.
Worker: `POST /v1/me/attendance {org_id, status}`, `GET /v1/me/notices?org_id`.
