# Apêndice D — Ferramentas e backends

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `tools/hundo-feed/README.md`, `tools/hundo-feed/cloudflare/README.md`, `tools/liveshare/cloudflare/README.md`, `docs/PGS_AUTO_BACKUP.md`, `docs/PGS_AUTO_SYNC.md`, `docs/PGS_UPSTREAM_V0310.md`



## Hundo feed — coletor (`tools/hundo-feed/`)

Publica o formato JSON PGS `v:1` existente. Trocar de provedor ou de
cobertura de mapa exige apenas uma atualização de servidor; o APK e a URL
pública do feed permanecem os mesmos.

- **Configuração do servidor:** instale `hundo_feed.py` em
  `/opt/hundo-feed/hundo_feed.py`; configure `/etc/hundo-feed.env` pelo
  exemplo, preservando `HUNDO_OUT`; use `HUNDO_PROVIDER=pogocoordinates`
  e `POGO_TOKEN` com o valor bearer sem o prefixo. Mantenha o modo do env
  em 600. Reinicie com `systemctl restart hundo-feed`.
- **Fontes mescladas:** `HUNDO_SOURCES` (ex.: `pogocoordinates,citymaps`)
  roda várias fontes em um processo, cada uma com seu intervalo e back-off,
  para que um cooldown longo de um provedor nunca trave as outras. Após
  cada rodada, o coletor publica a lista mesclada: `hundos` tem uma linha
  por encounter ID (fontes anteriores vencem duplicatas) e `spots` tem
  spawns de fontes sem encounter ID.
- **Modo exato (produção):** `POGO_COORDINATE_MODE=exact` usa oito grandes
  regiões mundiais e `/reveal/{code}` para coordenadas exatas. O rollout de
  marcadores aproximados causou misses repetidos no Pixel (um alvo com mais
  de 26 minutos restantes tinha o marcador a 329,5 m do local revelado); a
  produção voltou ao modo exato. A saída marca a lista com
  `coordinate_precision=exact`.
- **Modo mapa (diagnóstico):** `POGO_COORDINATE_MODE=map` coleta
  coordenadas aproximadas do marcador (`apx_lat`, `apx_long`) em uma lista
  separada `map_candidates`, excluída de `hundos`. Comparações ao vivo
  mediram offsets de aproximadamente 149 a 475 metros. Builds PGS
  existentes ignoram `map_candidates`. Um teste de regressão impede que
  marcadores aproximados voltem a entrar em `hundos`.
- **VIP:** a tabela de associação VIP lista 500 resultados de mapa por
  lookup e allowance alta de revelação de coordenadas **sem quota numérica
  documentada**; 1.500 alvos de coordenadas exatas permanecem não
  verificados. Um teste de 50 reveals com espaçamento de 1 s atingiu
  HTTP 429 após 28 reveals com sucesso. A configuração implantada ficou em
  25 novos reveals exatos por ciclo de 120 s, com espaçamento de 2 s.
  São configurações locais do coletor, não quotas documentadas do provedor;
  cooldowns 429 continuam valendo e o throughput sustentável de longo prazo
  não está estabelecido.
- **Provedor legado:** `HUNDO_PROVIDER=livepokemap` mantém o coletor
  original; restaurar essa configuração não estabelece que o provedor está
  saudável — a antiga conta de produção retornava HTTP 403.
- **Verificação:** `python3 -B -m unittest discover -s tools/hundo-feed
  -p 'test_*.py'`. Os testes usam fixtures, sem requisições de rede ou
  credenciais. Evidências de deploy ao vivo e recibos de limpeza pertencem
  a artefatos internos, não a notas públicas de release.

## LiveShare — backend privado v1 (`tools/liveshare/cloudflare/`, tarefa 523)

Implementação independente a partir da interface pública do cliente
upstream v0.3.10 (commit `dbb0be05…`). **Não é o código privado do servidor
original.** Não há chamadas externas nem importação de dados.

- **Contrato:** `POST /v1/register` (id e secret aleatórios, `display_name`,
  `interval_s=15`; requer `LIVE_ENABLED=true`, credencial de inscrição
  individual `X-PGS-Enrollment` e consentimento por escopo; pelo menos um
  escopo autorizado; sem consentimento explícito, a instalação original não
  é aceita); `POST /v1/events` (Bearer secret, até 100 eventos; aceita
  `pos`, `catch` e `bye`; mantém só a última posição, não a trajetória);
  `PATCH /v1/me` (apelido opcional); `DELETE /v1/me` (revoga e apaga dados
  ativos); `DELETE /v1/me/position` e `/v1/me/catches` (revogação individual
  e irreversível); `GET /v1/me` (consulta privada, até 100 capturas
  recentes); `GET /v1/admin/map` (Bearer `ADMIN_SECRET` separado, mapa
  privado, máx. 500 posições/capturas; sem painel público); `GET /healthz`.
- **Privacidade:** sem localização física, conta do jogo, e-mail,
  identificador de aparelho ou token de jogo no esquema. O servidor não pode
  provar a origem virtual das coordenadas: o cliente PGS deve validar isso.
  Apelidos não devem conter dados pessoais. O IP é usado transitoriamente
  pela infraestrutura para limitar inscrições, não gravado no D1 pelo
  Worker. Posição deixa de ser visível após 120 s; capturas após sete dias;
  limpeza física no cron de cinco minutos; instalações inativas expiram em
  30 dias. HTTPS obrigatório em produção; tokens armazenados somente como
  hash; não registrar corpos ou cabeçalhos.
