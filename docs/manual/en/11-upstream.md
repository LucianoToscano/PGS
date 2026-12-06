# 11 — Upstream (jpitty03/PGRazor): integration policy

- **Owner:** Luciano Toscano
- **Last review:** 2026-12-06
- **Source(s):** `docs/PGS_UPSTREAM_V039.md`, `docs/PGS_UPSTREAM_V0310.md`, `docs/PGS_UPSTREAM_V0311.md`, `docs/PGS_AUTO_SYNC.md`, `docs/engineering/upstream-v0311-*.md`, Central R1247, Lot 0 (`~/workspace/pgs-pgrazor-lotes/lote-0-4410.md`)

## Principles

1. **Parity before porting.** No upstream version is integrated blindly:
the delta is reviewed commit by commit, compared against the PGS base, and adapted to the project's migrated
structure.
2. **Preserve the PGS identity.** Android package
(`com.nianticlabs.pokemongo`), permanent certificate, updater origin, artifact names, settings namespaces, and
account data do not change because of a port.
3. **Nothing is published by the port.** Every integration is a source
candidate until it passes CI, review, a signed build, and device acceptance. No integration document claims device
homologation.
4. **Monitoring is read-only.** The `PGS AUTO SYNC` workflow only queries
the public `refs/heads/main` reference of the origin repository recorded in `NOTICE`, without downloading or
running code or APKs, without writing to the repository, and without merging changes. When the SHA changes, the
result is `review_required`: human review in an independent branch.
5. **What is not imported gets recorded.** Refused or deferred features
stay documented with their reason (see "Not imported" below), so a future integration can start from the right
point.

## Source-mapping rules

Use the existing PGS directory structure, Java package `dev.pgs`, native libraries `libpgs-core.so` and
`libpgs-art.so`, asset prefix `assets/pgs`, native functions `pgs_*`, and constants `PGS_*`. Some already-migrated
types have exact spellings (for example `PGS_MetaApi`, `PGSRuntimeTransportSample`): use the actual declarations,
not a global blind substitution. Preserve files without obsolete identity in their names, external provenance,
copyright notices, Android package, permanent certificate, build and updater settings, account data, and the public
Hundo feed.

## Status by upstream version

| Upstream version | Status as of 2026-12-06 |
| --- | --- |
| v0.3.9 | **Integrated.** PR #95, merged to main at `82d94836…`; localization PR #97. Delta of 12 commits, 100 changed paths. Shipped in PGS v0.0.7 (signed build 46454169215). |
| v0.3.10 | **Integrated as a candidate, with an explicit refusal.** Document `docs/PGS_UPSTREAM_V0310.md` (tag `dbb0be05…`, 2026-12-01). Egg Preview, Vivillon postcards, autowalk/notification, and updater ported; **LiveShare and its dependent native catch-record producers were NOT imported** (see below). |
| v0.3.11 | **Integrated.** Central #529 / PR #144. Delta of 15 commits (tag `a50ce945…`), main base `501bb8fe…`. EZ Button Dailies, catch-only backgrounds, quick controls, menu reorder, GPX map, clipboard teleport, favorites local time, independent premium rules, Rocket fixes, Root updates. 52 additional messages in the 11 catalogs. Shipped in PGS v0.0.19. |
| v0.3.12 / v0.3.13 | **Lot-based integration, ~70%.** 7 lots (Central R1247): lots 1–5 merged (#233, #234, #235, #238, #239, CI 5/5); lot 6 (#240, in-app export) in draft, in revalidation (CI 4/5); lot 7 (#242, Mateo/routes) in draft (CI 5/5 on its current head). |
| v0.3.14 | **0% integrated.** Released 2026-12-06 at 05:41 UTC. No port lot started. |
| v0.2.0–v0.2.5 | **Historical axis, not PGS releases.** Notes preserved in `docs/releases/v0.2.x.md` with a warning that they are not PGS releases (see Appendix A). |

## Lot 0 — game base 0.441.0 (blocked)

Upstream v0.3.13 already moved to game 0.441.0 (commit `ef0bc217`), which changes bindings (Unity player W→X, 6th
`InventoryGuiContext` argument, gift/Pokéball offsets, Auto-Raid friend-request dialog). PGS has **0 occurrences**
of `0.441.0` in code; the supported base remains game **0.439.0**.

Lot 0 (update the game base to 0.441.0 before lots 8–10) was authorized by the owner on 2026-12-06, but execution
is **blocked at step 1: no authorized 0.441.0 input is available in any accessible source** (draft build-inputs not
listable, no local input, no public asset). Preparation is complete in `~/workspace/pgs-pgrazor-lotes/lote-0-4410/`
(PORT-PLAN, CANDIDATE-PROFILE-NOTES, DRAFT-PR, EXECUTION-STATUS). Triage measured **588 bindings** changing from
0.439.0 to 0.441.0, and the PGS `quest_card_cpp` has no upstream equivalent. No 0.441.0 compatibility is claimed
until Lot 0 is executed and validated.

## Planned lots

| Lot | Scope | Status |
| --- | --- | --- |
| 0 | Game base 0.441.0 | Authorized; blocked awaiting authorized input |
| 8 | Remainder of v0.3.12 | Planned, after Lot 0 |
| 9 | Remainder of v0.3.13 | Planned, after Lot 8 |
| 10 | v0.3.14 | Planned, after Lot 9 |
| 11 | Closure (final review, documentation, cleanup) | Planned |

Next queue after the lots (Central): #575 Nearby, #578 performance,
#320 game 0.441.0, and #576 accounts — order to be confirmed by the owner.

## Not imported (recorded decisions)

- **Upstream LiveShare (v0.3.10):** not imported. Upstream defaults to enabled and sends
  position/activity/catches/nickname to `live.faustusfoundry.com` after a notice; the server protocol is in a
  private upstream repository. A separate review would require explicit opt-in (default off), verified
  ownership/destination, scope, data minimization, bounded retention, delete/revoke, offline/failure behavior,
  and no transfer of real location, account ID, or token. PGS instead built its own private LiveShare backend
  (see Appendix D). Do not silently turn on sharing or claim compatibility based on the release title.
- **Upstream PR #12 (70-file package):** only the IV visual layer was ported; the rest needs its own review.
  Do not import in full (see Appendix B).
- **Upstream PR #2:** closed without merge; old, broad package. Not reapplied (see Appendix B).

## Integration gates

Before any merge: all source checks, native host model and leaf syntax, gift batch and transport fixtures, Android
compile, and branding/reference inventory. Check for unwanted legacy branding or new network endpoints. Device
validation (login, individual features, Root) is a separate gate and is not replaced by CI. Do not mark "Validar"
before the actual signed delivery and the applicable gates.
