# PGS — Registro de alterações

**Idiomas:** [🇺🇸 English](CHANGELOG.md) · 🇧🇷 Português (Brasil)

Este registro acompanha **somente** as versões do PGS. Os documentos históricos da base original permanecem disponíveis pelo histórico Git e pelos avisos legais, mas não são releases do PGS.

## Em desenvolvimento — próxima candidata PGS

- Base do jogo 0.441.0 (Lote 0, draft — **CANDIDATA NÃO VERIFICADA**): novo perfil `pgs/native/schema/game/0.441.0.json` (version code 2026120302) construído a partir da referência upstream PGRazor v0.3.13; headers regenerados via `tools/game_update.py generate`. O `verify-input` **não** passou com um input 0.441.0 autorizado assinado pela Niantic, a compatibilidade **não** está declarada, a issue #237 continua aberta e a homologação em aparelho está pendente. O Quest Card está excluído da candidata (bindings `quest_card_cpp`, exclusivos do PGS, não carregados de 0.439.0; a instalação falha de forma fechada). A lista de itens passa a receber o 6º argumento `InventoryGuiContext`; offsets de presente/Pokébola, velocidade máxima de captura via perfil e classe Unity player `W` → `X` portados.
- Auto-Raid: o diálogo "Allow Friend Requests from raid members?" entre confirmar o passe e o lobby agora é respondido com Cancelar (Maybe Later) em vez de parar a execução; pedidos de amizade nunca são ativados por isso.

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
