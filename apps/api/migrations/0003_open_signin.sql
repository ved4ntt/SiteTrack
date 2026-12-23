-- Phone-number sign-in used while testing, and a worker's own check in / check out.

ALTER TABLE users ADD COLUMN phone TEXT;
CREATE UNIQUE INDEX idx_users_phone ON users (phone) WHERE phone IS NOT NULL;

-- Append-only record of every time a worker pressed Check in / Check out. Location is read only at that moment.
CREATE TABLE self_checks (
  id             TEXT PRIMARY KEY,
  org_id         TEXT NOT NULL,
  org_worker_id  TEXT NOT NULL,
  work_date      TEXT NOT NULL,
  kind           TEXT NOT NULL CHECK (kind IN ('in', 'out')),
  site_id        TEXT NOT NULL,
  latitude       REAL NOT NULL,
  longitude      REAL NOT NULL,
  accuracy_m     INTEGER NOT NULL,
  distance_m     INTEGER NOT NULL,
  inside         INTEGER NOT NULL CHECK (inside IN (0, 1)),
  at             TEXT NOT NULL,
  FOREIGN KEY (org_id, org_worker_id) REFERENCES org_workers (org_id, id),
  FOREIGN KEY (org_id, site_id) REFERENCES sites (org_id, id)
);
CREATE INDEX idx_self_checks_day ON self_checks (org_id, org_worker_id, work_date);
