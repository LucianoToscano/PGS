# 11 — Upstream (jpitty03/PGRazor): política de integração

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `docs/PGS_UPSTREAM_V039.md`, `docs/PGS_UPSTREAM_V0310.md`, `docs/PGS_UPSTREAM_V0311.md`, `docs/PGS_AUTO_SYNC.md`, `docs/engineering/upstream-v0311-*.md`, Central R1247, Lote 0 (`~/workspace/pgs-pgrazor-lotes/lote-0-4410.md`)

## Princípios

1. **Paridade antes de portar.** Nenhuma versão upstream é integrada às
   cegas: o delta é revisado commit a commit, comparado com a base PGS e
   adaptado à estrutura migrada do projeto.
2. **Preservar a identidade PGS.** Pacote Android (`com.nianticlabs.pokemongo`),
   certificado permanente, origem do atualizador, nomes de artefatos, espaços
   de configurações e dados de conta não mudam por causa de um port.
3. **Nada é publicado pelo port.** Toda integração é candidata de origem
   (source) até passar por CI, revisão, build assinado e aceite em aparelho.
   Nenhum documento de integração afirma homologação em dispositivo.
4. **Monitoramento é só leitura.** O workflow `PGS AUTO SYNC` consulta
   apenas a referência pública `refs/heads/main` do repositório de origem
   registrado em `NOTICE`, sem baixar ou executar código ou APKs, sem
   escrever no repositório e sem mesclar alterações. Quando o SHA muda, o
   resultado é `review_required`: revisão humana em branch independente.
5. **O que não se importa, registra-se.** Funcionalidades recusadas ou
   adiadas ficam documentadas com o motivo (ver "Não importado" abaixo),
   para que uma futura integração comece do ponto certo.

## Regras de mapeamento de origem

Use a estrutura de diretórios existente do PGS, pacote Java `dev.pgs`,
bibliotecas nativas `libpgs-core.so` e `libpgs-art.so`, prefixo de assets
`assets/pgs`, funções nativas `pgs_*` e constantes `PGS_*`. Alguns tipos já
migrados têm grafia exata (por exemplo, `PGS_MetaApi`,
`PGSRuntimeTransportSample`): use as declarações reais, não uma substituição
global às cegas. Preserve arquivos sem identidade obsoleta nos nomes,
proveniência externa, avisos de copyright, pacote Android, certificado
permanente, configurações de build e atualizador, dados de conta e o feed
público Hundo.

## Estado por versão upstream

