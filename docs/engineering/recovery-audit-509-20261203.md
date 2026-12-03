# Recovery checkpoint — task 509 — 2026-12-03

Base 49fbc097d03640593949993abd5a2cc1a81ec11c. Read-only comparison; no cherry-pick or removal of tests.
Source: arena/92e78c44-pgs, exact head 32bc26906bf2d1892d155130dea6093ef7ca4711 (1 ahead, 508 behind at the comparison base).

| Changed file | Disposition at base |
| --- | --- |
| pgs/pgs_candidate.py | Already corrected: current legacy_control is derived from upstream_name(), separate from required Ldev/pgs/Control;. Keep the current rejection gate. |
| pgs/test/test_pgs_candidate.py | Current test_reject_legacy_controls_dex remains present. Do not remove it. |
| pgs/test/test_discord_release.py | Old literal absence assertion was deleted by Arena; current file needs semantic equivalence review, not blind deletion. |
| pgs/test/test_pgs_build_options.py | Old literal assertions were deleted by Arena; current file needs semantic equivalence review, not blind deletion. |
| docs/PGS_REMAINING_REFERENCES.json | Old inventory snapshot does not describe the current tree; never restore it. |

The Arena commit incorrectly claimed zero old-name references. Its diff removes checks rather than proving a migration. The useful false-positive correction is already implemented in the current candidate verifier. No Arena code imported.

Separate source PR 13: closed unmerged, head e90b54ef717fd02a010a02e9bd36b8a87918d4d6, 105 ahead/672 behind; changes span CI, backup, auto-dev, synchronization and release. No wholesale merge. Compare each path against current equivalents and preserve current signing and release gates.

Next: trace independent contributions and exact logs from the other agents, classify equivalent/obsolete/useful changes per path, recover only reviewed patches. PR 134 remains active and excluded from changes. No claim about LT046 or its local test count.
