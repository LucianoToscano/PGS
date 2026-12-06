# Appendix B — Community and forks

- **Owner:** Luciano Toscano
- **Last review:** 2026-12-06
- **Source(s):** `docs/PGS_COMMUNITY_REVIEW.md`, `docs/PGS_BRANDING_AUDIT.md`, `docs/PGS_OFFICIAL_LOGOS.md`, `docs/PGS_AUTO_SYNC.md`

## Community review (27/11/2026)

The review covered upstream origin v0.3.8 (`1106592a…`), compatible with
the Pokémon GO 0.439.0 / 2026111602 profile, consulting public jpitty03/PGRazor
issues, PRs, and forks. The changes in this round form a **PGS candidate**;
they do not constitute a new official PGS version.

| Inventory | Count |
| --- | --- |
| Real issues | 13 (10 open, 3 closed) |
| PRs | 9 (4 open, 4 merged, 1 closed without merge) |
| Fork collection entries | 29 |
| Accessible forks | 27 |
| Unavailable entries (404) | 2 — archived, no longer active items |
| Accessible branches enumerated | 78 |
| Distinct history tips | 43 (21 ancestors of the base, 22 divergent) |

The issue collection held 22 objects because it also includes the 9 PRs.
The second forks page was empty. The 78 branches were compared by history;
detailed code review focused on the candidate changes — **not** a line-by-line
audit of every fork. External names were re-checked on 28/11/2026. The
branch inventory (`PGS_FORK_INVENTORY.json`) preserves names, commits, and
differences, distinguishing historical coverage from current official
references.

## What was integrated in that round

| Change | Origin |
| --- | --- |
| Real IVs in VGP+ catches | PR 18 (Fixuuu), issue 9 |
| IV visual layer | Isolated excerpt of PR 12 (Hugo Alves/Pokematrix), issue 7 |
| Refresh after power-up | PGS implementation of issue 8 |
| Joystick direction lock | PR 10 (7sarus) |
| LivePokeMap interval and Global backup | PR 17 (Fixuuu) |
| Real location for VGP | PGS implementation of issue 3 (auto-battle not reproduced) |
| Gift shortcut | PGS implementation of issue 19 (bit 8192, mask 16383) |
| Buddy feeding recovery | Commit `0d1b600` (Fixuuu), branch `feature/device-regression` |
| Silver Pinap and old preferences | PGS fix (707 → 708, with migration) |
| Linux build tooling | Commit `f3a15385` (DevPGSV) |

The MIT license and third-party notices stay preserved. Authors are
identified by the sources; integration adjustments and extra fixtures
belong to this fork's maintenance.

## Fate of all upstream PRs in the round

| PR | Decision |
| --- | --- |
| 1, 5, 6, 11 | Already in the base (overlays, CMake/Windows, interface/search, ART/Vector). Not reapplied |
| 10, 17, 18 | Integrated with the corrections above |
| 12 | Only the IV layer was ported (head `31c6f2b3`). The 70-file package still needs its own review; the tag-rules group repeats the Silver Pinap 707/708 confusion; the `iv_valid` condition requires a sum greater than zero before checking nundo, blocking 0/0/0 matches. **Do not import in full** |
| 2 | Closed without merge; old, broad package, with features later reimplemented upstream. Not reapplied |

## Fate of the issues (summary)

Integrated: 3 (real VGP location), 7/8/9 (IV layer/refresh/origin — device
observation still missing), 19 (gift shortcut). Closed without action: 4
(global 0–100 threshold already exists), 15 (no conclusive technical
reproduction), 22 (author confirmed the new version). New features
identified, not completed: 13 (CSV/JSON/PvPoke export), 14 (postcard
deletion), 16 (charged-attack choice), 20 (wider lists and range). The
`ivOwned` display from issue 21 already exists.

## Other fork groups (decisions)

- **DevPGSV `feature/linux-build`:** minimal portability integrated.
  Extra Docker/cleanup/signing pins game 0.437.0 and is not needed for the
  0.439.0 build.
- **DevPGSV `feature/http-api`:** 139 files (local server, credentials,
  export). Needs its own contract integration.
- **`feature/device-regression`:** only the buddy was isolated; the rest
  needs portability and a real device.
- **`feature/shiny-scanner`:** old JavaScript branch; the current scanner
  is compiled — do not reintroduce the old runtime.
- **7sarus:** PR 10 preferred in isolation; `feature/overlay-hide` reverted
  part of the gesture and disables nonroot packaging; `feature/pokemon-dump`
  needs independent integration; `main` removes x86_64 and undoes the
  updater — **do not replace PGS with that main**.
