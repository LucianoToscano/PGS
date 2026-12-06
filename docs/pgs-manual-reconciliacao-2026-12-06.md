# Reconciliação — conflitos resolvidos na fusão do Manual Único do PGS

Base: main `55b43b91` (2026-12-06). Inventário: `INVENTARIO.md`.
Regra: reconciliar, não concatenar. Onde as fontes divergiam, escolheu-se a
versão com evidência; a decisão e a evidência ficam registradas aqui.
Nada do repo foi apagado — ver `REDIRECIONAMENTOS.md` para o plano de
remoção com stubs.

## R-01 — Versão pública: v0.0.7 vs v0.0.19

| | |
|---|---|
| **Divergência** | `README.md:27` e `README.pt-BR.md:27` anunciam v0.0.7 como "Latest public release"; `website/src/uiText.js` diz v0.0.7; `docs/PGS_UPDATE_POLICY.md`, `website/src/content.*.js` e `docs/en/BUILDING.md` dizem v0.0.19. |
| **Decisão** | **v0.0.19** é a versão pública. |
| **Evidência** | `pgs/VERSION` = `0.0.19`; tabela de base de `docs/en/BUILDING.md` (v0.0.19, jogo 0.439.0, versionCode 2026111626, APK SHA-256 `d75f851d…`); registos de publicação v0.0.8–v0.0.19 em `docs/PGS_AUTO_BUILD.md`; release GitHub `v0.0.19` (2026-12-02). |
| **Onde ficou** | Secção 0 (tabela gerada), §03, §04. A correção na origem (README, CHANGELOG, `uiText.js`) é trabalho no repo, fora desta tarefa — o check P0 continua a falhar nesses ficheiros até lá. |

## R-02 — Versão interna v0.0.23

| | |
|---|---|
| **Divergência** | `build-request.json` regista v0.0.23; nenhum `.md` a menciona como interna; a PR #241 tenta corrigir as referências. |
| **Decisão** | v0.0.23 é **interna, em homologação, não é release público**. Candidata assinada (build 47322658044, versionCode 2026111632, APK 187.720.555 bytes, SHA-256 `f1c6af05…`), aceite total em aparelho pendente. |
| **Evidência** | `build-request.json` (main); documento "PGS Auditoria e Controle de Versões 2026-12-06" enviado pelo responsável; PR #241 (aberta, não mergeada, CI `check` em falha, rebase pendente). |
| **Onde ficou** | Secção 0, §03, Apêndice A. |

## R-03 — Três versões de `BUILDING.md`

| | |
|---|---|
| **Divergência** | `docs/BUILDING.md` (14.468 B, guia completo EN) vs `docs/en/BUILDING.md` (4.237 B, guia curto com tabela de base) vs `docs/pt-BR/BUILDING.md` (tradução do curto). Praticamente todas as linhas diferem. |
| **Decisão** | Fundir: o guia completo como corpo da §06; a tabela de base passa a ser **gerada** (placeholders) na Secção 0 e na §06. |
| **Evidência** | Tamanhos e diff medidos no inventário §3.2. |
| **Onde ficou** | §06. |

## R-04 — Três versões de `PGS_UPDATE_POLICY.md`

| | |
|---|---|
| **Divergência** | `docs/` (PT-BR, referência v0.0.19, próximo código 2026111627) vs par EN/PT-BR (parado em v0.0.7, próximo código 2026111612). |
| **Decisão** | Fundir numa só política (§04), com v0.0.19 como referência; detalhes exclusivos de uma versão preservados e assinalados (ex.: validação v0.0.3 / `PGS_INPUT_URL`). |
| **Evidência** | Inventário §3.2; `docs/PGS_UPDATE_POLICY.md:11`, `docs/en/PGS_UPDATE_POLICY.md:80–84`. |
| **Onde ficou** | §04. |

## R-05 — Jogo-base: 0.439.0 vs 0.441.0

| | |
|---|---|
| **Divergência** | Todo o repo perfila 0.439.0; o upstream v0.3.13 já atualizou para 0.441.0; nenhum `.md` menciona 0.441.0. |
| **Decisão** | **0.439.0 é a base suportada. 0.441.0 NÃO é compatível** — Lote 0 bloqueado no passo 1 aguardando input autorizado; issue #237 aberta. |
| **Evidência** | `search_code "0.441.0"` = 0 ocorrências; Lote 0 (`~/workspace/pgs-pgrazor-lotes/lote-0-4410.md`): 588 bindings mudam, Unity W→X, `InventoryGuiContext` 6º arg, offsets gift/Pokeball, diálogo friend-request no Auto-Raid. |
| **Onde ficou** | Secção 0, §03, §07 (estado "em port" com data), §11. |

