# Limbo operacional — contrato `R5` isolado e bloqueio explícito de UI 0.439.0 (PGS #525 / issue #124)

Status: **transporte/política `R5`, arbitragem com auto-catch, guarda nativa fail-closed e sonda de metadados `quest-ui-probe.js` implementados pós-auditoria de 01/12/2026; botão de abertura permanece oculto até confirmação do método interativo real da `QuestService` em 0.439.0.**

## Atualização pós-auditoria (01/12/2026)

A auditoria técnica da proposta original identificou dois bloqueadores críticos que foram corrigidos no código:

1. **Conflito de versão no transporte (`R4` → `R5`)**: `R4|<session>|...` já transporta a sessão opaca de 16 hexadecimais introduzida na auditoria da PR #131. O contrato manual de Limbo foi versionado como **`R5|<session>|<origin_ms>|<nonce>|<exact_id>|<remove>|<claim>|<catch>|<templates>`**, preservando compatibilidade integral com `R2`, `R3` e `R4`.
2. **Proibição de reusar `begin_encounter()` / `BeginQuestEncounter` RPC bruto**: `begin_encounter()` em `research.cpp` pertence à máquina de estados do auto-catch (`poll_encounter()` chama `throw_ball()` após `QuestEncounterSuccess` e encaminha ao `vgp_transfer`), enquanto o RPC `BeginQuestEncounter` isolado não comprova abertura da tela interativa de encontro no Unity.
   - Em `research_policy.h` (`evaluate_limbo_request`, `auto_catch_blocked_by_limbo`), `QuestPreviewData.java` (`actionableTarget`, `limboWire`) e `research.cpp` (`handle_manual_limbo`), o caminho manual `R5` foi **totalmente separado** do auto-catch: janela estrita de **10 s** medida pelo carimbo de origem (`origin_ms`), `nonce` monotônico consumido uma única vez, cancelamento em rotação de sessão/logout, arbitragem explícita impedindo o auto-catch de disputar o `QuestId` alvo, **zero consumo de bola, zero chamada a `CatchPokemon`/`throw_ball()`, zero transferência e zero log de `QuestId`**, mesmo com Auto Catch ligado.
   - Como o `Il2CppDumper` externo falhou na versão 39 de metadados da build `0.439.0`, não há evidência estática verificada no repositório para o método interativo de abertura de encontro em `Niantic.Holoholo.Quests.QuestService` nem para o controlador visual do cartão original (`?`). Em conformidade estrita com a regra de não adivinhar assinaturas `il2cpp`, `handle_manual_limbo` falha fechado (`limbo-unverified-ui`) sem tocar no encontro, e foi adicionada a sonda somente-leitura **`pgs/diagnostics/quest-ui-probe.js`** (`PGSQuestUiProbe.start({ enabled: true })`, zero hooks e zero `runtime_invoke`) para extrair diretamente em memória os tipos, campos, assinaturas e RVAs de `Niantic.Holoholo.Quests.*` no aparelho autorizado.

---

## 1. Registro histórico da proposta inicial e estado atual

| Peça | Estado |
|---|---|
| Listar os encontros acumulados com id próprio, espécie e nome | **pronto** (`quest_preview.cpp`, frame `"k":"limbo"`) |
| Filtrar por `ChallengeQuest` (pesquisa de campo) e descartar entrada sem id utilizável | **pronto** (política, testada) |
| Selecionar manualmente por identidade estável (não por posição) | **pronto na UI** (`QuestPreviewData.select(id, on)`) |
| Botão que **abre** o encontro selecionado | **falta** — é o que esta proposta cobre |

Não existe hoje nenhum caminho em que um clique na UI do PGS dispare uma ação no jogo. Todo estado
Java→nativo vai por strings do snapshot (polling); ações nativo→Java vão pelo canal de eventos.

## 2. A chamada já existe e já é autorizada

`pgs/native/research.cpp` já resolve o `BeginQuestEncounter` do próprio jogo no fluxo de auto-catch
revisado (linha ~293):

```cpp
void *args[] = { st.encounter.get() };
st.promise = Root(call(st.rpc.get(), "BeginQuestEncounter", 1, args));
```

Portanto **não é preciso inventar serviço, assinatura ou endereço**: a chamada, o tipo do argumento
(`QuestPokemonEncounterProto`) e o RPC já estão no código revisado. A diferença entre auto-catch e
seleção manual é só *qual* entrada:

```cpp
// hoje: a primeira não tratada
for (int i = 0; i < n; i++) { ... if (st.enc_handled.count(id)) continue; ... }

// proposta: exatamente a escolhida, por id
for (int i = 0; i < n; i++) { ... if (id != chosen) continue; ... }
```

## 3. Transporte: `R3` → `R4` na mesma string (slot 13)

Reusar a string de pesquisa evita mexer em `PGS_TRANSPORT_STRINGS` (28 → 29), em
`PGS_TRANSPORT_FRAME_VERSION` (25 → 26) e no lockstep de `NativeRuntimeTransportTest.java`. É a opção de
menor risco e a que recomendo.

