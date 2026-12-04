# Regras permanentes dos projetos

## Melhoria contínua e proteção contra regressões

Melhorar, corrigir, aprimorar e enriquecer cada projeto a cada entrega. Preservar os recursos úteis, a qualidade, o conteúdo, os dados e os fluxos que já funcionam. Usar a versão anterior como referência de comparação. Revisar as diferenças e testar os caminhos normais, casos de falha, compatibilidade, migração e recuperação conforme o alcance da mudança. Corrigir regressões antes de integrar ou publicar. Se uma redução de escopo for necessária, registrar motivo, impacto, decisão do responsável e plano de recuperação.

## Fluxo obrigatório de integração e versões

1. **Planejar.** Relacionar tarefas e critérios de aceite, identificar a revisão de base, dependências e evidências da versão anterior.
2. **Implementar.** Trabalhar em branch ou alteração identificável. Preservar compatibilidade, dados existentes, histórico e autoria. Revisar o diff.
3. **Verificar.** Executar os testes pertinentes, revisar a CI do commit exato e conferir o artefato. Em Android, verificar identidade do pacote, assinatura, versionCode e SHA-256.
4. **Integrar.** Fazer merge com revisão e verificações aprovadas. Confirmar o commit na branch principal e a CI pós-merge quando aplicável. Bloqueios ficam registrados na tarefa correspondente.
5. **Gerar e registrar a versão atual.** Assim que a build mais recente for criada com sucesso e tiver evidência, registrar versão, código de build, commit, data, artefato e canal. Ela passa a ser a versão atual do projeto. Se for uma candidata, indicar “em homologação”. Se houver outra build com o mesmo número, distinguir pelo código interno e pela data.
6. **Registrar o release e atualizar o canal.** Guardar tag e release ou rascunho verificável, notas, links e checksums no canal pertinente. Entregar o build pelo atualizador compatível com esse canal. A publicação pública segue as aprovações do projeto e preserva as versões anteriores. Conferir versão exibida, link, atualização e possibilidade de recuperação.
7. **Sincronizar Arquivo Mestre e Central.** Registrar os mesmos dados de versão, commit, PR, testes, horário, artefatos, tarefas afetadas e próximo passo. Conferir por releitura e guardar o histórico. Concluir tarefas de homologação após o aceite exigido.

## Etapas e histórico

- Trabalho comprovadamente iniciado permanece em Andamento enquanto houver integração ou teste pendente. Prontas identifica código pronto para inclusão. Validar exige prova de entrega individual. Concluídas exige o aceite aplicável.
- Cada retorno para etapa anterior deve ter ID, etapa anterior e nova, motivo concreto, evidência e próximo passo. Registrar a decisão técnica ou a linha “Motivo do retorno — …” nas notas. Preservar o progresso demonstrado e os aceites no histórico.
- Mostrar mudanças no histórico em linguagem simples e com data e hora. Conferir os totais com as transições reais antes de anunciar progresso.

## Endereços públicos do PGS

| Interface | Endereço oficial |
| --- | --- |
| Central PGS · tarefas e histórico | https://pgs-central.appwrite.network/ |
| Central PGS · prévia de efeitos | https://pgs-central.appwrite.network/efeitos-preview |
| PGS Automation Studio · editor de fluxos | https://pgs-automation-studio.appwrite.network/ |

Use os três endereços da tabela em menus, atalhos, documentação e mensagens das rotinas. O Automation Studio tem endereço próprio. Use a URL sem parâmetros de rastreamento como referência oficial.

Os Workers do Cloudflare continuam atendendo suas rotinas e contratos de API. Para encaminhar visitantes dos endereços antigos, limite o redirecionamento à navegação de página por `GET` ou `HEAD` nestes pares exatos de host e caminho:

| Host do Worker | Caminho | Destino |
| --- | --- | --- |
| `pgs-central.lucianotoscano.workers.dev` | `/` | https://pgs-central.appwrite.network/ |
| `pgs-central.lucianotoscano.workers.dev` | `/efeitos-preview` | https://pgs-central.appwrite.network/efeitos-preview |
| `pgs-automation-studio.lucianotoscano.workers.dev` | `/` | https://pgs-automation-studio.appwrite.network/ |

Mantenha as chamadas de API, OAuth, MCP, webhooks, arquivos versionados, automações internas e referências históricas nas rotas que já as atendem. Antes de alterar a navegação no Cloudflare, confirme nos logs se as três rotas candidatas também recebem tráfego de integração. Valide o destino de cada página e confirme que as rotas de integração continuam atendendo os mesmos contratos.

O catálogo de tarefas da Central grava pelo serviço oficial do Appwrite. Preserve a proteção de escrita do D1. Confirme alterações de roteamento do conector com uma gravação autenticada e releitura do histórico na revisão retornada.
