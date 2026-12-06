# 14 — Manutenção

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `docs/MAINTAINABILITY.md`, `docs/ARCHITECTURE.md`,
  `docs/BUILDING.md`, `docs/PGS_NATIVE_TESTING.md`, `CONTRIBUTING.md`

## Estado da revisão

A revisão de manutenibilidade (`docs/MAINTAINABILITY.md`) foi feita após a v0.1.2, em outubro de 2026: duas
revisões cobriram Java/UI e runtime/build, o coordenador verificou os achados e implementou a primeira limpeza. É
uma revisão **estrutural**, não uma auditoria de segurança nem prova de compatibilidade de runtime nativo.

**Atenção ao ler o documento original:** a parte datada descreve o trabalho anterior (fábricas JavaScript,
`runtime/location.js`, `bundles.json`), não a arquitetura de produção atual. Após o cutover de produção compilado,
hosts nativos e pontes Java/ART compiladas substituem as fábricas JavaScript de produção. Veja
`docs/ARCHITECTURE.md` e `docs/BUILDING.md` para a propriedade e o build atuais. Declarações neutras de metadados
em JSON alimentam geradores de esquema nativos; a geração de produção não depende do JavaScript aposentado.

## Onde muda cada coisa

| Mudança | Onde pertence |
| --- | --- |
| Comportamento nativo específico de uma funcionalidade | Na sua factory (berries, buddy, presentes, incubação, spawn, itens, batalhas, Rocket/minigame, VGP) |
| Resolução específica de versão, ciclo de vida compartilhado, ordem de ticks e registros de propriedade | Centralizado, até haver um limite independente claro |
| Estado de funcionalidade / máquinas de estado | Factories separadas por funcionalidade; validação de metadados e agendamento Unity ficam em `quick-close` |
| Renderização e recuperação de mapa | Fonte/caches de tiles e camada de POI separados de edição de rotas, gestos e destino selecionado |
| Propriedade de menu | `Pad` mantém ciclo de vida de janela/overlay/joystick; `SettingsPanel` possui os builders de secção e diálogos; `SettingsUi` compartilha estilo |
| Persistência de configurações | Escritas ordenadas e coalescidas em background; flush explícito para backup/import e reload; reload com falha mantém as configurações vivas |
| Evidência de empacotamento | Hash exato do script composto e hash de cada fonte no recibo de build |

## Limites que não se movem sem revisão

- **Assinaturas da ponte `Control` e chaves de configuração salvas** ficam estáveis ao mover código para
  classes menores.
- **`LiveFeedDialog`** continua sendo um grande orquestrador de UI, com limites existentes de
  cliente/dados/filtro. Divida-o quando uma mudança concreta de funcionalidade se beneficiar de um dono de UI
  menor; a contagem de linhas por si só não é motivo para reescrever.
- Alguns fixtures ainda fatiam apresentação, IV ou código de ponte não movidos. Substitua esses fixtures por
  APIs diretas antes de extrair essas regiões.

## Higiene

- **Entradas locais** (inputs de jogo, saídas de APK, capturas de pesquisa, relatórios de workers) são
  ignoradas, não desordem de origem. Preserve evidências únicas e inputs originais. A limpeza de artefatos
  gerados pertence a `cleanup.ps1` e seus pins de retenção; apagar diretórios antigos por idade não é
  estratégia de manutenção.
- **Arquivos de origem exigem** origem rastreada ou a allowlist auditada explícita `--include-working-tree`;
  inputs ignorados, credenciais e evidências de diagnóstico permanecem excluídos.
- **SDK local e pins de CI diferem.** Reproduza o CI com suas variáveis de ambiente documentadas antes de
  atribuir diferenças de build a um refactor.
- **`diagnostics/` contém funcionalidade enviada**, não apenas scripts descartáveis de pesquisa. Renomeá-lo é
  prioridade menor que separar responsabilidades e exigiria atualizações de empacotamento/referências.
- **Não combine** em um mesmo patch uma movimentação de módulo, uma reescrita de formatação e uma mudança de
  gameplay. Mudanças de acompanhamento devem declarar seu limite, os contratos preservados, os checks
  automatizados e as observações em aparelho.

## Restrições de runtime

- Assinaturas e offsets nativos estão atrelados ao build do jogo suportado (0.439.0). Metadados ausentes devem
  continuar desativando a funcionalidade afetada. Testes mock não verificam esses contratos contra um novo
  binário do jogo.
- Preserve o grace de inicialização de **1.500 ms** e a instalação de GPS na thread principal. Não substitua
  dispatchers de ciclo de vida nativo guardados por hooks Java virtuais que antes travavam no ART.
- Scripts Frida e composição de bundle permanecem apenas para sondas de pesquisa explicitamente selecionadas.

## Revisão independente antes do commit

A limpeza original passou por duas revisões somente-leitura cobrindo as mudanças completas de native/runtime/build
e Java/UI/persistência; nenhuma encontrou regressão comportamental restante. O coordenador verificou as observações
contra o código original e a revisão de origem.

A validação daquela passagem: `tools/check.py` com 73 testes Python, 28 suítes Node, checks de política Java e
checks de sintaxe — no working tree e em um arquivo de origem extraído separadamente, visível no Git. Renderização
de UI Android e contratos nativos de jogo ainda exigem observações em aparelho; revisões estáticas e testes mock
não os substituem.

## Regressão de aparelho (lição registrada)

O teste inicial do usuário encontrou VGP, dispensa de Quick Catch, berries de captura, transferência e giro
indisponíveis juntos. A extração nativa havia deixado `vgpField` privado ao módulo de promises enquanto o
instalador combinado ainda o referenciava. Testes de factory individuais e checks de bytes/hash não exerciam esse
limite de integração. O helper hoje é exportado e ligado explicitamente; `feature-install-test.cjs` executa o
instalador composto completo com factories reais, verifica cada dependência injetada e exige prontidão de
metadados. O acompanhamento em aparelho confirmou o erro original (`ReferenceError: vgpField is not defined`) e,
após a correção, prontidão de metadados, VGP, berry/impacto e Quick Ball. Isso é feedback de aceite do usuário, não
um teste automatizado exaustivo de gameplay.

## Testes nativos

- **CI Linux (sem aparelho):** o job `native-regressions` descobre wrappers Python host
  (`pgs/test/test_*_native.py`); o job `native-host-fixtures` roda `pgs/native_host_harness.py` e
  compila/executa 17 fixtures C++ independentes revisadas (política, ranking, diagnósticos, controladores).
  Precisa apenas de um compilador C++17 Linux; assertions permanecem habilitadas. Falha ou timeout é falha de
  CI.
- A allowlist **não** afirma que todo outro arquivo C++ exige aparelho. Os demais fixtures precisam ser
  classificados por dependências, estratégia de link e runtime antes de promoção ao CI host. Não invoque todos
  os arquivos C++ às cegas.
- **Harness Android/NDK (opcional):** `python -B pgs/native_harness.py TEST_STEM --abi arm64-v8a` compila
  fixtures Android selecionados com o NDK configurado; não os executa. Somente com `--serial DEVICE_SERIAL`
  explícito ele envia e executa contra uma biblioteca nativa revisada correspondente naquele aparelho
  autorizado. Nunca torne um aparelho físico ou segredo de assinatura requisito do CI de origem de rotina.
- Um teste host usa estado simulado e não estabelece ABI Android, jogo ao vivo ou compatibilidade com aparelho
  físico.
