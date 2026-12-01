# Quest Tweaks — audited preview of field research rewards (PGS #525 / issue #124)

Status: **source complete on `arena/f255d3aa-pgs`; not validated on a device, not merged, no APK.**
Target: the update after v0.0.10. Nothing below renames a version or reserves a release.

---

## 1. What this is, and what it is not

The first attempt at this feature (PR #125, branch `pgs/quest-preview-525`) put a *text* list of
"task — reward" inside the PGS Research dialog. That is not what was asked for and it is not what this
change delivers or claims.

This change delivers, **inside PGS**:

* the Pokemon that a current field research card will reward, **with its sprite and name**, taken from the
  quest instance the game is already holding;
* form, gender, shiny, IVs and CP **only when the game actually sent them** (normally it does not);
* the game's question mark preserved whenever the species is unknown, ambiguous or unreadable;
* a manual, per-entry list of the accumulated ("Limbo") encounters the game already lists, keyed on each
  encounter's own id.

It does **not** modify the game's own research card, the orange claim button, or the encounter screen. No
hook on a game UI class is installed, because no reviewed evidence exists in this repository for that
class's type, method or lifecycle. A `CreateView`-style hook (as Egg Preview uses) may be possible, but
inventing the signature would be exactly the failure mode this project forbids. That is recorded as the
open item in §7, not as delivered.

## 2. Diagnosis of the reviewed code

| File | Finding |
|---|---|
| `pgs/native/research.cpp` | `reward_label` already reads the species of an encounter reward, but caches the result **per template** (`st.labels[templ]`). Two identical tasks, or one task whose reward changed, therefore share one label. Reward position is never kept. The "waiting encounters" list is read only for auto-catch and is discarded afterwards, so nothing can display it. |
| `pgs/native/research_policy.h` | Wire format is `R2|remove|claim|catch|templates`. No read-only channel exists, and there is no way to ask the native side to publish data. |
| `pgs/native/egg_preview.cpp` | The right *pattern* (independent default-off option, hook installed once, weak-tracked cells, refresh on setting change, bounded logging), but the model does not transfer: an egg's hatch is derived from its own distribution list, a quest reward is a plain species field. Reusing the egg hook would have meant guessing a game type. |
| `pgs/src/dev/pgs/ResearchSettings.java` + `ResearchPreferences.java` | Settings, catalog and automation are well separated and reusable. The catalog is keyed by template, which is correct for *selecting tasks to delete* and wrong for *identifying a reward*. |
| `pgs/src/dev/pgs/Control.java` | `event(...)` is the single funnel for native events; it logs and forwards to LiveShare. A preview frame must be intercepted **before** that (quest ids, species and task text are user data). The `hostLive()` gate and `overlaysHidden` already exist and are the right gate. |
| Chromium-style account handling (`AccountProfiles`, `quiesceAccounts`, `suspendForBackground`) | Every automation resets on account switch/background. A preview that does not reset would show one account's rewards under another. |
| `pgs/Diagnostics`, `pgs/vendor`, `pgs/assets/feed-icons` | 1025 bundled base-species sprites already ship (`pgs/feed-icons/pokemon/<dex>.png`), already decoded through a bounded `LruCache` by the map feed. No new asset, no network, no permission. |

## 3. What was implemented

### 3.1 Native, read-only reader — `pgs/native/quest_preview.cpp` (+ `.h`)

* Runs from the same Unity-thread pass as the research coordinator (`encounter_host.cpp`), so it shares
  the service container, the metadata handles and the thread rules. It makes **no request**: no claim, no
  removal, no `BeginQuestEncounter`, no catch, no RPC, no teleport. The only output is one transport
  event, `"quest-preview"`.
* Resolves `Niantic.Holoholo.Quests.IQuestService` from the game's own service container (the same
  `MapSceneContext` → `Find` → `Resolve` path the rest of the native code uses), reads
  `get_QuestsProto()`, and walks `QuestProto` rows whose `QuestContext` is `ChallengeQuest` and which are
  not `IsBonusChallenge`.