| Versão upstream | Estado em 2026-12-06 |
| --- | --- |
| v0.3.9 | **Integrada.** PR #95, merge na main em `82d94836…`; localização PR #97. Delta de 12 commits, 100 caminhos alterados. Publicada na PGS v0.0.7 (build assinado 46454169215). |
| v0.3.10 | **Integrada como candidata, com recusa explícita.** Documento `docs/PGS_UPSTREAM_V0310.md` (tag `dbb0be05…`, 2026-12-01). Egg Preview, Vivillon postcards, autowalk/notificação e updater portados; **LiveShare e seus produtores nativos de registro de captura não foram importados** (ver abaixo). |
| v0.3.11 | **Integrada.** Central #529 / PR #144. Delta de 15 commits (tag `a50ce945…`), base main `501bb8fe…`. EZ Button Dailies, fundos de captura, quick controls, reorder de menu, mapa GPX, clipboard teleport, hora local de favoritos, regras premium independentes, correções Rocket e atualizações Root. 52 mensagens adicionais nos 11 catálogos. Publicada na PGS v0.0.19. |
| v0.3.12 / v0.3.13 | **Integração em lotes, ~70%.** 7 lotes (Central R1247): lotes 1–5 mesclados (#233, #234, #235, #238, #239, CI 5/5); lote 6 (#240, exportação in-app) em draft, em revalidação (CI 4/5); lote 7 (#242, Mateo/rotas) em draft (CI 5/5 no head atual). |
| v0.3.14 | **0% integrada.** Lançada em 2026-12-06 às 05:41 UTC. Nenhum lote de port iniciado. |
| v0.2.0–v0.2.5 | **Eixo histórico, não releases PGS.** Notas preservadas em `docs/releases/v0.2.x.md` com aviso de que não são releases PGS (ver Apêndice A). |

## Lote 0 — base do jogo 0.441.0 (bloqueado)

O upstream v0.3.13 já atualizou para o jogo 0.441.0 (commit `ef0bc217`),
que muda bindings (Unity player W→X, 6º argumento de
`InventoryGuiContext`, offsets de presente/Pokébola, diálogo de pedido de
amizade do Auto-Raid). O PGS tem **0 ocorrências** de `0.441.0` no código;
a base suportada continua sendo o jogo **0.439.0**.

O Lote 0 (atualizar a base do jogo para 0.441.0 antes dos lotes 8–10) foi
autorizado pelo responsável em 2026-12-06, mas a execução está
**bloqueada no passo 1: não há input autorizado de 0.441.0 disponível em
nenhuma fonte acessível** (build-inputs de draft não listáveis, nenhum input
local, nenhum asset público). A preparação está completa em
`~/workspace/pgs-pgrazor-lotes/lote-0-4410/` (PORT-PLAN,
CANDIDATE-PROFILE-NOTES, DRAFT-PR, EXECUTION-STATUS). A triagem mediu
**588 bindings** que mudam de 0.439.0 para 0.441.0, e o `quest_card_cpp`
do PGS não tem equivalente upstream. Nenhuma compatibilidade com 0.441.0
é afirmada até que o Lote 0 seja executado e validado.

## Lotes planejados

| Lote | Escopo | Estado |
| --- | --- | --- |
| 0 | Base do jogo 0.441.0 | Autorizado; bloqueado aguardando input autorizado |
| 8 | Restante da v0.3.12 | Planejado, após o Lote 0 |
| 9 | Restante da v0.3.13 | Planejado, após o Lote 8 |
| 10 | v0.3.14 | Planejado, após o Lote 9 |
| 11 | Fechamento (revisão final, documentação, limpeza) | Planejado |

Próxima fila após os lotes (Central): #575 Nearby, #578 performance,
#320 jogo 0.441.0 e #576 contas — ordem a confirmar pelo responsável.

## Não importado (decisões registradas)

- **LiveShare upstream (v0.3.10):** não importado. O upstream usa o padrão
  habilitado e envia posição/atividade/capturas/apelido para
  `live.faustusfoundry.com` após um aviso; o protocolo do servidor está em
  repositório privado upstream. Uma revisão separada exigiria opt-in explícito
  (padrão desligado), propriedade/destino verificados, escopo, minimização de
  dados, retenção limitada, exclusão/revogação, comportamento offline/falha
  e nenhuma transferência de localização real, ID de conta ou token. O PGS
  construiu, em vez disso, seu próprio backend LiveShare privado (ver
  Apêndice D). Não ligar compartilhamento silenciosamente nem afirmar
  compatibilidade com base no título da release.
- **PR #12 upstream (pacote de 70 arquivos):** somente a camada visual de
  IVs foi portada; o restante exige revisão própria. Não importar
  integralmente (ver Apêndice B).
- **PR #2 upstream:** fechado sem merge; pacote antigo e amplo. Não
  reaplicado (ver Apêndice B).

## Gates de integração

Antes de qualquer merge: todos os checks de origem, modelo nativo host e
sintaxe de folhas, fixtures de presente/lote/transporte, compilação Android
e inventário de branding/referências. Verificar que não há branding legado
indesejado nem endpoint de rede novo. A validação em aparelho (login,
funcionalidades individuais, Root) é um gate separado e não é substituída
por CI. Não marcar "Validar" antes da entrega assinada real e dos gates
aplicáveis.
