# Appendix A — Release history

- **Owner:** Luciano Toscano
- **Last review:** 2026-12-06
- **Source(s):** `CHANGELOG.md`, `CHANGELOG.pt-BR.md`, `docs/releases/*`, `docs/pt-BR/releases/*`, `docs/PGS_AUTO_BUILD.md`, `docs/PGS_UPSTREAM_V039.md`, `tools/liveshare/cloudflare/README.md`

## How to read this appendix

There are **three version axes** mixed in the repository, separated here:

1. **PGS 0.0.x** — PGS releases (this table, first part).
2. **Upstream 0.2.x** — notes from the origin project, preserved in
   `docs/releases/v0.2.x.md`. **They are not PGS releases**; only the
   `v0.2.0.md` file carries the warning at the top. Listed in the second
   part, marked as upstream.
3. **Game** — the supported Pokémon GO version (0.439.0 in the current
   public release; 0.441.0 being ported in Lot 0, see section 11).

The current **public version is v0.0.19** (`pgs/VERSION` = 0.0.19). The
**internal version is v0.0.23** (branch
`build/v0.0.23-vgp-catalog-validation`, head `258ab2db`, 2026-12-04; signed
private candidate, build 47322658044) — **not a public release**: there is
no v0.0.20–v0.0.23 tag and no release note on `main`.

## PGS axis

| Version | Status | Verified details |
| --- | --- | --- |
| v0.0.1 | Published (base) | Signed full APK used as the v0.0.2 input; Android code 2026111604 |
| v0.0.2 | Candidate — physical tests pending | PGS identity in Java controls; `versionCode=2026111605`; same certificate; package `com.nianticlabs.pokemongo` |
| v0.0.3 | **Planned candidate, never published** | Note exists (`docs/releases/v0.0.3.md`): PR #52, requested code 2026111606, no APK generated/published; validation 46047731065 stopped because `PGS_INPUT_URL` was empty |
| v0.0.4 | **No note — known gap** | `docs/releases/v0.0.4.md` does not exist in any folder. Only the archived workflows `pgs-v0.0.4-candidate/release.yml` remain. CHANGELOG jumps from v0.0.5 to v0.0.2 without explaining the gap |
| v0.0.5 | Published — 2026-11-28 | Signed APK, `versionCode=2026111608`; Hundo feed configured; Google login in the build; install/open confirmed by the owner; sign-in and in-app update unverified |
| v0.0.6 | Published — 2026-11-28 | Signed APK, `versionCode=2026111609`; Root installer and module; in-app update from v0.0.5 confirmed; 9 first-audit follow-ups accepted; 5 functional/Root items without separate detailed logs |
| v0.0.7 | Published — 2026-11-30 | Upstream v0.3.9 integrated (PRs #95, #97, #98); `versionCode=2026111611`; game 0.439.0; 11 catalogs of 1,428 messages; updater acceptance confirmed by owner screenshots; SHA-256 `551b02f3…` |
| v0.0.8 | Published | Note exists in `docs/releases/v0.0.8.md`. The signed v0.0.8 APK remains intact after the 30/11/2026 logo update |
| v0.0.9 | Published | Note exists in `docs/releases/v0.0.9.md` |
| v0.0.10 | Published — 2026-12-01 | PR #116 merged (main `e30d3dcc…`); complete signed build; release 464279713; Android code 2026111617; LiveShare backend v1 in restricted homologation; E5 not done |
| v0.0.11 | Published | Note exists in `docs/releases/v0.0.11.md` |
| v0.0.12 | Published | Note exists in `docs/releases/v0.0.12.md` |
| v0.0.13 | Published | Note exists in `docs/releases/v0.0.13.md` |
| v0.0.14 | Published | Note exists in `docs/releases/v0.0.14.md` |
| v0.0.15 | Published | Note exists in `docs/releases/v0.0.15.md` |
| v0.0.16 | Published | Note exists in `docs/releases/v0.0.16.md` |
| v0.0.17 | Published | Note exists in `docs/releases/v0.0.17.md` |
| v0.0.18 | Published | Note exists in `docs/releases/v0.0.18.md`; previous release before v0.0.19 (ID 464899560; SHA-256 `5c02fbb2…`) |
| v0.0.19 | **Current public** | Upstream v0.3.11 (EZ Dailies, VGP+, reorderable menu, GPX, clipboard, local time); game 0.439.0; Android code 2026111626; source `ae238e04…`; APK 187,405,334 bytes, SHA-256 `d75f851d…`; E5 acceptance pending |
| v0.0.20 | **Candidate, not published** | Recorded in `docs/PGS_AUTO_BUILD.md`: code 2026111628 (later 2026111629). No `docs/releases/v0.0.20.md` and no CHANGELOG entry |
| v0.0.21–v0.0.22 | No record | No release notes or tags |
| v0.0.23 | **Internal, not public** | Branch `build/v0.0.23-vgp-catalog-validation` (head `258ab2db`, 2026-12-04); signed private candidate (build 47322658044); `pgs/VERSION` on the branch is still 0.0.19; the only file on main mentioning it is `build-request.json`. PR #241 proposes correcting references to "internal v0.0.23 / public v0.0.19" |

Notes:

- Notes v0.0.8–v0.0.18 exist in `docs/releases/` and `docs/pt-BR/releases/`,
  but their detailed content has not been reconciled in this merge yet — the
  EN/PT-BR divergence is known (e.g. v0.0.3 PT-BR is 3,251 bytes vs 1,753
  EN; v0.0.19 diverges on practically every line between EN and PT-BR).
- `docs/en/releases/` only has `v0.0.2.md` — an orphan folder; the other EN
  notes live in `docs/releases/`, which is in practice the canonical folder.
- `README.md` still announces v0.0.7 as "Latest public release" and
  `CHANGELOG.md` still lists v0.0.7 as the last published version — both
  outdated against v0.0.19 (inventory §3.1). PR #241 tries to fix this.
- The site contradicts itself: `content.*.js` says v0.0.19 while `uiText.js`
  says v0.0.7.

## Upstream axis (not PGS releases)

| Version | Content (summary) |
| --- | --- |
| v0.2.0 | Research (auto-claim/delete), storage-list IVs, Hide overlay, GPX route start, copy coordinates |
| v0.2.1 | Catch chance, Auto ball, VGP+ auto ball, IV display, PvP keep, PoGoCoordinates feed, incense catches in VGP+ |
| v0.2.2 | Skip cutscenes, Smart healing, Shundo Sniper (experimental), "Location & overlays" renamed "General Settings" |
| v0.2.3 | Battery saving, throw variety, VGP+ catch-only list, Shundo Sniper dark screen |
| v0.2.4 | Local clock, "Battle until defeated", evolve before transfer, Smart battling; game 0.435.2 |
| v0.2.5 | Hook diagnostics, logs with phone manufacturer/model, less repetitive logging |

The EN CHANGELOG keeps these sections with links to the full notes; the
PT-BR CHANGELOG **lacks** the v0.2.x sections — a divergence to fix in the
CHANGELOG merge (inventory §3.4).