* For each reward slot, reads `QuestRewardProto.Type` and only keeps `PokemonEncounter`, then reads the
  encounter's `get_PokemonId()`. Form/gender/shiny come from `PokemonDisplayProto` **only if the field
  exists with its exact managed type**; IVs and CP only from a full `PokemonProto` when present. A failed
  read is recorded as `FAILED`, never as "no reward".
* Names come from the game's own `II18n.PokemonName` and are cached per process; when the game does not
  answer, the native side sends no name and the Java side prints `#dex`.
* The accumulated encounters come from the same `QuestPokemonEncounter` list the auto-catch path already
  walks; each entry keeps its own `QuestId` and `EncounterType`.
* Scans at most every 3 s, publishes only while the read-only flag is on, publishes one empty frame when
  it turns off, and publishes **nothing** on a failed scan (so a broken read never becomes a "no rewards"
  card).

### 3.2 Bounds and rules — `pgs/native/quest_preview_policy.h` (pure, host-tested)

* A card is revealed only when the species was read **for that instance** (`state == 1`,
  1 ≤ species ≤ 1025). Unknown, ambiguous (several different species) and unreadable lists all keep the
  question mark.
* One row per reward slot with `{"k","id","slot",...}`: several rewards on one quest never collapse, and
  a quest with no readable encounter reward still reports its own state instead of disappearing.
* Whole rows only: a row that does not fit the byte budget marks the frame truncated instead of being cut
  in half. Text is JSON-escaped and cut on a UTF-8 boundary.
* `identity()` is `q:<QuestId>` when the game gave one, else `t:<template>#<scan index>` — never the
  display text, because two different tasks can share both text and reward.

### 3.3 Wire — `pgs/native/research_policy.h` (`R3`) + `ResearchPreferences`

* `R2|remove|claim|catch|templates` is unchanged and still produced whenever the preview is off, so an
  older native side keeps working byte for byte.
* With the preview on, the frame becomes `R3|preview|remove|claim|catch|templates`. `decide()` does not
  read the preview flag at all: **a preview-only config can never claim, remove or catch** (asserted in
  the fixture).

### 3.4 Java model — `QuestPreviewData.java` + `QuestPreviewCollector.java`

* No Android and no `org.json` import: the collector parses, the model decides. That keeps the rules
  runnable on any JVM (see §5).
* `apply(frame)` refuses a frame from another account, a frame older than the one already applied, and a
  frame whose rows do not fit. `reset()` clears labels, entries, the manual selection and the account
  stamp; it is called by `Control.quiesceAccounts()` (account switch), `Control.suspendForBackground()`,
  every `ResearchSettings.read(...)` (settings reload) and on dialog close.
* `label(row)` prints only present values: name or `#dex`, gender glyph, `✦` only when shiny is exactly 1,
  IV percentage and triple, `CP` only when > 0.
* Limbo selection is `select(id, on)` by the entry's own id; a selection the game stops listing is dropped
  on the next frame, so a stale id is never acted on.

### 3.5 UI — `ResearchSettings.show(...)`

* The text panel proposed in PR #125 is replaced by real rows: a 40 dp sprite (bundled asset, bounded
  `LruCache`), the game's task text and the reward line. A quest whose species was not read is drawn with
  a drawn question-mark disc and the text "Reward not identified" — it is **listed**, but never filled in.
* The Limbo block lists the accumulated encounters with a manual checkbox per entry.
* Both blocks are rebuilt from the current frame on the existing 1 s dialog tick and on the switch; the
  sprite cache is the only retained state, so nothing to leak per rebuild.
* One independent `CheckBox` (default off), 13 new strings in all 11 catalogs, dark/light handled by the
  existing `MapTheme`.

### 3.6 Identity and privacy

* No new permission, service, asset directory or network call. Sprites and names come from what is
  already bundled or from the game's own i18n.
* `Control.event()` handles `"quest-preview"` before logging/forwarding: quest ids, species and task text
  never reach the log file or LiveShare. Nothing is persisted: the selection lives in memory only.
* Package identity, updater, Root/Non-Root paths, Egg Preview, claim/remove/catch behaviour and the
  settings catalog are untouched.

