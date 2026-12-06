# Section 4 — Update and signing policy

- **Owner:** Luciano Toscano
- **Last reviewed:** 2026-12-06
- **Source(s):** `docs/PGS_UPDATE_POLICY.md`, `docs/en/PGS_UPDATE_POLICY.md`, `docs/pt-BR/PGS_UPDATE_POLICY.md`, `docs/PGS_AUTO_BUILD.md`, `docs/en/BUILDING.md`

> **Merger of the three versions.** This section merges the three wordings of the update policy that existed in the repository: `docs/` (PT-BR), `docs/en/` (EN), and `docs/pt-BR/` (PT-BR). The three diverged — above all on the "current public reference": the EN/PT-BR pair stopped at **v0.0.7**, while the `docs/` version already recorded **v0.0.19**. **This resolves in favor of v0.0.19** (confirmed by `pgs/VERSION`, the baseline table in `docs/en/BUILDING.md`, and the v0.0.8–v0.0.19 publication records). Details that existed in only one version were preserved and flagged; nothing was discarded without a record.

## Identity — what never changes

- The Android package is always `com.nianticlabs.pokemongo` and the installed name is always **Pokémon GO**. The distribution file is called `PGS.apk` internally and the release asset `PGS.vX.Y.Z.apk` (GitHub normalizes spaces to dots).
- PGBR, PGSharp, and PGS must not modify one another, and no other installed application should be changed by a PGS update.
- The visible PGS version is not the base game version and does not replace the Android `versionCode`.

## Permanent certificate — never generate a second JKS

- The PGS signing certificate is **permanent** (SHA-256 in the Section 0 table). It must stay constant across all versions.
- **Never generate a second JKS** to update PGS. Signing secrets live in GitHub Actions, **not** in the repository.
- The build fails if the final signature does not match the defined certificate. `pgs/release_apk.py` requires the `PGS_KEYSTORE` variable to point at the existing key and rejects the binary if the certificate SHA-256 diverges. If the PGS ledger (`pgs/PGS_LAST_VERSION_CODE`) does not exist, the process is **blocked** — no `PGS.apk` is generated with the PGS signature.
- A preview signed with a developer key (e.g. the test preview, package `dev.pgs.preview`) must not be distributed as a working release.

## Current public reference

**v0.0.19** — base game 0.439.0, non-Root Android code 2026111626. Next minimum code: **2026111627**. The v0.0.19 candidate was delivered through the updater for direct homologation; E5 homologation is pending (see "Central and homologation", below). The v0.0.7–v0.0.19 publication records in `docs/PGS_AUTO_BUILD.md` confirm this line; the EN/PT-BR policy pair, which stopped at v0.0.7 with "next minimum code 2026111612", is out of date and does not apply.

## Permanent candidate workflow

- The permanent workflow is `.github/workflows/pgs-build.yml`. It only starts from a versioned, explicitly authorized request in `build-request.json` on main (or an authorized manual retry). The initial request is disabled; it is not enabled without a real candidate request.
- The request must name the next patch version, the verified previous APK digest and its `versionCode`, the pinned game version/code and input SHA-256, and explicitly authorize input use and possible draft retention.
- The workflow checks the previous receipt, the absence of an already used release/tag, the authorized input, the existing certificate and the increasing Android code, and runs the full source and candidate checks. The workflow artifacts contain **receipts, not the playable APK**.
- On a failure with no existing candidate or tag, an explicitly authorized retry may increment `retry_attempt` (an integer from 1 to 100) in the request. Maven dependencies keep their pinned SHA-256 values, with bounded backoff honoring Retry-After.
- The historical per-version workflows (`pgs-v0.0.2-release.yml`, `pgs-v0.0.3-candidate.yml`, `pgs-v0.0.4-*`, `pgs-v0.0.5-*`, `pgs-v0.0.6-publish.yml`, among others) are **archived**: no automatic trigger and permanently disabled execution. The current `release.yml` only checks identity, with no build or publication. No candidate is requested by restoring a disabled workflow. After a request is handled, `build-request.json` returns to its disabled schema before another version is allocated.
- Detail inherited from the EN/PT-BR version (preserved): the v0.0.3 candidate validation (run 46047731065) passed its source checks but stopped because `PGS_INPUT_URL` was empty. An early check now reports the names of missing settings before installing tools, without ever printing secret values. The `PGS_INPUT_URL` secret must point at the exact original game input (expected SHA-256 `c6d3c04c38ca2f2446957633b4fee8c93dcc9cebdbbaddc9cb9651722ef8f54f`). Do not substitute an already modified APK or change the hash to accept another file.

