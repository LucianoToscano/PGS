# Mapa vetorial leve — candidato ao empacotamento existente (#558)

A PR #163 integrou uma prévia MapLibre Native 13.7.1 com os controles reais do PGS. Ela não pode ser simplesmente misturada ao DEX e payload Root: o SDK depende de AAR, recursos Android, bibliotecas nativas e dependências transitivas. Este caminho alternativo foi escolhido para permitir uma avaliação do visual vetorial no empacotamento atual, sem alterar a assinatura, o APK de jogo ou o carregador Root.

## Implementação
- Opção experimental em Filtros, desligada por padrão e guardada por conta. Modo clássico, leve e MapLibre Native (apenas prévia) são exclusivos.
- A cartografia usa OpenFreeMap / OpenMapTiles e o formato MVT 2.x, desenhado em blocos de 256 px pelo Canvas Android; a geometria do nível 14 é redesenhada para os níveis 15–19 (não uma ampliação de imagem). Temas claro/escuro e rótulos simples. Não é MapLibre Native nem cópia 1:1 do site oficial.
- Aproveita a projeção, o mapa em tela cheia, as camadas, os sprites, o GPX e o gerenciador de tiles existentes. Não muda coordenadas nem ações de movimento.
- Cache separado de dados vetoriais: teto de 16 MiB/128 arquivos e 24 h; LRU de geometria de até 6 MiB estimados/8 entradas, além do LRU compartilhado de bitmaps já existente. Dados limitados a 4 MiB por tile, 16 mil feições e 200 mil vértices; validação de protobuf/índices/comandos, HTTPS de host fixo, sem redirecionamento e sem prefetch. Quando ativo, evita iniciar downloads raster concorrentes; pode mostrar raster em cache durante o carregamento; falha atual retorna ao raster.
- Nenhuma imagem adicional, JNI, JavaScript, SDK ou chave de API. A atribuição ao OpenFreeMap, OpenMapTiles e OpenStreetMap permanece visível; o serviço recebe a área cartográfica visualizada. Dados de conta e POI não entram no pedido de tiles.

## Evidência necessária antes da homologação
JVM para decodificação e escala, CI Android/Root e pacote dos controles. Em aparelho, conferir cartografia real, contraste, rótulos, parques, água, rodovias e edifícios; zoom/pan, antimeridiano, ausência de rede, cache, fallback, temas, alternância e fluidez. Medir delta DEX/APK e memória. O CI de compilação não prova pixels de GPU, cobertura de todas as cidades, paridade de sprites Unity ou homologação. O modo leve não substitui o objetivo separado de incorporar o SDK MapLibre Native no host oficial.

Referências: https://github.com/hyperknot/openfreemap/blob/main/README.md ; https://mapbox.github.io/vector-tile-spec/ ; https://openmaptiles.org/docs/schema/ ; https://openmaptiles.org/docs/terminology/maxzoom/