## R-06 — v0.0.3: "sem nota" corrigido após verificação do ficheiro

| | |
|---|---|
| **Divergência** | A tarefa inicial dizia "sem nota"; o inventário listava `docs/releases/v0.0.3.md` (EN 1.753 B / PT-BR 3.251 B, divergentes). |
| **Decisão** | **v0.0.3 é candidata planeada, nunca publicada.** A nota existe e diz: "Status: preparation only. No v0.0.3 APK has been generated or published." Incluiria as migrações da PR #52; código pedido 2026111606. |
| **Evidência** | Leitura direta de `docs/releases/v0.0.3.md` na main (verificado 2026-12-06 durante a construção); validação 46047731065 parou por `PGS_INPUT_URL` vazio. |
| **Onde ficou** | §03, Apêndice A. A divergência EN/PT-BR da nota continua por reconciliar. |

## R-07 — v0.0.4: o único buraco sem nota

| | |
|---|---|
| **Divergência** | Não há nota de release nem entrada no CHANGELOG para v0.0.4. |
| **Decisão** | Registar **"sem nota — buraco conhecido"**, sem inventar conteúdo. |
| **Evidência** | Tentativa de reconstituição: só existem os workflows arquivados `pgs-v0.0.4-candidate.yml` / `pgs-v0.0.4-release.yml` (listados em `docs/PGS_AUTO_BUILD.md:47`); nenhuma tag/release/commit com conteúdo de v0.0.4 foi encontrado nas fontes consultadas. |
| **Onde ficou** | §03, Apêndice A. |

## R-08 — CHANGELOG EN vs PT-BR

| | |
|---|---|
| **Divergência** | EN tem secções "Unreleased", v0.0.7–v0.0.2 e v0.2.0–v0.2.5 (upstream); PT-BR não tem v0.2.x nem a secção "versão 0.3" e agrupa "Em desenvolvimento" de forma diferente. |
| **Decisão** | O manual separa os três eixos (§03 + Apêndice A): PGS 0.0.x, upstream 0.2.x–0.3.x (marcado "não é release PGS"), jogo-base. |
| **Evidência** | Inventário §3.4; headings de `CHANGELOG.md` verificados. |
| **Onde ficou** | §03, Apêndice A. |

## R-09 — Releases misturadas e em falta

| | |
|---|---|
| **Divergência** | `docs/releases/` mistura PGS 0.0.x com upstream 0.2.x; faltam v0.0.1, v0.0.4, v0.0.20–v0.0.23; `docs/en/releases/` só tem v0.0.2; v0.0.3 PT-BR tem quase o dobro da EN. |
| **Decisão** | Apêndice A tabela os três eixos separadamente, com os buracos explícitos (R-06, R-07); v0.0.20 candidata (código 2026111628, não publicada, não testada em aparelho) e v0.0.23 interna registadas como tal. |
| **Evidência** | Inventário §2.5, §3.5; `docs/PGS_AUTO_BUILD.md:129`. |
| **Onde ficou** | Apêndice A. |

## R-10 — Site como quarta cópia (guias de funcionalidades)

