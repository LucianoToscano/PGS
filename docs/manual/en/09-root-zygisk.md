# 09 — Root and Zygisk

- **Owner:** Luciano Toscano
- **Last reviewed:** 2026-12-06
- **Source(s):** `docs/ROOTED.md`; `pgs/root-installer/README.md`; `website/src/content.en.js` and `website/src/content.pt-BR.js` (FAQ)
- **Public reference version:** {{PGS_PUBLIC_VERSION}} · **Base game:** {{GAME_VERSION}}

## Status: PGS Root is not released

**PGS Root is not released.** The site guide classifies it as "PGS Root (not released)", and the installer README (`pgs/root-installer/README.md`) opens with "root module not yet released" and describes the directory as historical code of the experimental installer. Do not treat the Root installer or module as a public release, and do not claim a launch.

> **Open divergence (not resolved in this section):** `docs/ROOTED.md` states that v0.0.6 publishes `PGS-Root.apk`, `PGS-Root-module.zip`, and `root-build-info.json`, and the site FAQ states that v0.0.19 includes the Root assets with a build receipt and checksums. Those statements conflict with the "not released" status in the installer README and the site guide. Until the owner decides, the status is **not released**.

The rest of this section describes the Root product **as documented in the sources**, not as availability.

## What PGS Root is

PGS Root is a separate installer (`dev.pgs.root`) for the official, Niantic-signed Pokémon GO app. It carries a Zygisk module and installs it through Magisk 27+, KernelSU, or APatch. KernelSU and APatch also need a Zygisk provider. The patched `PGS.apk` remains the non-root build. Rooted and non-rooted builds are maintained together on main and produced by the authorized PGS AUTO BUILD candidate workflow. Rooted support remains **experimental**: native hook installation can still fail on some Samsung devices. Installing the module does not modify the game's APK or its signing certificate.

If the overlay works but native features stay unavailable, check `native-bootstrap-pending` and `native-runtime-health` in the Run log. The loader tries already-loaded system libraries when the default Android loader symbol is unavailable; it never loads a second game runtime. A symbol-unavailable or namespace-open-null reason needs a device-specific log. If bootstrap succeeds but `native-runtime-start` reports `scheduler-install` / `invoke-hook` with `invokeRc=-1`, native gameplay did not start; Re-check in the installer only reads status and does not retry those hooks. If Shundo Sniper reports an account wait, open Switch account for details; an unfinished account restoration keeps automation paused until the game restarts and verifies the account.

## Installation

1. Install `PGS-Root.apk` and open it.
2. Check status and grant the installer root access in your root manager.
3. Confirm that the official game version matches the version displayed by the installer.
4. Tap Install, review the result, and reboot when prompted.
5. Open Pokémon GO. The PGS panel appears when the module starts successfully.

To turn it off, disable the `pgs` module in your root manager and reboot. Uninstalling the installer APK alone does **not** uninstall the module. For manual installation, install `PGS-Root-module.zip` through your root manager's module installer and reboot. Use the official game version supported by that release. You can also install `PGS-Root.apk` for status checks and automatic account-switch restarts; you do not need to install the module again through the APK. Without the installer APK, account switches require manually closing and reopening the game. `PGS.apk` is the separate non-root patched game, not the Root companion APK. The runtime requires the exact packaged game version and official signing certificate. A newer game is not automatically accepted just because Java bridge names still match: native gameplay also depends on the supported game build. Root status and Zygisk configuration do not by themselves prove injection succeeded; the in-game Run log records startup.

## What the installer does

- Shows device status honestly: root access, root manager (Magisk 27+, KernelSU, APatch), Zygisk provider, the installed PGS module, and the official Pokémon GO install (version + signature).
- Installs the bundled module on an explicit **Install** tap, through the detected manager: Magisk `magisk --install-module <zip>`; KernelSU `<ksud|/system/xbin/dusk|/data/adb/ksud> module install <zip>`; APatch `<apd> module install <zip>`.
- Surfaces the full command output in an on-screen log and reports clear errors. Offers **PGS: On / Off** and an always-available **Reboot** button. Pending module changes show **Reboot to activate**, including after reopening the installer. Nothing reboots automatically. All root work runs off the main thread with a bounded process wait; a timed-out root-manager command may continue in the background; detection is read-only.

