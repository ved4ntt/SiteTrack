-- Milestone 1: projects, sites, workers (including workers with no phone), daily attendance.
-- Every table carries org_id; links between tables use (org_id, id) pairs so a row in one
-- organisation can never point at a row in another.

-- Per-organisation counters, used for friendly worker codes (W-0001, W-0002, ...).
CREATE TABLE org_counters (
  org_id  TEXT NOT NULL REFERENCES organisations (id),
  name    TEXT NOT NULL,
  value   INTEGER NOT NULL,
  PRIMARY KEY (org_id, name)
);

CREATE TABLE projects (
  id                 TEXT PRIMARY KEY,
  org_id             TEXT NOT NULL REFERENCES organisations (id),
  name               TEXT NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  client_name        TEXT,
  address            TEXT,
  status             TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'on_hold', 'completed')),
  start_date         TEXT,
  expected_end_date  TEXT,
  created_at         TEXT NOT NULL,
  updated_at         TEXT NOT NULL,
  UNIQUE (org_id, id)
);
CREATE INDEX idx_projects_org ON projects (org_id, status);

-- A site is a place on the map: the contractor stands there, taps "mark site here", and picks a radius.
CREATE TABLE sites (
  id          TEXT PRIMARY KEY,
  org_id      TEXT NOT NULL,
  project_id  TEXT NOT NULL,
  name        TEXT NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  address     TEXT,
  latitude    REAL NOT NULL CHECK (latitude BETWEEN -90 AND 90),
  longitude   REAL NOT NULL CHECK (longitude BETWEEN -180 AND 180),
  radius_m    INTEGER NOT NULL DEFAULT 150 CHECK (radius_m BETWEEN 30 AND 1000),
  status      TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'closed')),
  created_at  TEXT NOT NULL,
  updated_at  TEXT NOT NULL,
  UNIQUE (org_id, id),
  FOREIGN KEY (org_id, project_id) REFERENCES projects (org_id, id)
);
CREATE INDEX idx_sites_org ON sites (org_id, project_id);

-- A worker as one contractor knows them. user_id stays empty until the worker installs the app and links
-- (milestone 2), so a worker with no smartphone is a first-class record.
CREATE TABLE org_workers (
  id               TEXT PRIMARY KEY,
  org_id           TEXT NOT NULL REFERENCES organisations (id),
  user_id          TEXT REFERENCES users (id),
  worker_code      TEXT NOT NULL,
  full_name        TEXT NOT NULL CHECK (length(full_name) BETWEEN 1 AND 80),
  phone            TEXT,
  skill            TEXT,
  notes            TEXT,
  status           TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'inactive')),
  joined_on        TEXT,
  current_site_id  TEXT,
  created_at       TEXT NOT NULL,
  updated_at       TEXT NOT NULL,
  UNIQUE (org_id, id),
  UNIQUE (org_id, worker_code),
  FOREIGN KEY (org_id, current_site_id) REFERENCES sites (org_id, id)
);
CREATE INDEX idx_org_workers_site ON org_workers (org_id, current_site_id);

-- One row per worker per date: today's state of the register. Locked once payroll uses it (milestone 3).
CREATE TABLE attendance_days (
  id                 TEXT PRIMARY KEY,
  org_id             TEXT NOT NULL,
  org_worker_id      TEXT NOT NULL,
  work_date          TEXT NOT NULL CHECK (work_date GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'),
  status             TEXT NOT NULL CHECK (status IN ('present', 'half', 'absent')),
  site_id            TEXT,
  note               TEXT,
  source             TEXT NOT NULL DEFAULT 'supervisor' CHECK (source IN ('supervisor', 'self')),
  marked_by_user_id  TEXT NOT NULL REFERENCES users (id),
  marked_at          TEXT NOT NULL,
  locked_at          TEXT,
  UNIQUE (org_id, org_worker_id, work_date),
  FOREIGN KEY (org_id, org_worker_id) REFERENCES org_workers (org_id, id),
  FOREIGN KEY (org_id, site_id) REFERENCES sites (org_id, id)
);
CREATE INDEX idx_attendance_date ON attendance_days (org_id, work_date);

-- Append-only history of every change to the register: who marked what, when, and what it was before.
CREATE TABLE attendance_events (
  id             TEXT PRIMARY KEY,
  org_id         TEXT NOT NULL,
  org_worker_id  TEXT NOT NULL,
  work_date      TEXT NOT NULL,
  from_status    TEXT,
  to_status      TEXT NOT NULL CHECK (to_status IN ('present', 'half', 'absent', 'cleared')),
  site_id        TEXT,
  note           TEXT,
  source         TEXT NOT NULL,
  actor_user_id  TEXT NOT NULL REFERENCES users (id),
  created_at     TEXT NOT NULL,
  FOREIGN KEY (org_id, org_worker_id) REFERENCES org_workers (org_id, id)
);
CREATE INDEX idx_attendance_events_worker ON attendance_events (org_id, org_worker_id, work_date);

CREATE TRIGGER attendance_events_no_update BEFORE UPDATE ON attendance_events
BEGIN SELECT RAISE(ABORT, 'attendance_events is append-only'); END;
CREATE TRIGGER attendance_events_no_delete BEFORE DELETE ON attendance_events
BEGIN SELECT RAISE(ABORT, 'attendance_events is append-only'); END;
