# PGS — regressions #328 and #446

Derived from PGBR #332, #240, #247 and #257, preserving PGS artifact names, mode.json path and module identity. Central review 680.

- Release validator: reject symlinks, malformed tags/checksums, oversized receipts, duplicate JSON keys/properties/ZIP members; keep three-way digest, embedded module and game-target checks. Existing DOWNLOADS names preserved. Synthetic fixtures only.
- Map cache: distinguish interrupted reads from corruption, check interruption before and after reads (including EOF), trim after first successful write per map instance and every 32 writes. Place search checks cancellation/deadline before and after reads. No changes to network endpoints, coordinates, updater, game or signing.
- Local regression for cache source was exercised with host bitmap/cache shells (six checks passed). Full PR CI and physical network/app behavior still pending. PGBR #242 POI snapshot state and global tile concurrency across live instances remain separate follow-ups.
- No new signed APK, publication or E5 implied.
