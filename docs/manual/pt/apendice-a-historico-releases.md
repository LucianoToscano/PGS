# Apêndice A — Histórico de releases

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `CHANGELOG.md`, `CHANGELOG.pt-BR.md`, `docs/releases/*`, `docs/pt-BR/releases/*`, `docs/PGS_AUTO_BUILD.md`, `docs/PGS_UPSTREAM_V039.md`, `tools/liveshare/cloudflare/README.md`

## Como ler este apêndice

Há **três eixos de versão** misturados no repositório, e este apêndice os
separa explicitamente:

1. **PGS 0.0.x** — releases do PGS (esta tabela, primeira parte).
2. **Upstream 0.2.x** — notas do projeto de origem, preservadas em
   `docs/releases/v0.2.x.md`. **Não são releases PGS**; só o arquivo
   `v0.2.0.md` traz o aviso no topo. Estão listadas na segunda parte,
   marcadas como upstream.
3. **Jogo** — a versão do Pokémon GO suportada (0.439.0 na pública atual;
   0.441.0 em port no Lote 0, ver secção 11).

A versão **pública atual é a v0.0.19** (`pgs/VERSION` = 0.0.19). A versão
**interna é a v0.0.23** (branch `build/v0.0.23-vgp-catalog-validation`,
head `258ab2db`, 2026-12-04; candidato privado assinado, build
47322658044) — **não é uma release pública**: não há tag v0.0.20–v0.0.23
nem nota de release no `main`.

## Eixo PGS

