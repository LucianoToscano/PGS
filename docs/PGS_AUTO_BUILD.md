# PGS AUTO BUILD — permanent candidate workflow

## English

The permanent workflow starts only when a validated, explicitly authorized build request changes on main, or when an authorized manual retry is made on main. The initial build-request.json is disabled. Do not enable it until an actual candidate is requested.

A request must name the next patch release, the previous verified APK digest and Android versionCode, the pinned game version/code and input SHA-256, and explicitly authorize input use and optional draft retention. The workflow checks the previous receipt and unused release/tag before building with the existing signer. It preserves the current browser-login build option and performs full source and candidate checks. It can retain the four verified non-root assets plus the matching Root installer, module ZIP and Root build receipt only in an unpublished draft. The Root candidate is independently checked for matching game target, package/version, signer, module contents and checksums. A Root failure is reported explicitly and does not invalidate or publish the separately verified non-root candidate; no automatic publication, signing key upload, game-input upload or replacement of an existing release.

Example schema (substitute verified ledger/profile/receipt values, never guess):
```json
{
  "schema": 1,
  "enabled": true,
  "version": "vX.Y.Z",
  "previous_version_code": 0,
  "previous_apk_sha256": "REPLACE_WITH_VERIFIED_DIGEST",
  "game_version": "REPLACE_WITH_PROFILE",
  "game_version_code": 0,
  "input_sha256": "REPLACE_WITH_PINNED_DIGEST",
  "authorized_input": true,
  "retain_authorized_candidate": true
}
```

For a failed build with no existing candidate or tag, an explicitly authorized retry may increment the optional integer retry_attempt (1–100) in the committed request. Maven artifacts retain their exact SHA-256 pins, use bounded backoff honoring Retry-After, and may use the documented Google Cloud Maven Central mirror. No integrity check is relaxed.

Under the 2026-11-30 exclusive-owner testing policy, a technically verified candidate can be delivered through the updater and its signed code recorded before E5; physical acceptance remains a separate gate. Existing per-version workflows remain historical; use the permanent workflow for new requests. After handling a request, reset build-request.json to its disabled schema before allocating another version.

## Português (Brasil)

O workflow permanente gera uma candidata somente com pedido versionado e autorização explícita na main, ou repetição manual autorizada. O arquivo inicial está desativado. Verifica a versão seguinte, recibo anterior, hash de entrada, certificado, código Android crescente e testes. Mantém a configuração de login do build validado anterior. Se autorizado, guarda os quatro arquivos verificados não-root e, quando a validação Root também passa, o instalador Root, o módulo ZIP e o recibo Root, em rascunho. Se Root falhar, o workflow sinaliza a falha e pode conservar apenas a candidata não-root já verificada; não publica, não substitui releases e não exporta chaves nem o jogo original. Pela diretriz de uso exclusivo de 30/11/2026, a candidata verificada pode ser entregue pelo atualizador e seu código assinado registrado antes do E5, que exige confirmação no aparelho. Após uma falha e sem candidata/tag existente, uma repetição explícita pode incrementar retry_attempt (inteiro de 1 a 100) no pedido. Dependências Maven conservam o SHA-256 fixado, respeitam Retry-After, têm tentativas limitadas e podem usar o espelho oficial hospedado pelo Google Cloud.

## Explicit publication for the v0.0.6 updater test

The owner authorized public distribution of the exact verified v0.0.6 candidate before physical-device testing so the updater can be tested from v0.0.5. This is a one-version exception, not a general relaxation of the device-test gate. The unchanged receipts record device_tested=false and publish_ready=false at build time; public release notes record the later owner-confirmed in-app update and owner acceptance of the other first-audit items, without separate detailed logs for five functional/Root tests. The signed Android code is reserved in the version ledger and the handled request is disabled. The previous release remains available.

O responsável autorizou excepcionalmente a publicação da candidata verificada v0.0.6 para testar a atualização interna a partir da v0.0.5. Os recibos permanecem intactos, as notas públicas registram a atualização interna comprovada por capturas e o aceite do responsável dos demais itens da auditoria, sem registros detalhados separados para cinco testes funcionais/Root e esta autorização não se estende a versões futuras. O código Android assinado fica reservado no registro de versões e o pedido de build concluído é desativado.

## Supported workflow inventory / Inventário dos workflows suportados

