CREATE TABLE IF NOT EXISTS installs (
 id TEXT PRIMARY KEY, secret_hash TEXT NOT NULL UNIQUE, alias TEXT NOT NULL,
 share_position INTEGER NOT NULL CHECK(share_position IN (0,1)),
 share_catches INTEGER NOT NULL CHECK(share_catches IN (0,1)),
 last_seen INTEGER NOT NULL, marker_ts INTEGER NOT NULL DEFAULT 0,
 lat REAL, lon REAL, activity TEXT
);
CREATE TABLE IF NOT EXISTS catches (
 install_id TEXT NOT NULL REFERENCES installs(id) ON DELETE CASCADE,
 eid TEXT NOT NULL, ts INTEGER NOT NULL, data TEXT NOT NULL CHECK(json_valid(data)),
 PRIMARY KEY(install_id,eid)
);
CREATE INDEX IF NOT EXISTS catches_expiry ON catches(ts);
CREATE INDEX IF NOT EXISTS installs_expiry ON installs(last_seen);
