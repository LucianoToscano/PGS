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

## Endereços oficiais da Central PGS (03/12/2026)

- Interface principal: https://pgs-central.appwrite.network/
- Prévia visual de efeitos: https://pgs-central.appwrite.network/efeitos-preview
- Decisão autorizada pelo responsável em 03/12/2026: usar os novos links nas referências, registros e automações. O endereço anterior no Cloudflare é legado/contingência, não a interface oficial. Preservar URLs históricas de evidência e contratos de API até verificar a equivalência; não fazer substituição global cega.
- Antes de gravar pelo conector ou desligar a infraestrutura antiga, comparar revisão, IDs, estados, selos, aceites, histórico, arquivos, backups, gates e operações de escrita/releitura nos dois ambientes. Não gravar em bancos divergentes, não perder dados, não desativar fallback sem evidência, e registrar divergências e correções. As seis rotinas horárias receberam os novos endereços com essa proteção. A migração do backend ainda precisa de homologação; a página principal e a prévia pública de efeitos retornaram HTML. As mídias privadas, a autenticação e a sincronização de dados ainda exigem validação. Nenhuma versão do aplicativo é alterada apenas por esta decisão documental.
