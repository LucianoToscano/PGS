# Appendix C — Native migration diary and engineering notes

- **Owner:** Luciano Toscano
- **Last review:** 2026-12-06
- **Source(s):** `docs/NATIVE_MIGRATION.md` (1,502 lines), `docs/engineering/*` (23 files, inventoried by name/size/theme in inventory §2.6), `pgs/native/README.md`, `docs/MAINTAINABILITY.md`

> **This is history, not current state.** This appendix summarizes an
> execution diary and working notes. It does not describe how the runtime
> works today — that is section 5 (Architecture) and
> `docs/ARCHITECTURE.md`. Do not copy dated observations from this appendix
> as if they were current behavior.

## The diary: `docs/NATIVE_MIGRATION.md`

The largest `.md` file in the repo (80,260 bytes, 1,502 lines, 46
headings): the native migration pilot diary, with dated observations from
2026-10-26 to 2026-10-29 and lots 4–8.

| Part of the diary | Content |
| --- | --- |
| First boundary and feature migration inventory | Mapping of features to migrate to compiled native code |
| Build instructions and migration gates | How to build the pilot; validation status on 2026-10-26; release gates |
| Credential boundary | Separation between credentials and migrated code |
| Lots 4–8 (observations, 2026-10-27) | Lot-by-lot pilot execution |
| Pilot checks (2026-10-27) | Inventory, IV, and account; incoming gifts; encounter berries; raid/gym/Dynamax; Rocket action policy; Rocket combat controller; bundled outgoing gifts and stickers; auto-transfer execution |
| Features 24–47 | Direct catch completion (24); VGP policy, requests, and markers (25, 26, 28); in-game Routes command gate (27); VGP candidate inspection and results (29, 30); VGP scene and inventory discovery (31); VGP pre-throw inventory and spin cooldown (32); consolidated VGP controller (33, 34); auto-transfer facts inspection (35); ordinary summary completion (36); post-catch details completion/recovery (37, 38); catch canvas and inventory polling (39); catch candidate discovery (40); continuous camera sampling (41); compiled Android location delivery (batch 42); compiled Google sign-in handoff (batch 43); map POI snapshots (42, batch 44); Routes state and actions (43, batch 45); Routes discovery and cache migration (batch 46); Routes service capture migration (batch 47) |
| Overnight continuation after batch 47 | "In progress; not a completion claim" |
| Compiled-only cutover integration (2026-10-29 20:54Z) and production cutover verification (21:42Z) | Compiled-only cutover integration; final installed local artifact (21:46 UTC); repository cleanup and compiled default |

**Recorded outcome:** the compiled production cutover happened on
2026-10-29. From then on, native hosts and compiled Java/ART bridges
replace the production JavaScript factories (see section 14).

## Engineering notes (`docs/engineering/*`)

23 files, 151,074 bytes in total. These are **working notes for specific
tasks**, not canonical documentation. They were inventoried by
name/size/theme; a full merge would require reading each one in full.
Grouped by theme:

### Map — #558 (4 files)

- `map-fullscreen-vector-558.md` (2,984 B)
- `map-visual-rework-558.md` (3,025 B)
- `map-vector-lightweight-558.md` (2,660 B)
- `map-review-preview-558.md` (1,556 B)

### Quest card / quest preview / quest tweaks (9 files)

- `quest-tweaks-preview-525.md` (20,473 B) — the largest of the group; task #525
- `quest-tweaks-limbo-action-proposal.md` (7,250 B) — limbo proposal
- `quest-preview-v014-shared-reader.md` (4,678 B)
- `quest-preview-v013-field-failure.md` (2,652 B)
- `quest-preview-v012-homologation-feedback.md` (2,108 B)
- `quest-card-v017-foreground.md` (2,665 B)
- `quest-card-v018-icon-only.md` (2,119 B)
- `quest-card-v016-egg-construction.md` (1,349 B)
- `quest-card-reward-binding.md` (1,288 B)

### Upstream v0.3.11 (4 files)

- `upstream-v0311-java-automation.md` (1,153 B)
- `upstream-v0311-java-ui.md` (1,610 B)
- `upstream-v0311-native.md` (1,285 B)
- `upstream-v0311-root-tests.md` (1,194 B)

### Native VGP Explorer — #496 (1 file, the 2nd largest `.md` in the repo)

- `vgp-explorer-native-496.md` (67,806 B)

### Miscellaneous (5 files)

- `native-asset-manager-537.md` (17,810 B) — native asset manager #537
- `arena-review-cff0690.md` (1,522 B)
- `updater-policy-505.md` (1,527 B) — updater policy #505
- `qa-release-map-regressions-2026-12-02.md` (1,067 B) — map regressions in
  the release (2026-12-02)
- `joystick-v013-quest-correction.md` (1,293 B) — joystick v0.13 / quest
  fix

### Single-task notes (not sections)

- `docs/PGS_V009_P0_BACKUP_INVENTORY.md` (7 lines) and
  `docs/PGS_POCKET_MODE_544.md` (9 lines, Central #544 — proximity pocket
  mode) are notes for one task: in the manual, one line of history, not a
  section.

## What stays out of the manual

The `docs/engineering/*` notes stay as working notes; the manual references
them here instead of copying them. `design.md` stays as a separate design
document (the mock with `v0.1.8`, a version that never existed as a release,
is fixed there, not in the manual).
