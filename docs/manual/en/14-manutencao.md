# 14 — Maintenance

- **Owner:** Luciano Toscano
- **Last review:** 2026-12-06
- **Source(s):** `docs/MAINTAINABILITY.md`, `docs/ARCHITECTURE.md`, `docs/BUILDING.md`, `docs/PGS_NATIVE_TESTING.md`, `CONTRIBUTING.md`

## Status of the review

The maintainability review (`docs/MAINTAINABILITY.md`) was done after v0.1.2, in October 2026: two reviews covered
Java/UI and runtime/build tooling, the coordinator verified the findings and implemented the first cleanup. It is a
**structural** review, not a security audit or proof of native runtime compatibility.

**Read the original with care:** its dated part describes earlier work (JavaScript factories,
`runtime/location.js`, `bundles.json`), not the current production architecture. After the compiled production
cutover, native hosts and compiled Java/ART bridges replace the production JavaScript factories. See
`docs/ARCHITECTURE.md` and `docs/BUILDING.md` for current ownership and build selection. Neutral JSON metadata
declarations feed native schema generators, so production generation does not depend on retired JavaScript.

## Where each change belongs

| Change | Where it belongs |
| --- | --- |
| Feature-specific native behavior | Its factory (berries, buddy, gifts, incubation, spawn, items, battles, Rocket/minigame, VGP) |
| Version-specific resolution, shared lifecycle, tick ordering, ownership registries | Centralized, until there is a clear independent boundary |
| Feature state / state machines | Separate factories per feature; metadata validation and Unity scheduling stay in `quick-close` |
| Map rendering and retrieval | Tile source/cache and POI layer, separate from route editing, gestures, and selected destination |
| Menu ownership | `Pad` keeps window/overlay/joystick lifecycle; `SettingsPanel` owns section builders and dialogs; `SettingsUi` shares styling |
| Settings persistence | Ordered, coalesced background writes; explicit flush for backup/import and reload; failed reload keeps live settings |
| Packaging evidence | Exact composed script hash and each source hash in the build receipt |

## Boundaries that do not move without review

- **`Control` bridge signatures and saved setting keys** stay stable when moving code into smaller classes.
- **`LiveFeedDialog`** remains a large UI orchestrator with existing client/data/filter boundaries. Split it
  when a concrete feature change benefits from a smaller UI owner; line count alone is not a reason to rewrite
  it.
- A few fixtures still slice unmoved presentation, IV, or bridge code. Replace those fixtures with direct APIs
  before extracting those regions.

## Hygiene

- **Local inputs** (game inputs, APK outputs, research captures, worker reports) are ignored, not source
  clutter. Preserve unique evidence and original inputs. Generated-artifact cleanup belongs to `cleanup.ps1`
  and its retention pins; deleting old directories by age is not a maintenance strategy.
- **Source archives require** tracked source or the explicit audited `--include-working-tree` allowlist;
  ignored inputs, credentials, and diagnostic evidence stay excluded.
- **Local SDK defaults and CI SDK pins differ.** Reproduce CI with its documented environment variables before
  attributing build differences to a refactor.
- **`diagnostics/` contains shipped functionality**, not just disposable research scripts. Renaming it is
  lower priority than separating responsibilities and would require packaging/reference updates.
- **Do not combine** a module move, a formatting rewrite, and a gameplay change in the same patch. Follow-up
  changes should state their boundary, preserved contracts, automated checks, and device observations.

## Runtime constraints

- Native signatures and offsets are tied to the supported game build (0.439.0). Missing metadata must keep
  disabling the affected feature. Mock tests cannot verify those contracts against a new game binary.
- Preserve the **1,500 ms** startup grace and GPS main-thread installation. Do not replace guarded native
  lifecycle dispatchers with virtual Java hooks that previously crashed on ART.
- Frida scripts and bundle composition remain only for explicitly selected research probes.

## Independent review before commit

The original cleanup went through two read-only reviews covering the full staged native/runtime/build and
Java/UI/persistence changes; neither found a remaining behavioral regression. The coordinator verified their
observations against the original code and revision.

Validation for that pass: `tools/check.py` with 73 Python tests, 28 Node suites, Java policy checks, and syntax
checks — in the working tree and in a separately extracted Git-visible source archive. Android UI rendering and
native game contracts still require device observations; static reviews and mocked tests do not replace them.

## Device regression (recorded lesson)

Initial user testing found VGP, Quick Catch dismissal, catching berries, transfer, and spin unavailable together.
The native extraction had left `vgpField` private to the promise module while the combined installer still
referenced it. Individual factory tests and byte/hash checks did not exercise that integration boundary. The helper
is now exported and wired explicitly; `feature-install-test.cjs` runs the complete composed installer with real
factories, checks every injected dependency, and requires metadata readiness. Device follow-up confirmed the
original error (`ReferenceError: vgpField is not defined`) and, after the fix, metadata, VGP, berry/impact, and
Quick Ball readiness. That is user acceptance feedback, not an exhaustive automated gameplay test.

## Native tests

- **Linux CI (no device):** the `native-regressions` job discovers Python host wrappers
  (`pgs/test/test_*_native.py`); the `native-host-fixtures` job runs `pgs/native_host_harness.py` and
  compiles/runs 17 reviewed standalone C++ fixtures (policy, ranking, diagnostics, controllers). It needs only
  a Linux C++17 compiler; assertions stay enabled. Failure or timeout is a CI failure.
- The allowlist does **not** claim every other C++ file requires a device. Remaining fixtures must be
  classified by dependencies, linking strategy, and runtime before promotion to host CI. Do not blindly invoke
  all C++ files.
- **Optional Android/NDK harness:** `python -B pgs/native_harness.py TEST_STEM --abi arm64-v8a` compiles
  selected Android fixtures with the configured NDK; it does not execute them. Only with an explicitly
  supplied `--serial DEVICE_SERIAL` does it push and run against a reviewed matching native library on that
  authorized device. Never make a physical device or signing secret a requirement of routine source CI.
- A host test uses simulated state and does not establish Android ABI, live game, or physical device
  compatibility.
