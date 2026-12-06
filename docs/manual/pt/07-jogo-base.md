# 07 — Jogo-base

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `docs/GAME_UPDATES.md`; `docs/PGS_VERSION_MONITOR.md`; `pgs/native/schema/game/current.json`; issue #237; Lote 0 (`~/workspace/pgs-pgrazor-lotes/lote-0-4410.md`, fora do repo)
- **Versão pública de referência:** {{PGS_PUBLIC_VERSION}} · **Jogo-base:** {{GAME_VERSION}}

## Versão suportada

| Item | Valor |
|---|---|
| Jogo-base suportado | **Pokémon GO 0.439.0** (ARM64) |
| Código de versão do jogo original | `2026111602` |
| Perfil do jogo | `pgs/native/schema/game/0.439.0.json` |
| Perfil selecionado | `pgs/native/schema/game/current.json` → `0.439.0.json` |
| SHA-256 do insumo fixado no perfil | `c6d3c04c38ca2f2446957633b4fee8c93dcc9cebdbbaddc9cb9651722ef8f54f` |

Somente o 0.439.0 é suportado. Um jogo mais recente **não** é aceito automaticamente só porque nomes de pontes Java continuam iguais: o gameplay nativo também depende do build do jogo suportado.

> **Não atualize o jogo no aparelho principal para uma versão mais recente que a suportada.** Aguarde uma release do PGS que declare o novo jogo-base.

## Como o perfil funciona

Os valores nativos de binding específicos da versão vivem em `pgs/native/schema/game/0.439.0.json`; o `current.json` seleciona o perfil. Atualize esse perfil e regenere. **Não edite à mão** os headers gerados nem os arquivos derivados `routes.json` e `gifts.json`.

O perfil contém identidade do insumo, RVAs de métodos, offsets de campos, nomes ofuscados e fingerprints de código verificados. As entradas são agrupadas por módulo consumidor e incluem um propósito. Fingerprints compartilhados e offsets de implementação do GC têm aliases ou visões derivadas para que seus consumidores compartilhem uma definição. Alias significa o mesmo binding, não apenas dois métodos que hoje têm os mesmos bytes.

Comportamento de runtime, assinaturas de lookup de metadados estáveis, declarações de ABI, decodificadores de instrução e políticas de recursos ficam em C++/Java. Uma assinatura ou um comportamento alterado ainda pode exigir mudanças de implementação. **Atualizar endereços sozinhos não prova compatibilidade.** Essas ferramentas não publicam, não atualizam secrets, não instalam nem executam gameplay.

## Como atualizar o jogo-base (fluxo GAME_UPDATES)

Execute na raiz do repositório, com Python 3.12:

```powershell
python -B tools/game_update.py verify-input path/to/game.apkm
python -B tools/game_update.py compare --old old-signatures.json --new new-signatures.json --output .artifacts/game-update/report.json
python -B tools/game_update.py generate
python -B tools/game_update.py generate --check
python -B tools/game_update.py audit
python -B tools/check.py
```

1. **verify-input:** compara o hash completo do arquivo com o perfil aprovado. Não infere a versão pelo nome do arquivo nem certifica comportamento de gameplay. Mantenha o insumo original não publicado, no fluxo existente de asset de release de rascunho.
2. **compare:** compara snapshots de assinaturas extraídas antiga/nova. O formato de extração existente tem um array `methods`; cada método precisa de `module`, `owner`, `name`, `return`, `params` (nomes de tipos ordenados), `argc`, `flags` e `rva`. A extração de metadados continua sendo um passo de pesquisa separado; o comando não extrai assinaturas diretamente de um APK. Somente correspondências exatas de módulo/dono/nome mais assinatura completa viram candidatas. Duplicatas, assinaturas desconhecidas, nomes ausentes e mudanças de assinatura exigem revisão. Uma assinatura correspondente não prova que o comportamento ou o código de máquina do método não mudou. Relatórios nunca autorizam RVAs substitutos automaticamente, e seu status de saída indica geração de relatório, não aprovação de compatibilidade.
3. **generate:** valida o perfil completo antes de gravar seis saídas: o `game_bindings.h` compartilhado, o header de espera do Quick Catch e os JSONs e headers de Routes/gifts. Builds nativos e o CI sem aparelho rejeitam arquivos gerados obsoletos.
4. **audit:** a auditoria de endereços detecta candidatos numéricos inline na faixa atual de endereços ARM64; é uma proteção contra regressão, não um parser C++ completo nem prova de que todo binding futuro está coberto.
5. **check:** `tools/check.py` executa o portão do repositório.

## Checklist de nova versão

1. Preserve o insumo original e o rollback testado. Inspecione o manifesto, o certificado de assinatura, as bibliotecas nativas e os metadados do novo pacote.
2. Extraia as assinaturas antiga/nova e produza o relatório de comparação. Revise tipos renomeados, mudanças de ABI, layouts de campo, exports, locais de patch internos e fingerprints.
3. Copie o perfil anterior para um novo arquivo de versão. Atualize os bindings verificados, os hashes de insumo/biblioteca/metadados e a identidade da versão; selecione-o no `current.json`. Revise mudanças de assinatura e comportamento de método no código consumidor. Nomes estáveis de metadados são resolvidos e validados em runtime; isso não elimina a necessidade de revisar mudanças nesses contratos.
4. Gere os headers e execute as verificações. Atualize testes de paridade golden somente após revisar as mudanças de binding pretendidas. Compile ambas as ABIs nativas e execute as fixtures relevantes.
5. Empacote e verifique no MuMu, depois teste o gameplay afetado. Registre cenários indisponíveis em vez de tratar correspondências de metadados como testes de gameplay bem-sucedidos.
6. Atualize o asset/secret de insumo privado conforme a seção 06 (Build), retenha os builds implantados e de rollback e use o workflow normal de release quando autorizado.

