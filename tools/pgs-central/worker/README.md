# Central PGS Online

O D1 é a fonte oficial das tarefas. A base inicial da Central 0.0.6 é a revisão 9, importada de `PGS_Central_V33.html` (471 registros). A versão exibida acompanha os lançamentos estáveis de `LucianoToscano/PGS` no GitHub. O catálogo usa as imagens já incorporadas à edição oficial.

A leitura online é livre. A interface de edição usa a sessão do navegador. O ChatGPT se conecta a `https://pgs-central.lucianotoscano.workers.dev/mcp` com OAuth. Após autorizar a conexão, o vínculo renova automaticamente e pode ser revogado no menu da Central. O app personalizado precisa estar publicado no workspace do ChatGPT para uso em uma conversa comum.

Execute `node --test tools/pgs-central/worker/connection.test.mjs` para verificar autorização, renovação, revogação e acompanhamento da versão.