| Workflow | Role / Finalidade |
| --- | --- |
| `pgs-build.yml` | Permanent signed candidate, explicit request / Candidata permanente com autorização explícita |
| `release.yml` | Read-only identity check against the current ledger; no APK or publication / Verificação de identidade sem build ou publicação |
| `pgs-v0.0.2-release.yml` | Archived / Arquivado |
| `pgs-v0.0.3-candidate.yml`, `pgs-v0.0.3-release.yml` | Archived / Arquivados |
| `pgs-v0.0.4-candidate.yml`, `pgs-v0.0.4-release.yml` | Archived / Arquivados |
| `pgs-v0.0.5-release.yml`, `pgs-v0.0.5-publish.yml` | Archived / Arquivados |
| `pgs-v0.0.6-publish.yml` | Archived one-version publication exception / Exceção de publicação arquivada |

Historical recipes remain at their existing paths for auditability, with no automatic push trigger and a permanently false job gate. Even a manual dispatch on a revision containing the archive guard cannot execute their old build/publication jobs. Past runs, tags and assets are not modified; do not rerun old revisions as a substitute for the permanent workflow. The authoritative shared request, candidate, draft and signing validation remains in `tools/pgs_build_request.py`, `pgs/pgs_candidate.py`, `tools/pgs_candidate_draft.py` and `pgs/release_apk.py`. Future publication must retain the exact verified candidate and require separate approval; there is no generic automatic publisher.

As receitas históricas ficam nos caminhos existentes para auditoria, sem gatilho automático de push e com execução desabilitada. Tags, releases e recibos anteriores permanecem intactos. Não execute versões antigas desses workflows. A validação compartilhada permanece nos scripts do workflow permanente; a publicação futura exige autorização separada, sem reaproveitar as premissas da v0.0.6.

## Candidate v0.0.7 — 2026-11-30

