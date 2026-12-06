# 07 — Base game

- **Owner:** Luciano Toscano
- **Last reviewed:** 2026-12-06
- **Source(s):** `docs/GAME_UPDATES.md`; `docs/PGS_VERSION_MONITOR.md`; `pgs/native/schema/game/current.json`; issue #237; Lot 0 (`~/workspace/pgs-pgrazor-lotes/lote-0-4410.md`, outside the repo)
- **Public reference version:** {{PGS_PUBLIC_VERSION}}

## Supported version

| Item | Value |
|---|---|
| Supported base game | **Pokémon GO 0.439.0** (ARM64) |
| Original game version code | `2026111602` |
| Game profile | `pgs/native/schema/game/0.439.0.json` |
| Selected profile | `pgs/native/schema/game/current.json` → `0.439.0.json` |
| Input SHA-256 pinned in the profile | `c6d3c04c38ca2f2446957633b4fee8c93dcc9cebdbbaddc9cb9651722ef8f54f` |

Only 0.439.0 is supported. A newer game is **not** automatically accepted just because Java bridge names still match: native gameplay also depends on the supported game build.

> **Do not update the game on your main device to a version newer than the supported one.** Wait for a PGS release that declares the new base game.

## How the profile works

The version-specific native binding values live in `pgs/native/schema/game/0.439.0.json`; `current.json` selects the profile. Update that profile, then regenerate. **Do not hand-edit** generated headers or the derived `routes.json` and `gifts.json` files.

The profile contains input identity, method RVAs, field offsets, obfuscated names, and checked code fingerprints. Entries are grouped by their consuming module and include a purpose. Shared fingerprints and GC implementation offsets have aliases or derived views so their consumers can share one definition. An alias means the same binding, not merely two methods that happen to have identical bytes today.

Runtime behavior, stable metadata lookup signatures, ABI declarations, instruction decoders, and feature policies stay in C++/Java. A changed signature or behavior can still require implementation changes. **Updating addresses alone does not prove compatibility.** These tools do not publish, update secrets, install, or run gameplay.

## How to update the base game (GAME_UPDATES flow)

Run from the repository root with Python 3.12:

```powershell
python -B tools/game_update.py verify-input path/to/game.apkm
python -B tools/game_update.py compare --old old-signatures.json --new new-signatures.json --output .artifacts/game-update/report.json
python -B tools/game_update.py generate
python -B tools/game_update.py generate --check
python -B tools/game_update.py audit
python -B tools/check.py
```

1. **verify-input:** compares the complete file hash with the approved profile. It does not infer a version from the filename or certify gameplay behavior. Keep the original input unpublished in the existing draft-release asset workflow.
2. **compare:** compares old/new extracted signature snapshots. The existing extraction format has a `methods` array; each method needs `module`, `owner`, `name`, `return`, `params` (ordered type names), `argc`, `flags`, and `rva`. Metadata extraction is still a separate research step; this command does not extract signatures directly from an APK. Only exact module/owner/name plus complete signature matches become candidates. Duplicates, unknown signatures, missing names, and signature changes require review. A matching signature is not proof that a method's behavior or machine code is unchanged. Reports never authorize replacement RVAs automatically, and their exit status indicates report generation, not compatibility approval.
3. **generate:** validates the full profile before writing six outputs: the shared `game_bindings.h`, the Quick Catch wait header, and the Routes/gifts JSON and headers. Native builds and device-free CI reject stale generated files.
4. **audit:** the address audit catches inline numeric candidates in the current ARM64 address range; it is a regression guard, not a complete C++ parser or proof that every future binding is covered.
5. **check:** `tools/check.py` runs the repository gate.

## New-version checklist

1. Preserve the original input and tested rollback. Inspect the new package's manifest, signing certificate, native libraries, and metadata.
2. Extract old/new signatures and produce the comparison report. Review renamed types, ABI changes, field layouts, exports, interior patch sites, and fingerprints.
3. Copy the previous profile to a new version file. Update verified bindings, input/library/metadata hashes, and version identity; select it in `current.json`. Review changed method signatures and behavior in the consuming source. Stable metadata names are resolved and validated at runtime; this does not eliminate the need to review changes to those contracts.
4. Generate headers and run checks. Update golden parity tests only after reviewing the intended binding changes. Build both native ABIs and run relevant fixtures.
5. Package and verify on MuMu, then test affected gameplay. Record unavailable scenarios rather than treating metadata matches as successful gameplay tests.
6. Update the private input asset/secret per section 06 (Build), retain deployed and rollback builds, and use the normal release workflow when authorized.

