# Homologação do mapa — prévia de controles convencional

A prévia MapLibre Native da PR #163 contém um SDK separado. Para avaliar o modo vetorial leve no pipeline usado pelos controles Android e pelo payload Root, esta etapa utiliza o APK de prévia já produzido por pgs/build.py, sem Gradle ou JNI adicional.

- Pacote independente dev.pgs.preview, assinado apenas com chave local de desenvolvimento; não substitui o jogo nem o PGS oficial.
- Abra os botões "Review map — light/dark" (ou "Homologar mapa — claro/escuro"). O diálogo real abre com a cartografia vetorial leve e sete marcadores fictícios. Não há GPS, autenticação ou movimento real. A área de demonstração é enviada ao provedor cartográfico.
- Em Filtros, desligue o modo vetorial para comparar o raster; ligue Mapa clássico para comparar a paleta original. Teste cada marcador, zoom, pan, favoritos, GPX, S2, seleção/cópia de coordenadas, abrir/fechar, tema, rotação e ausência de rede. O fallback deve permanecer operante.
- A prévia MapLibre Native continua separada em dev.pgs.vector.preview. Não é preciso instalar o SDK no jogo para comparar o visual.
- Registrar Android/modelo, capturas nos dois temas, memória, desempenho, falhas, atribuição e diferenças em relação às referências oficiais. A aprovação física não é simulada pelo CI.
- A tarefa #558 mantém pendências de correspondência 1:1, categorias/sprites Unity exatos e MapLibre Native oficial. A prévia homologa somente o recorte do mapa leve, não essas metas completas.