## Android version code ledger

- For each full release, `pgs/release_apk.py` uses `max(game_code, previous_PGS + 1)` before signing the non-Root APK, keeping the original `game_version_code` to check Root-module compatibility. The code actually signed is recorded in `build-info.json` as `apk_version_code`.
- **After completing and verifying each newly signed APK**, update `PGS_LAST_VERSION_CODE` with the previous release's `apk_version_code` *before* compiling the next one. Recording a code in the ledger does not mean physical installation was tested.
- Targeted updates may be generated with `pgs/pgs_update.py`, which validates the source APK, signature, package, manifest-only change, and output signature.
- Without real-device evidence, a build stays a **candidate** (or draft), even when delivered through the updater for authorized direct homologation. It never means confirmed installation and gameplay.

## Publication

- Each published version has its own GitHub release, with notes and verified assets. Publishing the exact tested candidate requires **separate authorization** — there is no generic automatic publisher.
- **Never replace already published APKs** to apply identity changes: deliver through the next versioned candidate, keeping the package and certificate.
- A verified candidate may be retained only in an unpublished draft, if authorized: the four verified non-Root assets plus the Root installer, the module ZIP, and the Root receipt, when Root validation also passes. If Root fails, the failure is reported explicitly and the already verified non-Root candidate may be kept — without publishing anything or invalidating the other.
- Registered exception (not to be generalized): v0.0.6 was published on the owner's express authorization, before physical testing, to test the updater from v0.0.5. The receipts keep `device_tested=false` and `publish_ready=false` at build time. v0.0.7 followed the same one-version exception path, with its own single-version publication workflow, since archived.
- The acceptance-notes workflow updates only the exact published release body, without touching files or receipts.

## Verification before distribution

1. Confirm `packageName=com.nianticlabs.pokemongo`, the permanent PGS certificate, and a `versionCode` higher than the installed version.
2. Verify the signature with `apksigner verify --print-certs`, ZIP integrity, and alignment with `zipalign`.
3. Preserve user data; **never recommend uninstalling** as the normal update procedure.
4. Confirm installation and sign-in on a real device. An approved build alone does **not** prove a working game.
5. Check `PGS.json`, `SHA256SUMS.txt`, build receipts, APK size, certificate, package, base game version, and Root assets when available.

Automated tests cover refusing missing keys, invalid `versionCode`, and divergent certificates. **They do not replace full-build validation or its physical installation.**

## Retention

- Drafts and receipts of earlier candidates stay auditable and are not deleted or replaced: an old draft is only archived (e.g. `archive/v0.0.7-code-2026111610`) after the new complete candidate is verified, and never applied to a public release.
- Historical workflows stay at their existing paths for auditability; earlier tags, releases, and receipts remain intact.
- The 90-day retention of source-code snapshots (auto-backup) is covered in Appendix D; it is not the same as candidate retention, which is by draft and receipt, not by deadline.

## Central and homologation

- Central uses the official release returned by the API; tapping the number opens that release. In the app, the number must open the notes of the installed version, not those of the latest version.
- States in Central: ready items show 100% green, awaiting inclusion; progress from 0% to 99% uses a gradual scale. Delivery for direct testing is **Homologation** (green check, no percentage), in its own tab. Completed items show the official green shield, with no percentage and no check, **only after a registered physical E5 confirmation**.
- **E5 pending.** Physical-device homologation of the current public version is pending. This section **does not claim homologation**: a candidate delivered through the updater for direct homologation remains a candidate until physical E5 confirmation. The v0.0.7 in-app update acceptance (owner screenshots, 2026-11-30) is a recorded case, not a general homologation — separate sign-in, individual tool behavior, visual review of languages, and on-device Root tests were not independently verified.
