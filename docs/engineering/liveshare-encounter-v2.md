# LiveShare — compartilhamento de encontros (worker v2 / consentimento v2)

**Data:** 2026-12-06. **Base:** main `6ebbf4bd`. **PR:** draft, sem merge.
**Estado do recurso:** implementado em código, **desligado por padrão** e **sem deploy**.
Nada aqui publica, assina ou homologa nada; não há afirmação de compatibilidade
com o jogo 0.441.0 nem de homologação em aparelho.

## O que faltava

O worker próprio do LiveShare aceitava só `bye` / `pos` / `catch`. Compartilhar
**encontros** (o spawn visto no mapa, antes de qualquer captura) não existia:
sem tipo de evento, sem tabela, sem consentimento. O changelog da versão
0.3.12 do projeto de origem pede o compartilhamento de encontros selvagens e
escaneados (tela de encontro, Shiny Scanner, VGP+, Shundo Sniper). Este
documento descreve a v2 que fecha esse gap em código.

## Decisões de privacidade (o ponto sensível)

Encontros revelam localização e spawns. Por isso:

- **Opt-in explícito, desligado por padrão.** Novo escopo `encounters`, `false`
  em todo lugar: na escolha local (`Choice.encounters`), no cadastro
  (`share_encounters=0`), na migração (instalações v1 existentes ficam com
  `share_encounters=0` e `consent_version=1`). Sem o flag, nenhum encontro sai
  do aparelho e o comportamento atual é idêntico.
- **Consentimento v2.** O cadastro passa a enviar
  `{version:2, position, catches, encounters}`. Cadastro v1 continua aceito
  pelo servidor e **nunca** implica encontros: o servidor só aceita eventos
  `encounter` de instalações com `share_encounters=1`, que só existe via v2.
- **Migração v1 → v2 é local e conservadora.** A escolha local antiga ganha
  `encounters=false` (`optBoolean`); nada é ampliado silenciosamente. Ligar
  encontros com um cadastro v1 existente exclui o cadastro antigo e faz um
  novo cadastro v2 no próximo tick (concessão de escopo é monotônica, igual a
  posição e capturas). Desligar encontros depois exige novo cadastro para
  religar.
- **Sem coordenadas sem autorização de posição.** Como nas capturas, as
  coordenadas do spawn são verificadas contra o ponto virtual (até 5 km) e
  descartadas antes de gravar quando não há consentimento de posição — no
  cliente e, de novo, no servidor. Revogar posição remove lat/lon também dos
  encontros já gravados.
- **Recompensas nunca entram.** Só `wild` / `incense` / `lure`. Encontros de
  pesquisa, GBL e outras recompensas não são compartilhados (não dizem onde o
  Pokémon está).
- **Retenção de 7 dias**, igual a capturas; limpeza no cron de 5 minutos;
  exclusão da instalação apaga encontros por cascade (FK).

## Contrato v2

### Evento `encounter` (lote `/v1/events`, envelope continua `v:1`)

| Campo | Regra |
|---|---|
| `eid` | id do evento, 16 hex (gerado pelo cliente, como nos outros tipos) |
| `ts` | Unix s, dentro de 7 dias atrás / 30 s à frente |
| `lat`, `lon` | opcionais como par; só gravados com `share_position=1` |
| `dex` | 1–1025; `form`, `costume` 0–65535; `shiny` booleano |
| `iv` | `[a,d,s]` 0–15, ou `null` quando desconhecido |
| `cp` | 10–10000 ou `null`; `level` 1–55 em meios passos ou `null` |
| `kind` | `wild` \| `incense` \| `lure` |
| `source` | `wild` (tela de encontro) \| `shiny-scan` \| `vgp` \| `shundo` |
| `encounter_id` | opcional, id do encontro no jogo (decimal, até 20 dígitos) |

O `encounter_id` **não** é o `eid` do evento: ele correlaciona encontro e
captura do mesmo spawn. O nativo o inclui nos dois JSONs
(`encounter-record` e `catch-record`); o cliente o repassa como
`encounter_id` nos dois eventos.

### Encontro que vira captura (sem duplicar no mapa)

Quando chega uma captura com o mesmo `encounter_id` da instalação, o worker
marca o encontro com `data.caught=true` (`UPDATE ... json_set(...)`). A
atualização roda no mesmo lote, para os dois lados do par, então vale tanto
para encontro-antes-da-captura quanto para captura-antes-do-encontro. O
`/v1/me` devolve os encontros com o flag; o painel admin (`/v1/admin/map`)
devolve todos, mas só plota e lista os **não capturados** — a captura aparece
no lugar do encontro, nunca os dois.

### Cadastro (`POST /v1/register`)

Aceita consentimento v1 (`{version:1, position, catches}`) ou v2
(`{version:2, position, catches, encounters}`). Pelo menos um escopo precisa
ser verdadeiro (encontros sozinhos valem como escopo). O cliente atual sempre
cadastra v2. Instalações v1 existentes não são migradas no servidor: ficam
com `consent_version=1` e `share_encounters=0` até o dono religar.

### Revogação

- `DELETE /v1/me/encounters`: zera `share_encounters` e apaga o histórico de
  encontros da instalação. Disponível mesmo com envio desligado ou limitado.
- `DELETE /v1/me/position`: além do marcador, remove lat/lon de capturas **e**
  de encontros.
- `DELETE /v1/me`: apaga a instalação; encontros e capturas somem por cascade.

### Leitura

- `GET /v1/me`: `consent` agora é
  `{version, position, catches, encounters}` (versão lida da instalação) e há
  o array `encounters` (até 100, TTL 7 dias).
- `GET /v1/admin/map`: array `encounters` (até 500, com `caught` e `alias`) e
  `stats.recent_encounters`.
