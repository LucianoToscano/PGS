# PGS — integration of upstream v0.3.9 / integração da origem v0.3.9

## Provenance and scope

- Original repository: see the preserved attribution and source URL in [NOTICE](../NOTICE).
- Previous reviewed upstream baseline: `1106592aa045759f55f594ff6968f783ff636fe9` (v0.3.8).
- Candidate upstream release: `1eb02ebb6a765e5c0a494d1b2fe6d37acb91553f` (v0.3.9, 2026-11-29).
- Upstream comparison: 12 commits, 100 changed paths.
- PGS engineering baseline: `268b9d5256bca29e2a6a6151dcd3a1758e2b2c16`, from the approved engineering QA pull request.
- At the initial source integration the public version was v0.0.6; see final publication record below.

## Source mapping and merge rules

Use the existing PGS directory structure, Java package `dev.pgs`, native library names `libpgs-core.so` and `libpgs-art.so`, asset prefix `assets/pgs`, primary native functions `pgs_*` and constants `PGS_*`. Some already migrated types have exact spellings such as `PGS_MetaApi` and `PGSRuntimeTransportSample`; use the actual declarations, not a global blind substitution. Preserve files without obsolete identity in their names, external provenance, copyright notices, Android package, permanent certificate, build and updater settings, account data and public Hundo feed.

The delta was applied as reviewed contextual changes to existing sources. New modules and tests are added under the current project structure. All ten automation icons were copied byte-for-byte and their original blob hashes matched; their source artwork remains excluded from project MIT licensing.

## Scope checklist

- Auto Max: native executor, Java preferences/dialog, travel, lobby, attack/catch coordination, collection and stationing options.
- VGP+ trigger preferences, count-based pause/resume, fresh Session stats requirement and backup.
- PokéStop Tour: GPX import, storage, progress, retry and stamp/spin/reward preferences; native executor and conflict guards.
- Joystick: retain the previously audited PGS lock state, geometry and camera cancellation; merge banner and task-overlay changes. Existing joystick fixtures already cover long-press and release. The website already describes the candidate lock.
- Friendship Lucky Egg and cutscene additions; Auto-Raid dialogue continuation and Auto Rocket consecutive party-screen handling.
- Native timeout retries, encounter totals from Session stats, raid/Rocket cooldown recording, IV background indicator.
- Preserve PGS IV refresh/root lifetimes, independent route handling, localized UI hooks, additional backup keys and original account data. The old encounter preferences are not deleted; the legacy standalone rolling-window helper/fixture is retained for now.
- Grouped automation list and running-task dialog; native and transport performance changes.

The native host harness includes two new policy fixtures and syntax-checks the new native leaf sources. Complete Android compilation, linked NDK candidate build, update/install, game login and actual gameplay tests remain distinct gates. New UI text may fall back to English until the additional language catalog entries are completed. No claim of real-device parity is made. Credit for the upstream joystick feature belongs to contributor 7sarus (upstream PR #10); the original MIT attribution remains in NOTICE.

## Português (Brasil)

A candidata incorpora o delta da versão oficial de origem sem substituir a estrutura migrada do PGS. A referência anterior é conservada no monitor até a integração ser validada. As melhorias independentes, assinatura, pacote Android, versão pública, feed, backups e dados permanecem preservados. Validar também localização das novas telas, os contratos de transporte e a compilação NDK completa. Não publicar sem autorização separada e verificação da candidata assinada.

## Source integration and signed candidate — 2026-11-30

PR #95 merged into main at `82d94836837b80a3f1ad6e52eb881d0df3963248`; all Windows/Linux checks passed. The permanent build workflow completed at `81729bbcf976ec61800ad7d7d8f2801a4c63c346` with verified non-root and Root candidates retained in draft 463524566. The reviewed upstream baseline in NOTICE now records v0.3.9 for source monitoring. This does not certify runtime/device acceptance. The subsequent localization PR #97 merged at `cdfae21233875c4f68315c3ddf22935ce574f65b`, separately from the signed binary. See [candidate release notes](releases/v0.0.7.md) and [localization status](PGS_V039_LOCALIZATION.md). At that stage public version was still v0.0.6.

## Final public integration / Integração pública final

The latest official upstream release checked on 2026-11-30 remains v0.3.9 (`1eb02ebb6a765e5c0a494d1b2fe6d37acb91553f`). The reviewed delta is in public v0.0.7, with PRs #95, #97 and #98 and signed build 46454169215, source 20828be28ed8b6b2854f67742aaa559001f0823c, Android code 2026111611. Both variants passed automated packaging checks. Owner screenshots and confirmation on 2026-11-30 demonstrate the in-app download from v0.0.6 and successful opening of PGS v0.0.7. Updater acceptance is complete. Separate login, individual gameplay features, native-language visual review and Root device tests are not independently verified. Original signed-build receipts remain unchanged.

Capturas e confirmação do responsável em 30/11/2026 demonstram o download pelo atualizador da v0.0.6 e a abertura do PGS v0.0.7. Homologação da atualização interna concluída. Login separado, funcionamento individual das ferramentas, revisão visual de idiomas e testes Root em aparelho não foram verificados independentemente. Os recibos originais permanecem intactos.