## PGS: On / Off

A module built with the launch-time switch carries an empty `pgs/toggle-v1` capability marker; the installer uses that marker to tell a toggle-aware module from an older one. Once such a module is installed, PGS can be turned **On** or **Off** without reinstalling or disabling the module in the root manager:

- **Off** is a *soft* switch: the installer creates an empty `pgs/injection-off` flag in the live module. At the game's next cold start the Zygisk loader sees the flag and declines to inject, while the module itself stays enabled. **On** removes the flag so the next launch injects again.
- Because the flag is read once per process start, flipping it only takes effect on the game's next launch. The installer therefore **force-stops the game** when you change the switch; **no reboot** is required to turn PGS On or Off. (A one-time reboot is still needed the first time you install or update the loader itself, as with any Zygisk module.) **Reboot** is always offered when root access is available — first install, a loader update, or enabling Zygisk. While a freshly installed or updated module is staged but not yet active, the status shows a pending-activation label until you reboot once.

The module never ships in the Off state — a fresh install defaults to On. When you **update** a module that is currently Off, the module's `customize.sh` carries your Off choice forward from the live module into the update; if it cannot preserve that choice it **aborts the install** rather than silently turning PGS back On. This holds both for updates installed straight through the root manager and for updates installed by this APK. Staging directories are wiped and re-extracted by the manager before `customize.sh` runs, so the live module is the single source of truth for the switch.

## Build

Use the SDK, JDK, pinned NDKs, and signing environment described in section 06 (Build). From the repository root: `py -3.12 -B pgs/rooted.py pgs/input/game.apkm --download --output dist/release`. `--skip-build` reuses the existing DEX only after validating its source fingerprints. `--module-only` produces the module ZIP for development without the installer. The source APK/APKM must have the trusted game certificate; bridge validation runs before packaging.

Each run lives in `pgs/build/rooted/<run>/` and records module, payload, DEX, installer hashes, supported game version, and architectures in `report.json`. Release output contains `PGS-Root.apk`, `PGS-Root-module.zip`, `root-build-info.json`, and checksum entries for both Root downloads in `SHA256SUMS.txt`. PGS AUTO BUILD verifies both variants and can retain authorized candidate files in a private draft. Publication remains a separately authorized step. `cleanup.ps1 -RootedOnly` previews rooted cleanup; add `-Apply` to execute it. Packaging invokes this cleanup after completing its report. Copied `input-*.apk` files are expendable once a complete module has been verified. The latest three run folders and `pinnedRootedRuns` entries in local `build-retention.json` protect module/installer outputs. Keep the deployed candidate and a tested rollback pinned. Cleanup preserves reports, original inputs, source, and keys, and writes a receipt under `build/cleanup/`.

`rooted_installer.py` exposes `build_installer(module_zip, target, version, folder) -> Path` (signed installer APK), using the project's offline SDK/JDK tooling and the same key as the patched APK; `rooted.package()` builds this installer after assembling the module and records both hashes in its report. For a standalone build from an existing run: `py -3.12 -X utf8 pgs/rooted_installer.py pgs/build/rooted/<run>/report.json`. `InstallerConfig.java` is **generated per build** by `rooted_installer.build_installer` (game target, PGS version, module asset name, and the trusted Niantic certificate digest reused from `nonroot.NIANTIC_CERT_SHA256`) and is not checked in, the same way `build.py` generates `BuildVersion.java`.

## Startup and native binding

The Zygisk loader selects only the game's main process, reads the DEX and payload before specialization, then starts the Java runtime as the game UID. The runtime verifies the game target, installs the Java bridges, and calls the shared PGS startup. A partial bridge installation remains inactive and forwards original calls. On MuMu, ART hooks use the process's real x86_64 ABI, determined from `/proc/self/exe`. Gameplay uses the translated ARM64 core. Rooted native loading waits for Unity's render message so the game can establish its translated library namespace first.