Editing bindings: an entry uses a stable key, a kind, a value, and a purpose — for example, `player_id_rva` (`rva`, `0x92cb930ULL`, `PlayerService.get_PlayerId method address`). Numeric strings preserve C/C++ literal widths and permit readable hexadecimal offsets. Fingerprints use byte/word arrays or hex strings. `alias` entries refer to `module.key`; `view` entries derive a bounded byte prefix or little-endian word array from a shared byte fingerprint. Cycles, missing references, invalid values, and conflicting generated names are rejected.

Keep keys stable when the game's obfuscated names change. Change the `value`, not the key used by feature code. Search for the generated `PGS_GAME_...` symbol to find its consumers. When adding a binding, add a descriptive entry and reference its generated symbol in source; keep timers, distances, and user settings out of the profile. Do not mechanically alias unrelated methods just because their current addresses or prefixes match.

Next work recorded in the source: replace the one-off metadata extractor and add a preparation command that ties input inspection, extraction, and targeted fixture selection together.

## Daily monitor of official versions

The PGS monitor queries **only the public APKMirror metadata catalog**, once a day (**12:23 UTC**). It does not download APKs, does not change the game, does not trigger builds, and does not publish releases.

- The approved reference version is read from `pgs/native/schema/game/current.json` by `tools/game_update.py`. On 27/11/2026, the base is **0.439.0**. This keeps the monitor from going idle when no GitHub variable is configured.
- Optionally, the repository variable `PGS_GAME_REVIEWED_VERSION` can raise the reference, but not lower it below the versioned profile. The variable does not approve a technical update or change the APK.
- If the catalog shows a newer stable version than the reference, the `PGS AUTO UPDATE - Version monitor` workflow creates an issue titled `PGS ALERTA: Pokemon GO X.Y.Z`, assigned to the repository owner. Before creating it, it searches open and closed issues to avoid duplicate alerts per version. The notification job has serialized concurrency.
- The alert means **only** that a version appeared in the public catalog; it does not prove universal availability, compatibility with current offsets/hooks, or operation on a device.

Tests and operation: the code is `tools/pgs_version_monitor.py`. Local tests need no network:

```bash
python -B tools/pgs_version_monitor.py --self-test
python -B -m unittest tools/test_pgs_version_monitor.py -v
```

They also run via `tools/check.py` in CI. The workflow runs offline tests on PRs and, on schedules or manual runs, performs the public query and creates an issue only when needed. To query manually, open **GitHub → Actions → PGS AUTO UPDATE - Version monitor → Run workflow**. No signing secret is needed. The query result appears in the run summary. A catalog access failure must produce a **visible error**, not be read as an absence of new versions. The monitor must not bypass service blocks or perform downloads.

## Status of 0.441.0 — being ported, NOT supported

- **0.441.0 is not compatible with PGS.** There are zero occurrences of `0.441.0` in repository files (verified in Lot 0); issue **#237** is the only record, and it lives outside the `.md` files.
- Upstream jpitty03/PGRazor v0.3.13 already updated to 0.441.0 (commit `ef0bc217`). That commit changes bindings: the Unity player moves from W to X, `InventoryGuiContext` gains a 6th argument, gift/Pokeball offsets change, and the friend-request dialog appears in Auto-Raid.
- **Lot 0 (port 0.439.0 → 0.441.0): blocked at step 1, awaiting authorized input.** Updating the base to 0.441.0 was authorized on 2026-12-06, but no authorized 0.441.0 input is available in any accessible source (the `build-inputs` draft is not listable, there is no local input and no public asset). Preparation is complete in `~/workspace/pgs-pgrazor-lotes/lote-0-4410/` (port plan, candidate profile notes, draft PR, execution status); 588 bindings change from 0.439.0 to 0.441.0.
- Until Lot 0 is complete and a release declares the new base game, **0.439.0 remains the only supported version**. Do not update the game on your main device.
