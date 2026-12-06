# 05 — Arquitetura

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `docs/ARCHITECTURE.md` (base `55b43b91`); `pgs/native/README.md`; `docs/PGS_NATIVE_TESTING.md`
- **Versão pública de referência:** {{PGS_PUBLIC_VERSION}} · **Jogo-base:** {{GAME_VERSION}}

## As três camadas

1. **Controles Java** (`pgs/src/dev/pgs`): configurações, menu, overlays, ciclo de vida, estado de localização e notificações.
2. **Pontes Java/ART compiladas:** ciclo de vida do jogo, permissões e integração de localização. O `NativeRuntimeTransport` troca configurações e eventos tipados com o recurso nativo 52.
3. **Runtime C++:** o gerenciador nativo 70 comanda os hosts nativos 60–71 e o catch-wait 58 na thread Unity verificada. Metadados nativos, observadores e leases curtos (primeiro plano/mapa) controlam as operações de jogo.

O empacotamento normal de produção **não inclui** runtime Frida nem assets JavaScript do PGS. Builds explícitos com `--research-runtime` mantêm o agente embutido e as dependências dos probes de pesquisa (survey, cena, interação e câmera). Scripts de pesquisa ficam fora do runtime de produção.

O `nonroot.py` injeta os controles e o runtime em um pacote original do jogo fornecido pelo usuário. O `release_apk.py` monta o conjunto ARM64 suportado em um único APK assinado. Arquivos do jogo são **insumos, não código do repositório**. Monitoramento de aparelho e investigações históricas ficam fora do repositório.

## Limites de compatibilidade

- Preserve nomes internos de pacotes Java, nomes serializados de propriedades, identidade de assinatura e caminhos de assets, salvo migração explícita.
- Campos, métodos, assinaturas de bytes e enums nativos são **específicos da versão do jogo**. Contratos ausentes desativam recursos em vez de autorizar escritas desconhecidas.
- Preserve a tolerância de 1.500 ms na inicialização nativa e a propagação de exceções do runtime. Falhas nativas antigas exigem investigação em aparelho; nenhuma das duas políticas prova segurança universal contra crashes.
- Auto-transfer usa o ID exato capturado e a entrada existente do inventário. Classificação desconhecida, favoritos, ovos e categorias protegidas são mantidos. A proteção de tamanho usa `PokemonCharacterSize(IGameMasterData)` e as constantes validadas `Xxs`/`Xxl`.
- O VGP emite **uma requisição por vez** sob leases de primeiro plano/backend, inclusive com outras telas do jogo abertas. Exclui o encontro manual ativo. Não forja respostas de captura/giro. Resultados desconhecidos pausam o trabalho em vez de tentar de novo às cegas.
- A limpeza de itens usa os limites configurados do inventário e pausa requisições de item com falha. O VGP espera a limpeza antes de escolher outro alvo, com espera limitada.
- Marcadores de UI são projeções normalizadas do alvo ativo do mundo, não objetos de renderização do jogo. Diferenças de câmera/layout exigem verificação em aparelho.

## Dados locais

Entradas do jogo, APKs gerados, credenciais, logs de aparelho, coordenadas, handoffs e material privado de investigação devem ficar ignorados ou fora do checkout. Logs podem conter localização e dados de conta pessoais; higienize trechos antes de compartilhar em issues.

## Runtime compilado e ciclo de pesquisa

A inicialização de produção carrega o núcleo compilado e as bibliotecas ART, prepara as pontes Java e o transporte tipado e arma o gameplay nativo. A ponte de renderização reescrita fornece um limite de thread Unity anexado. O gerenciador configura cada host e publica telemetria de prontidão/erro; callbacks mantêm verificações de dono nativo, lease e GC-root. Auditorias de build rejeitam Frida e assets JavaScript em pacotes de produção.

Os geradores de esquema nativo consomem declarações JSON neutras, não scripts de gameplay aposentados. Preserve as verificações de esquema ao atualizar metadados do jogo: um mock ou build bem-sucedido **não estabelece** compatibilidade com um novo binário do jogo.

O `runtime/bundles.json` e o `script_bundle.py` compõem deterministicamente as dependências dos probes retidos. A pesquisa usa sua ponte Frida fixada e o provisionamento Gadget; essas dependências devem permanecer disponíveis enquanto os probes as usarem. Recibos de produção e recibos de bundle de pesquisa descrevem seleções separadas.

A entrega de localização de pesquisa mantém sua inicialização na thread principal e limpeza própria. A produção usa despacho de ciclo de vida Java compilado e getters ART. As verificações de permissão afetam consultas voltadas ao jogo; as concessões reais do Android não mudam. A publicação de hooks ART e a propriedade de GC-root exigem fixtures nativas dedicadas e verificações em aparelho.

Mantenha estáveis os métodos `public static` de `Control` ao extrair classes de implementação: o transporte compilado e os chamadores de pesquisa compartilham essa API. Chaves persistidas, caminhos de configurações/estado, identidade de assinatura e caminhos de assets do runtime exigem migrações deliberadas.

## Transporte e rotas