- **Petit-Prince-dev:** large French/root redesign; removes multi-account,
  routes, and search. Do not import the set.
- **dojistarman/PGRazor-Savant, randrew87/PGRazorX, ar5hil/Rasiel,
  belalsalah74 Auto-Max, Benjaminlooi ART/Vector:** see the full table in
  `docs/PGS_COMMUNITY_REVIEW.md`; none was imported in full.
- **15 forks with no commits beyond already-merged history:** ReneeAraujo,
  celestialeye, JxstMichie, vantrox, Axe2230, arisuryohei911-dot, kunal2801,
  dhanush-c-c, gloiae, gv2598, foxartic, privacyportalUK, Archit-barge,
  NPSummers, and Slumpz2460.
- **Two archived external references** (unconfirmed identity): 404 response
  on 28/11/2026. For current code and downloads, use the official PGS
  repository and official releases. No contribution is attributed to
  unverified forks.

## Ongoing fork monitoring

The same `PGS AUTO SYNC` schedule compares public branch references with
the 27/11/2026 historical inventory, queries up to two pages of public
forks, and prioritizes already-cataloged repositories (limits: 100
repositories, 300 branches per repository, six concurrent queries). The
optional variable `PGS_FORK_WATCH_ADDITIONAL` accepts public
`owner/repository` names separated by commas. `new`, `changed`, and
`not_listed` are audit signals; `unavailable` does not prove removal. The
historical inventory is not rewritten or treated as homologation. No code
download, merge, or automatic publication.

## Branding and logos

The identity audit of 27/11/2026 (PR #33) migrated UI text and
notifications, the 11 language catalogs (1,332 texts at the time), web/README,
the Discord release-announcement script (restricted to the repo's
`PGS.vX.Y.Z.apk` file and the presence of `SHA256SUMS.txt`), and new
backups in the `PGS settings` format. `.github/FUNDING.yml` stopped
pointing at the original project's Ko-fi — there is no registered PGS
donation account; the CI gate fails if that destination reappears. No reuse
of the old Discord webhook, channel, or role: configure
`PGS_DISCORD_RELEASE_WEBHOOK` and `PGS_DISCORD_CHANNEL_ID` separately.

**Intentional legacy (not forgetfulness):** the `pgs/` directory, `dev.pgs`
classes, DEX components, `assets/pgs/` paths, `libpgs-*.so` libraries, JNI
symbols, internal `PGSNative*` interfaces, `PGS_*` build variables, saved
preferences (`pgs-map`, `pgs-overlays`), the `pgs-theme` saved theme, the
in-game logo with the original button and the joystick logic, plus
contribution history and precise references to the base project and third-party
forks, to preserve attribution. Global substitution on protocol keys or
symbols is unsafe: renaming them without migration, JNI, and update tests
can stop PGS from opening or wipe settings. Root is not published as a PGS
APK.

**Legacy that is forgetfulness (to fix):** `docs/PGS_REPOSITORY_SETTINGS.md`
asks "Why does code search still show the previous project's name?" — a
rebranding leftover with no canonical answer. `README.md` and the site's
`uiText.js` still announce v0.0.7 (see Appendix A).

**Official logos** (identity adopted 30/11/2026; original PNGs in Google
Drive, not in the repo — an external dependency):

| Use | File in the repo | SHA-256 |
| --- | --- | --- |
| Shield / favicon / navigation / floating button | `website/public/pgs-shield.png` (1536×1536) | `2ec36185…` |
| Main logo (white hollow signature) | `website/public/pgs-full.png` (4096×4096) | `ff6b4ea7…` |
| Horizontal wordmark | `website/public/pgs-wordmark.png` (4096×1704) | `8ad6e5d8…` |

The originals are in the Drive folders "01 - Logos e Assinaturas (official
identity)" and "02 - Logos Alternativos (previous identity preserved)". On
30/11/2026 the transparent Central/app shield became
`pgs/branding/pgs-shield.webp` (WebP RGBA, 1254×1254, SHA-256 `bbe9c2fb…`),
served on Central PGS. CI checks the SHA-256 values in
`tools/pgs_branding_audit.py`. The CI gate blocks new old texts on public
surfaces, upstream APK links, and version/certificate regression.

**Review verification and limits:** regressions run production Java classes
and C++ modules, with negative controls that fail on the old code. Fixtures
simulate game calls, Canvas, hooks, and the clock. They do not prove Unity
rendering, on-device trampolines, installation, login, server response, or
absence of punishment. No automated test in this review captures/transfers
real Pokémon, feeds a real buddy, or sends gifts. The artifact keeps
`device_tested: false` until matching observation exists.