- `GET /healthz` continua `{ok:true, protocol:1}`: o envelope do lote não
  mudou de versão; a versão que mudou é a do consentimento.

## Banco — migração `0004.sql`

```sql
ALTER TABLE installs ADD COLUMN share_encounters INTEGER NOT NULL DEFAULT 0
  CHECK(share_encounters IN (0,1));
ALTER TABLE installs ADD COLUMN consent_version INTEGER NOT NULL DEFAULT 1
  CHECK(consent_version IN (1,2));
CREATE TABLE encounters (
  install_id TEXT NOT NULL REFERENCES installs(id) ON DELETE CASCADE,
  eid TEXT NOT NULL, ts INTEGER NOT NULL,
  data TEXT NOT NULL CHECK(json_valid(data)),
  PRIMARY KEY(install_id, eid));
CREATE INDEX encounters_expiry ON encounters(ts);
```

Aplicar **antes** de publicar o worker v2: o `SELECT` de autenticação já
pede as colunas novas. A migração é idempotente para instalações v1
(`share_encounters=0`, `consent_version=1`).

## Cliente

- **Nativo** (`pgs/native/auto_raid.cpp`): `emit_catch_record` virou
  `emit_pokemon_record(event_kind, ...)` genérico, com validação de
  dex/CP/IV e o `encounter_id` do `MapPokemon` (`get_EncounterId`) no
  `catch-record`. `emit_encounter_record` emite 1× por encounter id
  (anel de 256). `extract_confirmed_encounter` lê o `PokemonProto`
  confirmado do `*EncounterOutProto` guardado no `MapPokemon` (nunca
  preview), com checagem de `Status`/`Result`. Pontos fracos
  `pgs_encounter_record` / `pgs_encounter_record_map`.
- **Call sites** (declaração fraca + 1–3 linhas cada):
  `iv_display.cpp` (`capture_catch`: selvagem exato → `pgs_encounter_record`
  com id/lat/lon do `WildPokemonProto`, senão `pgs_encounter_record_map`),
  `shiny_scan.cpp` (`read_answer`, após o check),
  `shundo.cpp` (`read_encounter`, após o sucesso),
  `vgp_controller.cpp` (aceite do encontro, caminho smart e não-smart).
- **Java**: `LiveShare.recordEncounterJson` → `LiveShareDialog`
  (espelha `recordCatchJson`); `Control` despacha `encounter-record`;
  `PgsLiveShareCapture.buildEncounter` valida kind/source e aceita
  IV/CP/nível nulos. O nativo emite sempre (transporte interno); o Java
  descarta tudo se o opt-in estiver off — zero chamadas de rede novas.
- **Diálogo**: checkbox "Share wild encounters on the live map (off by
  default)", divulgação atualizada, status e histórico privado com
  encontros (total, capturados, shiny), botão de revogação do escopo.

## Correção de bug encontrada no caminho

O marcador de posição era calculado de `valid.filter(e => e.type !== "catch")`.
Com o tipo novo, um `encounter` seria tratado como marcador e corromperia
lat/lon/activity da instalação. O filtro agora aceita só `pos`/`bye`, com
teste de regressão (`encounter` não move o marcador).

## Testes

- `node --test tools/liveshare/cloudflare/worker.test.mjs` — 25 testes:
  8 novos (consent v2/escopo, validação, encontro→captura nas duas ordens,
  marcador, revogação de encontros, posição sem coordenadas, migração 0004,
  limpeza). Os 17 antigos passam sem alteração de comportamento.
- `javac` + `PgsCaptureCheck` (mesmo comando do `liveshare-ci.yml`):
  builder de encontro (off → null, kind/source inválidos → null,
  IV/CP/nível nulos aceitos), `encounter_id` no catch, `formatEncounterLine`.
- `pgs/test/test_liveshare_client_policy.py`: contrato atualizado para v2
  + teste novo do opt-in explícito off por padrão.
- Sintaxe/tipos do nativo: `g++ -fsyntax-only` nos 5 arquivos (stub de
  `android/log.h` e `dobby.h` só para a checagem local; a compilação real é
  a do CI Android).

## Deploy — pendência do operador (NÃO feito nesta PR)

Nada foi deployado aqui: não há credencial nem autorização de deploy neste
trabalho. Para ligar o recurso em homologação, o operador precisa:

1. Aplicar `tools/liveshare/cloudflare/migrations/0004.sql` no D1
   `pgs-liveshare-homolog` (conferir o histórico de migrations do Wrangler;
   não reaplicar 0001–0003).
2. Publicar o worker v2 (`tools/liveshare/cloudflare/worker.mjs` + painel)
   no Worker `pgs-liveshare`, sem mudar secrets, bindings ou `LIVE_ENABLED`
   (que continua `false` até revisão e testes do cliente).
3. Rodar `node --test tools/liveshare/cloudflare/worker.test.mjs` e o smoke
   de homologação contra o ambiente isolado.
4. Só então um aparelho com o opt-in ligado pode testar de ponta a ponta;
   encontros de instalações v1 antigas continuam rejeitados até o novo
   cadastro v2.
5. A liberação para uso real (convites, `LIVE_ENABLED=true`) segue os gates
   já registrados no README do LiveShare — fora do escopo desta PR.

## O que NÃO muda

- Cadastro v1, eventos `pos`/`bye`/`catch`, painel antigo, `LIVE_ENABLED`,
  secrets, bindings, cron de limpeza (só ganha a linha de encontros).
- O manual unificado não precisa de mudança agora: o recurso nasce
  desligado e o texto atual continua correto; a documentação do opt-in vai
  para o manual quando o deploy for autorizado.
- Sem mudança em `.github/workflows/*`, sem release/APK, sem homologação E5.
