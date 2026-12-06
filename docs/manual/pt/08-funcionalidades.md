# 08 — Funcionalidades

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `website/src/featureGuides.js` e `website/src/featureGuides.pt-BR.a–d.js` (fonte canônica dos guias); `website/src/content.en.js` e `website/src/content.pt-BR.js` (resumos dos grupos de configurações); `docs/PGS_WIKI_INDEX.md`
- **Versão pública de referência:** {{PGS_PUBLIC_VERSION}} · **Jogo-base:** {{GAME_VERSION}}

## Regra desta seção (fase 1)

Esta seção é **somente um índice com resumo de 1–2 linhas por guia**. Os guias completos vivem no site, em `website/src/featureGuides.js` (EN) e `featureGuides.pt-BR.a–d.js` (PT-BR), e **não foram copiados** para cá: copiar à mão criaria uma segunda cópia que voltaria a divergir. A fonte canônica continua sendo `featureGuides*.js`. A geração de arquivos `.md` a partir dos guias fica para a **fase 2** (gerador a partir do código do site).

Os guias são abertos no site por `?guide=<id>` (ex.: `lucianotoscano.github.io/PGS/?guide=cooldown`). O índice do wiki (`docs/PGS_WIKI_INDEX.md`) também aponta para eles por URL.

## Índice dos guias

| Guia (`id`) | Resumo |
|---|---|
| `location-joystick` | Joystick relativo à câmera, teleporte e caminhada ociosa; toque no mapa do jogo anda, teleporta ou faz os dois com toque duplo. |
| `world-map` | Mapa-múndi no app: viewport, gestos, busca de lugares, camadas próximas e seleção de destinos. |
| `hotspots-favorites` | 15 hotspots curados (14 + Ronton, Kiritimati, v0.3.13) e lugares favoritos, cada teleporte com estimativa de cooldown antes. |
| `autowalk-gpx` | Autowalk por rotas GPX salvas: planejamento, execução e armazenamento de rotas. |
| `in-game-routes` | Rotas no jogo: descoberta, execução limitada e recompensas; separado de GPX e de Autowalk de PokéStops. |
| `mateo-gift-exchange` | Troca de presentes com o Mateo em Rotas, nas configurações de Go Plus, Stops e Itens. |
| `cooldown` | Overlay e histórico de cooldown: estimativa local, não garantia; registro do tempo desde a última ação. |
| `catching` | Captura: Quick Catch, avaliação de arremesso (Nice/Great/Excellent), Always Curveball, Always Hit e bônus experimental de AR+. |
| `auto-throw` | Arremesso automático e Catch on Map: arremessa por você, com ordem de prioridade de até três berries. |
| `transfer-rules` | Transferência de novas capturas abaixo de 90% IV, com regras de sempre manter (shiny, lendário, evento, fantasia, fundo, XXS, XXL, 0% IV) e Keep for PvP por ranking de liga. |
| `virtual-go-plus` | Virtual Go Plus: captura Pokémon selvagens próximos só com bolas vermelhas e gira PokéStops; começa desligado e para quando o app vai para segundo plano. |
| `vgp-plus` | VGP+: regras de bola, berry, arremesso, doce e bola automática, captura Pokémon de incenso e pode girar discos de ginásios próximos. |
| `gym-slotter` | Gym Slotter e Berry Feeder: ocupa vagas de ginásio e alimenta berries nos ginásios. |
| `buddy-emotion` | Buddy Emotion Engine: constrói o humor do companheiro com snapshots, carinho e alimentação de berries com reserva. |
| `daily-incense-session` | Sessão diária de incenso: caminhada iniciada manualmente de até 15 minutos, com detecção de pássaro galariano que para a caminhada e o VGP e alerta para captura manual. |
| `remote-gym-feeding` | Alimentação remota de ginásios: um lote para os ginásios defendidos, usando Nanab, Razz e Pinap opcional acima das reservas. |
| `gift-batch` | Lote de presentes: envia e abre presentes com contagens confirmadas de enviados/abertos e botão de parada. |
| `batch-evolution` | Evolução em massa: prévia de um lote marcado e evolução de cada Pokémon elegível uma vez, sem a cutscene; sem Lucky Egg automático. |
| `shundo-sniper` | Shundo Sniper (experimental): teleporta para Pokémon 100% IV e verifica cada um por shiny, segurando um shiny até o fim do cooldown. |
| `go-wild-safari` | Go Wild (novembro de 2026): preferências de Safari Ball, desligadas por padrão, para Pokémon Mighty no VGP+ e na bola automática. |
| `event-boxes` | Abertura de caixas de evento: o abridor de caixas do Halloween 2026 permanece listado para quando suas caixas estiverem no mapa. |
| `inventory-cleanup` | Limpeza de inventário: limites configurados de itens e pausa de requisições de item com falha. |
| `friend-gifts` | Presentes de amigos: abre e envia presentes, com stickers opcionais, e inicia o envio/abertura de presentes. |
| `egg-incubation` | Incubação de ovos: auto-incubação somente com a incubadora ilimitada, por menor ou maior distância. |
| `battles` | Batalhas: Team Rocket, ginásios, raids e Dynamax, cada um com suas opções de ataque. |
| `auto-raid` | Auto-Raid: encontra a raid correspondente mais próxima já carregada pelo jogo, viaja até ela, espera jogadores suficientes, batalha e tenta a captura bônus; nunca usa Remote Raid Pass. |
| `smart-battling` | Smart Battling: preenche o time com counters e troca durante batalhas de ginásio e Rocket. |
| `smart-healing` | Smart Healing: usa a mistura de poções e revives que menos desperdiça. |
| `skip-cutscenes` | Pular cutscenes: Quick Catch e evolução em massa dispensam as telas pós-captura e a cutscene de evolução. |
| `battery-local-time` | Bateria e hora local: exibição da hora local e do contador de encontros nas configurações de Localização e Mapa. |
| `research` | Pesquisa de campo: auto-claim de pesquisas concluídas, exclusão das tarefas marcadas e captura de encontros de pesquisa aguardando, sem a tela de encontro. |
| `hide-overlay` | Ocultar overlay: esconde o painel do PGS na tela do jogo. |
| `livepokemap-feeds` | Feeds do LivePokeMap: avistamentos remotos a partir de assinatura própria separada, ou PoGoCoordinates. |
| `settings-search` | Busca de configurações: digite em Search settings no topo das Configurações para ir direto a qualquer configuração. |
| `settings-backup` | Backup de configurações: exportação/importação de `PGS-settings.json` na pasta de arquivos externos do jogo; copie o arquivo para outro lugar antes de desinstalar. |
| `pgs-root` | PGS Root: instalador e módulo Zygisk para o jogo oficial — ver seção 09. **Não lançado** (ver seção 09). |
| `accounts` | Contas: troca de conta com namespaces isolados por perfil, reinício do processo e verificação de identidade — ver seção 05. |

