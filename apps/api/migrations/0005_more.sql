-- A worker's own say about a day, waiting for the contractor to agree.
CREATE TABLE self_reports (
  id             TEXT PRIMARY KEY,
  org_id         TEXT NOT NULL,
  org_worker_id  TEXT NOT NULL,
  work_date      TEXT NOT NULL,
  status         TEXT NOT NULL CHECK (status IN ('present', 'half', 'absent')),
  note           TEXT,
  resolution     TEXT NOT NULL DEFAULT 'pending' CHECK (resolution IN ('pending', 'accepted', 'rejected')),
  created_at     TEXT NOT NULL,
  resolved_at    TEXT,
  resolved_by    TEXT REFERENCES users (id),
  UNIQUE (org_id, org_worker_id, work_date),
  FOREIGN KEY (org_id, org_worker_id) REFERENCES org_workers (org_id, id)
);
CREATE INDEX idx_self_reports_open ON self_reports (org_id, resolution, work_date);

-- What the business spends besides wages.
CREATE TABLE expenses (
  id          TEXT PRIMARY KEY,
  org_id      TEXT NOT NULL REFERENCES organisations (id),
  site_id     TEXT,
  category    TEXT NOT NULL CHECK (category IN ('material', 'travel', 'petrol', 'food', 'tools', 'other')),
  amount_paise INTEGER NOT NULL CHECK (amount_paise > 0),
  note        TEXT,
  spent_on    TEXT NOT NULL,
  created_by  TEXT NOT NULL REFERENCES users (id),
  created_at  TEXT NOT NULL,
  voided_at   TEXT
);
CREATE INDEX idx_expenses_month ON expenses (org_id, spent_on);

-- Short messages from the contractor to all workers.
CREATE TABLE notices (
  id          TEXT PRIMARY KEY,
  org_id      TEXT NOT NULL REFERENCES organisations (id),
  message     TEXT NOT NULL,
  created_by  TEXT NOT NULL REFERENCES users (id),
  created_at  TEXT NOT NULL
);
CREATE INDEX idx_notices ON notices (org_id, created_at);