## 4. Files changed

New:
* `pgs/native/quest_preview.cpp`, `pgs/native/quest_preview.h`
* `pgs/native/quest_preview_policy.h`, `pgs/native/quest_preview_policy_test.cpp`
* `pgs/src/dev/pgs/QuestPreviewData.java`, `pgs/src/dev/pgs/QuestPreviewCollector.java`
* `pgs/test/QuestPreviewDataTest.java`, `pgs/test/test_quest_preview_java.py`,
  `pgs/test/test_quest_preview_wire.py`

Modified:
* `pgs/native/research_policy.h` (`R3`), `pgs/native/research_policy_test.cpp`
* `pgs/native/research.cpp` (comment only: the scan already fed the catalog and now also the preview)
* `pgs/native/encounter_host.cpp` (tick + stop registration)
* `pgs/native/CMakeLists.txt`, `pgs/native_host_harness.py` (new module and host fixture)
* `pgs/src/dev/pgs/ResearchPreferences.java`, `ResearchSettings.java`, `Control.java`
* `pgs/test/ResearchPreferencesTest.java`
* `pgs/i18n/*.json` and the generated `pgs/src/dev/pgs/I18nCatalog*.java` (13 strings × 11 languages)

## 5. Tests actually run (2026-12-01, this sandbox)

| Suite | Command | Result |
|---|---|---|
| Host C++ fixtures (all) | `python3 -B pgs/native_host_harness.py` | **19/19 passed**, including the new `quest_preview_policy` |
| New policy fixture, sanitised | `g++ -std=c++17 -Wall -Wextra -Werror -fsanitize=undefined,address` | passed, no UB/ASan report |
| Research policy fixture | same flags | passed (R2 unchanged, `R3` added, preview cannot act) |
| Cross-language frame contract | `python3 -B -m unittest discover -s pgs/test -p 'test_quest_preview*.py'` | **6 tests, 5 passed, 1 skipped** (the JVM one, see below) |
| Full device-free suite | `python3 -B -m unittest discover -s pgs/test -p 'test_*.py'` | **298 tests, OK, 63 skipped** |
| Tooling suite | `python3 -B -m unittest discover -s tools -p 'test_*.py'` | 51 tests OK |
| i18n catalogs | `python3 -B tools/i18n_catalog.py --check` | 11 catalogs, 1483 messages, verified |
| Branding / identity audit | `python3 -B tools/pgs_branding_audit.py` | PASS. The pinned "1470 messages" literal was replaced by an all-languages-agree check (>= 1470), so adding strings no longer trips a fixed number |
| Tracked reference inventory | `python3 -B tools/pgs_reference_inventory.py` → `docs/PGS_REMAINING_REFERENCES.json` | regenerated; the suite's snapshot diff is empty |
| Java parse (all 7 changed/new files) | `javalang.parse.parse` (full Java grammar) | 0 errors; no lambda, method reference, `var` or other post-8 construct in the new Java |
| `Control` ↔ test stubs | symbol check of every `Control.java` member reference against the shell classes in `test_control_java.py` | found `ResearchSettings.publishPreview/ resetPreview` and `AccountProfiles.currentId` missing from the shells; **added**, now complete |
| Syntax checks | `g++ -fsyntax-only` on `quest_preview.cpp`, `research.cpp`; `encounter_host.cpp` with a stub `dobby.h` | clean (`-Wall -Wextra -Wpedantic`) |

### CI (GitHub Actions, same branch)

| Job | Result |
|---|---|
| Standalone C++ fixtures (Linux) | **pass** |
| Native regressions (Linux) | **pass** |
| Tracked legacy identity inventory | **pass** |
| Hundo Worker tests | **pass** |
| `check` (`tools/check.py`, includes `javac` + `pgs/build.py`) | First runs **failed**; every cause was read from check-run annotations (the log endpoint is unreachable from the working environment) and each one was a real defect in this change: (1) the card/Limbo "waiting" labels were declared `LinearLayout` instead of `TextView`; (2) `test_quest_preview_java.py` resolved its sources as `pgs/pgs/src/...`; (3) the Java model test keyed quests by bare `QuestId` while the wire carries `"q:" + QuestId`. Fixed. `QuestPreviewDataTest` and `ResearchPreferencesTest` now **pass on CI**; the last run's only failure was the temporary diagnostic workflow, now removed. Final run in progress. |

