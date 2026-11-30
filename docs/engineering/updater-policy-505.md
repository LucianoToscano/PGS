# PGS #505 — Update center

Owner's updated requirements, 2026-11-30. Replaces the earlier 5-minute / 1-minute proposal in PR #111.

- Independent, default-on startup and foreground hourly checks. Startup means a new app process; a return from a temporary dialog is not a new startup. No background service is added.
- Retry automatically after 30 minutes after failure or incomplete release, or later if required by the server. Reopening after a failed or incomplete check does not bypass the automatic retry deadline. Manual checks bypass only the local timer, never the server limit or an in-flight operation.
- Persist last completed result, timestamp and scheduling delays in dedicated app-private preferences; restore the remaining delay after restart. Do not offer stale download assets from persisted state.
- Status, manual check, last result, next estimated time and switches use existing theme-aware settings components. Next time is an estimate while foreground checks are enabled; Android suspension may postpone it.
- Retain package identity, signing, version ledger, checksum/download/install paths. Pad is the single periodic trigger.
- CI, signed build with package/certificate/versionCode/SHA-256 verification, and release delivery through the app must precede Central status Validar. Physical E5 remains pending owner confirmation.

Evidence: PR #111 / Central #505. Tests in UpdateRulesTest cover cadence, manual checks, concurrency, server backoff and restart. CI and physical testing not yet evidenced.