```
R4|preview|remove|claim|catch|templates            # estado, sem ação pendente
R4|1|0|0|0|T1,T2|limbo:<questId>|<epoch>           # um pedido de abertura, uma vez
```

Regras propostas, todas testáveis na fixture pura:

1. **`R3` continua válido** e é produzido sempre que não há ação pendente — nada de novo para um nativo
   antigo, exatamente como `R2` hoje.
2. **A ação vem sempre depois do id**, nunca no lugar dele; os primeiros campos de `R4` são idênticos aos
   de `R3`, então a leitura de flags não muda.
3. **Epoch monotônica** (relógio do app). O nativo executa um `epoch` **no máximo uma vez** e ignora
   qualquer pedido com `epoch` menor ou igual ao último executado. Isso elimina o risco de repetição por
   um snapshot reentregue, uma reconexão ou um tick atrasado.
4. **Janela de validade** (proponho 10 s). Pedido mais velho que isso é descartado com evento
   `limbo-error`, não executado.
5. **Só `ChallengeQuest`**, só id que existe na lista atual do jogo. Um id que sumiu entre o clique e o
   tick é recusado (`limbo-gone`), nunca "o mais parecido".
6. **Uma ação por pedido**, sem retry automático: abrir encontro não é idempotente como remover tarefa.
7. **Nada acontece com a opção desligada**, nem com o painel fora de foco (`hostLive()`), nem durante
   troca de conta (`resetPreview()` já limpa a seleção).
8. Capturar continua sendo decisão separada: abrir o encontro **não** captura. O auto-catch existente
   segue como está, com seu próprio switch.

## 4. O que a UI ganha

Um botão único, habilitado só quando há exatamente uma seleção válida:

- `Abrir encontro selecionado` — dispara o pedido `R4`.
- Estados exibidos: `Abrindo…` → `Aberto` / `Encontro indisponível` / `Recusado pelo jogo: <motivo>`.
- Nenhum checkbox "todos": a regra é seleção individual por id.
- O botão some (não desabilita) quando a opção está desligada, para não sugerir capacidade que não existe.

## 5. Riscos e o que eu não sei ainda

| Risco | Mitigação proposta |
|---|---|
| `BeginQuestEncounter` pode exigir contexto de tela (ex.: tela de pesquisa aberta) e falhar fora dela | Executar e reportar a recusa com o literal do `Result`; **não** tentar abrir telas do jogo |
| Encontro já resgatado/capturado continua listado | O id some da lista no próximo scan; o pedido é recusado como `limbo-gone` |
| Duplo toque abrindo duas vezes | Epoch + "uma ação por pedido" + botão desabilitado durante o voo |
| Escrita de estado em thread errada | Mesma passada de thread do coordenador de pesquisa, como o auto-catch já faz |
| Não consigo rodar isso aqui | Nenhum teste de aparelho neste ambiente; CI compila, mas o comportamento só se prova no jogo |

O ponto 1 é o único que pode inviabilizar a funcionalidade, e **só um teste em aparelho autorizado
responde**. Por isso a proposta deixa o caminho de falha explícito em vez de tentar contornar a UI do jogo.

## 6. Plano de execução, se você aprovar

1. `research_policy.h`: `R4` + `epoch` + janela de validade, com casos na fixture pura (incluindo
   "mesmo epoch duas vezes executa uma vez só", "epoch antigo ignorado", "R3 continua válido").
2. `research.cpp`: `begin_encounter(const std::string &questId)` — a função atual ganha o parâmetro,
   o auto-catch passa a chamar com id vazio (= comportamento atual, zero mudança).
3. `ResearchPreferences`: `R4` só quando há pedido pendente; `ResearchSettings`: botão e estados.
4. Testes: fixture de política, contrato do frame, `ResearchPreferencesTest` estendido.
5. CI + revisão sua + teste no aparelho antes de qualquer merge.

## 7. Alternativa, se você preferir isolamento total

Slot de transporte dedicado (string 29, frame 26). Vantagem: o pedido de ação não compartilha string com
o estado de configuração. Desvantagem: mexe no layout do frame, exige o lockstep do
`NativeRuntimeTransportTest` e um nativo antigo passa a ver um slot que não conhece. Só recomendo se você
quiser separação física entre "configuração" e "comando".

---

# English summary

The read-only half is delivered (PR #129). Starting a selected accumulated encounter needs one thing that
does not exist yet: a way for a PGS button to trigger a game action. The call itself is already in the
reviewed code — `BeginQuestEncounter`, in the existing auto-catch path — so nothing has to be invented;
the manual selection only chooses *which* `QuestId` instead of "the first unhandled one".

The proposal carries the request on the existing research config string (`R3` → `R4`, slot 13), so no
transport layout change, with a monotonic epoch (execute at most once), a 10 s validity window, exact id
match, `ChallengeQuest` only, and one action per request, no automatic retry. Failures are reported as a
reason, never worked around by opening game screens.

Nothing is implemented: this needs your approval, and the main open risk — whether `BeginQuestEncounter`
works outside the game's research screen — can only be answered on an authorized device.