Edição de bindings: uma entrada usa chave estável, tipo, valor e propósito — por exemplo, `player_id_rva` (`rva`, `0x92cb930ULL`, `PlayerService.get_PlayerId method address`). Strings numéricas preservam as larguras literais de C/C++ e permitem offsets hexadecimais legíveis. Fingerprints usam arrays de bytes/palavras ou strings hex. Entradas `alias` referem-se a `module.key`; entradas `view` derivam um prefixo de bytes limitado ou um array de palavras little-endian de um fingerprint de bytes compartilhado. Ciclos, referências ausentes, valores inválidos e nomes gerados conflitantes são rejeitados.

Mantenha as chaves estáveis quando os nomes ofuscados do jogo mudarem. Mude o `value`, não a chave usada pelo código de recurso. Procure o símbolo gerado `PGS_GAME_...` para encontrar seus consumidores. Ao adicionar um binding, adicione uma entrada descritiva e referencie seu símbolo gerado no código; mantenha timers, distâncias e configurações de usuário fora do perfil. Não crie alias mecanicamente entre métodos não relacionados só porque seus endereços ou prefixos atuais coincidem.

Trabalho seguinte registrado na fonte: substituir o extrator de metadados pontual e adicionar um comando de preparação que una inspeção de insumo, extração e seleção direcionada de fixtures.

## Monitor diário de versões oficiais

O monitor do PGS consulta **somente o catálogo público de metadados** do APKMirror, uma vez ao dia (**12:23 UTC**). Não baixa APKs, não altera o jogo, não dispara builds e não publica releases.

- A versão de referência aprovada é lida de `pgs/native/schema/game/current.json` por `tools/game_update.py`. Em 27/11/2026, a base é **0.439.0**. Isso evita que o monitor fique inativo quando nenhuma variável do GitHub estiver configurada.
- Opcionalmente, a variável de repositório `PGS_GAME_REVIEWED_VERSION` pode elevar a referência, mas não reduzi-la abaixo do perfil versionado. A variável não aprova uma atualização técnica nem altera o APK.
- Se o catálogo apresentar uma versão estável mais recente que a referência, o workflow `PGS AUTO UPDATE - Version monitor` cria uma issue com o título `PGS ALERTA: Pokemon GO X.Y.Z`, atribuída ao proprietário do repositório. Antes de criar, pesquisa issues abertas e fechadas para evitar alertas duplicados por versão. O job de notificação tem concorrência serializada.
- O alerta significa **apenas** que uma versão apareceu no catálogo público; não comprova disponibilidade universal, compatibilidade com os offsets/hooks atuais nem funcionamento em aparelho.

Testes e operação: o código é `tools/pgs_version_monitor.py`. Os testes locais não precisam de rede:

```bash
python -B tools/pgs_version_monitor.py --self-test
python -B -m unittest tools/test_pgs_version_monitor.py -v
```

Também são executados por `tools/check.py` na CI. O workflow executa testes offline em PRs e, em agendamentos ou execução manual, realiza a consulta pública e cria uma issue somente quando necessário. Para consultar manualmente, abra **GitHub → Actions → PGS AUTO UPDATE - Version monitor → Run workflow**. Nenhum secret de assinatura é necessário. O resultado da consulta aparece no resumo da execução. Uma falha de acesso ao catálogo deve produzir **erro visível**, não ser interpretada como ausência de novas versões. O monitor não deve contornar bloqueios do serviço nem realizar downloads.

## Estado do 0.441.0 — em port, NÃO suportado

- **0.441.0 não é compatível com o PGS.** Não há nenhuma ocorrência de `0.441.0` nos arquivos do repositório (verificado no Lote 0); a issue **#237** é o único registro, e vive fora dos `.md`.
- O upstream jpitty03/PGRazor v0.3.13 já atualizou para 0.441.0 (commit `ef0bc217`). Esse commit muda bindings: o jogador Unity passa de W para X, o `InventoryGuiContext` ganha um 6º argumento, os offsets de gift/Pokeball mudam e o diálogo de friend-request aparece no Auto-Raid.
- **Lote 0 (port 0.439.0 → 0.441.0): bloqueado no passo 1, aguardando insumo autorizado.** A atualização da base para 0.441.0 foi autorizada em 2026-12-06, mas nenhum insumo 0.441.0 autorizado está disponível em fonte acessível (o rascunho `build-inputs` não é listável, não há insumo local nem asset público). A preparação está completa em `~/workspace/pgs-pgrazor-lotes/lote-0-4410/` (plano de port, notas de perfil candidato, rascunho de PR, status de execução); 588 bindings mudam de 0.439.0 para 0.441.0.
- Até que o Lote 0 seja concluído e uma release declare o novo jogo-base, **0.439.0 continua sendo a única versão suportada**. Não atualize o jogo no aparelho principal.
