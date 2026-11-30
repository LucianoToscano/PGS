# Central PGS Online

A Central usa o Worker `pgs-central` e o D1 `pgs-central`. O site e as APIs compartilham a mesma revisão. O endereço da Central permite consultar o catálogo sem login. Edições, histórico e configuração usam autenticação. O manifesto da PWA e os ícones de instalação são públicos.

## Continuação da V34

O arquivo `PGS_Central_V34.html` é a origem da interface e dos 480 registros. O catálogo inclui os 380 registros da V31 e 100 entradas de auditoria. O script extrai a interface, prepara os módulos privados e gera a carga inicial com os registros completos. O catálogo mantém as opções de visualização e indica quando o progresso ainda não foi medido. A preparação requer Python 3 e Pillow.

```sh
umask 077
python3 central-online/prepare_catalog.py /caminho/PGS_Central_V34.html /caminho/privado/pgs-central
node --test central-online/*.test.js
```

O script interrompe a preparação quando os blocos de dados, estilo ou interface têm uma estrutura diferente da esperada. Confira os pontos de integração na V31, preserve os recursos visuais do arquivo e teste a interface antes de publicar. Mantenha a V33, o módulo gerado e `seed.json` fora do repositório público.

O Worker usa os módulos preparados pelo script, o vínculo D1 `DB` e o vínculo `FILES` com o R2 privado `pgs-data`. A migração para a V34 preserva o histórico da V31, marca a revisão canônica em `catalog_baseline_revision` e guarda o SHA-256 em `catalog_source_sha256`. Ela só grava sobre a revisão de origem verificada. O registro V33 que usava o ID 381 passou a 472 para preservar o histórico de IDs da Central. As referências relacionadas usam o novo ID.

## Acesso

A sessão de navegador dura 60 dias e usa cookie `Secure`, `HttpOnly` e `SameSite=Strict`. O primeiro dispositivo gera um código de aprovação, que é o SHA-256 de um segredo aleatório retido naquela aba. Depois de confirmar a identidade do solicitante no canal autorizado, registre `pair:<hash>` em `central_config`, com validade Unix em segundos. O navegador troca o segredo por uma sessão em uma operação atômica. Os dispositivos já autenticados podem emitir convites de uso único de dez minutos.

A integração por ferramenta usa um `Bearer` aleatório de 256 bits, com SHA-256 em `central_config` sob `agent:<hash>` e validade Unix em segundos. O acesso autorizado à conexão Cloudflare permite provisionar um código temporário para cada sessão de trabalho e revogá-lo removendo apenas a sua chave. O valor original permanece em memória ou em arquivo local privado durante a sessão de teste ou edição. Convites, cookies e tokens expiram e o D1 guarda seus hashes.

## API

| Operação | Rota | Condição |
| --- | --- | --- |
| Consultar estado | `GET /api/state` | `If-None-Match` opcional. |
| Sincronizar edições | `PATCH /api/state` | Envie `revision` e `changes` com `id`, `before` e `after` completos. A API aceita alterações independentes e devolve os IDs em conflito. |
| Consultar catálogo oficial | `GET /api/baseline` | Retorna a lista oficial usada para recuperação. |
| Consultar tarefa | `GET /api/tasks/:id` | Retorna a tarefa e o ETag da revisão usada. |
| Criar ou editar tarefa | `PUT /api/tasks/:id` | Envie `If-Match` e `{"task":{"id":…}}`. Os campos enviados são mesclados. |
| Excluir tarefa adicionada | `DELETE /api/tasks/:id` | Envie `If-Match`. Registros da edição oficial ficam no catálogo e podem ser arquivadas como concluídas. |
| Consultar versões | `GET /api/history`, `GET /api/history/:revision` | Lista ou baixa a revisão completa. |
| Consultar alterações da tarefa | `GET /api/tasks/:id/history` | Use `before` para percorrer as revisões anteriores. |
| Exportar | `GET /api/export` | JSON de backup com a revisão atual. |
| Importar | `POST /api/import` | Envie `If-Match` e `{"tasks":[…]}`. A importação atualiza por ID, preservando registros ausentes no arquivo. |
| Recuperar | `POST /api/restore` | Envie `If-Match` e `{"revision":…}`. Cria uma revisão com os dados recuperados e preserva tarefas adicionadas posteriormente. |
| Criar carga inicial | `POST /api/seed` | Requer credencial de ferramenta, `If-None-Match: *` e o JSON preparado da edição oficial. |
| Consultar fontes | `GET /api/sources` | Lista as referências GitHub usadas para auditorias. |

