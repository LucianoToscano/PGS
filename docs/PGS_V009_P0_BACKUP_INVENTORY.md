# P0 maintenance batch — 311 / 294 / 296

Base: v0.0.8 release ledger commit 756d6ffc47f60fc8087b32fc7b24cbf42fcc48a7.

- 311: selective adaptation of PGBR pull 342. Strict UTF-8, bounded input, bounded structural preflight before existing JSON parser/schema; retain export verification and existing restoration. Suppress raw provider/parser error text. This is not a complete strict JSON parser.
- 294 / 296: selective adaptation of PGBR pull 338. Preview cached counts, preserve choices absent from catalog, require explicit review before applying enabled rules (zero limits highlighted), reject stale rules/profile. No native automation or item action changes.
- Host tests and wiring assertions included; CI and physical acceptance pending. No APK, release ledger, package, signer or updater change. Five new messages added in all eleven catalogs and generated tables; raw error details stay hidden, restoration failures warn that settings may have changed, all zero-limit rows appear before capped ordinary rows. CI and physical acceptance remain pending.
