# Central PGS Online

A Central usa o Worker `pgs-central` e o D1 `pgs-central`. O site e as APIs compartilham a mesma revisão. O Worker serve o catálogo e seus arquivos privados apenas a sessões autenticadas. O manifesto da PWA e os ícones de instalação são públicos.

## Continuação da V31

O arquivo `PGS_Central_V31.html` é a origem da interface e dos 380 registros. O script extrai a interface, prepara os módulos privados e gera a carga inicial com os registros completos. O catálogo mantém as opções de visualização e indica quando o progresso ainda não foi medido. A preparação requer Python 3 e Pillow.

```sh
umask 077
python3 central-online/prepare_catalog.py /caminho/PGS_Central_V31.html /caminho/privado/pgs-central
node --test central-online/*.test.js
```

O script interrompe a preparação quando os blocos de dados, estilo ou interface têm uma estrutura diferente da esperada. Confira os pontos de integração na V31, preserve os recursos visuais do arquivo e teste a interface antes de publicar. Mantenha a V31, o módulo gerado e `seed.json` fora do repositório público.

Publique os três módulos JavaScript gerados no Worker existente, mantendo o vínculo D1 `DB` e o endereço HTTPS. Use a API administrativa de carga inicial e, em seguida, compare a revisão 1 com o JSON extraído. Confira os 380 IDs, os campos completos e o SHA-256 do HTML registrado em `central_config`. A revisão original nunca é reescrita. A sincronização e as edições subsequentes usam o D1.

## Acesso

A sessão de navegador dura 60 dias e usa cookie `Secure`, `HttpOnly` e `SameSite=Strict`. O primeiro dispositivo gera um código de aprovação, que é o SHA-256 de um segredo aleatório retido naquela aba. Depois de confirmar a identidade do solicitante no canal autorizado, registre `pair:<hash>` em `central_config`, com validade Unix em segundos. O navegador troca o segredo por uma sessão em uma operação atômica. Os dispositivos já autenticados podem emitir convites de uso único de dez minutos.

A integração por ferramenta usa um `Bearer` aleatório de 256 bits, com SHA-256 em `central_config` sob `agent:<hash>` e validade Unix em segundos. O acesso autorizado à conexão Cloudflare permite provisionar um código temporário para cada sessão de trabalho e revogá-lo removendo apenas a sua chave. O valor original permanece em memória ou em arquivo local privado durante a sessão de teste ou edição. Convites, cookies e tokens expiram e o D1 guarda seus hashes.

## API

| Operação | Rota | Condição |
| --- | --- | --- |
| Consultar estado | `GET /api/state` | `If-None-Match` opcional. |
| Sincronizar edições | `PATCH /api/state` | Envie `revision` e `changes` com `id`, `before` e `after` completos. A API aceita alterações independentes e devolve os IDs em conflito. |
| Consultar tarefa | `GET /api/tasks/:id` | Retorna a tarefa e o ETag da revisão usada. |
| Criar ou editar tarefa | `PUT /api/tasks/:id` | Envie `If-Match` e `{"task":{"id":…}}`. Os campos enviados são mesclados. |
| Excluir tarefa adicionada | `DELETE /api/tasks/:id` | Envie `If-Match`. Tarefas da V31 ficam no catálogo e podem ser arquivadas como concluídas. |
| Consultar versões | `GET /api/history`, `GET /api/history/:revision` | Lista ou baixa a revisão completa. |
| Consultar alterações da tarefa | `GET /api/tasks/:id/history` | Use `before` para percorrer as revisões anteriores. |
| Exportar | `GET /api/export` | JSON de backup com a revisão atual. |
| Importar | `POST /api/import` | Envie `If-Match` e `{"tasks":[…]}`. A importação atualiza por ID, preservando registros ausentes no arquivo. |
| Recuperar | `POST /api/restore` | Envie `If-Match` e `{"revision":…}`. Cria uma revisão com os dados recuperados e preserva tarefas adicionadas posteriormente. |
| Importar V31 | `POST /api/seed` | Requer credencial de ferramenta, `If-None-Match: *` e o JSON preparado da V31. |
| Consultar fontes | `GET /api/sources` | Lista as referências GitHub usadas para auditorias. |

Em conflito, a API retorna HTTP 409. Busque a revisão atual e compare a tarefa antes de reenviar. Para auditorias, use `auditKey` estável para impedir duplicatas e registre a origem da descoberta separadamente da evidência de implementação no PGS. Para alterar o estado para concluído por ferramenta, envie `task.evidence.implementation` com um commit ou pull request do PGS, acompanhado de `task.evidence.validation` com a verificação realizada. A equipe deve verificar essas referências antes de registrar a conclusão.

Cada gravação com mudança de dados aciona o histórico no D1 na mesma transação. Use a recuperação na Central para corrigir tarefas e o Time Travel do D1 para recuperar o banco inteiro. A PWA exige conexão para abrir o catálogo e mantém rascunhos no navegador até confirmar a gravação no D1. Exporte a revisão atual antes de um procedimento de recuperação.
