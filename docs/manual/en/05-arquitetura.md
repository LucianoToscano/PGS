# 05 — Architecture

- **Owner:** Luciano Toscano
- **Last reviewed:** 2026-12-06
- **Source(s):** `docs/ARCHITECTURE.md` (base `55b43b91`); `pgs/native/README.md`; `docs/PGS_NATIVE_TESTING.md`
- **Public reference version:** {{PGS_PUBLIC_VERSION}} · **Base game:** {{GAME_VERSION}}

## The three layers

1. **Java controls** (`pgs/src/dev/pgs`): settings, menu, overlays, lifecycle, location state, and notifications.
2. **Compiled Java/ART bridges:** game lifecycle, permission, and location integration. `NativeRuntimeTransport` exchanges typed settings and events with native feature 52.
3. **C++ runtime:** native manager 70 drives native hosts 60–71 and catch-wait 58 on the verified Unity thread. Native metadata, observers, and short foreground/map leases gate gameplay operations.

Normal production packaging includes **no** Frida runtime or PGS JavaScript assets. Explicit `--research-runtime` builds retain the embedded agent and the dependencies of the supported survey, scene, interaction, and camera probes. Research scripts stay outside the production runtime.

`nonroot.py` injects the controls and runtime into a user-supplied original game package. `release_apk.py` assembles the supported ARM64 package set into a single signed APK. Game files are **inputs, not repository source**. Device monitoring and historical investigations are maintained outside the repository.

## Compatibility boundaries

- Preserve internal Java package names, serialized property names, signing identity, and asset paths unless implementing an explicit migration.
- Native fields, methods, byte signatures, and enums are **version-specific**. Missing contracts disable features rather than authorizing unknown writes.
- Preserve the 1,500 ms native startup grace and runtime exception propagation behavior. Earlier native failures require further device investigation; neither policy proves universal crash safety.
- Auto-transfer uses the exact caught ID and the existing inventory entry. Unknown classification, favorites, eggs, and protected categories are kept. Size protection uses `PokemonCharacterSize(IGameMasterData)` and the validated `Xxs`/`Xxl` enum constants.
- VGP issues **one request at a time** under foreground/backend leases, including while other game screens are open. It excludes the active manual encounter. It does not forge catch/spin responses. Unknown outcomes pause work instead of blindly retrying.
- Item cleanup uses configured inventory caps and pauses failed item requests. VGP waits for cleanup before selecting another target, with a bounded wait.
- UI markers are normalized projections of the active world target, not game-owned render objects. Camera/layout differences need device checks.

## Local data

Game inputs, generated APKs, credentials, device logs, coordinates, handoffs, and private investigation material must stay ignored or outside the checkout. Logs can contain personal location/account information; sanitize excerpts before sharing issues.

## Compiled runtime and research lifecycle

Production startup loads the compiled core and ART libraries, prepares the Java bridges and typed transport, and arms native gameplay. The rewritten render bridge supplies an attached Unity-thread boundary. The manager configures each host and publishes readiness/error telemetry; callbacks retain native owner, lease, and GC-root checks. Build audits reject Frida and JavaScript assets in production packages.

Native schema generators consume neutral JSON declarations rather than retired gameplay scripts. Preserve schema checks when updating game metadata: a successful mock or build does **not** establish compatibility with a new game binary.

`runtime/bundles.json` and `script_bundle.py` compose the retained probe dependencies deterministically. Research uses its pinned Frida bridge and Gadget provisioning; those dependencies must remain available while the probes use them. Production receipts and research bundle receipts describe separate selections.

Research location delivery retains its main-thread initialization and owned cleanup. Production uses compiled Java lifecycle dispatch and ART getters. Permission gates affect game-facing queries; actual Android grants remain unchanged. ART hook publication and GC-root ownership require their dedicated native fixtures and device checks.

Keep `Control` public static methods stable when extracting implementation classes: compiled transport and research callers share that API. Persisted keys, settings/state paths, signing identity, and runtime asset paths require deliberate migrations.

## Transport and routes

