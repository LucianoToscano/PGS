# PGS — prévia Android vetorial isolada (#558)

Aplicativo separado `dev.pgs.map.preview` para avaliar MapLibre Native real sem alterar o pacote, assinatura, atualizador, código ou dados do jogo. Não é a versão oficial do PGS. Não solicita localização, credenciais ou feed; usa apenas cartografia pública OpenFreeMap e a coordenada explicitamente selecionada. A rede vê a área visualizada. Nenhum download offline em lote.

- OpenGL ES, MapLibre Native 13.7.1 fixado, ARM64, AGP 8.13.2 e Gradle 8.13; min SDK 28. Target 34 é provisório para esta prévia local, não decisão do produto. Não vincular essas dependências ao build oficial sem medir APK, memória, recursos, JNI, conflitos AndroidX e ciclo de vida.
- Paletas claro/escuro próprias; 15 camadas vetoriais; fonte TileJSON `https://tiles.openfreemap.org/planet` e glifos Noto Sans. Botão "Base padrão" alterna o estilo oficial OpenFreeMap para diagnóstico de estilo. Não representa fallback raster do jogo.
- Tela útil preenchida, pesquisa direta por coordenadas, zoom, pin de seleção, centralização, troca de tema, botão fechar e atribuição. Sem teleporte, POI real, automação, login, integração Unity, ícone oficial ou afirmação 1:1.
- O CI gera APK de prévia **debug independente** e verifica composição/bytes. O artefato não deve entrar no atualizador. Antes de homologar: instalar separadamente, testar rede/desconexão, arrastar, zoom, trocar tema, girar aparelho, retomar após background, selecionar coordenadas, observar atribuição, falhas gráficas e memória. Registrar captura e versão Android. Compilação não prova renderização.
- Próximo passo: encapsular renderizador e integrar os dados/camadas do mapa atual no pipeline real (incluindo Root) após testes de GPU/ABI/recursos. PR #145 Asset Manager ainda precisa de resolução dos conflitos e validação runtime. #118/#119 já integradas em #161; #558 permanece em andamento.

Fontes: https://maplibre.org/maplibre-native/android/examples/getting-started/ ; https://maplibre.org/maplibre-native/docs/book/platforms/android/android-build-flavors.html ; https://central.sonatype.com/artifact/org.maplibre.gl/android-sdk-opengl/versions ; https://openfreemap.org/quick_start/ ; https://gradle.org/release-checksums/ ; https://developer.android.com/build/releases/agp-8-13-0-release-notes

## Segunda etapa — diálogo real dos controles

O módulo `controls` compila as classes reais do diretório `pgs/src`, incluindo WorldMapDialog, MapPoiLayer, MapProjection, o seletor, as rotas e o gerenciador compartilhado de sprites. O aplicativo de teste é separado: `dev.pgs.vector.preview`, ARM64, debug. Não substitui nenhum APK oficial.

- Abra o tema claro ou escuro; ative as camadas de pontos demonstrativos e, em Filtros, "Mapa vetorial experimental". O fundo MapLibre é opt-in; a rede recebe a área exibida. Nenhum dado de conta, posição real ou ponto do jogo é solicitado.
- O Canvas original mantém os gestos e a projeção Mercator. O SDK recebe somente centro e escala do mapa; a cartografia vetorial só é revelada após um quadro completamente renderizado e verificação de três pontos de referência com tolerância de 3 pixels. Zoom global, falha, carregamento e desalinhamento usam raster. Essa verificação não substitui medição em aparelho; investigar transições, cintilação e renderização do TextureView.
- Marcadores fictícios, rotas e ações locais: não há movimento real. Recursos gráficos existentes são reutilizados na prévia; o produtor Unity não é executado. O módulo não muda os empacotadores Root/nonroot nem inclui o SDK no APK oficial.
- Antes de homologar: comparar temas, habilitar/desabilitar camada vetorial, clicar em cada marcador, testar zoom/pan rápido, seleção, S2 e edição de rotas; validar fallback sem rede e zoom global, retornar de segundo plano, verificar atribuição, memória e fluidez. Medir a diferença de tamanho somente quando o pacote oficial tiver integração equivalente.
- PR #145 foi integrada: a origem de sprites do mapa compartilha PgsAssetManager. A exatidão dos sprites nativos no jogo ainda precisa de validação runtime.