The authorized request completed successfully in [Actions 46443725675](https://github.com/LucianoToscano/PGS/actions/runs/46443725675). The signed draft retains all seven verified assets and targets source `81729bbcf976ec61800ad7d7d8f2801a4c63c346`. Android versionCode is 2026111610. No duplicate build request should be made while this immutable draft exists. The later translation changes belong to a different commit and are not part of this candidate. See [EN candidate notes](releases/v0.0.7.md) and [PT-BR candidate notes](pt-BR/releases/v0.0.7.md). Publication remains a separate action; never advance the public version or expose the updater link before release and acceptance requirements are met.

## Controlled replacement of the untranslated v0.0.7 draft / Substituição controlada

The owner requested a new v0.0.7 candidate after localization PR #97. The committed request pins the exact earlier unpublished draft (ID 463524566), source commit, APK digest and Android code 2026111610. The permanent workflow verifies the old draft, confirms there is no canonical or archive Git tag, verifies the new non-root and Root candidate and only then archives the old draft under `archive/v0.0.7-code-2026111610` without deleting or replacing any asset. The new non-root Android code is 2026111611; Root retains its separate installer version scheme. The public ledger remains v0.0.6. The original signed candidate and all seven assets remain auditable, even if the new upload fails. Never apply this path to a public release. No publication or physical-device acceptance is implied.

O novo pedido inclui a PR #97 e reserva o código Android 2026111611 para o APK sem Root. O rascunho anterior é arquivado somente depois de verificar a nova candidata completa, mantendo seus sete arquivos e recibos intactos. A versão pública e o atualizador permanecem na v0.0.6; o teste físico e a autorização de publicação continuam separados.

## Authorized updater test publication — v0.0.7

On 2026-11-30 the owner expressly authorized release through the in-app updater before physical acceptance. The one-version workflow pgs-authorized-updater-publish.yml is pinned to signed build 46454169215, merged source 20828be28ed8b6b2854f67742aaa559001f0823c and Android code 2026111611. It checks successful merged source CI, all seven retained files and the archived earlier candidate, publishes only the exact new candidate, and updates the public ledger and site. No signing key, old APK, original input or receipt is modified. Physical validation remains pending. This authorization applies only to this version.

## Publication record / Registro de publicação v0.0.7

Owner-authorized updater test, release ID 463597891, build 46454169215, source 20828be28ed8b6b2854f67742aaa559001f0823c, Android code 2026111611; physical acceptance remains pending. Original draft and receipts unchanged. Pedido de build encerrado.

## Closure / Encerramento v0.0.7

Signed build 46454169215, publication workflow 46455950245, release ID 463597891, code 2026111611 and all seven unchanged assets verified. Build request disabled; the one-version publisher is archived and the permanent signed build workflow remains available. The acceptance-notes workflow updates only the exact published release body without touching files or receipts. Owner screenshots and confirmation on 2026-11-30 demonstrate the in-app download from v0.0.6 and successful opening of PGS v0.0.7. Updater acceptance is complete. Separate login, individual gameplay features, native-language visual review and Root device tests are not independently verified. Original signed-build receipts remain unchanged.

Capturas e confirmação do responsável em 30/11/2026 demonstram o download pelo atualizador da v0.0.6 e a abertura do PGS v0.0.7. Homologação da atualização interna concluída. Login separado, funcionamento individual das ferramentas, revisão visual de idiomas e testes Root em aparelho não foram verificados independentemente. Os recibos originais permanecem intactos.

## Publication record / Registro de publicação v0.0.8

Owner-authorized updater acceptance candidate, release ID 463816700, build 46490361186, source 02abbc29db65f3971138daba7cee9b84ddd8f5a0, Android code 2026111614; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Publication record / Registro de publicação v0.0.9

Owner-authorized updater acceptance candidate, release ID 464227624, build 46565662816, source 1dee4265736585367795b75bc47af1f7d0b994a5, Android code 2026111616; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Publication record / Registro de publicação v0.0.10

Owner-authorized updater acceptance candidate, release ID 464279713, build 46574620802, source ba9c5e7c62bfb27f2791557cdc53c01c29514fe6, Android code 2026111617; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Publication record / Registro de publicação v0.0.11

Owner-authorized updater acceptance candidate, release ID 464437310, build 46601224880, source 3bffdede0fc167f6d5e2cc7edfa03d50910ffd1a, Android code 2026111618; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Publication record / Registro de publicação v0.0.12

Owner-authorized updater acceptance candidate, release ID 464534956, build 46615691132, source 7cf214cf2ab204b068f17cd3902663c046e42c32, Android code 2026111619; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Publication record / Registro de publicação v0.0.13

Owner-authorized updater acceptance candidate, release ID 464575748, build 46621840142, source 9f631fa5cad992484a09e072965b5e898df5ce5f, Android code 2026111620; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Publication record / Registro de publicação v0.0.14

Owner-authorized updater acceptance candidate, release ID 464620249, build 46628146550, source f5af2c816f69224cd485d9fccf2833acc8c602e5, Android code 2026111621; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Publication record / Registro de publicação v0.0.15

Owner-authorized updater acceptance candidate, release ID 464669399, build 46634747842, source aafd5065151f64a45cd85e32a79da7c292013343, Android code 2026111622; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Publication record / Registro de publicação v0.0.16

Owner-authorized updater acceptance candidate, release ID 464714997, build 46641407613, source 8a1421fd829f78471f3e4530f2169d8c63e5c591, Android code 2026111623; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Publication record / Registro de publicação v0.0.17

Owner-authorized updater acceptance candidate, release ID 464772068, build 46649533368, source 59c78bea4b2e6ae8b4ff0cd2f5fee9047c65d2ef, Android code 2026111624; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Publication record / Registro de publicação v0.0.18

Owner-authorized updater acceptance candidate, release ID 464899560, build 46666650084, source 569ae5af31475e80ba9a64235efa184b84d2313b, Android code 2026111625; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Publication record / Registro de publicação v0.0.19

Owner-authorized updater acceptance candidate, release ID 465910961, build 46825569315, source ae238e04fba3791a8bd577bd0721aef922096056, Android code 2026111626; E5 remains pending. Historical drafts and receipts unchanged. Build request disabled.

## Owner-requested VGP+ homologation candidate — 2026-12-03

PR #206 source checks passed on both push 47201758408 and PR 47201767864, and the candidate was merged at 3c3c9978234975b2d4d67a964600cec295ff363a. The existing v0.0.20 candidate from run 47014377522 was verified against its downloaded receipt artifact (ZIP SHA-256 450a0a8c5e7e8f692a5bc0fccfe4d6f9ea03a6807bf07a15f2fcf3f91841aa50). It targets c88a81cee924d30fdc108d313ef5e7bb46fd413e, APK digest 70085a64a7836b92ed035dbf3e028a49ee062e18bf3bf5d5f7fbb0fe3bfc8d71, Android code 2026111628, and is not device-tested. A read-only draft metadata diagnostic could not access its private release ID. The explicit release_id value "from-verified-receipt" allows only the existing authorized canonical build job to resolve the unique candidate's actual ID, checking the already-required complete assets, signed receipt, source, digest, code, signer, unpublished status and absence of real tags. Preflight pins the verified numeric ID to the exact source commit; retention must use that same ID and repeat the validation. Numeric-ID requests and all prior publication, retention, signing, source-check and archive gates remain unchanged. No new workflow permissions. The requested replacement is v0.0.20 code 2026111629, not a public release. Preserve the old draft and all assets until both new Root and non-root candidates pass verification. Keep the public v0.0.19 ledger/updater unchanged. Physical VGP+ acceptance and blue-pulse isolation remain open.
