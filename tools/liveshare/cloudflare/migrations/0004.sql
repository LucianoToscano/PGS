-- Frente D (LiveShare encounters): new opt-in scope and encounter records.
-- Existing installations keep share_encounters=0: encounters are never
-- broadened silently; enabling them requires a new consented registration.
ALTER TABLE installs ADD COLUMN share_encounters INTEGER NOT NULL DEFAULT 0
  CHECK (share_encounters IN (0, 1));
CREATE TABLE IF NOT EXISTS encounters (
  install_id TEXT NOT NULL REFERENCES installs(id) ON DELETE CASCADE,
  eid TEXT NOT NULL,
  ts INTEGER NOT NULL,
  expires_at INTEGER NOT NULL,
  data TEXT NOT NULL CHECK(json_valid(data)),
  PRIMARY KEY (install_id, eid)
);
CREATE INDEX IF NOT EXISTS encounters_expiry ON encounters(expires_at);
CREATE INDEX IF NOT EXISTS encounters_ts ON encounters(ts);
