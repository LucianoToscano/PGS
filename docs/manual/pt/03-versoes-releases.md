# Secção 3 — Versões e releases

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `CHANGELOG.md`, `docs/releases/*`, `docs/pt-BR/releases/*`, `docs/PGS_AUTO_BUILD.md`, `docs/PGS_UPDATE_POLICY.md`, `docs/en/BUILDING.md`, `pgs/VERSION`, `build-request.json`

## Os três eixos de versão

Quem lê o repositório encontra três números diferentes — e nenhum deles
substitui os outros:

| Eixo | Exemplo | O que identifica |
|---|---|---|
| **PGS** (`v0.0.x`) | v0.0.19 (pública) | A linha própria do projeto. É o número do release e do atualizador. |
| **Upstream** (`v0.2.x` / `v0.3.x`) | v0.3.11, v0.2.5 | A base PGRazor integrada. As notas v0.2.0–v0.2.5 em `docs/releases/` são notas **upstream**, não releases PGS. |
| **Jogo-base** (`0.439.0`) | 0.439.0 | A versão do Pokémon GO sobre a qual o PGS é construído. |

Regras de leitura: a versão visível do PGS não equivale à versão do
jogo-base e não substitui o `versionCode` Android. O `versionCode`
Android é um quarto número, monotónico, que impede regressões: cada
release tem de ter um código maior do que o anterior (ver secção 4).

## Versão atual

- **Pública:** v0.0.19 (ver `pgs/VERSION` e a tabela da secção 0).
  Jogo-base 0.439.0, `versionCode` 2026111626.
- **Interna (não pública):** v0.0.23, em homologação. Existe como
  candidata privada (pedido em `build-request.json`; rascunho privado
  assinado, `versionCode` 2026111632), mas **não** é release pública:
  não há tag v0.0.20–v0.0.23, não há nota de release v0.0.23 na main, e
  a aceitação completa em aparelho ainda está pendente.
- **Candidata v0.0.20:** código Android 2026111628, verificada a partir dos recibos mas **não testada em aparelho** e **não publicada**. Foi pedida uma substituição por uma nova candidata v0.0.20 com o código 2026111629 — também não é release pública. Não existe nota de release para v0.0.20, v0.0.21, v0.0.22 nem v0.0.23 em nenhuma pasta de releases.

> **Conflito resolvido aqui:** o README do repositório anuncia v0.0.7 como "latest public release" e o CHANGELOG para em v0.0.7 como última publicada. Ambos estão desatualizados: a versão pública correta é **v0.0.19**, conforme `pgs/VERSION`, a tabela de base de `docs/en/BUILDING.md`, a política de atualização (`docs/`) e os registos de publicação v0.0.8–v0.0.19 em `docs/PGS_AUTO_BUILD.md`. Este manual adota v0.0.19 e não repete v0.0.7 como versão atual. O README e o CHANGELOG precisam de ser corrigidos na origem; o mesmo vale para o site, que se contradiz internamente (o conteúdo diz v0.0.19 e os textos de UI dizem v0.0.7).

## Histórico resumido — PGS v0.0.1 → v0.0.19

Todos os releases abaixo usam o jogo-base 0.439.0. O histórico completo, com notas por versão, fica no Apêndice A; aqui fica a tabela de referência.

| PGS | Android `versionCode` | Estado |
|---|---|---:|
| v0.0.1 | 2026111604 | Primeira versão pública independente |
| v0.0.2 (candidata) | 2026111605 | Candidata; release em rascunho até confirmação em aparelho |
| v0.0.3 | 2026111606 (pedido) | **Candidata planeada, nunca publicada — sem APK gerado ou publicado** (ver abaixo) |
| v0.0.4 | — | **Sem nota — buraco conhecido** (ver abaixo) |
| v0.0.5 | 2026111608 | Publicada (2026-11-28) |
| v0.0.6 | 2026111609 | Publicada (2026-11-28) |
| v0.0.7 | 2026111611 | Publicada (2026-11-30); atualização interna confirmada por capturas do responsável |
| v0.0.8 | 2026111614 | Publicada; E5 pendente |
| v0.0.9 | 2026111616 | Publicada; E5 pendente |
| v0.0.10 | 2026111617 | Publicada; E5 pendente |
| v0.0.11 | 2026111618 | Publicada; E5 pendente |
| v0.0.12 | 2026111619 | Publicada; E5 pendente |
| v0.0.13 | 2026111620 | Publicada; E5 pendente |
| v0.0.14 | 2026111621 | Publicada; E5 pendente |
| v0.0.15 | 2026111622 | Publicada; E5 pendente |
| v0.0.16 | 2026111623 | Publicada; E5 pendente |
| v0.0.17 | 2026111624 | Publicada; E5 pendente |
| v0.0.18 | 2026111625 | Publicada; E5 pendente |
| v0.0.19 | 2026111626 | Publicada; E5 pendente |

