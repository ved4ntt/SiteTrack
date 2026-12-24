-- Wages and payments, requests, tasks, work photos, shift timing and on-shift location.

ALTER TABLE sites ADD COLUMN client_name TEXT;
ALTER TABLE sites ADD COLUMN shift_start TEXT NOT NULL DEFAULT '09:00';
ALTER TABLE sites ADD COLUMN shift_end TEXT NOT NULL DEFAULT '18:00';

ALTER TABLE org_workers ADD COLUMN daily_paise INTEGER NOT NULL DEFAULT 0;
ALTER TABLE org_workers ADD COLUMN ot_hour_paise INTEGER NOT NULL DEFAULT 0;
ALTER TABLE org_workers ADD COLUMN upi_id TEXT;

-- The rate is copied onto each day when it is marked, so changing a wage never rewrites old pay.
ALTER TABLE attendance_days ADD COLUMN rate_paise INTEGER NOT NULL DEFAULT 0;
ALTER TABLE attendance_days ADD COLUMN ot_rate_paise INTEGER NOT NULL DEFAULT 0;
ALTER TABLE attendance_days ADD COLUMN ot_minutes INTEGER NOT NULL DEFAULT 0;

CREATE TRIGGER attendance_days_rate AFTER INSERT ON attendance_days
BEGIN UPDATE attendance_days SET
  rate_paise = (SELECT daily_paise FROM org_workers WHERE org_id = NEW.org_id AND id = NEW.org_worker_id),
  ot_rate_paise = (SELECT ot_hour_paise FROM org_workers WHERE org_id = NEW.org_id AND id = NEW.org_worker_id)
  WHERE id = NEW.id; END;

-- Money given or adjusted. Rows are never deleted; a mistake is voided and stays visible.
CREATE TABLE money_entries (
  id            TEXT PRIMARY KEY,
  org_id        TEXT NOT NULL,
  org_worker_id TEXT NOT NULL,
  kind          TEXT NOT NULL CHECK (kind IN ('advance', 'payment', 'bonus', 'deduction', 'reimbursement')),
  amount_paise  INTEGER NOT NULL CHECK (amount_paise > 0),
  method        TEXT CHECK (method IN ('cash', 'upi', 'bank')),
  note          TEXT,
  entry_date    TEXT NOT NULL,
  created_by    TEXT NOT NULL REFERENCES users (id),
  created_at    TEXT NOT NULL,
  voided_at     TEXT,
  FOREIGN KEY (org_id, org_worker_id) REFERENCES org_workers (org_id, id)
);
CREATE INDEX idx_money_worker ON money_entries (org_id, org_worker_id, entry_date);

CREATE TABLE requests (
  id            TEXT PRIMARY KEY,
  org_id        TEXT NOT NULL,
  org_worker_id TEXT NOT NULL,
  kind          TEXT NOT NULL CHECK (kind IN ('leave', 'advance', 'material', 'expense', 'sos')),
  note          TEXT,
  amount_paise  INTEGER,
  from_date     TEXT,
  to_date       TEXT,
  latitude      REAL,
  longitude     REAL,
  status        TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'approved', 'rejected')),
  created_at    TEXT NOT NULL,
  decided_at    TEXT,
  decided_by    TEXT REFERENCES users (id),
  FOREIGN KEY (org_id, org_worker_id) REFERENCES org_workers (org_id, id)
);
CREATE INDEX idx_requests_org ON requests (org_id, status, created_at);

CREATE TABLE tasks (
  id            TEXT PRIMARY KEY,
  org_id        TEXT NOT NULL REFERENCES organisations (id),
  site_id       TEXT,
  org_worker_id TEXT,
  title         TEXT NOT NULL,
  note          TEXT,
  due_date      TEXT,
  progress      INTEGER NOT NULL DEFAULT 0 CHECK (progress BETWEEN 0 AND 100),
  created_at    TEXT NOT NULL,
  updated_at    TEXT NOT NULL
);
CREATE INDEX idx_tasks_org ON tasks (org_id, progress, due_date);

-- Small compressed photos (the app keeps each under about 150 KB).
CREATE TABLE photos (
  id            TEXT PRIMARY KEY,
  org_id        TEXT NOT NULL,
  org_worker_id TEXT NOT NULL,
  caption       TEXT,
  data          TEXT NOT NULL,
  created_at    TEXT NOT NULL,
  FOREIGN KEY (org_id, org_worker_id) REFERENCES org_workers (org_id, id)
);
CREATE INDEX idx_photos_org ON photos (org_id, created_at);

-- Where a worker is, only while checked in. Cleared after two days.
CREATE TABLE pings (
  id            TEXT PRIMARY KEY,
  org_id        TEXT NOT NULL,
  org_worker_id TEXT NOT NULL,
  latitude      REAL NOT NULL,
  longitude     REAL NOT NULL,
  accuracy_m    INTEGER NOT NULL,
  battery       INTEGER,
  at            TEXT NOT NULL,
  FOREIGN KEY (org_id, org_worker_id) REFERENCES org_workers (org_id, id)
);
CREATE INDEX idx_pings_worker ON pings (org_id, org_worker_id, at);