| | |
|---|---|
| **Divergência** | ~37 guias vivem só em `website/src/featureGuides*.js`; o inventário estimava ~30; nenhum existe em `.md`. |
| **Decisão** | Fase 1: §08 é **índice com resumo de 1–2 linhas por guia** (37 `id`s verificados contra `featureGuides.js`), fonte canónica continua sendo o site. Geração de `.md` a partir dos guias fica para a fase 2. |
| **Evidência** | Contagem de `id:` em `featureGuides.js` = 37 (verificado 2026-12-06). |
| **Onde ficou** | §08. Correção aplicada: hotspots "14" → "15 (14 + Ronton, Kiritimati, v0.3.13)", porque o lote 1 (#233, mesclado) já adicionou Ronton. |

## R-11 — PGS Root: lançado vs não lançado

| | |
|---|---|
| **Divergência** | `docs/ROOTED.md` afirma que a v0.0.6 publica `PGS-Root.apk`/`PGS-Root-module.zip` e o FAQ do site afirma ativos Root na v0.0.19; o README do instalador e o guia do site dizem "PGS Root (not released)". |
| **Decisão** | **Não resolvido — registado como conflito aberto.** A §09 mantém "não lançado" conforme a tarefa, e assinala a contradição. |
| **Evidência** | Inventário §3; relatório da secção 5–9. |
| **Onde ficou** | §09, §08. **Precisa de decisão do Luciano.** |

## R-12 — Proximity pocket mode: versão própria vs upstream

| | |
|---|---|
| **Divergência** | O PGS já tem `ProximityPocketMode.java` próprio; o upstream v0.3.13 traz outra implementação (PR #38). |
| **Decisão** | Não portar às cegas; a §11 regista paridade a verificar. |
| **Evidência** | Auditoria jpitty03/PGRazor 2026-12-06. |
| **Onde ficou** | §11. |

## R-13 — Arquivo Mestre / BDPG / Central só no Drive

| | |
|---|---|
| **Divergência** | Arquivo Mestre (BDPG, migração PGBR/PokeSearch/PvPPokeGo, 565 tarefas Central) só existe no Google Drive; no repo só há `docs/pt-BR/central/auditoria-2026-12-02.md` (6 linhas). |
| **Decisão** | §01 traz **resumo de 1 página com link** para o Drive (ID `1aevHU4NLUb_GBcwyK7bWHQFXr259F92d`); nada copiado para o repo, para não criar segunda cópia divergente. |
| **Evidência** | Inventário §4; cópia local `~/workspace/user/files/Arquivo-Mestre-PGS.md`. |
| **Onde ficou** | §01. |

## R-14 — O que não existe em lado nenhum (secções criadas, não fundidas)

| Item | Decisão | Onde ficou |
|---|---|---|
| Riscos (banimento, takedown, redistribuição do APK modificado) | Secção nova, factual, sem garantias inventadas | §12 |
| Segurança / reporte de vulnerabilidades | `SECURITY.md` **não existe** no repo; P0 preparou um (`~/workspace/pgs-p0/03-governanca/SECURITY.md`); reporte via GitHub Security Advisory + Discord; **nenhum e-mail inventado** | §12, §13 |
| Guia de instalação para o utilizador final | Criado a partir de fragmentos (README, BUILDING, ROOTED, FAQ do site); o que não está verificado fica explícito | §02 |
| Política de upstream | Criada a partir de `PGS_UPSTREAM_V03*.md` + R1247 + lotes 8–10 | §11 |
| Matriz de homologação E5 | **Pendente, não afirmada.** O manual regista "E5 pendente" por versão e deixa a matriz como pendência explícita | §02, §03, §04, Apêndice A |
| Governança (CODEOWNERS, Dependabot, CodeQL, templates de issue) | Preparados no P0, **não existem no repo**; registados como tal com as decisões pendentes | §13 |

## Conflitos NÃO resolvidos (com o que falta)

1. **PGS Root lançado vs não lançado (R-11)** — falta decisão do Luciano.
2. **Nota v0.0.3 EN vs PT-BR** (1.753 B vs 3.251 B) — falta ler e reconciliar os dois textos linha a linha.
3. **Notas de release v0.0.8–v0.0.18 EN vs PT-BR** — listadas como "nota existe"; divergência por nota não reconciliada.
4. **Resumos da §08** — redigidos a partir dos `id`s e do `content.en.js`; validação linha a linha contra o `summary` de cada guia em `featureGuides.js` ainda por fazer (fase 2).
5. **Apêndice C** — notas de `docs/engineering/*` agrupadas por tema a partir do inventário; fusão completa exige ler os 23 ficheiros.
6. **Códigos Android 2026111612, 2026111613, 2026111615** — sem release público associado nas fontes consultadas; registados como sem atribuição.
7. **Versão mínima do Android** — nenhuma fonte verificada a regista; a §02 não assume nenhum número.
8. **README, CHANGELOG e site continuam errados na origem** (R-01) — a correção é trabalho no repo; o manual não os corrige.
9. **`design.md` (mock v0.1.8)** — fica como documento de design separado; o mock corrige-se lá, não no manual.