Em conflito, a API retorna HTTP 409. Busque a revisão atual e compare a tarefa antes de reenviar. Para auditorias, use `auditKey` estável para impedir duplicatas e registre a origem da descoberta separadamente da evidência de implementação no PGS. Para concluir uma tarefa pela interface ou pela API, registre `auditSources`, `auditDecision`, `evidence` com um PR, commit ou release do PGS, `auditTests` e `auditConfirmed: "yes"`. A Central valida o preenchimento. A confirmação das evidências cabe a quem faz a revisão.

Cada gravação com mudança de dados aciona o histórico no D1 na mesma transação. Use a recuperação na Central para corrigir tarefas e o Time Travel do D1 para recuperar o banco inteiro. A PWA exige conexão para abrir o catálogo e mantém rascunhos no navegador até confirmar a gravação no D1. Exporte a revisão atual antes de um procedimento de recuperação.

## Conversas no ChatGPT

O endpoint MCP do plugin **Controle Geral PGS** é `https://pgs-central.lucianotoscano.workers.dev/mcp`. Na versão web do ChatGPT, um administrador ou proprietário adiciona o servidor como plugin, seleciona OAuth e instala ou publica o plugin no workspace. Use a sessão de edição da Central para conectar a conta. Selecione o plugin na conversa. Depois de mudar o catálogo de ferramentas do servidor, use **Refresh tools** nas configurações do plugin.

A conexão usa OAuth com PKCE S256 e o cliente oficial do ChatGPT. Cada token de acesso dura uma hora e pode ser renovado automaticamente. O vínculo permanece ativo até ser revogado. Para encerrar o acesso, entre na Central e abra `/oauth/connections`.

| Ferramenta | Operação |
| --- | --- |
| `buscar_tarefas_pgs` | Pesquisa títulos e IDs no catálogo. |
| `ler_tarefa_pgs` | Lê uma tarefa e a revisão atual. |
| `editar_tarefa_pgs` | Atualiza uma tarefa pela revisão verificada e usa as regras de auditoria da Central. |
| `criar_tarefa_pgs`, `excluir_tarefa_pgs` | Cria uma tarefa com ID novo ou exclui uma tarefa adicionada, preservando as originais e o histórico. |
| `listar_arquivos_pgs`, `ler_arquivo_pgs` | Lista os arquivos, entrega links autenticados e retorna texto UTF-8 de até 16 KiB. |
| `enviar_arquivo_pgs`, `editar_arquivo_pgs` | Guarda um anexo de até 512 MiB ou texto de até 64 KiB. Os formatos aceitos como anexos também dependem do cliente ChatGPT. |
| `abrir_envio_arquivo_pgs` | Abre o formulário da Central para enviar arquivos de até 512 MiB com uma sessão já conectada. Arquivos acima de 90 MiB são enviados em partes. |
| `excluir_arquivo_pgs`, `historico_arquivo_pgs`, `restaurar_arquivo_pgs` | Arquiva, lista versões anteriores e recupera versões de arquivos. As gravações usam o identificador da versão atual. |
| `consultar_configuracoes_pgs`, `editar_configuracoes_pgs` | Lê e atualiza nome, links e notas operacionais compartilhados. |
| `backup_central_pgs`, `restaurar_central_pgs` | Guarda a cópia JSON da revisão no R2 privado e recupera tarefas do histórico com backup da revisão corrente. |
| `consultar_versao_pgs` | Lê o release oficial, seus arquivos e o identificador de versão usado pela Central. |
| `status_feed_hundo` | Lê o estado das fontes do feed. |
| `listar_fontes_hundo` | Consulta o catálogo de provedores em produção. |
| `atualizar_feed_hundo` | Solicita a publicação pelo objeto existente, que respeita a trava e a cadência do feed. |

O Worker da Central usa o vínculo de serviço `HUNDO` para leitura e o vínculo `HUNDO_PUBLISHER` para a coleta. O deploy e o agendamento do próprio Worker Hundo são independentes desta integração.

A interface exibe a versão publicada do aplicativo consultando o mesmo endpoint de releases usado pelo atualizador Android. A revisão interna do catálogo continua identificada nos backups. Arquivos de trabalho ficam sob `pgs-central/workspace/` no bucket privado e são entregues como downloads. A publicação do site passa pelo deploy do Worker. A publicação oficial do aplicativo passa pelo fluxo de releases do GitHub.
