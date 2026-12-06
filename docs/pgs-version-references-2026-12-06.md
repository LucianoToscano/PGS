# Relatório — PR #241 (PGS): correção das referências de versão

- **Repositório:** LucianoToscano/PGS (público)
- **PR:** #241 — "Correct PGS current version references: internal v0.0.23 / public v0.0.19"
- **Data da verificação:** 2026-12-06 (sessão iniciada 02:42 -03; dados do GitHub com timestamps UTC)
- **Método:** somente leitura via `/opt/hatch/bin/github call-read-tool`
  (`pull_request_read`, `list_commits`, `get_file_contents`). Nenhum merge,
  push, publicação de release/APK ou alteração na `main`. Nenhum clone do repo,
  nenhum código do repo executado.
- **Limitação importante:** após as primeiras leituras, a API do GitHub
  passou a responder **HTTP 429 (too many requests)** a todas as chamadas
  seguintes. Por regra, 429 é hard stop: não houve retry, espera, delegação
  nem agendamento. Tudo marcado abaixo como **NÃO VERIFICADO** decorre
  diretamente desse bloqueio.

## 1. PR #241 — dados verificados

| Campo | Valor verificado |
|---|---|
| Número / URL | #241 — https://github.com/LucianoToscano/PGS/pull/241 |
| Título | Correct PGS current version references: internal v0.0.23 / public v0.0.19 |
| Estado | `open`, `draft: false`, `merged: false` |
| `mergeable_state` | `unstable` (ver §4 — **não** é confirmação de conflito) |
| Head | branch `fix/current-version-ledger-20261206`, SHA `96d6774fcede9b9c70c8460e094538bb5302cfdf` |
| Base declarada | `main` @ `1024de2d13d4d3d8481595a28603633d265f53bb` |
| Autor | LucianoToscano |
| Criada / atualizada | 2026-12-06T05:22:03Z / 2026-12-06T05:22:10Z |
| Tamanho do diff | 3 commits, 3 arquivos, +22 / −20 |

Corpo da PR (resumo fiel): corrige o README e o texto de status do site,
que estavam desatualizados em v0.0.7, nos dois idiomas. O registro privado
da Central (`versoes/atual.json`) identifica a candidata privada assinada
v0.0.23 (build 47322658044 com sucesso); captura do responsável em
2026-12-06 mostra v0.0.23 com o painel de configurações aberto. O release
público permanece v0.0.19. Preserva links públicos de download, status de
draft privado, gates de release, entradas de build, versionCode e
assinatura; não faz downgrade de instalações mais novas. Sem publicação de
APK nem mudanças de gameplay. Aceitação física integral e identidade do
APK instalado continuam sem verificação. Exige CI e checks do site antes
do merge.

## 2. Commits da PR (3, verificados via `get_commits`)

| # | SHA | Mensagem | Data (UTC) |
|---|---|---|---|
| 1 | `e3875e7856007e4608244b4e5079afb81028a2dd` | Distinguish internal PGS v0.0.23 from public v0.0.19 in README.md | 2026-12-06T05:21:51Z |
| 2 | `b1b03bbbb768286e0ea4531c87e2d56c4a55cb4b` | Distinguish internal PGS v0.0.23 from public v0.0.19 in README.pt-BR.md | 2026-12-06T05:21:54Z |
| 3 | `96d6774fcede9b9c70c8460e094538bb5302cfdf` | Distinguish internal PGS v0.0.23 from public v0.0.19 in website/src/uiText.js | 2026-12-06T05:21:56Z |

Autor dos três: Luciano Toscano
(`103388355+LucianoToscano@users.noreply.github.com`). Um commit por
arquivo; nenhum commit toca código, build ou APK.

## 3. O que a PR muda, arquivo a arquivo (verificado via `get_files`, diff completo lido)

### 3.1 `README.md` (+10 / −9)

