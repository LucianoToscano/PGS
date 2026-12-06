# Section 2 — Install and update

- **Owner:** Luciano Toscano
- **Last reviewed:** 2026-12-06
- **Source(s):** `README.md`, `README.pt-BR.md`, `docs/en/BUILDING.md`, `docs/PGS_UPDATE_POLICY.md`, `docs/PGS_AUTO_BUILD.md`

## Requirements

- An Android device able to install the base game (ARM64). The supported base game version is the one in Section 0 — do not install PGS over a different base game version without confirming compatibility in Section 3.
- Enough free space for the full APK (the APK is the whole game with the PGS controls, not a small controls-only package).
- An Internet connection to download the release and for the in-app updater to check for new versions.
- A Google account (or another sign-in method accepted by the game) to sign in after installation. Sign-in happens in the game itself; PGS has no separate sign-in of its own.

The repository sources record no verified minimum Android version as a fact, so none is assumed here. If a future version documents that requirement, it enters this section with its source cited.

## Official download — only from the repository releases

1. Open the releases page of the `LucianoToscano/PGS` repository.
2. Open the release for the public version in Section 0.
3. Download the asset with the normalized name `PGS.vX.Y.Z.apk` (GitHub normalizes the spaces in the internal name `PGS vX.Y.Z.apk` to dots; the updater checks that real release name).
4. **Do not** download PGS from other sources, mirrors, or files shared by third parties. The in-app updater consults only the releases of the `LucianoToscano/PGS` repository.

Do not confuse them: source-code archives (repository ZIPs) and preview APKs are **not** the full game APK. The test preview uses a separate Android package (`dev.pgs.preview`) and is a separate installation — it neither replaces nor updates the main installation.

## SHA-256 verification before installing

Before installing, compare the downloaded file's SHA-256 with the value published in the release:

1. In the release, open `SHA256SUMS.txt` and find the line for the `PGS.vX.Y.Z.apk` asset.
2. Compute the SHA-256 of the downloaded file on your device or computer and confirm it is **identical** to the `SHA256SUMS.txt` value.
3. If the value differs, **do not install**. Delete the file and download it again from the official release.
4. Also review the files attached to the release (`build-info.json` and `PGS.json`), which record the signed Android code, the certificate, and the base game version of that build.

The current public APK's SHA-256 is in the Section 0 table. The signing certificate is permanent and is in the same table: an APK with a different certificate is not a valid PGS, even if the file name matches.

## Installation

1. Install the downloaded and verified APK.
2. To update from a previous PGS installation, install **over** the existing installation, without uninstalling. Uninstalling is **not** the normal update procedure: it deletes user data and preferences.
3. Registered exception: the first migration to the independent public line (from v0.0.1) required a manual install over the previous installation, because the old package did not receive the new updater retroactively. That is history; updates within the current line use the normal procedure above.
4. Open the app (installed name: **Pokémon GO**) and sign in.
5. For the Root variant, the release also includes `PGS-Root.apk`, `PGS-Root-module.zip`, and `root-build-info.json` (when available). Check them against `SHA256SUMS.txt` as well and read the Root guide (`docs/ROOTED.md`, Section 9 of this manual).

## In-app updater

- The in-app updater checks only the releases of the `LucianoToscano/PGS` repository. It expects the `PGS.vX.Y.Z.apk` asset and verifies the corresponding SHA-256 before handing installation to the Android installer.
- A new version is only offered by the updater after it has been published with separate authorization. A draft candidate is not offered as a public update.
- The in-app update preserves the session and settings. Saved preferences, native libraries, and existing setting keys are kept across versions, except for a separately tested migration.

## Basic troubleshooting

| Symptom | What to check |
|---|---|
| The downloaded file will not install | Confirm it is the full APK from the release (`PGS.vX.Y.Z.apk`), not the source-code ZIP or a preview APK. Verify the SHA-256. |
| Android refuses the update | Confirm the APK has the same package (`com.nianticlabs.pokemongo`), the same PGS certificate, and a `versionCode` higher than the installed one. A different certificate blocks an update over the top — never work around this by uninstalling without guidance. |
| The updater does not offer the new version | Confirm the version is published (not a draft) in the `LucianoToscano/PGS` repository and that the device has an Internet connection. |
| The game opens but sign-in fails | Sign-in and individual features have their own per-version verification (see "What is NOT verified", below). Record what failed and the installed version before trying again. |
| A feature is missing or different | Some features depend on the base game version and the environment, and can change between versions. Confirm the installed version in Section 0 and consult the website guides (Section 8). |

## What is NOT verified

This section explicitly records what the sources do **not** confirm. Nothing above should be read as proof of these points:

- **E5 homologation pending.** Physical-device homologation (E5) of the current public version is pending, according to the publication records (v0.0.8–v0.0.19: "E5 remains pending"). A compiled and signed APK does not prove installation, sign-in, or gameplay on a real device.
- **Sign-in and features per version.** For the current public version, separate sign-in, individual tool behavior, visual review of languages, and on-device Root tests have not been independently verified (the same caveat appears in the notes of earlier versions). Owner screenshots confirm the in-app update and the app opening in earlier versions — that is not a detailed test log for each feature.
- **Root.** Root packaging passes automated checks; per-version on-device Root tests remain unverified.