Notas sobre a tabela:

- Os códigos 2026111610, 2026111612, 2026111613 e 2026111615 não correspondem a releases públicos: 2026111610 foi o rascunho original da v0.0.7, substituído de forma controlada pelo candidato final com o código 2026111611. Os restantes não têm release público associado nas fontes consultadas — não se inventa aqui uma atribuição.
- As versões v0.3.8-pgs.2 (código 2026111602) e v0.3.8-pgs.3 (código 2026111603) são anteriores à linha pública independente e usam a numeração antiga; a v0.3.8-pgs.3 foi assinada mas não foi testada no aparelho do utilizador.
- O CHANGELOG regista ainda a integração do upstream v0.3.9 na v0.0.7 e a integração candidata do upstream v0.3.11 (Central #529, PR #144) como "Unreleased — next PGS candidate". As secções "Unreleased" do CHANGELOG não são releases: são trabalho por publicar.

## Buraco conhecido — v0.0.4

- **v0.0.3 — candidata planeada, nunca publicada (corrigido após verificação do ficheiro).** A nota `docs/releases/v0.0.3.md` existe e diz explicitamente: "Status: preparation only. No v0.0.3 APK has been generated or published." Incluiria as migrações revistas da PR #52 (identidade de runtime coordenada). Código pedido: 2026111606 (anterior emitido: 2026111605). Os workflows `pgs-v0.0.3-candidate.yml`/`pgs-v0.0.3-release.yml` estão arquivados e a validação 46047731065 passou nas verificações de código mas parou porque o segredo `PGS_INPUT_URL` estava vazio. A divergência EN/PT-BR da nota (1.753 B vs 3.251 B) continua por reconciliar. **v0.0.4 continua sendo o único buraco sem nota.**
- **v0.0.4 — sem nota de release.** Não existe nota de release nem entrada no CHANGELOG para v0.0.4. Só existem os workflows arquivados `pgs-v0.0.4-candidate.yml` e `pgs-v0.0.4-release.yml`. Regista-se como **"sem nota — buraco conhecido"**; não se inventa conteúdo para esta versão. Se um dia for reconstruída a partir do Git/CI, a reconstrução cita as fontes exatas.
- Também não existe nota de release para v0.0.1 em `docs/releases/` (o inventário confirma a ausência); a v0.0.1 está documentada na política de atualização e nos registos de build, não numa nota própria.

## Jogo-base — 0.439.0 suportado, 0.441.0 não compatível

- **Suportado:** Pokémon GO **0.439.0** (código do jogo 2026111602).
  É a base de todas as versões v0.0.1–v0.0.19 e da candidata interna
  v0.0.23.
- **Não compatível: 0.441.0.** O upstream já atualizou para 0.441.0, mas o PGS tem **0 ocorrências** de 0.441.0 no código — o porte (Lote 0) está bloqueado a aguardar o input autorizado, com a issue #237 aberta como único registo no projeto. **Não instale nem anuncie 0.441.0 como suportado** até o porte estar concluído e verificado (ver secção 7).
- O monitor diário de versões oficiais (`docs/PGS_VERSION_MONITOR.md`) e o guia de atualização do jogo (`docs/GAME_UPDATES.md`) descrevem o processo; o estado corrente de cada versão do jogo vive nesta secção, não nesses ficheiros de processo.

## Onde confirmar uma versão

1. Tabela da secção 0 (valores gerados a partir de `pgs/VERSION` e `build-request.json`) — a fonte que vale quando houver divergência.
2. Release GitHub correspondente, com `SHA256SUMS.txt`, `build-info.json` e `PGS.json`.
3. Registo de publicação em `docs/PGS_AUTO_BUILD.md` (release ID, build, commit-fonte e código Android de cada versão v0.0.7–v0.0.19).