- Tabela de status: sai `Latest public release | PGS v0.0.7` e o `Status`
  antigo (update interno da v0.0.5, capturas do responsável); entram três
  linhas:
  - `Latest internal validation build | PGS v0.0.23 — signed candidate, in homologation`
  - `Latest public release | [PGS v0.0.19](https://github.com/LucianoToscano/PGS/releases/tag/v0.0.19)`
  - `Published source version | 0.0.19 (pgs/VERSION)`
- `Base game` passa a `Public release base game | Pokémon GO 0.439.0`
  (o jogo-base não muda).
- Parágrafo de contexto reescrito: captura de 2026-12-06 mostrando v0.0.23
  com o painel aberto; validação interna não é release público; abertura
  do painel não comprova gameplay nem aceite Root; hash do APK instalado
  e update in-place seguem sem verificação; registro privado da Central
  (`versoes/atual.json`) acompanha a build interna válida.
- Seção Download: passa a apontar o release público v0.0.19
  (`PGS.v0.0.19.apk`, SHA-256
  `d75f851d35e1a1e3446e3f58cd1de27fa4fad01dde6d034c4e8e5f442a94556a`),
  referencia `build-info.json`, `PGS.json` e as notas
  `docs/releases/v0.0.19.md`; Root continua com `PGS-Root.apk`,
  `PGS-Root-module.zip`, `root-build-info.json`.
- Acrescenta o aviso "Do not downgrade an installed newer internal
  candidate to the older public release" e preserva o histórico da v0.0.7
  com link para `docs/releases/v0.0.7.md`.
- O SHA-256 antigo da v0.0.7
  (`551b02f334cd000c5afddce3802f0104c90628e44d95f8bf31ae09fe3785f115`) sai
  do corpo principal e fica apenas no histórico referenciado.

### 3.2 `README.pt-BR.md` (+10 / −9)

Espelho fiel em português das mesmas mudanças: `Última build de validação
interna | PGS v0.0.23 — candidata assinada, em homologação`, `Última versão
pública | PGS v0.0.19`, `Versão registrada na linha pública | 0.0.19
(pgs/VERSION)`, `Jogo-base do release público | Pokémon GO 0.439.0`,
download da v0.0.19 com o mesmo SHA-256, aviso contra downgrade e
preservação do histórico da v0.0.7 em `docs/releases/v0.0.7.md`.

### 3.3 `website/src/uiText.js` (+2 / −2)

Apenas as strings `afterBuild`, nos dois idiomas:

- EN: sai o texto que citava update interno da v0.0.6 e abertura da
  v0.0.7; entra "Internal validation build v0.0.23 was observed with the
  settings panel open on 2026-12-06; it is not a public release. Full
  device, individual feature and Root acceptance remain unverified. Do not
  downgrade a newer internal build."