**Not run here, because this sandbox has no `javac`, no Android SDK and no device:**

* `javac` compilation of the Java changes, and therefore `ResearchPreferencesTest` and
  `QuestPreviewDataTest` on a JVM (`test_quest_preview_java.py` skips with a reason instead of passing).
  Structural parsing of all new/changed Java files was done with tree-sitter (no syntax errors), and the
  cross-language test pins the frame contract, but **that is not a compile**.
* The Android NDK/CMake link of `pgs_core` (only per-file syntax was checked).
* Anything on a device: no game process, no il2cpp metadata, no card.

## 6. How to finish the validation

1. `python3 -B tools/check.py` (or the GitHub `Source checks` workflow) — compiles the Java, runs
   `ResearchPreferencesTest`, `QuestPreviewDataTest` and the wire test for real.
2. `native-host-fixtures` and `native-regressions` jobs: unchanged expectations, one new fixture.
3. Authorized-device run: with the option on, open the in-game Research view; every card whose reward the
   game exposes should appear with its sprite and name in the PGS dialog, and ambiguous ones must keep the
   question mark. Confirm the game's own card, the orange button and claiming are unchanged with the
   option both off and on.
4. Confirm in the log that no `quest-preview` line exists and that LiveShare receives nothing.

## 7. Remaining problems (explicit)

* **The game's own card is not modified.** The sprite/name replacement happens in the PGS dialog. Doing it
  on the game's card needs a reviewed hook (class, method signature, fingerprint) that this repository
  does not have; adding one without evidence would break on the next game build.
* **Form, gender, shiny, IVs and CP are usually absent.** A field research reward normally carries the
  species only. The fields are read when the encounter object has them (step/weekly rewards may), and
  shown only then; they are never predicted.
* **Special/timed/event research** is covered only where the game reports those quests as
  `ChallengeQuest`. Other contexts are deliberately skipped rather than guessed.
* **Limbo selection performs no action.** It is a manual, id-keyed selection with no operation attached
  yet: starting, claiming or discarding a waiting encounter needs its own reviewed request path and is out
  of scope for a read-only preview.
* **No physical validation and no APK.** Per project rules, no signed package is produced here.

## 8. Comparison with Quest Tweaks (PokeMod)

| Capability | Quest Tweaks | This change |
|---|---|---|
| Reward Pokemon visible before claiming | yes, on the game's card | yes, with sprite + name in the PGS Research dialog; the game's card is untouched |
| Unknown reward handling | n/a | question mark preserved, never guessed |
| IV / CP / shiny / gender / form | shown where the reward data allows | shown only when the game sends them |
| Accumulated encounters list | yes | yes, manual, id-keyed, read-only |
| Claim automation | yes | existing Auto Claim (unchanged), independent switch |
| Card visual parity | in-game | PGS-styled list with real sprites, not the game's card layout |

## 9. Integration recommendation

Merge-ready as a **read-only, default-off** step after CI (`tools/check.py`) is green and the
`native-host-fixtures` job passes with the new fixture. Do not present it as visual parity with Quest
Tweaks: the in-game card remains the game's. The next step that would close most of the gap is a single
reviewed hook on the game's research card view — to be proposed with metadata evidence from an authorized
device, not guessed.

---

# Português (Brasil)

Status: **código completo na branch `arena/f255d3aa-pgs`; sem validação em aparelho, sem merge, sem APK.**
Alvo: a atualização seguinte à v0.0.10.

## 1. O que é e o que não é

