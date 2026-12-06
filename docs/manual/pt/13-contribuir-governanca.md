# 13 — Contribuir e governança

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `CONTRIBUTING.md`, `CONTRIBUTING.pt-BR.md`,
  `.github/pull_request_template.md`, `docs/PGS_REPOSITORY_SETTINGS.md`,
  `~/workspace/pgs-p0/03-governanca/README.md` (arquivos preparados, ainda não aplicados)

## Como contribuir

O PGS aceita contribuições por pull request no repositório `LucianoToscano/PGS`. Para o site (React) e seu workflow
independente do GitHub Pages, ver `website/README.md`: pushes do site publicam o site, não uma release de APK.

### Expectativas de cada PR

- **Um PR, um assunto:** uma funcionalidade, uma correção ou uma tarefa de manutenção coerente. Separe
  funcionalidades não relacionadas, limpeza, atualizações de dependências e formatação ampla em PRs distintos.
- **Descreva o problema e o comportamento resultante.** Para correções, inclua passos de reprodução e o
  resultado esperado; ligue a issue relevante quando existir.
- **Explique escolhas de implementação, mudanças de compatibilidade e limitações conhecidas.** Inclua capturas
  de tela ou gravação curta para mudanças visíveis de UI, com informações privadas removidas.
- **CHANGELOG:** adicione uma entrada concisa em **Unreleased** em `CHANGELOG.md` para mudanças voltadas ao
  usuário, seguindo as convenções de notas de release em `docs/releases/README.md`. Mudanças só do site e
  detalhes de teste/build ficam de fora. Mudanças só de documentação ou ferramentas internas não precisam de
  entrada, salvo se afetarem usuários.
- **Documentação no mesmo PR:** atualize `README.md` e os guias de uso relevantes ao adicionar, mudar ou
  remover uma funcionalidade; atualize as descrições/guias do site quando afetados e distinga comportamento
  não lançado do app publicado. Se a documentação não precisar mudar, diga por quê no PR.
- **Testes:** adicione ou atualize testes de regressão significativos para mudanças de comportamento,
  incluindo caminhos de erro e cancelamento. Mudanças só de documentação ou cosméticas menores não exigem
  testes artificiais. Explique qualquer cobertura indisponível.
- **Relate os checks:** rode os checks relevantes e reporte comandos e resultados exatos. Separe resultados
  automatizados, compilação e observações reais em aparelho; liste o que não foi testado e por quê.
- **Revise o diff final** em busca de edições não relacionadas, arquivos gerados, dados privados e código
  obsoleto.
- **Use o template de PR** para fornecer essas informações. Passar no CI não substitui a revisão nem prova
  funcionamento no jogo.
- **Versões e releases são tarefa de mantenedor:** não inclua bump de versão ou tags de publicação em PR de
  funcionalidade, salvo pedido.

## Template de PR e templates de issue

| Artefato | Estado em 2026-12-06 |
| --- | --- |
| `.github/pull_request_template.md` | **Existe** no repo |
| Templates de issue (`.github/ISSUE_TEMPLATE/`) | **Não existem** no repo. O P0 preparou `bug_report.md` e `feature_request.md` em `~/workspace/pgs-p0/03-governanca/`, ainda não aplicados |
| `CONTRIBUTING.md` / `CONTRIBUTING.pt-BR.md` | Existem; o EN cita "Use the PR template" |

## Governança do repositório

| Artefato | Estado em 2026-12-06 |
| --- | --- |
| `.github/CODEOWNERS` | **Não existe** no repo. P0 preparou proposta inicial `@LucianoToscano` para tudo — **pendente de confirmação** do responsável (ou indicação de outros revisores por área) |
| `.github/dependabot.yml` | **Não existe** no repo. Preparado no P0; após o merge, ativar o Dependabot em Settings → Code security → Dependabot. A confirmação de `website/package-lock.json` na main ficou pendente (rate limit 429) |
| `.github/workflows/codeql.yml` | **Não existe** no repo. Preparado no P0 com `github/codeql-action/*` na tag `v3` (sem SHA inventado); trocar por SHA após verificação ou via PR do Dependabot. Java/C++ ficaram fora da primeira versão — decisão pendente |
| `SECURITY.md` | **Não existe** no repo. Preparado no P0 (ver secção 12) |
| `.gitignore` proposto | Preparado no P0 (`.gitignore.proposto`); aplicar como `.gitignore` na raiz |
| Central gate | P0 preparou `PATCH-central-gate.md`: aplicar em `.github/workflows/central-gate.yml` e excluir/corrigir os workflows legados |

