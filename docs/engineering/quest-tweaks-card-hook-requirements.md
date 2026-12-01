## 0. Estado real do código (01/12/2026, verificado no repositório)

- `main` está em **v0.0.11** e **já contém o preview** (PRs #129/#131, com correções de auditoria em
  `QuestPreviewData`, `ResearchSettings`, `quest_preview.cpp`, `quest_preview_policy.*` e nos testes).
- A release v0.0.11 diz explicitamente: *"Quest Tweaks original game cards and operational Limbo action
  are not included"*. Ou seja, o que você viu no aparelho é o comportamento esperado desta etapa.
- Os commits de auditoria (`3be7693`, `3e4a63e`, `4e1887d`, `6c26bda`, `54e58f8`) **endureceram** o leitor:
  campo gerenciado faltando agora vira "desconhecido" em vez de derrubar a leitura. Foi por isso que o
  cartão passou a mostrar "Recompensa não identificada" de forma consistente.
- **A correção do item 2 abaixo já existe nesta branch** (commit `017c468`), pronta para cherry-pick:
  `/tmp/patches/0001-Read-the-reward-species-the-way-the-working-reader-d.patch`.
  Ela precisa ser aplicada quando a branch for atualizada para o `main` de v0.0.11; hoje ela está sobre a
  base antiga e faria regredir os commits de auditoria se fosse mesclada como está.

# Preview na interrogação do cartão — o que falta e por quê (PGS #525)

Sua analogia está certa e é o caminho: **o Egg Preview é o modelo correto**. Ele não mostra uma lista
separada — ele desenha dentro do jogo. É isso que falta para o cartão de pesquisa.

## 1. Como o Egg Preview faz (código real, `pgs/native/egg_preview.cpp`)

```
install():
  adapter = class_of("Niantic.Holoholo.Inventory", "EggListAdapter")
  q.name = "CreateView"; q.return_type = "EggListItemView"; q.param_count = 2
  q.expected_code = module_base + EGG_PREVIEW_CPP_CREATE_VIEW_RVA      // 169899048
  q.prologue      = EGG_PREVIEW_CPP_CREATE_VIEW_FINGERPRINT            // 24 bytes
  validate_method(&q, &r)  →  exige rva OK + prólogo batendo + tipos dos parâmetros
  pgs_hook(r.code, hook_create_view, &orig)
```

Depois disso, a cada célula criada ele acha o `Image` da célula, pede o ícone da espécie e troca o sprite;
acha o `Text` e escreve `Sizzlipepe ♀ 76% 12/10/12`. É exatamente o que aparece na sua captura de ovos.

**Três peças**, e todas são obrigatórias:

| Peça | Egg Preview tem | Cartão de pesquisa tem |
|---|---|---|
| Classe do adapter/célula | `EggListAdapter` | **não sabemos** |
| Assinatura do método | `CreateView(Int32, PokemonProto)` | **não sabemos** |
| RVA + prólogo verificado | `169899048` + 24 bytes | **não existem** |

Sem as três, `validate_method` recusa e o hook nunca instala. Não é burocracia: se o prólogo não bater, o
jogo quebra na primeira célula. É por isso que o projeto exige a fingerprint.

## 2. O que já sabemos do lado do dado (isso está pronto)

O jogo **entrega a espécie da recompensa** — o `research.cpp` já lê essa mesma recompensa e o seu próprio
painel lista "Encounter: Litwick" (visível na categoria `Encounter (4)` das suas capturas). Então:

- o dado existe e é acessível pelas interfaces autorizadas;
- o que falta é **onde desenhar**, não **o que desenhar**.

Na captura atual aparece "Recompensa não identificada" porque eu endureci o leitor: ele só revela quando a
espécie daquele slot é lida com certeza. O `research.cpp` teve a mesma dificuldade e resolveu lendo apenas
`get_PokemonId`. **Já corrigi isso** no leitor novo (a espécie agora é lida primeiro e isolada; qualquer
campo opcional que falhe degrada para "desconhecido" sem derrubar a espécie) e **acrescentei um
diagnóstico na tela** — uma linha com contadores (`scans · quests · field · rewards · identified · unknown ·
rows · limbo`) e o motivo, para parar de adivinhar.

## 3. O que eu preciso de você para fazer o desenho no cartão

Preciso de **dois** dados, extraídos de uma instalação autorizada (o mesmo tipo de extração que produziu a
fingerprint do ovo, que já está neste repositório):

**A. O nome do adapter/célula do cartão de pesquisa.** Na metadata, algo como
`Niantic.Holoholo.<Algo>.QuestListAdapter` ou `...ResearchCardView`. Preciso do namespace + nome exatos.

**B. O RVA e os primeiros bytes do método de criação de célula.** Para o ovo foram 24 bytes. Para o cartão
precisa ser o equivalente do método que cria/reaproveita a célula.

**C. (desejável) Os nomes dos campos da célula**: o `Image` da recompensa e o `Text` do rótulo. No ovo são
`iconImage` e `incubatorEggImage`. No cartão, é provavelmente algo como `rewardImage` / `rewardIcon` — mas
eu **não vou chutar**.

Com A e B eu escrevo o hook e o `render()` equivalentes, com o mesmo padrão de segurança do ovo: instalar
uma vez, validar assinatura antes, rastrear células por weak handle, desistir após 3 falhas e reportar o
motivo em vez de quebrar o jogo.

## 4. Alternativa honesta, se você não quiser extrair nada agora

O que já existe funciona e é seguro: o painel do PGS mostra a mesma informação (sprite + nome) um clique
antes de você olhar o cartão do jogo. Não é o que você pediu — é um paliativo, não a solução.

## 5. O que eu não vou fazer

- Inventar `QuestListAdapter` porque "parece o nome provável".
- Chutar um RVA.
- Reaproveitar a fingerprint do ovo num método diferente.

Qualquer uma das três instala um hook no lugar errado e derruba o jogo. O projeto proíbe, e é o tipo de erro
que só aparece no aparelho do usuário.

---

# English summary

The Egg Preview works by hooking `EggListAdapter.CreateView` (verified RVA + 24-byte prologue, checked
against the metadata before installing) and then swapping the sprite and text of each cell. That is exactly
the shape the research card needs — the missing piece is not the data (the reward species is already
readable and already listed in the panel) but the three binding facts for the card's cell: adapter class
name, method RVA and prologue bytes. None of them exist in this repository today; the egg is the only UI
fingerprint that does. Without them `validate_method` refuses and no hook is installed — by design, because
a wrong prologue crashes the game on the first cell.

I also fixed the reader that produced "Recompensa não identificada": the species is now read first and
isolated, optional fields degrade individually instead of discarding it, and the panel shows a counter line
so an empty preview explains itself instead of being guessed at.
