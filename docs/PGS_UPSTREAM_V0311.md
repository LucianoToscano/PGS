# PGS upstream v0.3.11 integration — Central #529 / PR #144

Baseline: main 501bb8fe6b6fa3d74cf79562a9e1f57f8a2621f7. Upstream v0.3.10...v0.3.11 (15 commits; release tag a50ce94593ff6951458f6f33a19f15b5df9808fa). The Central audit record preserves the upstream repository URL. Existing upstream license and NOTICE remain unchanged; favorite-time work credits upstream contributor luisleineweber (upstream PR #29).

| Feature | Candidate implementation |
|---|---|
| EZ Button Dailies | Eight choices, native/Java integration, per-profile completion history, terminal result checks and task exclusion. |
| Catch only backgrounds | Native rarity policy, preference, backup, UI and search. |
| Quick controls | New bits 14 and 15; existing PGS gift bit 13 unchanged. |
| Reorder menu | 16 configurable entries, fixed Settings footer, persistent order, reset. |
| GPX map | Active route progress, passed/next stop, start choices from map and Auto-walk. |
| Clipboard teleport | Plain text only, bounded input, existing confirmation and coordinate actions. |
| Favorites local time | Shared offline clock, selected language, UTC offset and old Nuuk alias. |
| Independent premium rules | Legacy preference migration, confirmed encounter status and IV/shiny data, policy fixtures. |
| Rocket fixes | Party filling, recognized prompt handling, stop on unexpected dialog. |
| Root updates | Matching loader live update, preservation of Off and reboot fallback, packaging fixture. |

Localization: 52 additional fixed interface messages in 11 catalogs; generated tables rebuilt. Native diagnostic details and root-installer text may still be English. A native automation icon is used instead of referencing a missing upstream asset. No new external sharing or endpoint; PGS identity, signer, package and updater origin are unchanged. All changes are candidate-source changes, not an official release.

Verification: previous run 46814560193 passed four jobs (legacy identity, native regressions, C++ fixtures, Hundo Worker), with one failure in the 329-test Java/Python suite due to an obsolete gift shortcut assertion. Reconciled test now verifies independent masks and cold-start order; added gift terminal-result and local-language checks. New CI must pass before merge. Device validation of daily tasks, map/GPX, VGP+, quick-menu drag, clipboard and Root/no-reboot behavior remains pending; do not mark Validar or publish until the appropriate build and release gates pass.
