# Apêndice C — Diário de migração nativa e notas de engenharia

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `docs/NATIVE_MIGRATION.md` (1.502 linhas), `docs/engineering/*` (23 ficheiros, inventariados por nome/tamanho/tema no inventário §2.6), `pgs/native/README.md`, `docs/MAINTAINABILITY.md`

> **Isto é histórico, não estado atual.** Este apêndice resume um diário de
> execução e notas de trabalho. Não descreve como o runtime funciona hoje —
> isso é a secção 5 (Arquitetura) e `docs/ARCHITECTURE.md`. Não copie
> observações datadas deste apêndice como se fossem o comportamento atual.

## O diário: `docs/NATIVE_MIGRATION.md`

O maior ficheiro `.md` do repo (80.260 bytes, 1.502 linhas, 46 headings):
o diário do piloto de migração nativa, com observações datadas de
2026-10-26 a 2026-10-29 e lotes 4–8.

| Parte do diário | Conteúdo |
| --- | --- |
| Primeira fronteira e inventário de migração de funcionalidades | Mapeamento das funcionalidades a migrar para código nativo compilado |
| Instruções de build e gates de migração | Como compilar o piloto; estado de validação em 2026-10-26; gates de release |
| Fronteira de credenciais | Separação entre credenciais e código migrado |
| Lotes 4–8 (observações de 2026-10-27) | Execução lote a lote do piloto |
| Checks de piloto (2026-10-27) | Inventário, IV e contas; presentes recebidos; berries de encontro; raid/ginásio/Dynamax; política de ação Rocket; controlador de combate Rocket; presentes/stickers enviados; execução de auto-transferência |
| Funcionalidades 24–47 | Conclusão direta de captura (24); política, requests e marcadores VGP (25, 26, 28); gate de comando de Rotas no jogo (27); inspeção e resultados de candidato VGP (29, 30); cena e descoberta de inventário VGP (31); inventário pré-arremesso e cooldown de giro VGP (32); controlador VGP consolidado (33, 34); inspeção de fatos de auto-transferência (35); conclusão de resumo ordinário (36); conclusão/recuperação de detalhes pós-captura (37, 38); canvas de captura e polling de inventário (39); descoberta de candidato de captura (40); amostragem contínua de câmera (41); entrega compilada de localização Android (lote 42); handoff compilado de login Google (lote 43); snapshots de POI do mapa (42, lote 44); estado e ações de Rotas (43, lote 45); descoberta e migração de cache de Rotas (lote 46); captura de serviço de Rotas (lote 47) |
| Continuação noturna após o lote 47 | "Em progresso; não é uma afirmação de conclusão" |
| Cutover compilado (2026-10-29 20:54Z) e verificação de cutover de produção (21:42Z) | Integração do cutover só-compilado; artefato local instalado final (21:46 UTC); limpeza do repositório e padrão compilado |

**Desfecho registrado no diário:** o cutover de produção compilado
aconteceu em 2026-10-29. A partir daí, hosts nativos e pontes Java/ART
compiladas substituem as fábricas JavaScript de produção (ver secção 14).

## Notas de engenharia (`docs/engineering/*`)

23 ficheiros, 151.074 bytes no total. São **notas de trabalho de tarefas
específicas**, não documentação canónica. Foram inventariadas por
nome/tamanho/tema; a fusão completa exigiria leitura integral de cada uma.
Agrupadas por tema:

### Mapa — #558 (4 ficheiros)

- `map-fullscreen-vector-558.md` (2.984 B)
- `map-visual-rework-558.md` (3.025 B)
- `map-vector-lightweight-558.md` (2.660 B)
- `map-review-preview-558.md` (1.556 B)

### Quest card / quest preview / quest tweaks (9 ficheiros)

- `quest-tweaks-preview-525.md` (20.473 B) — o maior do grupo; tarefa #525
- `quest-tweaks-limbo-action-proposal.md` (7.250 B) — proposta limbo
- `quest-preview-v014-shared-reader.md` (4.678 B)
- `quest-preview-v013-field-failure.md` (2.652 B)
- `quest-preview-v012-homologation-feedback.md` (2.108 B)
- `quest-card-v017-foreground.md` (2.665 B)
- `quest-card-v018-icon-only.md` (2.119 B)
- `quest-card-v016-egg-construction.md` (1.349 B)
- `quest-card-reward-binding.md` (1.288 B)

### Upstream v0.3.11 (4 ficheiros)

- `upstream-v0311-java-automation.md` (1.153 B)
- `upstream-v0311-java-ui.md` (1.610 B)
- `upstream-v0311-native.md` (1.285 B)
- `upstream-v0311-root-tests.md` (1.194 B)

### VGP Explorer nativo — #496 (1 ficheiro, o 2.º maior `.md` do repo)

- `vgp-explorer-native-496.md` (67.806 B)

### Avulsos (5 ficheiros)

- `native-asset-manager-537.md` (17.810 B) — gestor de assets nativos #537
- `arena-review-cff0690.md` (1.522 B)
- `updater-policy-505.md` (1.527 B) — política do updater #505
- `qa-release-map-regressions-2026-12-02.md` (1.067 B) — regressões de mapa
  na release (2026-12-02)
- `joystick-v013-quest-correction.md` (1.293 B) — correção joystick v0.13 /
  quest

### Notas de uma tarefa (não são secções)

- `docs/PGS_V009_P0_BACKUP_INVENTORY.md` (7 linhas) e
  `docs/PGS_POCKET_MODE_544.md` (9 linhas, Central #544 — modo bolso por
  proximidade) são notas de uma tarefa: no manual, uma linha de histórico,
  não uma secção.

## O que fica fora do manual

As notas de `docs/engineering/*` ficam como notas de trabalho; o manual
referencia-as aqui, não as copia. O `design.md` fica como documento de
design separado (o mock com `v0.1.8`, versão que nunca existiu como
release, corrige-se lá, não no manual).