- **Typed transport 52:** exchanges settings/commands and outcomes between Java and native; manager 70 supplies Unity-thread pulses. Revocation cancels pending commands without replay.
- **In-game Routes:** `GameRoutesController` owns discovery selection, bounded runs, and movement ownership. `GameRoutesDialog` is the quick-menu entry. This is separate from GPX and PokéStop Autowalk: each native Route has its own start, progress, and reward lifecycle. A movement endpoint alone does not count as completion.
- Native Routes host 60 composes validated service capture, rooted Route definitions, discovery, one-shot commands, result observers, and tracking. Unknown/stale state, game pauses, backgrounding, and manual movement stop automation. Reward completion is latched from the matching server-response callback, because the game clears its current Route before polling can observe the reward flag. Only reward and rating screens opened by that automation are dismissed; no rating is submitted.
- Route tracking also queries Unity's OS location-service availability. While a fresh synthetic-location lease is active, only this nested Route tracking query recognizes the synthetic provider. Android grants are unchanged; network, breadcrumb freshness, and path checks remain active.

## Java ownership

- `VgpController`: runtime guard/status/marker state and notification dispatch. `Control` retains the public bridge methods and persisted preferences. Cooldown reads occur before the VGP lock; persistence and event logging occur after it. `CatchOutcomeController` owns toast tokens under its lock and toast instances on the main thread, with a second permission check before display.
- Settings setters capture a snapshot under `Control`'s state lock and submit it to `SettingsWriter`. A single drain serializes and writes snapshots off the caller thread, coalescing queued changes. Export/import flush pending writes before accessing that file; a failed flush aborts a reload. Backgrounding allows a bounded one-second flush. Abrupt process death can still lose an unflushed latest change; ordinary toggle writes no longer block the UI on disk I/O.
- `SettingsPanel`: settings widgets, named section construction/refresh methods, theme/inset handling, and item-dialog polling. A small host interface delegates overlay and navigation actions back to `Pad`. `Pad`: attachment, joystick, launcher, and gameplay overlays, and closes the settings owner on detach. `SettingsUi`: the shared palette and styling in one place.
- The map owns projection, gestures, routes, and selection. `MapTileSource`: bounded worker, viewport generation, retries, and UI delivery; `MapTileCache`: memory/disk bounds and tile validation; `MapPoiLayer`: markers, hit testing, and detail-dialog refresh. Closing the map closes both sources and suppresses stale callbacks. Tile cache code has no `Control` dependency.

## Accounts

Account namespaces are captured once at process startup. The first profile uses existing files in place; later profiles use `pgs-accounts-v1/profiles/<UUID>` and suffixed SharedPreferences. Location, cooldown, settings, saved places, overlay positions, map/feed preferences, and GPX routes are scoped. LivePokeMap's encrypted service login stays global. Only a SHA-256 of the game's own PlayerService identity binds a profile; the display label can contain the trainer name. No game passwords or provider tokens are copied into the profile store.

Switching pauses automation and movement, flushes outgoing writes, records a pending target, then calls the game's logout wrapper. A successful logout Future plus disconnected state, or confirmed cleared live provider and cached login selection after the wrapper returns, permits target selection. An unexported activity in `:pgs_restart` verifies and terminates the outgoing main process before reopening the launcher. This prevents stale callbacks from writing into another account's namespace. The incoming process supplies its staged stationary location for login; gameplay automation stays gated until PlayerService identity matches. A mismatched login selects the actual identity's profile and restarts again.

## Verification map

`python -B tools/check.py` is the device-free gate used by CI.

| Tests | Runner |
|---|---|
| Motion, routes, ABI, projection, location state, camera steering/heading | `build.py --test-only` |
| Control policy, catch outcomes, settings export/import/reload, cooldown | `test/test_control_java.py` |
| Ordered settings writer, coalescing, and failure recovery | `test/test_settings_writer_java.py` |
| Feed parsing/filtering and settings backup rules | `test/test_live_feed_java.py` |
| GPX parsing, validation, round-trips, and saved route storage | `test/test_gpx_java.py` |
| Manifest, packaging, release assembly, private input, script bundles | Remaining `test/test_*.py` files |
| Runtime behavior and bridge fixtures | Every `test/*-test.cjs` file |
| Android compilation and saved-place validation | Full `build.py` (also run by CI) |

Python and Node tests are discovered by naming convention, not an allowlist. The gate syntax-checks individual runtime sources and composed bundles. Native offsets, Android rendering, actual game lifecycle, and server behavior still require focused device verification.

## What is not here

The native migration diary (lots 4–8, dated observations from October 2026) was **not** copied into this section. It is execution history and belongs in **Appendix C**. The current state of the native pilot (`libpgs-core.so`, pinned Dobby, `pgs_native_api` v2 with `query_feature`) is summarized above; device-validation detail lives in Appendix C.