- PT-BR: equivalente em português ("A build interna v0.0.23 foi observada
  com o painel de configurações aberto em 06/12/2026; não é um release
  público... Não faça downgrade de uma build interna mais recente.").

Nada muda em `badge`, `build` (`'PGS ' + currentTag + ' build'`) ou na
lógica do site — só o texto de status. **Não verificado** (ver §6): como
`currentTag` é definido/carregado, nem se o site já exibe v0.0.19 hoje.

**Avaliação do conteúdo do diff:** coerente com o título e com o corpo
da PR. Não altera código, build, versionCode, assinatura, links públicos
nem gates. O texto novo distingue explicitamente interna (v0.0.23) de
pública (v0.0.19) e preserva o histórico da v0.0.7 por link, em vez de
apagá-lo.

## 4. CI — status verificado (e o que NÃO foi verificado)

Verificado via `pull_request_read` (`get_check_runs`, `get_status`,
`get_reviews`) sobre o head `96d6774f…`:

- **Combined status (`get_status`):** `state: pending`, `total_count: 0`,
  `statuses: []` — nenhum status legado reportado.
- **Check runs (`get_check_runs`):** 12 execuções em 3 workflow runs
  (47612720464, 47612732023, 47612732057), todas `completed`:

| Job | Run 47612720464 | Run 47612732023 | Run 47612732057 |
|---|---|---|---|
| `check` | **failure** (05:22:01–05:25:49Z) | **failure** (05:22:09–05:26:17Z) | — |
| `build` | — | — | success |
| `deploy` | — | — | skipped |
| `Standalone C++ fixtures (Linux)` | success | success | — |
| `Native regressions (Linux)` | success | success | — |
| `Hundo Worker tests` | success | success | — |
| `Tracked legacy identity inventory` | success | success | — |

  Ou seja: **o job `check` falhou nas duas runs em que rodou**; todos os
  demais jobs passaram. Isso explica o `mergeable_state: unstable`
  (checks com falha no head), que **não** significa conflito de merge.
- **Reviews (`get_reviews`):** nenhuma revisão humana. Única entrada: o
  bot `copilot-pull-request-reviewer[bot]`, estado `COMMENTED`, em
  2026-12-06T05:22:10Z: "Copilot was unable to review this pull request
  because the user who requested the review has insufficient remaining
  quota. Try requesting a review at a lower effort level." Ou seja,
  **não houve revisão por código — nem por bot, nem humana**.

**NÃO VERIFICADO (bloqueado pelo 429 / fora do alcance de leitura):**

- O log do job `check` que falhou: não se sabe o motivo da falha
  (qual asserção, qual arquivo). Hipótese a confirmar — não fato: como a
  PR só mexe em texto e o `check` falha em duas runs, pode ser uma
  verificação de consistência de versão que já falhava na `main`
  (README em v0.0.7 vs `pgs/VERSION` em 0.0.19), ou uma falha
  pré-existente sem relação com a PR. Só o log (ou rodar o check na
  `main`) decide.
- Se o `check` também falha na `main` atual `55b43b91`.
- Quais checks são obrigatórios pelo branch protection (se houver).
- O "website check" exigido no corpo da PR (não há check run de site
  entre os 12 listados).

## 5. Rebase / conflito com a `main` atual

Verificado via `list_commits` na `main` (antes do bloqueio 429):

- Base da PR: `1024de2d13d4d3d8481595a28603633d265f53bb` —
  "Integrate v0.3.12 training leagues and scanner coordination (#238)",
  2026-12-06T04:35:26Z.
- `main` atual: `55b43b9199813d7d43c731aaec155fcb317222a6` —
  "Integrate validated owned-Pokemon export core (#239) — PGS — upstream
  v0.3.12/13: lote 5 (núcleo de exportação Pokémon)",
  2026-12-06T05:22:38Z.
- **Commits na `main` posteriores à base da PR: 2**
  1. `c7cb38d6940c119edf4646fc15fe572d4b78e28a` —
     "Reconcile tested export core with merged Dailies and scanner #238",
     2026-12-06T04:35:39Z.
  2. `55b43b9199813d7d43c731aaec155fcb317222a6` — merge #239 (acima),
     2026-12-06T05:22:38Z.

**Precisa de rebase? SIM — recomendado, mas conflito NÃO CONFIRMADO.**

- Por quê: a PR foi aberta sobre `1024de2` e a `main` avançou 2 commits
  (merge #239) 35 segundos depois da criação da PR. O head da PR está
  atrás da `main`; para mergear com CI válido, a branch precisa ser
  atualizada para a `main` atual (rebase ou update-branch) e o CI precisa
  rodar de novo sobre o novo head.
- Conflito: **não verificado**. As tentativas de confirmar se `c7cb38d6`
  ou `55b43b91` tocaram `README.md`, `README.pt-BR.md` ou
  `website/src/uiText.js` (via `list_commits` com filtro de `path` e
  `get_file_contents` na `main`) foram todas bloqueadas pelo HTTP 429.
  O campo `mergeable` não veio na resposta do `get`; só o
  `mergeable_state: unstable`, que reflete checks falhando, não conflito.
  Indício fraco (não evidência): os dois commits são do lote 5 do
  projeto de referência upstream — núcleo de exportação de Pokémon — e nada no título indica
  toque na tabela de versão do README ou no texto do site. Não trate
  isso como garantia.
- Ação: após o fim do rate limit, verificar com `list_commits`
  (`path` = cada um dos 3 arquivos, `sha` = `main`) e, se preciso,
  rebase da branch `fix/current-version-ledger-20261206` sobre
  `55b43b91`.

## 6. Leitura dos arquivos da `main` — NÃO CONSEGUIDA

As leituras diretas na `main` via `get_file_contents` de `README.md`,
`README.pt-BR.md`, `CHANGELOG.md`, `pgs/VERSION`,
`pgs/PGS_LAST_VERSION_CODE`, `build-request.json`,
`website/src/uiText.js` e `tools/check.py` **não foram concluídas**:
todas as chamadas retornaram HTTP 429 após as leituras da PR e da lista
de commits da `main`.

O que se pode afirmar sem essa releitura (contexto já verificado em
sessão anterior + evidência do próprio diff da PR, cujas linhas "antigas"
mostram o conteúdo da base `1024de2`):

- `pgs/VERSION` na `main` é `0.0.19`; o README anunciava v0.0.7;
  `build-request.json` menciona v0.0.23; não há tag v0.0.20–v0.0.23.
  (Fatos de 2026-12-06; **não revalidados nesta sessão** por causa do 429.)
- O diff da PR confirma, pelas linhas removidas, que a base tinha
  "Latest public release | PGS v0.0.7" e download de `PGS.v0.0.7.apk`.
- **Pendente de releitura:** conteúdo atual de `CHANGELOG.md` (se já
  registra v0.0.19), de `tools/check.py` (onde encaixar o check novo —
  ver §7), de `website/src/uiText.js` (origem de `currentTag`) e de
  `build-request.json` (estrutura exata do JSON, para o parser do
  script). Também pendente: confirmar que `docs/releases/v0.0.19.md`
  existe, pois a PR passa a referenciá-lo.

## 7. O que foi preparado localmente (sem push)

Diretório: `~/workspace/pgs-p0/01-versao/`

### 7.1 `tools/pgs_version_check.py` (novo, ~13,8 KB)

Script Python 3 (somente stdlib, só lê arquivos, nunca escreve/builda/
publica) que falha — exit 1 — se as referências de versão divergirem.
Uso: `python3 tools/pgs_version_check.py [--root REPO_ROOT] [--require-internal]`.
Assume o layout do repo (vive em `tools/`, raiz = diretório-pai).

Checks implementados:

1. **Fonte pública** — `pgs/VERSION` deve existir e conter uma única
   versão `X.Y.Z`; `pgs/PGS_LAST_VERSION_CODE`, se presente, deve ser
   só dígitos (falha se não for; aviso se o arquivo faltar).
2. **Candidata interna** — `build-request.json` é lido como JSON e a
   versão é buscada nas chaves `version` / `pgs_version` /
   `candidate_version` (inclusive aninhadas) com fallback por regex;
   falha se a interna for **mais antiga** que a pública; avisa se for
   igual; falta do arquivo é aviso por padrão e falha com
   `--require-internal`.
3. **READMEs** (`README.md`, `README.pt-BR.md`) — devem mencionar a
   versão pública e conter o link `releases/tag/v{public}`; qualquer
   versão diferente apresentada como "latest / última versão / download /
   baixar" falha; a versão interna só pode aparecer na mesma linha que
   um qualificador (internal/interna/homologação/validation/candidate/
   "not a public release" etc.); menções históricas (ex.: link para
   `docs/releases/v0.0.7.md`) são permitidas; a versão do jogo-base
   (ex.: 0.439.0) é ignorada por estar em linha de jogo-base.
4. **CHANGELOG.md** — deve registrar a versão pública; não pode ter
   heading de release (`#`, `##` ou `###`) para a versão interna.
5. **Site** (`website/src/uiText.js`) — mesma regra de qualificador
   para a versão interna e de "latest" para versões divergentes; se
   `currentTag` estiver definido no arquivo, seu valor deve ser a
   versão pública; se `currentTag` for apenas referenciado (definição
   em outro lugar), emite aviso pedindo verificação da origem.

Validação do script (fixtures sintéticas em `/tmp`, **não** código do
repo — o repo nunca foi clonado nem executado):

- Fixture no estado pós-PR (pública 0.0.19, interna 0.0.23, READMEs e
  site coerentes): **10 passed, 0 failures, exit 0**.
- Fixture divergente pré-PR (README com v0.0.7 como latest/download):
  **4 failures, exit 1** — detecta a divergência que a PR #241 corrige.
- `python3 -m py_compile`: OK.

Ressalva: a estrutura exata de `build-request.json` e o ponto de
integração em `tools/check.py` **não puderam ser confirmados** (leitura
bloqueada pelo 429). O parser do JSON é tolerante por isso; a integração
sugerida é chamar `pgs_version_check.py` a partir de `tools/check.py`
ou do workflow de CI que roda o job `check` — a confirmar após ler
`tools/check.py` e o workflow.

### 7.2 Este relatório — `RELATORIO-PR241.md`

Este arquivo, com a verificação, o status do CI, a análise de rebase e
as pendências.

## 8. O que falta para a PR #241 entrar

1. **Resolver o job `check` em falha** — ler o log das runs 47612720464
   e 47612732023; verificar se a falha já existe na `main` `55b43b91`
   ou se foi introduzida pela PR. Sem CI verde, `mergeable_state`
   segue `unstable`.
2. **Atualizar a branch para a `main` atual** (`55b43b91`) — rebase ou
   update-branch da `fix/current-version-ledger-20261206` — e confirmar
   que não há conflito nos 3 arquivos (pendente por causa do 429).
3. **Revisão humana** — o Copilot não revisou (cota esgotada); nenhuma
   aprovação registrada.
4. **Website check** exigido no corpo da PR — confirmar que o site
   passa a exibir o texto novo e que `currentTag` resolve para v0.0.19.
5. **Confirmar `docs/releases/v0.0.19.md`** existe na `main` (a PR passa
   a referenciá-lo nos dois READMEs).
6. **Releitura pós-429** de `CHANGELOG.md`, `tools/check.py`,
   `build-request.json` e `website/src/uiText.js` na `main`, para fechar
   as lacunas do §6 e validar a integração do script do §7.1.

## 9. Recomendação

**Não mergear agora.** O conteúdo da PR está correto e coerente — o diff
corrige exatamente a divergência documentada (README/site em v0.0.7 vs
`pgs/VERSION` em 0.0.19), sem tocar código, build ou APK, e preserva o
histórico da v0.0.7 por link. Mas três bloqueios impedem o merge:

- o job `check` do CI está em **failure** no head atual (duas runs);
- a branch está **atrás da `main`** (`55b43b91`, merge #239) e o
  conflito **não pôde ser confirmado nem descartado** (rate limit);
- **não há revisão** (humana ou de bot).

Ordem sugerida: (a) investigar o log do `check` e, se a falha for a
divergência de versão, considerar o `pgs_version_check.py` preparado
aqui como o check permanente que impede regressão; (b) rebase sobre
`55b43b91` + CI novo; (c) revisão humana; (d) merge somente com CI
verde. O script deste item P0-1 já detecta, por si só, a divergência
que a PR corrige — vale incorporá-lo ao CI para que o README não volte
a ficar desatualizado em silêncio.
