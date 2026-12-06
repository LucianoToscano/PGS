# Section 3 — Versions and releases

- **Owner:** Luciano Toscano
- **Last reviewed:** 2026-12-06
- **Source(s):** `CHANGELOG.md`, `docs/releases/*`, `docs/pt-BR/releases/*`, `docs/PGS_AUTO_BUILD.md`, `docs/PGS_UPDATE_POLICY.md`, `docs/en/BUILDING.md`, `pgs/VERSION`, `build-request.json`

## The three version axes

Anyone reading the repository meets three different numbers — and none of them replaces the others:

| Axis | Example | What it identifies |
|---|---|---|
| **PGS** (`v0.0.x`) | v0.0.19 (public) | The project's own line. It is the release number and the updater's number. |
| **Upstream** (`v0.2.x` / `v0.3.x`) | v0.3.11, v0.2.5 | The integrated PGRazor base. The v0.2.0–v0.2.5 notes in `docs/releases/` are **upstream** notes, not PGS releases. |
| **Base game** (`0.439.0`) | 0.439.0 | The Pokémon GO version PGS is built on. |

Reading rules: the visible PGS version is not the base game version and does not replace the Android `versionCode`. The Android `versionCode` is a fourth, monotonic number that prevents regressions: each release must have a higher code than the previous one (see Section 4).

## Current version

- **Public:** v0.0.19 (see `pgs/VERSION` and the Section 0 table). Base game 0.439.0, `versionCode` 2026111626.
- **Internal (not public):** v0.0.23, in homologation. It exists as a private candidate (request in `build-request.json`; signed private draft, `versionCode` 2026111632), but it is **not** a public release: there is no v0.0.20–v0.0.23 tag, no v0.0.23 release note on main, and full on-device acceptance is still pending.
- **v0.0.20 candidate:** Android code 2026111628, verified from its receipts but **not device-tested** and **not published**. A replacement v0.0.20 candidate with code 2026111629 was requested — also not a public release. There is no release note for v0.0.20, v0.0.21, v0.0.22, or v0.0.23 in any releases folder.

> **Conflict resolved here:** the repository README announces v0.0.7 as the "latest public release" and the CHANGELOG stops at v0.0.7 as the last published version. Both are out of date: the correct public version is **v0.0.19**, per `pgs/VERSION`, the baseline table in `docs/en/BUILDING.md`, the update policy (`docs/`), and the v0.0.8–v0.0.19 publication records in `docs/PGS_AUTO_BUILD.md`. This manual adopts v0.0.19 and does not repeat v0.0.7 as the current version. The README and CHANGELOG need to be fixed at the source; the same applies to the website, which contradicts itself internally (its content says v0.0.19 and its UI strings say v0.0.7).

## Summary history — PGS v0.0.1 → v0.0.19

All releases below use base game 0.439.0. The full history, with notes per version, goes in Appendix A; this is the reference table.

| PGS | Android `versionCode` | Status |
|---|---|---:|
| v0.0.1 | 2026111604 | First independent public version |
| v0.0.2 (candidate) | 2026111605 | Candidate; release kept as a draft until on-device confirmation |
| v0.0.3 | 2026111606 (requested) | **Planned candidate, never published — no APK generated or published** (see below) |
| v0.0.4 | — | **No note — known gap** (see below) |
| v0.0.5 | 2026111608 | Published (2026-11-28) |
| v0.0.6 | 2026111609 | Published (2026-11-28) |
| v0.0.7 | 2026111611 | Published (2026-11-30); in-app update confirmed by owner screenshots |
| v0.0.8 | 2026111614 | Published; E5 pending |
| v0.0.9 | 2026111616 | Published; E5 pending |
| v0.0.10 | 2026111617 | Published; E5 pending |
| v0.0.11 | 2026111618 | Published; E5 pending |
| v0.0.12 | 2026111619 | Published; E5 pending |
| v0.0.13 | 2026111620 | Published; E5 pending |
| v0.0.14 | 2026111621 | Published; E5 pending |
| v0.0.15 | 2026111622 | Published; E5 pending |
| v0.0.16 | 2026111623 | Published; E5 pending |
| v0.0.17 | 2026111624 | Published; E5 pending |
| v0.0.18 | 2026111625 | Published; E5 pending |
| v0.0.19 | 2026111626 | Published; E5 pending |

Notes on the table:

- Codes 2026111610, 2026111612, 2026111613, and 2026111615 do not correspond to public releases: 2026111610 was the original v0.0.7 draft, replaced in a controlled way by the final candidate with code 2026111611. The others have no public release associated with them in the sources consulted — no attribution is invented here.
- Versions v0.3.8-pgs.2 (code 2026111602) and v0.3.8-pgs.3 (code 2026111603) predate the independent public line and use the old numbering; v0.3.8-pgs.3 was signed but was not tested on the user's device.
- The CHANGELOG also records the upstream v0.3.9 integration in v0.0.7 and the upstream v0.3.11 candidate integration (Central #529, PR #144) as "Unreleased — next PGS candidate". The CHANGELOG's "Unreleased" sections are not releases: they are unpublished work.

## Known gap — v0.0.4

- **v0.0.3 — planned candidate, never published (corrected after reading the file).** The note `docs/releases/v0.0.3.md` exists and states: "Status: preparation only. No v0.0.3 APK has been generated or published." It would have included the reviewed migrations of PR #52 (coordinated runtime identity). Requested code: 2026111606 (previous issued: 2026111605). The `pgs-v0.0.3-candidate.yml` / `pgs-v0.0.3-release.yml` workflows are archived, and validation run 46047731065 passed its source checks but stopped because the `PGS_INPUT_URL` secret was empty. The EN/PT-BR note divergence (1,753 B vs 3,251 B) is still unreconciled. **v0.0.4 remains the only gap with no note.**
- **v0.0.4 — no release note.** There is no release note and no CHANGELOG entry for v0.0.4. Only the archived workflows `pgs-v0.0.4-candidate.yml` and `pgs-v0.0.4-release.yml` exist. It is recorded as **"no note — known gap"**; no content is invented for this version. If it is ever reconstructed from Git/CI, the reconstruction cites its exact sources.
- There is also no release note for v0.0.1 in `docs/releases/` (the inventory confirms the absence); v0.0.1 is documented in the update policy and the build records, not in a note of its own.

## Base game — 0.439.0 supported, 0.441.0 not compatible

- **Supported:** Pokémon GO **0.439.0** (game code 2026111602). It is the base for all versions v0.0.1–v0.0.19 and for the internal v0.0.23 candidate.
- **Not compatible: 0.441.0.** Upstream has already moved to 0.441.0, but PGS has **0 occurrences** of 0.441.0 in its code — the port (Lot 0) is blocked awaiting the authorized input, with issue #237 open as the project's only record of it. **Do not install or advertise 0.441.0 as supported** until the port is complete and verified (see Section 7).
- The daily monitor of official versions (`docs/PGS_VERSION_MONITOR.md`) and the game-update guide (`docs/GAME_UPDATES.md`) describe the process; the current state of each game version lives in this section, not in those process files.

## Where to confirm a version

1. The Section 0 table (values generated from `pgs/VERSION` and `build-request.json`) — the source that applies when there is a divergence.
2. The corresponding GitHub release, with `SHA256SUMS.txt`, `build-info.json`, and `PGS.json`.
3. The publication record in `docs/PGS_AUTO_BUILD.md` (release ID, build, source commit, and Android code for each version v0.0.7– v0.0.19).
