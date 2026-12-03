# Sincronização da Central PGS V29

O módulo `sync-client.mjs` conecta a interface oficial ao Worker `pgs-central`. A integração da interface depende do arquivo `PGS_Central_V29.html` e da carga inicial dos 380 registros.

## Integração da página

- Inicialize `createCentralSync({ drafts: sessionStorage, onChange })` na página autenticada. Chame `start()` ao abrir e `stop()` ao encerrar a página.
- Use `onChange` para atualizar a lista e o indicador de salvamento. `tasks: null` indica que o catálogo ainda está indisponível. O D1 fornece o catálogo. A sessão do navegador pode guardar os rascunhos pendentes.
- Passe o registro atualizado a `save(task)` após editar ou avançar uma etapa. A interface V29 determina a etapa seguinte e a apresentação do progresso. `archive(task)` define o estado `done`, preservando os demais dados do registro.
- Mostre as duas versões quando o mesmo registro for alterado em outra sessão. Use `resolve(id, "remote")` para carregar o registro compartilhado ou `resolve(id, "local")` para enviar a alteração local após a escolha do usuário.
- A API existente oferece `GET /api/export`, `GET /api/history` e `POST /api/restore`. Envie o cabeçalho `If-Match` com o ETag atual na restauração.
- O Worker verifica a sessão nas chamadas e exige a revisão atual nas escritas. O cliente consulta alterações periodicamente e retoma a sincronização após falhas de conexão.

## Teste

```sh
node --test tools/pgs-central/web/sync-client.test.mjs
```
