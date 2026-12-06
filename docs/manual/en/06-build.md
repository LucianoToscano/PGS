# 06 — Build

- **Owner:** Luciano Toscano
- **Last reviewed:** 2026-12-06
- **Source(s):** `docs/BUILDING.md` (full guide); `docs/en/BUILDING.md` and `docs/pt-BR/BUILDING.md` (short guide with baseline table); `docs/PGS_AUTO_BUILD.md` (permanent workflow)
- **Version rule:** no value in this section is written by hand. The baseline table uses placeholders, resolved at generation time from `pgs/VERSION` and the game profile.

## Published baseline

| Field | Value |
|---|---|
| PGS | **{{PGS_PUBLIC_VERSION}}** (published) |
| Base game | Pokémon GO `{{GAME_VERSION}}` (ARM64) |
| Installed app name | **Pokémon GO** |
| Android package | `com.nianticlabs.pokemongo` |
| Android `versionCode` | `{{PUBLIC_VERSION_CODE}}` |
| Signing certificate SHA-256 | `{{SIGNING_CERT_SHA256}}` |
| Distribution APK | `PGS.apk` |
| Release asset name | `PGS.v{{PGS_PUBLIC_VERSION}}.apk` |
| APK SHA-256 | `{{PUBLIC_APK_SHA256}}` |

**Published release:** `https://github.com/LucianoToscano/PGS/releases/tag/v{{PGS_PUBLIC_VERSION}}` **Permanent candidate workflow:** PGS AUTO BUILD (`pgs-build.yml`) · request contract in `docs/PGS_AUTO_BUILD.md`. `release.yml` only verifies identity; per-version workflows are historical and must not be reused. Do not mistake a source ZIP or a preview APK for the complete game.


## Requirements

The APK packaging toolchain supports Windows and Linux. Install Python 3.12+, Node.js 22+, JDK 17+, and the Android SDK. The Python build scripts use the standard library only; native compilation also requires Git, CMake 4.4.4, and Ninja 1.13.2. SDK executables are selected for the host; do not rename Linux tools to `.exe` or `.bat`. Default SDK packages are `platforms;android-36.1` and `build-tools;36.1.0`. CI uses API 36 / Build Tools 36.0.0. The gameplay core requires NDK `27.3.13750724`; the ART bridge requires NDK `29.0.14206865`. Install both: they serve different compiler requirements.

## Fresh checkout setup

From the repository root, with Python 3.12 selected as `python` and `sdkmanager` on PATH (Windows):

```powershell
$env:ANDROID_SDK_ROOT = 'C:\Android\Sdk'
$env:ANDROID_HOME = $env:ANDROID_SDK_ROOT
$env:PGS_ANDROID_PLATFORM = 'android-36'
$env:PGS_BUILD_TOOLS = '36.0.0'
python -m pip install "cmake==4.4.4" "ninja==1.13.2"
sdkmanager "platforms;android-36" "build-tools;36.0.0" "ndk;27.3.13750724" "ndk;29.0.14206865"
$env:ANDROID_NDK_HOME = Join-Path $env:ANDROID_SDK_ROOT 'ndk/27.3.13750724'
$env:PGS_ART_NDK = Join-Path $env:ANDROID_SDK_ROOT 'ndk/29.0.14206865'
$env:PGS_NATIVE_DEPS = Join-Path (Get-Location) 'pgs/build/native/deps'
python -B tools/prepare_native.py --download
```

On Linux, use the equivalent exports (`ANDROID_HOME`, `ANDROID_SDK_ROOT`, `PGS_ANDROID_PLATFORM`, `PGS_BUILD_TOOLS`, `ANDROID_NDK_HOME`, `PGS_ART_NDK`, `PGS_NATIVE_DEPS`) and the same `sdkmanager` (add `sources;android-36`), followed by `python -B tools/prepare_native.py --download`. Run each command successfully before continuing. On Windows with several Python versions, use `py -3.12` in place of `python` consistently. The explicit `--download` permits fetching the pinned LSPlant, DexBuilder, parallel_hashmap, xz-embedded, and SHA-verified Dobby sources. Only the required Git submodules are initialized. Existing modified or incorrectly pinned dependency trees are rejected; setup never resets them. Keep these environment variables for subsequent builds. `PGS_NATIVE_DEPS` selects the dependency cache; `--cache PATH` is also accepted by setup and `art_build.py`. Without an override, a fresh checkout uses `pgs/build/native/deps`; existing development checkouts can reuse their verified `.artifacts/native-migration` cache. Offline prerequisite verification, without fetching or compiling: `python -B tools/prepare_native.py`, `python -B pgs/art_build.py --check`, and `python -B tools/check.py`. The first two verify dependency commits/gitlinks, source cleanliness, pinned NDK revisions, and build tools. ART builds retain their CMake objects, static archives, link maps, unstripped libraries, and provenance receipts under `pgs/build/art`; preserve those outputs and the recorded dependency sources for relinking.



