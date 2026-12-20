-- Milestone 0: foundation. People, organisations, staff memberships, invites,
-- device sessions, web sign-in codes, audit log, idempotency keys.
-- Conventions: ids are UUIDv7 text; times are ISO-8601 UTC text; money (later) is integer paise.
-- Every tenant-owned table carries org_id and is only ever queried with it.

CREATE TABLE organisations (
  id          TEXT PRIMARY KEY,
  name        TEXT NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
  status      TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'suspended')),
  created_at  TEXT NOT NULL,
  updated_at  TEXT NOT NULL
);

-- One row per real person who logs in (staff now, workers from milestone 2).
CREATE TABLE users (
  id            TEXT PRIMARY KEY,
  display_name  TEXT NOT NULL CHECK (length(display_name) BETWEEN 1 AND 80),
  language      TEXT NOT NULL DEFAULT 'en' CHECK (language IN ('en', 'hi')),
  status        TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'disabled')),
  created_at    TEXT NOT NULL,
  updated_at    TEXT NOT NULL
);

-- Staff roles inside one organisation. Workers are modelled separately (milestone 1).
CREATE TABLE memberships (
  id          TEXT PRIMARY KEY,
  org_id      TEXT NOT NULL REFERENCES organisations (id),
  user_id     TEXT NOT NULL REFERENCES users (id),
  role        TEXT NOT NULL CHECK (role IN ('owner', 'admin', 'manager', 'supervisor', 'accountant')),
  status      TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'suspended', 'removed')),
  created_at  TEXT NOT NULL,
  updated_at  TEXT NOT NULL,
  UNIQUE (org_id, user_id),
  UNIQUE (org_id, id)
);
CREATE INDEX idx_memberships_user ON memberships (user_id);

-- One-time codes that let a person join an organisation. Only a hash of the code is stored.
CREATE TABLE invites (
  id                  TEXT PRIMARY KEY,
  org_id              TEXT NOT NULL REFERENCES organisations (id),
  role                TEXT NOT NULL CHECK (role IN ('owner', 'admin', 'manager', 'supervisor', 'accountant')),
  code_hash           TEXT NOT NULL UNIQUE,
  note                TEXT,
  created_by_user_id  TEXT REFERENCES users (id),
  created_at          TEXT NOT NULL,
  expires_at          TEXT NOT NULL,
  used_at             TEXT,
  used_by_user_id     TEXT,
  revoked_at          TEXT,
  UNIQUE (org_id, id)
);
CREATE INDEX idx_invites_org ON invites (org_id, created_at);

-- A phone or browser that is signed in. Revoking a device ends its access.
CREATE TABLE devices (
  id            TEXT PRIMARY KEY,
  user_id       TEXT NOT NULL REFERENCES users (id),
  label         TEXT NOT NULL CHECK (length(label) BETWEEN 1 AND 80),
  platform      TEXT NOT NULL CHECK (platform IN ('android', 'web')),
  app_version   TEXT,
  created_at    TEXT NOT NULL,
  last_seen_at  TEXT NOT NULL,
  revoked_at    TEXT
);
CREATE INDEX idx_devices_user ON devices (user_id);

-- One long-lived refresh token per device (hashed). Rotated at most weekly to keep database writes low.
CREATE TABLE refresh_sessions (
  device_id        TEXT PRIMARY KEY REFERENCES devices (id) ON DELETE CASCADE,
  user_id          TEXT NOT NULL REFERENCES users (id),
  token_hash       TEXT NOT NULL UNIQUE,
  prev_token_hash  TEXT,
  rotated_at       TEXT NOT NULL,
  expires_at       TEXT NOT NULL
);

-- "Sign in on a computer" codes created from the phone app. Single use, five minutes.
CREATE TABLE web_codes (
  id          TEXT PRIMARY KEY,
  user_id     TEXT NOT NULL REFERENCES users (id),
  code_hash   TEXT NOT NULL UNIQUE,
  created_at  TEXT NOT NULL,
  expires_at  TEXT NOT NULL,
  used_at     TEXT,
  used_device_id TEXT
);
CREATE INDEX idx_web_codes_user ON web_codes (user_id, created_at);

-- Append-only record of who did what. UPDATE and DELETE are blocked by triggers below.
CREATE TABLE audit_log (
  id               TEXT PRIMARY KEY,
  org_id           TEXT REFERENCES organisations (id),
  actor_user_id    TEXT REFERENCES users (id),
  actor_device_id  TEXT,
  action           TEXT NOT NULL,
  entity_type      TEXT,
  entity_id        TEXT,
  meta             TEXT,
  created_at       TEXT NOT NULL
);
CREATE INDEX idx_audit_org_time ON audit_log (org_id, id);

CREATE TRIGGER audit_log_no_update BEFORE UPDATE ON audit_log
BEGIN SELECT RAISE(ABORT, 'audit_log is append-only'); END;
CREATE TRIGGER audit_log_no_delete BEFORE DELETE ON audit_log
BEGIN SELECT RAISE(ABORT, 'audit_log is append-only'); END;

-- Lets a phone safely retry a "create" request without creating it twice.
CREATE TABLE idempotency_keys (
  user_id          TEXT NOT NULL REFERENCES users (id),
  key              TEXT NOT NULL,
  request_hash     TEXT NOT NULL,
  response_status  INTEGER NOT NULL,
  response_body    TEXT NOT NULL,
  created_at       TEXT NOT NULL,
  PRIMARY KEY (user_id, key)
);
CREATE INDEX idx_idem_created ON idempotency_keys (created_at);
