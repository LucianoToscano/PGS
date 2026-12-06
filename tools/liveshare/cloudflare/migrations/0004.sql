-- LiveShare consent v2: encounter sharing scope + encounters table.
-- Existing v1 installs keep share_encounters=0 and consent_version=1:
-- encounters are off until the owner explicitly opts in and re-registers.
ALTER TABLE installs ADD COLUMN share_encounters INTEGER NOT NULL DEFAULT 0 CHECK(share_encounters IN (0,1));
ALTER TABLE installs ADD COLUMN consent_version INTEGER NOT NULL DEFAULT 1 CHECK(consent_version IN (1,2));
CREATE TABLE IF NOT EXISTS encounters (
  install_id TEXT NOT NULL REFERENCES installs(id) ON DELETE CASCADE,
  eid TEXT NOT NULL, ts INTEGER NOT NULL, data TEXT NOT NULL CHECK(json_valid(data)),
  PRIMARY KEY(install_id,eid)
);
CREATE INDEX IF NOT EXISTS encounters_expiry ON encounters(ts);