## Local playable build

Supply your own unmodified, Niantic-signed ARM64 game APK/APKM/APKS. The supported input is Pokémon GO `{{GAME_VERSION}}`. Keep the original under the ignored `pgs/input/` directory. From the repository root:

```powershell
python -B pgs/nonroot.py --apk pgs/input/game.apkm
python -B pgs/release_apk.py --run pgs/build/nonroot/RUN-ID --output pgs/build/release
```

Use the run directory printed by the first command. The second command merges the library-only ARM64 configuration split, removes split-install requirements, labels the installed application Pokémon GO (the in-game menu remains PGS), aligns and signs **PGS.apk**, and writes checksums. It rejects resource/code splits rather than silently dropping them. No command installs anything on a phone. Each new single-APK candidate needs an install/launch and in-place update check on a real device. Existing split builds remain available in the run directory as a rollback option. Preserve a tested installation until the new candidate has been checked.

## Runtime selection on phones and MuMu

The default game build selects compiled production gameplay, including the standard feature hosts. It packages compiled core and ART libraries, Java controls/bridges, and rewritten DEX calls. Production asset audits reject Frida and PGS JavaScript. The game libraries remain ARM64; MuMu translates those libraries while its Android Java process runs as x86-64. Compiled Java/ART bridges own location and lifecycle integration. Typed native transport 52 exchanges settings and events, including between host and translated guest namespaces on MuMu. The verified render boundary drives native Unity scheduling and host orchestration. Stale snapshots revoke feature leases; no root daemon or external controller is required. Frida is available only through explicit `--research-runtime` selection for supported survey, scene, interaction, and camera probes. Retained research scripts, the pinned bridge, and Gadget provisioning support those builds; they are excluded from normal production APKs. Check `nonroot.py --help` for compatible research flags. The release build information records bundled native architectures separately from the game's ARM64 architecture.


## Source/tools archives

`python -B tools/source_bundle.py` archives tracked working-tree source (with `--include-working-tree`, it includes new allowlisted source under `pgs/native`, `pgs/art`, `pgs/src`, `pgs/test`, `tools/dex_bridge`, and named build modules). It fails clearly if allowlisted source would be omitted. The option does not stage or commit files; review the archive before distributing it. Both modes reject credential/generated paths and symlinks/junctions. Inputs, signing keys, device evidence, and retention history remain local.

## Signing

Local development creates an ignored `build/pgs-development.jks` key with alias `pgs` and a development password; configure a dedicated strong-password keystore for releases. Pre-release builds do not migrate previous pre-release settings or identifiers. For explicit signing, set `PGS_KEYSTORE`, `PGS_KEY_ALIAS`, `PGS_STORE_PASSWORD`, and `PGS_KEY_PASSWORD`. Passwords are passed to Android signing tools through environment variable references, not command-line values. A missing configured key or password fails the build. **Keep the same certificate across updates.** The `build.py` output named `pgs-preview.apk` is a controls preview, **not the game**. Do not publish it as a working PGS release. **Permanent signing certificate:** always use the existing PGS signing key. Never generate a replacement JKS for a distributed APK, and never expose GitHub Secrets, private keys, or passwords. The workflow uses the already configured PGS signing Secrets and validates the final certificate, unchanged package name, and increasing `versionCode`. A developer-key-signed preview must not be distributed as a working release. The next candidate after the baseline must follow the version ledger and use a `versionCode` **strictly higher** than `{{PUBLIC_VERSION_CODE}}`.


## GitHub Actions: signed candidates and publication

Use the permanent PGS AUTO BUILD workflow and its request contract. The published baseline is the table above; the next candidate must follow the version ledger and use a strictly higher `versionCode`.