| Versão | Estado | Detalhes verificados |
| --- | --- | --- |
| v0.0.1 | Publicada (base) | APK completo assinado usado como entrada da v0.0.2; Android code 2026111604 |
| v0.0.2 | Candidata — testes físicos pendentes | Identidade PGS nos controles Java; `versionCode=2026111605`; mesmo certificado; package `com.nianticlabs.pokemongo` |
| v0.0.3 | **Candidata planeada, nunca publicada** | Nota existe (`docs/releases/v0.0.3.md`): PR #52, código pedido 2026111606, sem APK gerado/publicado; validação 46047731065 parou por `PGS_INPUT_URL` vazio |
| v0.0.4 | **Sem nota — buraco conhecido** | Não existe `docs/releases/v0.0.4.md` em nenhuma pasta. Só restam os workflows arquivados `pgs-v0.0.4-candidate/release.yml`. O CHANGELOG salta de v0.0.5 para v0.0.2 sem explicar o buraco |
| v0.0.5 | Publicada — 2026-11-28 | APK assinado, `versionCode=2026111608`; feed Hundo configurado; login Google no build; instalação/abertura confirmadas pelo responsável; sign-in e update no app não verificados |
| v0.0.6 | Publicada — 2026-11-28 | APK assinado, `versionCode=2026111609`; Root installer e módulo; update no app da v0.0.5 confirmado; 9 follow-ups da primeira auditoria aceitos; 5 itens funcionais/Root sem logs detalhados separados |
| v0.0.7 | Publicada — 2026-11-30 | Upstream v0.3.9 integrado (PRs #95, #97, #98); `versionCode=2026111611`; jogo 0.439.0; 11 catálogos de 1.428 mensagens; aceite do atualizador confirmado por capturas do responsável; SHA-256 `551b02f3…` |
| v0.0.8 | Publicada | Nota existe em `docs/releases/v0.0.8.md`. O APK v0.0.8 assinado permanece intacto após a atualização de logo de 30/11/2026 |
| v0.0.9 | Publicada | Nota existe em `docs/releases/v0.0.9.md` |
| v0.0.10 | Publicada — 2026-12-01 | PR #116 integrada (main `e30d3dcc…`); build assinado completo; release 464279713; Android code 2026111617; LiveShare backend v1 em homologação restrita; E5 não realizado |
| v0.0.11 | Publicada | Nota existe em `docs/releases/v0.0.11.md` |
| v0.0.12 | Publicada | Nota existe em `docs/releases/v0.0.12.md` |
| v0.0.13 | Publicada | Nota existe em `docs/releases/v0.0.13.md` |
| v0.0.14 | Publicada | Nota existe em `docs/releases/v0.0.14.md` |
| v0.0.15 | Publicada | Nota existe em `docs/releases/v0.0.15.md` |
| v0.0.16 | Publicada | Nota existe em `docs/releases/v0.0.16.md` |
| v0.0.17 | Publicada | Nota existe em `docs/releases/v0.0.17.md` |
| v0.0.18 | Publicada | Nota existe em `docs/releases/v0.0.18.md`; release anterior à v0.0.19 (ID 464899560; SHA-256 `5c02fbb2…`) |
| v0.0.19 | **Pública atual** | Upstream v0.3.11 (EZ Dailies, VGP+, menu reordenável, GPX, clipboard, hora local); jogo 0.439.0; Android code 2026111626; fonte `ae238e04…`; APK 187.405.334 bytes, SHA-256 `d75f851d…`; aceite E5 pendente |
| v0.0.20 | **Candidata, não publicada** | Registrada em `docs/PGS_AUTO_BUILD.md`: código 2026111628 (depois 2026111629). Não há `docs/releases/v0.0.20.md` nem entrada no CHANGELOG |
| v0.0.21–v0.0.22 | Sem registro | Não há notas de release nem tags |
| v0.0.23 | **Interna, não pública** | Branch `build/v0.0.23-vgp-catalog-validation` (head `258ab2db`, 2026-12-04); candidato privado assinado (build 47322658044); `pgs/VERSION` na branch ainda é 0.0.19; único arquivo no main que a menciona é `build-request.json`. PR #241 propõe corrigir as referências para "interna v0.0.23 / pública v0.0.19" |

Notas:

- As notas v0.0.8–v0.0.18 existem em `docs/releases/` e em
  `docs/pt-BR/releases/`, mas o conteúdo detalhado de cada uma ainda não foi
  reconciliado nesta fusão — a divergência EN/PT-BR é conhecida (ex.: a
  v0.0.3 PT-BR tem 3.251 bytes contra 1.753 da EN; a v0.0.19 diverge em
  praticamente todas as linhas entre EN e PT-BR).
- `docs/en/releases/` só tem `v0.0.2.md` — pasta órfã; as demais notas EN
  vivem em `docs/releases/`, que é, na prática, a pasta canónica.
- O `README.md` ainda anuncia a v0.0.7 como "Latest public release" e o
  `CHANGELOG.md` ainda lista a v0.0.7 como última publicada — ambos
  desatualizados frente à v0.0.19 (ver inventário §3.1). A PR #241 tenta
  corrigir isso.
- O site contradiz-se internamente: `content.*.js` diz v0.0.19 e
  `uiText.js` diz v0.0.7.

## Eixo upstream (não são releases PGS)

| Versão | Conteúdo (resumo) |
| --- | --- |
| v0.2.0 | Research (auto-claim/delete), IVs na lista de armazenamento, Hide overlay, início de rota GPX, copiar coordenadas |
| v0.2.1 | Catch chance, Auto ball, VGP+ auto ball, exibição de IVs, PvP keep, feed PoGoCoordinates, capturas de incenso no VGP+ |
| v0.2.2 | Skip cutscenes, Smart healing, Shundo Sniper (experimental), renomeação de "Location & overlays" para "General Settings" |
| v0.2.3 | Economia de bateria, variedade de arremesso, lista catch-only do VGP+, tela escura do Shundo Sniper |
| v0.2.4 | Relógio local, "Battle until defeated", evoluir antes de transferir, Smart battling; jogo 0.435.2 |
| v0.2.5 | Diagnósticos de hooks, logs com fabricante/modelo do telefone, menos logging repetitivo |

O CHANGELOG EN preserva essas secções com links para as notas completas;
o CHANGELOG PT-BR **não** tem as secções v0.2.x — divergência a corrigir
na fusão do CHANGELOG (inventário §3.4).
