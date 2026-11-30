# Worker da Central PGS

Código da implantação inicial de `pgs-central` no endereço [Central PGS](https://pgs-central.lucianotoscano.workers.dev/). A configuração usa o banco D1 já criado para a Central com as tabelas e os gatilhos de histórico existentes.

## Acesso

O navegador usa um convite de uso único e uma sessão protegida por cookie. O primeiro acesso é aprovado pela conta Cloudflare vinculada ao projeto. O agente autoriza suas chamadas com uma credencial temporária, vinculada a um resumo SHA-256 e à validade no D1.

## Carga oficial

A carga inicial exige a versão original do `PGS_Central_V29.html`, seu SHA-256 e os 380 registros com IDs únicos. A rota `POST /api/seed` exige autorização de agente e `If-None-Match: *`. O gatilho do D1 registra a revisão 1 no histórico.

## Testes

```sh
node --test tools/pgs-central/worker/worker.test.mjs tools/pgs-central/web/sync-client.test.mjs
```

O teste do Worker usa dados de exemplo em memória e confere o contrato de importação, atualização concorrente, histórico, exportação e restauração.