## Cobertura e lacunas

- Total indexado: **37 guias**. A contagem do inventário (~30 guias) era uma estimativa anterior; os 37 `ids` acima são a lista da fase 1.
- Nem toda funcionalidade tem guia: o Shiny Scanner (experimental, verificação de shinies em 80 m sem capturar) e o Spawn Booster (experimental, 80 m) são descritos no conteúdo do site (`content.en.js`), mas não têm `id` próprio nesta lista. Se ganharem guia no site, entram aqui na revisão seguinte.
- Divergências de conteúdo entre o guia do site e o comportamento real (por exemplo, o guia `pgs-root` dizer "não lançado" enquanto o FAQ do site cita ativos Root na v0.0.19) são registradas na seção correspondente (09), não resolvidas por esta seção.

### Modo de bolso e menu rápido

Com o modo de bolso ligado, cobrir o sensor por meio segundo abre uma janela preta em tela cheia. Toque nela ou descubra o sensor para voltar. Um toque mantém a tela disponível até o sensor ser descoberto. O brilho e as barras da janela do jogo são preservados. O teste de uso em aparelho está pendente.

O menu rápido já oferece **Enviar e abrir presentes** e **Capturar somente shinies**. Cada entrada pode ser ocultada e reordenada nas configurações. O treino do líder consulta o resultado no máximo uma vez por segundo.

### Frutas, favoritos e tarefas diárias

Em VGP+, escolha até três frutas padrão em ordem de preferência. A primeira em estoque é usada. A regra Premium usa Fruta Frambo Dourada e a regra Candy usa Fruta Caxí. Os favoritos acompanham a conta principal enquanto as configurações globais estão ligadas. Ao desligá-las, cada perfil volta à sua lista.

A Rota Diária espera o mapa por até cinco minutos. Com o mapa visível, procura a rota por até 30 segundos. O treino aguarda até 45 segundos após a última tentativa de iniciar a batalha. Os limites de presentes aparecem no estado da operação. A homologação em aparelho e a execução completa na localização real estão pendentes.