**Aplicação do pacote P0:** branch a partir da main `55b43b91`, copiar os arquivos para os destinos, abrir PR,
aguardar CI e revisão do responsável. Nada do pacote foi enviado ao repo até 2026-12-06.

**Decisões pendentes do responsável:** e-mail de segurança (definir um oficial ou manter só Advisory + Discord);
CODEOWNERS; workflows legados v0.0.2/v0.0.3 (excluir ou corrigir o SHA e manter arquivados); Dependabot npm do
`/website`; escopo do CodeQL (Java/C++).

## Validação e CI

Para mudanças de código, rode `python -B tools/check.py`. Mudanças de UI Android também exigem `python -B
pgs/build.py`. Mudanças de comportamento nativo precisam dos fixtures nativos relevantes e, quando disponível,
verificação em Android e MuMu. Reporte aparelho, versão do jogo e cenários testados. Se um aparelho ou cenário real
não estiver disponível, registre essa limitação explicitamente em vez de afirmar que funciona.

Para mudanças do site, siga `website/README.md`, incluindo build e testes aplicáveis. Para mudanças só de
documentação, verifique links, comandos e consistência com a implementação.

O CI fixa `PGS_BUILD_TOOLS=36.0.0` e `PGS_ANDROID_PLATFORM=android-36`. Configure os mesmos valores localmente ao
reproduzir o CI; os padrões locais selecionam atualmente o SDK 36.1 instalado. Mantenha saídas geradas ignoradas e
use `pgs/cleanup.ps1` após empacotamento, com os pins de retenção deployed/rollback preservados.

## Regras do repositório e do runtime

- Não envie APKs/assets do jogo, chaves de assinatura, logs privados, detalhes de conta ou coordenadas. O
  construtor de artefatos de origem falha se arquivos gerados/privados estiverem visíveis no Git. Mantenha a
  proveniência de terceiros e os avisos de licença intactos.
- Mudanças nativas devem validar metadados e preservar leases de foreground/mapa, propriedade de GC,
  cancelamento e tratamento de erros. Automação destrutiva de inventário deve manter dados incertos e honrar
  as regras de proteção selecionadas. Nunca use um teste automatizado para gastar bolas, transferir Pokémon
  reais ou mudar o inventário de um usuário.
- Use `PGS` para nomes de exibição e `dev.pgs` para pacotes Java. Preserve a API pública da ponte `Control` e
  as chaves de configuração salvas ao mover código para classes menores. Mudanças na versão do jogo suportada
  precisam de contratos atualizados e testes explícitos em aparelho.
- A publicação de APK é operação de mantenedor, não workflow de PR. Ver `docs/BUILDING.md`.
- Para compatibilidade de versão do jogo, siga `docs/GAME_UPDATES.md`: atualize o perfil de versão selecionado
  e regenere os headers cobertos em vez de editar headers gerados diretamente. Revise também os bindings
  mantidos à mão; uma assinatura correspondente por si só não estabelece compatibilidade.

## Adicionar ou separar uma funcionalidade

Comece pelo mapa de arquitetura (`docs/ARCHITECTURE.md`) e pelo guia de manutenibilidade
(`docs/MAINTAINABILITY.md`). Mantenha política, UI e contratos nativos separados onde os limites existentes
permitirem. Dê a cada módulo de runtime dependências explícitas e propriedade dos seus timers, hooks e objetos
retidos. A construção não deve inicializar classes do jogo; a instalação pertence à thread exigida.

O gameplay de produção roda em código nativo/Java compilado. Scripts de pesquisa retidos usam
`pgs/runtime/bundles.json`; não os reintroduza como assets de runtime de produção.

Nomeie testes Python `test_*.py` e testes Node `*-test.cjs` para que `tools/check.py` os descubra. Testes Java
precisam de um runner Python/build; documente esse mapeamento na página de arquitetura. Não adicione testes Java
isolados que o CI nunca executa. Prefira testes pela API do módulo. Antes de extrair código coberto por testes de
fatiamento de origem, substitua esses testes por fixtures diretas de módulo. Evite reformatar em massa junto com
mudanças de comportamento.
