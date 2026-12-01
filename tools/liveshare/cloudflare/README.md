# PGS LiveShare — backend privado v1 (tarefa 523)

Implementação independente a partir da interface pública do cliente upstream v0.3.10, commit dbb0be0522e920f29ab1fce0c1f45fa82eb08ebf. Não é o código privado do servidor original. Não há chamadas externas nem importação de dados. Consulte a classe pública LiveShare.java na revisão citada, as referências de origem em [documentação da integração](../../../docs/PGS_UPSTREAM_V0310.md), a atribuição em NOTICE e a licença MIT upstream.

## Contrato
- POST /v1/register: id aleatório, secret aleatório, display_name, interval_s=15. Requer LIVE_ENABLED=true, credencial de inscrição individualmente distribuída (X-PGS-Enrollment) e consent: {version:1,position:true/false,catches:true/false}. Pelo menos um escopo precisa estar autorizado. Não embutir a credencial de inscrição no APK. A instalação original sem consentimento explícito não é aceita.
- POST /v1/events: Bearer secret, v=1, events (até 100). Aceita pos, catch e bye no formato público, valida tipos, coordenadas, idade e campos; aceita somente escopos autorizados. Mantém apenas a última posição, não a trajetória. Deduplica capturas por instalação/eid; respostas 202, 401, 429 e 503. Contagem accepted significa eventos válidos, incluindo reenvios idempotentes.
- PATCH /v1/me: apelido opcional. DELETE /v1/me: revoga credencial e apaga dados ativos via cascade. GET /v1/me: consulta privada, até 100 capturas recentes.
- DELETE /v1/me/position e DELETE /v1/me/catches: revogacao individual, autenticada e irreversivel para a instalacao atual. Apaga o marcador e as coordenadas de capturas, ou apaga o historico de capturas, respectivamente. Disponiveis mesmo com envio desabilitado ou limite atingido. Reativar um escopo requer novo cadastro com consentimento explicito. A interface Android ainda deve integrar essas operacoes.
- GET /v1/admin/map: Bearer ADMIN_SECRET separado, mapa privado (máximo 500 posições/capturas recentes); sem painel público. O operador pode ver os dados consentidos. GET /healthz: health.
- Sem localização física, conta do jogo, e-mail, identificador de aparelho ou token de jogo no esquema. O servidor não pode provar a origem virtual das coordenadas: cliente PGS deve validar isso. Não habilitar antes dos testes de cliente. Apelidos não devem conter dados pessoais. O endereço IP é usado transitoriamente pela infraestrutura para limitar inscrições, não gravado no D1 pelo Worker.
- Posição deixa de ser visível após 120 s; capturas após sete dias; limpeza física no cron de cinco minutos; instalações inativas expiram em 30 dias. Backups/Time Travel e logs de infraestrutura têm retenções próprias, a revisar antes de produção. HTTPS obrigatório em produção, tokens armazenados somente como hash; não registrar corpos ou cabeçalhos.

## Teste e implantação
Node 22.13+ com SQLite embutido: node --test worker.test.mjs. O adaptador de teste executa SQL real SQLite em memória; não substitui os testes no runtime D1/Workers.
O arquivo wrangler.example.json é deliberadamente não implantável sem um D1 isolado. Copiar para wrangler.json localmente, substituir database_id pelo banco exclusivo de homologação, aplicar migrations e configurar ENROLLMENT_SECRET e ADMIN_SECRET como secrets distintos e aleatórios (32+ caracteres). Seguir o Wrangler 4 já utilizado pelo PGS. Validar dry-run, smoke test local e no ambiente isolado. Não usar banco, Worker ou credenciais do feed Hundo. LIVE_ENABLED permanece false até revisão e testes do cliente; não há deploy automático. Verificar limites, custos, retenção/recuperação, autenticação e rate limits no runtime antes de publicar.
Integração Android pendente: consentimento explícito off por padrão e por escopo, endpoint PGS exclusivo, nenhuma inscrição ou transmissão antes do consentimento, nenhum dado de localização física, revogação deve limpar filas e não reenviar nem registrar de novo automaticamente. Sem fallback para Faustus Foundry. Nenhuma modificação no APK/assinatura/atualizador nesta entrega.

O evento de captura aceita latitude e longitude opcionais como par. O cliente deve omitir ambas sem autorização de posição. Para compatibilidade, se chegarem coordenadas válidas nesse escopo, o Worker as descarta antes da gravação. A migração 0002 remove o par dos registros antigos dessas instalações. Aplicar as migrações antes de liberar tráfego. Um relato de captura sem expiração do encontro serve apenas ao histórico.

## Primeira integração Android de homologação

Contas e backup → LiveShare PGS. Abrir a tela não faz requisição. Vincular envia consentimento somente para posição. O operador emite um convite com POST /v1/admin/invites e seu Bearer administrativo. A resposta contém code e expires_at em segundos Unix. Cada código vence em dez minutos e pode cadastrar uma instalação uma vez. O aplicativo recebe somente esse convite. A credencial individual retornada fica no diretório privado que o Android exclui de backups. A inscrição direta de operadores já existentes segue compatível.

Com posição virtual ativa, a tela mostra o ponto selecionado. Cada toque em “Enviar este ponto” envia somente esse marcador e exige recibo accepted=1. O vínculo persiste entre sessões; nenhum envio é automático. Um toque em “Excluir meus dados” abre confirmação e usa DELETE /v1/me. A falha de rede conserva a credencial para nova tentativa de exclusão. Aplicar 0003.sql antes de habilitar convites ou a limpeza agendada. O endereço previsto para homologação é https://pgs-liveshare.lucianotoscano.workers.dev, fixo no cliente, sem redirecionamentos. Verificar o vínculo desse hostname à conta antes de ativar o serviço. Capturas automáticas, histórico no app e homologação ponta a ponta em aparelho continuam pendentes.

## Origem do conteúdo

| Origem | Dados utilizáveis | Destino |
| --- | --- | --- |
| Observação voluntária do próprio aplicativo | posição virtual, horário e atividade; uma captura confirmada pode ter espécie, forma, fantasia, shiny pessoal, IVs, PC, nível e origem | histórico ou mapa privado conforme o consentimento; a tela atual envia apenas posição manual |
| Resposta do servidor original ao cliente da versão 0.3.10 | identificador e credencial por instalação, nome exibido, intervalo, aceite e contagem do lote, possível mensagem de controle | contrato de referência; credenciais não são conteúdo e o aplicativo próprio não se registra nesse serviço |
| JSON público de Hundos já configurado no projeto | encontro ou ponto, espécie, forma, latitude, longitude, expiração, PC e nível; garantia de IV depende do contrato da fonte compacta | Lista do Sniper após validação de origem, precisão e prazo |
| Outras fontes de mapa autorizadas | reide e ginásio com fase e fim; missão, Rocket, Max ou evento com identificador e vigência próprios | futuras camadas independentes; um relato de captura sozinho não demonstra disponibilidade |

A API do cliente original estudado não descreve uma leitura do banco coletivo do operador. Jogadores podem contribuir ao PGS sob as escolhas do próprio aplicativo. Dados de captura com origem incerta ou coordenadas substituídas não devem virar alvos da Lista.