The native bootstrap first retains its existing `dlopen(..., RTLD_NOLOAD)` lookup. If Android namespace separation prevents that lookup, it discovers an exact, unique loaded image and uses Android's loader with that image's namespace. It retains `RTLD_NOLOAD`, never force-loads another IL2CPP runtime, and leaves unsupported loaders unavailable. The mechanism follows the caller-address namespace selection in Android's dynamic linker and libdl. Native startup is confirmed by `native-bootstrap-ready` followed by `native-scheduler-ready`. These markers establish binding and scheduler startup; feature behavior still requires gameplay checks. Shared changes also require a patched APK device regression check before a public release. The standalone native checks can be reproduced against a reviewed core with `py -3.12 -B pgs/native_harness.py runtime_bootstrap runtime_bootstrap_namespace --serial DEVICE_SERIAL --adb PATH_TO_ADB`; these harnesses do not operate the game, and their receipts record the actual library hash and test output.

### ARM64 hook chaining

The unreleased Root loader payload fixes a startup crash observed with Vector on an Android 17 OnePlus 15. PGS's private ART engine can install a 12-byte ADRP/ADD/BR jump before Vector installs its 16-byte LDR/BR/address jump on the same function. A backup returning to the original function at byte 12 then executes Vector's address literal. The ART build now relocates at least 16 bytes on ARM64, so that backup resumes beyond the later patch. The pinned vendor sources and the gameplay hook engine are unchanged. This corrects the observed overwrite sequence; it does not establish compatibility with every hook engine, patch width, module order, or device.

After building ART with `art_build.py`, enable the standalone regression in the generated ARM64 CMake directory (`cmake -S pgs/art -B pgs/build/art/RUN/arm64-v8a/cmake -DPGS_ART_CHAIN_TEST=ON`, build the `pgs_art_chain_test` target, push it to `/data/local/tmp/` and run it; replace `RUN` with the completed build's directory). The fixture installs the production ART Dobby hook on its own function, then replaces that entry with a 16-byte absolute jump that chains through the first hook. It checks the original backup and both replacements. It runs in a separate process, needs no root, and is excluded from the payload. Disabling only the relocation correction in a separate control build reproduces SIGILL on the tested phone. Both ART ABIs compile; live startup validation covers the OnePlus ARM64 configuration, not MuMu or non-root gameplay.

## Rooted UI

Run log opens inside the game and saves the current log segment to the game's external files folder. **Save log + settings (.zip)** includes that log and a single-line `settings.json` snapshot of feature preferences; plain-text export is also available. The settings snapshot excludes login tokens, account data, and saved locations. Logs include hook failure reasons, account and VGP+ readiness, native execution health, phone details, and passive root indicators. Hidden root may not be detected; the session also identifies the rooted runtime explicitly.

Settings backup also uses the external files folder, at `PGS-settings.json`; copy the file elsewhere before uninstalling the game. Import reads the same path and asks before replacing settings. Account switches are queued durably and applied before Unity starts in the next process. The installer provides a foreground restart helper so it can reopen the game after the old process exits. Module-only installs without the installer require manually closing and reopening the game. The helper accepts only requests whose calling package is the official game and performs no root or account-data operations. The game's official APK does not need PGS activities added to its manifest. The pinned Zygisk API is v5, whose upstream compatibility table requires Magisk 27 or newer. Older Magisk versions are rejected by the installer. KernelSU/APatch require a provider supporting API v5.

## Limitations

- Root remains experimental; native hook installation can still fail on some Samsung devices.
- **Zygisk status is best-effort.** For Magisk it reads `magisk --sqlite`; for KernelSU/APatch it looks for the `zygisksu`/`rezygisk` provider module. When neither can be read it reports "Unknown" rather than guessing. Zygisk being off is not blocked at install time — the module installs, but PGS will not load until Zygisk is active.
- **Install is gated only on root + a supported manager.** A mismatched game version, an untrusted game signature, or a missing game are reported as warnings, not blockers: the version/signature gate is enforced at runtime by `RootedRuntime`, and the module can be installed before the game.
- Installer build and install/reboot were exercised on MuMu instance 1 with KernelSU and Zygisk Next; On/Off, old-module gating, pending reboot after reopening the installer, and Off surviving an update/reboot were exercised on rooted MuMu instance 2 with KernelSU and Zygisk Next. Magisk/APatch device installation and physical rooted phones remain unverified. See the internal receipt for candidate hashes and gameplay evidence.
