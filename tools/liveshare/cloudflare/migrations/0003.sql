CREATE TABLE IF NOT EXISTS enrollment_invites (
  code_hash TEXT PRIMARY KEY,
  expires_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS enrollment_invites_expiry ON enrollment_invites(expires_at);