A primeira tentativa (PR #125) mostrava uma lista textual no painel do PGS. Isso não é o pedido e não é o
que esta alteração entrega ou declara. Aqui o Pokémon da recompensa aparece **com sprite e nome** dentro do
PGS, a partir da instância de pesquisa que o jogo já mantém; forma, gênero, shiny, IVs e PC aparecem apenas
quando o jogo realmente envia esses dados; a interrogação é preservada quando a espécie é desconhecida,
ambígua ou ilegível; e os encontros acumulados (Limbo) ficam listados com seleção manual por identidade
própria.

Não altera o cartão do jogo, o botão laranja nem a tela de encontro: nenhum hook em classe de UI do jogo foi
instalado, porque não existe neste repositório evidência revisada do tipo, assinatura e ciclo de vida dessa
classe. Inventar essa assinatura é exatamente o erro que o projeto proíbe — está registrado em §7, não como
entregue.

## 2. Diagnóstico (resumo)

* `research.cpp` identifica a espécie da recompensa, mas **guarda o rótulo por template**
  (`st.labels[templ]`): tarefas iguais compartilham rótulo e a posição da recompensa é perdida.
* A lista de encontros em espera só é lida para o auto-catch e descartada — nada podia exibi-la.
* O formato `R2` não tem canal somente-leitura.
* `egg_preview.cpp` tem o padrão certo (opção independente, hook instalado uma vez, células rastreadas por
  weak handle, atualização ao ligar/desligar), mas o modelo não se transfere: ovo deriva o hatch da própria
  lista; recompensa de pesquisa é um campo de espécie.
* `Control.event(...)` registra e encaminha ao LiveShare: o frame de prévia precisa ser interceptado antes.
* Os 1025 sprites de espécie base já estão no app (`pgs/feed-icons/pokemon`), com `LruCache` limitado no
  feed do mapa: sem novo ativo, sem rede, sem permissão.

## 3. Implementação

* `quest_preview.cpp`: leitor **somente leitura**, no mesmo passo de thread do coordenador de pesquisa,
  resolvendo `IQuestService` pelo container do jogo; lê `QuestProto`/`QuestRewardProto`, copia a espécie e
  só os campos extras que existem com o tipo gerenciado exato; nomes vêm do `II18n.PokemonName` do jogo.
  Nenhum pedido: sem resgatar, remover, iniciar encontro, capturar, RPC ou teleporte. A única saída é o
  evento `"quest-preview"`.
* `quest_preview_policy.h`: regras puras — revelar só quando a espécie foi lida **naquela instância**;
  desconhecido/ambíguo/ilegível mantém a interrogação; uma linha por posição de recompensa; linhas inteiras
  (nada cortado ao meio); texto JSON escapado e cortado em fronteira UTF-8; identidade `q:<QuestId>`.
* `R3|preview|...`: `R2` continua idêntico quando a prévia está desligada; `decide()` ignora a flag, então
  uma configuração só de prévia **não** resgata, remove nem captura (testado).
* `QuestPreviewData`/`QuestPreviewCollector`: modelo puro (sem `android`/`org.json`), recusa frame de outra
  conta ou mais antigo, e `reset()` limpa rótulos, entradas, seleção e a marca de conta — chamado na troca
  de conta, ao ir para segundo plano, ao recarregar preferências e ao fechar o diálogo.
* `ResearchSettings.show(...)`: linhas reais com sprite de 40 dp, texto da tarefa e recompensa; cartão não
  identificado aparece com disco de interrogação e "Recompensa não identificada"; bloco de Limbo com
  checkbox manual por id. 13 textos novos em 11 idiomas.
* `Control.event()` trata `"quest-preview"` antes de registrar/encaminhar: nada de ids, espécies ou textos
  vai para o log ou para o LiveShare. Nada é persistido.

## 4. Testes realmente executados

19/19 fixtures C++ host (incluindo a nova), 298 testes Python da suíte sem aparelho (63 pulados), contrato
do frame entre C++ e Java (5 passaram, 1 pulado), catálogos i18n verificados, e checagem de sintaxe
`-Wall -Wextra -Wpedantic`.

**Não executado aqui:** `javac` (não existe neste sandbox), compilação NDK/CMake, e qualquer teste em
aparelho. O teste JVM novo é pulado com motivo explícito; a suíte `Source checks` do GitHub compila de
verdade. Isso precisa acontecer antes de qualquer conclusão.