- **Homologação (01/12/2026):** Worker `pgs-liveshare`, URL
  `https://pgs-liveshare.lucianotoscano.workers.dev`, deploy
  `338071ae…`, banco isolado `pgs-liveshare-homolog`, migrações 0001–0003
  aplicadas. `LIVE_ENABLED=false` até revisão e testes do cliente; sem
  deploy automático. Gate de runtime isolado: 22/22 casos; smoke HTTP
  fechado: 9/9. A entrega da candidata v0.0.10 (PR #116, release 464279713)
  ajustou `LIVE_ENABLED=true` apenas para homologação restrita a convite
  individual e consentimento explícito; nenhum convite válido foi emitido,
  nenhum registro real, banco verificado vazio.
- **Integração Android:** menu único "Compartilhamento no mapa ao vivo" em
  Contas e backup (a entrada separada "LiveShare PGS" foi removida após
  revisão de homologação). Consentimento explícito off por padrão e por
  escopo, endpoint PGS exclusivo, nenhuma inscrição ou transmissão antes do
  consentimento, nenhuma localização física, revogação limpa filas e não
  reenvia nem registra de novo automaticamente. Sem fallback para Faustus
  Foundry. Cadastro automático limitado permanece fechado por padrão na
  configuração versionada. Capturas automáticas, histórico no app e
  homologação ponta a ponta em aparelho continuam pendentes.
- **Painel privado do operador:** console em `GET /admin`
  (`admin-panel.mjs`), sem dependências externas; o operador informa o
  `ADMIN_SECRET` só na memória da sessão para consultar o mapa e emitir
  convites individuais de 10 minutos. **Não confundir liberação controlada
  de cadastro com homologação E5.**

## MapLibre preview (`tools/maplibre-preview/`)

Aplicativo separado `dev.pgs.map.preview` para avaliar o MapLibre Native real sem alterar o pacote, a assinatura, o atualizador, o código ou os dados do jogo. **Não é a versão oficial do PGS.** Não solicita localização, credenciais ou feed; usa apenas cartografia pública OpenFreeMap e a coordenada explicitamente selecionada. A rede vê a área visualizada. Nenhum download offline em lote.

- MapLibre Native 13.7.1 fixado, ARM64, AGP 8.13.2, Gradle 8.13; min SDK 28. Target 34 é provisório para esta prévia local, não decisão do produto. Não vincular essas dependências ao build oficial sem medir APK, memória, recursos, JNI, conflitos AndroidX e ciclo de vida.
- Paletas claro/escuro próprias; 15 camadas vetoriais; fonte TileJSON `https://tiles.openfreemap.org/planet`, glifos Noto Sans. Sem teleporte, POI real, automação, login, integração Unity, ícone oficial ou afirmação 1:1.
- O CI gera APK de prévia **debug independente** e verifica composição/bytes. O artefato não deve entrar no atualizador. Compilação não prova renderização; homologação em aparelho (rede/desconexão, zoom, rotação, background, atribuição, memória) continua pendente.
- Segunda etapa: módulo `controls` compila as classes reais de `pgs/src` (WorldMapDialog, MapPoiLayer, MapProjection, rotas, sprites) num app de teste separado `dev.pgs.vector.preview`, com camada vetorial opt-in e verificação de 3 pontos de referência (tolerância de 3 pixels). PR #145 integrada (PgsAssetManager compartilhado); exatidão dos sprites nativos no jogo ainda precisa de validação runtime. #558 em andamento.

## Auto-backup (`PGS AUTO BACKUP`)

Cria uma cópia temporária do código-fonte rastreado na main, usando as
regras de exclusão de `tools/source_bundle.py`. Não recebe Secrets, não
modifica branches e não inclui histórico Git, APKs ou chaves de assinatura.
As regras de exclusão são preventivas e não substituem revisão de conteúdo
sensível antes de commits.

- **Execução:** manual (Actions → PGS AUTO BACKUP → Run workflow → main)
  ou semanal, aos domingos às 11:43 UTC (08:43 em Fortaleza), habilitada
  por padrão. Configure `PGS_AUTO_BACKUP_ENABLED=false` para desativar o
  agendamento.
- **Arquivos:** `PGS-source-tools.zip` (snapshot de fonte e ferramentas),
  `SHA256SUMS.txt` (hash verificado antes do upload) e `SOURCE_COMMIT.txt`
  (commit exato do snapshot). Verificação em Linux:
  `sha256sum -c SHA256SUMS.txt`.
- **Retenção:** o artefato fica disponível por 90 dias (sujeito ao limite
  de retenção do GitHub). O ZIP não substitui backup completo de Git,
  credenciais, releases ou armazenamento externo. Não restaure sobre uma
  árvore de trabalho com alterações locais.

## Auto-sync (`PGS AUTO SYNC`)

Monitoramento upstream **somente leitura** (ver secção 11): consulta a
referência pública `refs/heads/main` do repositório de origem em `NOTICE`,
sem baixar ou executar código ou APKs, sem escrever no repositório e sem
mesclar alterações.

- **Execução:** manual (Actions → PGS AUTO SYNC → Run workflow) ou
  diária, às 10:17 UTC (07:17 em Brasília/Fortaleza), habilitada por
  padrão. Configure `PGS_AUTO_SYNC_ENABLED=false` para desativar o
  agendamento.
- **Interpretação:** `unchanged` (SHA igual à referência auditada) ou
  `review_required` (SHA diferente, precisa de análise em branch
  independente). Falhas de rede e referências inválidas falham o job, sem
  inventar resultados. Este monitor não verifica versões do Pokémon GO, não
  integra alterações automaticamente e não publica artefatos.
- **Forks e branches:** o mesmo agendamento compara referências públicas
  de branches com o inventário histórico de 27/11/2026 (ver Apêndice B).
  Nenhum segredo, API paga ou permissão de escrita é necessário.
