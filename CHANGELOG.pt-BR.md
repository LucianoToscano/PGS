# PGS — Registro de alterações

**Idiomas:** [🇺🇸 English](CHANGELOG.md) · 🇧🇷 Português (Brasil)

Este registro acompanha **somente** as versões do PGS. Os documentos históricos da base original permanecem disponíveis pelo histórico Git e pelos avisos legais, mas não são releases do PGS.

## Em desenvolvimento — próxima candidata PGS

- Restante da origem v0.3.12, Lote 12A — Nearby completo (sem o feed iFlowGo): Feeds > Nearby combina os Pokémon selvagens carregados pelo jogo, reides, invasões da Equipe GO Rocket, Max Battles, ginásios e Poképaradas (snapshot nativo somente-leitura a cada 1,5 s enquanto a tela está aberta, slot 30 / frame 28 do transporte) com o feed LivePokeMap (login necessário), do mais próximo ao mais distante, com filtros por tipo e IV mínimo; o tile fino do overlay arrasta, redimensiona e anda ou teleporta com um toque. Max Battles do jogo aparecem sem nenhum feed externo. O feed iFlowGo não foi incluído: ele envia a localização do mapa para um serviço de terceiros sem login, e não existe autorização do dono para ele (triagem do Lote 12). As configurações de presentes de amigos ganham a caixa "Pin postcards for Vivillon medal" (já existia no diálogo Send & Open Gifts). Somente candidata: verificações completas de código/Android, revisão, homologação em aparelho e entrega assinada ainda são necessárias.
- Origem v0.3.14, Lote 10: a fruta padrão do VGP+ aceita até 3 frutas em ordem e usa a primeira que houver em estoque, com as regras Premium e Candy mantendo a fruta própria; os Favoritos passam a ser globais quando as configurações Globais estão ligadas (a lista da conta principal, transferida para a próxima conta principal se ela for excluída), preservando o isolamento por conta nos demais casos; o EZ Dailies espera mais pelo carregamento da batalha em telefone lento (tela de equipe até 45 s, ritmo adaptativo) e espera até 5 minutos pelo mapa antes de andar uma Rota; lotes de presentes pulam postais que o jogo recusa fixar (a fixação para após 3 recusas seguidas) e a batalha até a derrota registra os diálogos de erro do jogo e entra de novo no mesmo ginásio até duas vezes; com a simulação de localização desligada o jogo usa a posição real — VGP+, captura, batalha, cura e ginásio continuam ligados, enquanto caminhar, teleportar, Rotas e as automações que viajam ficam bloqueadas e suas entradas aparecem esmaecidas. As leituras do aparelho expiram após 30 s, os componentes de latitude/longitude só formam uma posição se chegarem na mesma janela de 1 s, e a leitura é descartada ao trocar o modo de localização, ao sair do primeiro plano ou ao trocar de conta. Catálogos de interface: 11 mensagens novas nos onze catálogos (1571 → 1582 cada) — as 6 mensagens novas do Lote 10, 4 fragmentos do diálogo de exclusão e a nota de favoritos compartilhados. Somente candidata: verificações completas de código/Android, revisão, homologação em aparelho (incluindo E5) e entrega assinada ainda são necessárias; a candidata de base do jogo 0.441.0 (#243) continua não verificada.
- Restante da origem v0.3.12, Lote 12B — cache de cenas / desempenho: um único cache compartilhado da cena do mapa (`pgs_scene_cache`, cabeçalho fraco + implementação de 139 linhas) substitui as buscas completas de cena por funcionalidade em ~30 arquivos nativos, com retorno gracioso à busca simples quando o cache não está vinculado; a busca não ordenada FindObjectsByType é preferida quando o jogo a tem, Poképaradas e ginásios compartilham uma busca pela classe base no MapPOI, e no máximo uma busca pesada de cena roda por quadro (claim/pulse); medição opt-in de tempo por quadro (`pgs_pulse_perf`, desligada por padrão — `adb shell setprop debug.pgs.perf 1`, leitura com `adb logcat -s PGSPref`) relata ritmo de quadros e tempo por host nativo em janelas de 5 s. O flag de link de página de 16 KB já existia. Nenhuma mudança de comportamento além do tempo gasto; validação em aparelho pendente. Somente candidata: verificações completas de código/Android, revisão, homologação em aparelho e entrega assinada ainda são necessárias.

- Restante da origem v0.3.13, Lote 9: modo de bolso por proximidade — diálogo preto em tela cheia que oculta as barras de status e navegação, debounce de 500 ms, toque ou perda de foco restaura a tela, sem wake lock, interruptor em Configurações > Exibição e desempenho > Uso da bateria; Skip Cutscenes agora também pula a tela de recompensa de XP; encontros Mateo de rota podem fixar/desafixar postais Vivillon e podem iniciar um encontro a partir de um ginásio sem abrir o ginásio, com a janela de troca Mateo estendida para 225 s; o treino EZ Dailies agora guarda em cache os resultados de busca de cena em vez de varrer a cena a cada quadro. O cache de cenas da origem e sua adoção estão no Lote 12B (ver acima). O Nearby completo está no Lote 12A (ver acima); o compartilhamento Live de encontros segue pendente da triagem anterior. Somente candidata: verificações completas de código/Android, revisão, homologação em aparelho e entrega assinada ainda são necessárias.

- Restante da origem v0.3.12, Lote 8 (Central #576, #575): sincronização de localização entre contas — todas as contas podem usar a localização virtual da conta principal, mantendo a localização salva de cada uma para quando a sincronização estiver desligada; instalação lado a lado com o Campfire mantém a permissão de login compartilhado com o nome PGS; o joystick permanece visível sob os avisos do jogo (progresso de missões, recompensas de itens, insígnias de ginásio) e uma nova linha de log `joystick-visibility` registra por que ele sai do mapa; Nearby contribui apenas com suas regras de visualização sem dependências (`nearby_policy`, 34 verificações de host) — o leitor de snapshot e a interface de mapa estão no Lote 12A (ver acima) e o feed iFlowGo não foi incluído. O ritmo de atualização do LivePokeMap, as regras Global do backup de configurações, a Privacidade do Treinador (em vez do conceal username da origem) e o seletor do run log já estavam presentes ou equivalentes e não foram duplicados. Somente candidata: verificações completas de código/Android, revisão, homologação em aparelho e entrega assinada ainda são necessárias.

- Integridade das exportações (Central #314): backups de configurações e GPX são relidos e verificados por SHA-256 e tamanho; exportações locais Root validam um temporário antes da substituição atômica. Homologação de provedores e aparelho pendente.

- Estatísticas (Central #301): exigem conta verificada, preservam histórico por perfil e valores incompatíveis; falhas de gravação mantêm os dados pendentes e impedem uma troca de perfil sem confirmação da gravação. Nenhuma exclusão automática. Validação em aparelho pendente.

- Mapa mundial: os filtros de camadas podem ser recolhidos e reabertos junto da busca, sem redefinir as camadas selecionadas nem ocultar o estado dos dados próximos (Central #233). Verificação visual no Android pendente.

## Em desenvolvimento — segunda auditoria

- Auto Raid não avança recompensas por trás de outra janela. Ao fechar o aviso manualmente, o fluxo normal pode continuar; um prazo limitado informa o bloqueio. A classe exata da janela Lucky Egg e a recusa automática ainda não foram verificadas.
- Evita ações duplicadas de recompensa no mesmo tick e repetição da confirmação final; preserva as regras de revogação e consumo da sessão.
- Limita consultas de prontidão do mapa à cadência de descoberta; um novo bloqueio tem seu próprio prazo, sem herdar o tempo de busca anterior.
- Skip Cutscenes restaura a tela de recompensas quando outra janela assume a entrada. Fixtures de regressão cobrem essas situações; não há alegação de teste físico ou medição de FPS.

## v0.0.7 — 30/11/2026

- Integração da origem v0.3.9, Auto Max, Tour de Poképaradas, gatilhos VGP+, trava direcional, Ovo da Sorte de amizade, contador de encontros, fundo IV, recuperação, cooldown e categorias de automação.
- PRs #97 e #98 incluídas: 11 catálogos de 1428 mensagens. Build completo assinado Root e sem Root aprovado; versionCode não-root 2026111611. Candidata anterior 2026111610 arquivada intacta.
- Capturas e confirmação do responsável em 30/11/2026 demonstram o download pelo atualizador da v0.0.6 e a abertura do PGS v0.0.7. Homologação da atualização interna concluída. Login separado, funcionamento individual das ferramentas, revisão visual de idiomas e testes Root em aparelho não foram verificados independentemente. Os recibos originais permanecem intactos.
- [Notas bilíngues completas](https://github.com/LucianoToscano/PGS/releases/tag/v0.0.7).

## v0.0.6 — 28/11/2026

- Atualização do feed de Hundos a cada 60 segundos, referências externas corrigidas e testes de regressão do Worker.
- Melhorias no build permanente, monitoramento da origem e retenção de 90 dias dos backups de código; recuperação de falhas temporárias nas dependências Maven fixadas.
- Publicados APK sem Root assinado (versionCode `2026111609`), instalador Root e módulo, com recibos e checksums.
- Capturas do responsável confirmam atualização interna da v0.0.5 e preservação da sessão e das configurações. Nove pendências da primeira auditoria aceitas pelo responsável; cinco itens funcionais/Root não possuem registros detalhados separados.
- [Notas bilíngues completas](https://github.com/LucianoToscano/PGS/releases/tag/v0.0.6).

## v0.0.5 — 28/11/2026

- APK Android completo recompilado e assinado, com pacote e certificado existentes; versionCode `2026111608`.
- Feed de hundos do PGS configurado e login Google pelo navegador habilitado no build.
- Instalação e abertura confirmadas pelo responsável do projeto; login Google e atualização interna ainda não verificados separadamente.
- Release estável do GitHub para o atualizador interno existente.

## Em desenvolvimento

- Identidade pública PGS consolidada no README, site, arte oficial, contribuição e documentação.
- Preservação das interfaces JNI, caminhos de runtime e preferências existentes até migração compatível e testada.
- Testes automáticos para impedir regressão de identidade, versão ou links de instalação.

## v0.0.2 — Candidata completa

- Pokémon GO `0.439.0`; pacote `com.nianticlabs.pokemongo`; `versionCode=2026111605`.
- Reorganização de identidade PGS, traduções e links públicos sem alterar a assinatura existente.
- APK completo e assinado: https://github.com/LucianoToscano/PGS/actions/runs/45980315394
- SHA-256 do APK: `91865f6242519091a771617f962f17620405624a4a56addec0909d2cdf6b68c1`.
- Release privado em rascunho. **Ainda não há confirmação de instalação e login em aparelho real.**

Consulte [LICENSE](LICENSE) e [THIRD_PARTY.md](THIRD_PARTY.md) para os avisos e condições legais.
