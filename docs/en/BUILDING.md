# PGS — Building, signing, and installing

[🇺🇸 English](BUILDING.md) · [🇧🇷 Português (Brasil)](../pt-BR/BUILDING.md)

This guide applies only to **PGS — Pokémon GO Spoofers** installers. Some technical interfaces retain legacy names for compatibility; public releases belong exclusively to https://github.com/LucianoToscano/PGS.

## Published baseline

| Field | Value |
|---|---|
| PGS | **v0.0.10** (published) |
| Base game | Pokémon GO `0.439.0` (ARM64) |
| Installed app name | **Pokémon GO** |
| Android package | `com.nianticlabs.pokemongo` |
| Android `versionCode` | `2026111617` |
| Signing certificate SHA-256 | `D9:5C:6B:DF:CB:D9:1D:C5:C9:CD:E6:98:48:7C:88:E4:99:47:71:A4:75:E4:EF:DE:45:67:B8:D5:F4:4E:96:CF` |
| Distribution APK | `PGS.apk` |
| Release asset name | `PGS.v0.0.10.apk` |
| APK SHA-256 | `4ff29159706c16d1f50ba31ca43b8ccd8eb596be17ad60295069f25139a27287` |

**Published release:** https://github.com/LucianoToscano/PGS/releases/tag/v0.0.10

**Permanent candidate workflow:** [PGS AUTO BUILD](https://github.com/LucianoToscano/PGS/actions/workflows/pgs-build.yml) · [request contract](../PGS_AUTO_BUILD.md). `release.yml` is identity-only; per-version workflows are historical.

Do not mistake a source ZIP or a preview APK for the complete game.

## Source checks

Run in a configured development environment:

```sh
python -B tools/check.py
```

CI also runs Linux native checks and builds Android controls in GitHub Actions. Language catalogs, update rules, signing policy, and behavioral regressions are included in the automated tests.

## Compiling controls

The source directory name remains compatible with the existing installed runtime. To compile the Android controls:

```sh
python -B pgs/build.py
```

A compatible JDK and Android SDK are required. The resulting preview is **not** a complete game installer. Use the permanent candidate workflow for the complete signed APK; it verifies the authorized base input and existing PGS signer.

## Permanent signing certificate

**Always use the existing PGS signing key.** Never generate a replacement JKS for a distributed APK, and never expose GitHub Secrets, private keys, or passwords.

The workflow uses the already configured PGS signing Secrets and validates the final certificate, unchanged package name, and increasing `versionCode`. A developer-key-signed preview must not be distributed as a working release.

See the full [PGS update policy](PGS_UPDATE_POLICY.md). The next APK after `v0.0.10` must follow the version ledger and use `versionCode` **2026111618 or higher**.

## Safe release process

1. Make focused changes in a branch and run automated tests.
2. Submit an explicitly authorized next-patch `build-request.json` on main using the permanent workflow; leave the request disabled until authorized. Retain the verified candidate in a draft only if authorized.
3. Check `PGS.json`, `SHA256SUMS.txt`, build receipts, APK size, certificate, package, base game version and Root assets when available. The workflow artifact contains receipts, not the playable APK.
4. Test installation, sign-in and updating **over** the previous PGS on a real device, without uninstalling. While usage remains exclusive, a technically verified candidate may be delivered through the updater for direct acceptance; E5 requires physical confirmation.
5. Publish the exact tested candidate only with separate authorization, advance the version ledger and disable the handled request.

The in-app updater checks only releases in the PGS repository. On GitHub, it expects the normalized asset name `PGS.vX.Y.Z.apk` and verifies the corresponding SHA-256 before handing off to Android's installer.

## Compatibility

The Android package stays `com.nianticlabs.pokemongo`, the installed name remains **Pokémon GO**, and the signing certificate must be identical. Native libraries, Java/JNI bindings, and existing saved preferences may only be renamed through a separately tested migration.

Preserve existing user settings and validate the changed interface on the candidate. No other installed applications should be modified.

**A successfully compiled and signed APK does not prove real-device installation, sign-in, or gameplay.**