- Keep `build-request.json` disabled until a new build is explicitly authorized. Submit a validated next-patch request to main with the previous verified APK digest, game profile, input authorization, and optional draft retention. An authorized manual retry on main follows the same gate.
- The workflow runs source checks, verifies the original input and existing PGS signer, builds the non-root APK, and separately validates the Root installer and module. When retention is authorized, it retains the verified candidate in an **unpublished draft**. Its workflow artifact contains verification receipts, not the playable APK.
- Verify package, versionCode, certificate, game profile, hashes, receipts, and Root module consistency. Test installation, login, in-place updates, and changed functionality on a real device. While usage remains exclusive, a technically verified candidate may be delivered through the updater for direct acceptance; E5 requires physical confirmation.
- Obtain separate approval before publication or advancing the version ledger. Publish the exact verified candidate with versioned bilingual notes, not a replacement build. Preserve the old release and reset the handled request to the disabled schema.

The existing Actions signing secrets are `PGS_KEYSTORE_BASE64`, `PGS_KEY_ALIAS`, `PGS_STORE_PASSWORD`, and `PGS_KEY_PASSWORD`. Never rotate the signing key for an ordinary update or expose secret values. The original input is resolved by its pinned digest in this repository's unpublished releases, with `PGS_INPUT_URL` as a configured fallback. The file `.github/workflows/release.yml` is an identity-only verification workflow. The older version-specific workflows (including v0.0.2) are historical and must not be reused for a new candidate. The v0.0.7 publication workflow is pinned to that exact version; a future publication requires its own approved procedure.
## Discord release announcements

Create an incoming webhook in Discord channel `1562582290536726598` under **Edit Channel → Integrations → Webhooks**. Save its URL as the repository Actions secret **DISCORD_RELEASE_WEBHOOK**. Do not commit the URL. The **Discord release announcement** workflow posts published releases (including labeled prereleases) with release notes, a GitHub link, links to the non-root APK, Root installer APK, and module ZIP when present, and the optional Ko-fi support link. It verifies the webhook's channel before sending. Drafts are not announced. Releases created with `GITHUB_TOKEN` do not trigger another release-event workflow. Without the secret, the announcement step logs a warning and sends nothing. To announce an existing release after setup, manually run **Discord release announcement** with its tag; manual runs and reruns can post another announcement, so check the channel before retrying. This posts a channel message; it does not crosspost to channel followers. To ping a release subscriber role, set the Actions variable `DISCORD_RELEASE_ROLE_ID` to its numeric ID (Discord Developer Mode → right-click the role → Copy Role ID). Only this role is allowed to ping; leave the variable unset to send without a ping.
## Installation and updates

Install the single APK with Android's package installer, or use `adb install -r PGS.apk` from a computer. Never uninstall a working PGS build just to bypass a signing error; use a build signed with its existing key. An official-store game cannot be replaced in place by a differently signed build. Local application data may be lost if you choose to uninstall it. The minimum SDK is Android 9 (API 28), but native gameplay hooks are supported only on the pinned ARM64 game build. No emulator, future-version, or all-device compatibility is implied.

## Retention and hosted input

`cleanup.ps1` removes recognized obsolete generated APK files after packaging and preserves diagnostic records, keys, inputs, and runtime dependencies. Copy `build-retention.example.json` to the ignored `build-retention.json` on a new checkout; packaging also initializes it if missing and pins the first completed candidate (not a tested rollback). Pin deployed builds and a tested rollback before replacing them. Never commit device-specific retention history. The permanent workflow searches unpublished releases for the exact uploaded input SHA-256, as pinned by the game profile, and can use the explicitly configured `PGS_INPUT_URL` fallback; it rejects multiple matching draft assets and verifies downloaded bytes through `tools/private_input.py` and a checksum check. Keep the original game package in the unpublished `build-inputs` draft; do not publish it or transfer it to another repository. For a game update, verify the new original package and update the game profile and compatibility bindings together before authorizing a candidate. Never expose signing keys or private input files in source CI or release assets.
## Game-version updates

See section 07 (Base game) and `docs/GAME_UPDATES.md`: version profile, generated binding checks, and the old/new signature comparison workflow.
## Conflicts resolved and open

- **Resolved (merge):** the three BUILDING versions diverged — `docs/BUILDING.md` (full, no baseline table) vs. `docs/en/BUILDING.md` and `docs/pt-BR/BUILDING.md` (short, with baseline table). This section merges both: the full content of `docs/BUILDING.md` plus the baseline table from the short guides. - **Resolved (merge):** the short guides carried hardcoded values (version, certificate, hashes). The table now uses placeholders resolved at generation time, per the manual's single-source-of-version rule (§0). - **Open:** the distinction between the original game's `versionCode` and the PGS `versionCode` needs care when reading: the game input has its own version code, different from the PGS `{{PUBLIC_VERSION_CODE}}`. Do not confuse the two.