- **Transporte tipado 52:** troca configurações/comandos e resultados entre Java e nativo; o gerenciador 70 fornece pulsos na thread Unity. A revogação cancela comandos pendentes sem replay.
- **Rotas no jogo:** o `GameRoutesController` é dono da seleção de descoberta, das execuções limitadas e da propriedade de movimento. O `GameRoutesDialog` é a entrada do menu rápido. É separado de GPX e de Autowalk de PokéStops: cada Rota nativa tem seu próprio início, progresso e ciclo de recompensa. Um endpoint de movimento sozinho não conta como conclusão.
- O host nativo de Rotas 60 compõe captura de serviço validada, definições de Rota enraizadas, descoberta, comandos one-shot, observadores de resultado e rastreamento. Estado desconhecido/obsoleto, pausas do jogo, segundo plano e movimento manual param a automação. A conclusão de recompensa é travada a partir do callback de resposta do servidor correspondente, porque o jogo limpa a Rota atual antes que a sondagem observe o flag de recompensa. Somente telas de recompensa e avaliação abertas por essa automação são dispensadas; nenhuma avaliação é enviada.
- O rastreamento de Rotas também consulta a disponibilidade do serviço de localização do SO no Unity. Enquanto um lease novo de localização sintética está ativo, somente essa consulta aninhada reconhece o provedor sintético. As concessões do Android não mudam; rede, frescor de breadcrumb e verificações de caminho permanecem ativos.

## Propriedade Java

- `VgpController`: guardas/estado/marcadores do runtime e despacho de notificações. `Control` mantém os métodos públicos de ponte e as preferências persistidas. Leituras de cooldown ocorrem antes do lock do VGP; persistência e log de eventos, depois dele. `CatchOutcomeController` é dono dos tokens de toast sob seu lock e das instâncias de toast na thread principal, com uma segunda verificação de permissão antes da exibição.
- Setters de configurações capturam um snapshot sob o lock de estado de `Control` e o enviam ao `SettingsWriter`. Um único drain serializa e grava snapshots fora da thread chamadora, coalescendo mudanças enfileiradas. Exportar/importar descarrega escritas pendentes antes de acessar o arquivo; uma falha de flush aborta o recarregamento. O segundo plano permite um flush limitado de um segundo. A morte abrupta do processo ainda pode perder a última mudança não descarregada; escritas comuns de toggle não bloqueiam mais a UI em I/O de disco.
- `SettingsPanel`: widgets de configurações, construção/atualização de seções nomeadas, tema/insets e sondagem de diálogos de item. Uma pequena interface delega ações de overlay e navegação de volta ao `Pad`. `Pad`: anexação, joystick, launcher e overlays de gameplay, e fecha o dono das configurações ao desanexar. `SettingsUi`: paleta e estilo compartilhados em um só lugar.
- O mapa é dono de projeção, gestos, rotas e seleção. `MapTileSource`: worker limitado, geração de viewport, retries e entrega de UI; `MapTileCache`: limites de memória/disco e validação de tiles; `MapPoiLayer`: marcadores, hit testing e atualização do diálogo de detalhes. Fechar o mapa fecha ambas as fontes e suprime callbacks obsoletos. O código de cache de tiles não tem dependência de `Control`.

## Contas

Os namespaces de conta são capturados uma vez na inicialização do processo. O primeiro perfil usa os arquivos existentes no lugar; os perfis seguintes usam `pgs-accounts-v1/profiles/<UUID>` e SharedPreferences com sufixo. Localização, cooldown, configurações, lugares salvos, posições de overlay, preferências de mapa/feed e rotas GPX têm escopo por perfil. O login criptografado do LivePokeMap permanece global. Somente um SHA-256 da identidade PlayerService do jogo vincula um perfil; o rótulo pode conter o nome do treinador. Nenhuma senha do jogo ou token de provedor é copiado para o store de perfis.

A troca pausa automação e movimento, descarrega escritas pendentes, registra um alvo pendente e chama o wrapper de logout do jogo. Um Future de logout bem-sucedido mais estado desconectado, ou provedor live limpo confirmado e seleção de login em cache após o retorno do wrapper, permite a seleção do alvo. Uma activity não exportada em `:pgs_restart` verifica e encerra o processo principal de saída antes de reabrir o launcher. Isso impede que callbacks obsoletos escrevam no namespace de outra conta. O processo entrante fornece sua localização estacionária preparada para o login; a automação permanece bloqueada até que a identidade PlayerService corresponda. Um login incompatível seleciona o perfil da identidade real e reinicia novamente.

## Mapa de verificação

`python -B tools/check.py` é o portão sem aparelho usado pelo CI.

| Testes | Executor |
|---|---|
| Movimento, rotas, ABI, projeção, estado de localização, câmera/direção | `build.py --test-only` |
| Política de Control, resultados de captura, export/import/reload de configurações, cooldown | `test/test_control_java.py` |
| Settings writer ordenado, coalescência e recuperação de falha | `test/test_settings_writer_java.py` |
| Parsing/filtragem de feed e regras de backup de configurações | `test/test_live_feed_java.py` |
| Parsing/validação de GPX, round-trips e armazenamento de rotas salvas | `test/test_gpx_java.py` |
| Manifesto, empacotamento, montagem de release, entrada privada, bundles de script | Demais arquivos `test/test_*.py` |
| Comportamento de runtime e fixtures de ponte | Cada arquivo `test/*-test.cjs` |
| Compilação Android e validação de lugares salvos | `build.py` completo (também no CI) |

Testes Python e Node são descobertos por convenção de nome, não por allowlist. O portão faz syntax-check de fontes de runtime individuais e de bundles compostos. Offsets nativos, renderização Android, ciclo de vida real do jogo e comportamento de servidor ainda exigem verificação focada em aparelho.

## O que não está aqui

O diário de migração nativa (lotes 4–8, observações datadas de outubro de 2026) **não** foi copiado para esta seção. Ele é histórico de execução e pertence ao **Apêndice C**. O estado atual do piloto nativo (`libpgs-core.so`, Dobby fixado, `pgs_native_api` v2 com `query_feature`) é resumido acima; o detalhe de validação em aparelho vive no Apêndice C.
