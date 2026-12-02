# Arquivo Mestre de Infraestrutura, Integrações e Automação PGS

Verificação de 2 de dezembro de 2026. A Central PGS mantém a revisão privada deste registro e dos arquivos operacionais. O GitHub concentra código, histórico e CI. O Drive guarda entregas e recursos. O notebook executa compilação, testes e consultas locais.

## Prioridade 0 — arquivos e acesso

| Área | Resultado verificado |
| --- | --- |
| Cloudflare → Drive | O ZIP original foi localizado no R2 e gravado na pasta designada da Biblioteca PGS por upload de arquivo local. O download de volta do Drive coincidiu byte a byte com a origem. |
| Arquivo transferido | 419.675 bytes. CRC válido. 61 PNGs cinza, 61 fontes originais (45 PNGs e 16 SVGs), manifesto e LEIA-ME. SHA-256 `fd90e81658e2ce2d0824320c0f103b8aaed382b990b0d3cf76d7e210de8456f1`. |
| Drive | Leitura, gravação do ZIP e leitura após gravação funcionaram na conta desta sessão. A pasta de destino aplicou o compartilhamento por link já existente ao ZIP. Uma URL autenticada da Central retornou HTTP 401 fora da sessão. Para repetir, baixe pela Central autenticada ou pela API autenticada do R2, valide o arquivo local, envie com MIME `application/zip` e confira a cópia do Drive. |
| GitHub | O conector e o CLI confirmaram acesso administrativo a `LucianoToscano/PGS`. A CI de código passou no commit `cbb0eb0918165a60f647c18dffc910a2fdd2b0fa`. [Source checks](https://github.com/LucianoToscano/PGS/actions/runs/46867885466) |
| Cloudflare e Central | Autenticação da conta, lista de Workers, R2, listagem de arquivos privados e leitura das configurações da Central confirmadas. Já existem Central, Automation Studio, API, feed e LiveShare. São os pontos de integração a reaproveitar. |
| Workspace | Google Drive e GitHub estão ativos no console. Nesta sessão, Drive, GitHub, Cloudflare e Controle Geral PGS herdam a aprovação automática para ações de baixo risco. Outlook Email, Outlook Calendar, SharePoint e Teams mostram **Ação necessária** no console Microsoft. A listagem de conexões compartilhadas retornou vazia. O catálogo de plugins e as conexões funcionais são verificações distintas. |
| Codex | O ambiente Cloud “PGS” está publicado e pronto para execução em `main`. O administrador verificou Work/Codex local ativo e autorizou ativar a descoberta e o controle remoto no Workspace. A configuração persistiu após recarregar. A habilitação do notebook e o teste de outro dispositivo precisam de verificação separada. [Controle remoto e permissões](https://help.openai.com/en/articles/11369540-using-codex-with-your-chatgpt-plan) |
| Microsoft Store e WinGet | A Store e o App Installer estão registrados. O protocolo da Store iniciou o aplicativo e a fonte `msstore` encontrou o App Installer. Um arquivo vazio em `System32` intercepta `winget`. O alias oficial `winget.exe` retornou `v1.29.380`. Os perfis do PowerShell 5.1 e 7 apontam o comando curto ao executável oficial e foram testados em novas sessões. Para o sistema inteiro, a renomeação com backup do arquivo vazio precisa de um administrador. [WinGet](https://learn.microsoft.com/en-us/windows/package-manager/winget/) |

## Prioridade 1 — Windows e ponte de desenvolvimento

Notebook com 15,7 GiB de RAM, 8 processadores lógicos e Intel Iris Xe. PowerShell 5.1 e 7, Git, GitHub CLI, Node 24, npm, Python 3.13, Java 17 e ADB foram encontrados e executados. O Android Studio tem Android API 36 e 37, Build Tools 36.0.0, NDK 27.3.13750724 e 29.0.14206865. CMake 4.4.4 e Ninja 1.13.2 ficam no ambiente dedicado. O fluxo Android usa scripts Python. [Compilação PGS](BUILDING.md)

| Verificação | Resultado |
| --- | --- |
| Testes Hundo | 29 de 29 aprovados localmente. |
| Site | Vite compilou. Após instalar o Chromium, 41 de 44 testes passaram na execução paralela e três atingiram o limite de tempo. Os quatro casos do subconjunto afetado passaram na repetição, com um navegador de teste por vez. |
| Android | `pgs-preview.apk` gerado com assinatura local de desenvolvimento com o Android 37 disponível. É a prévia de controles. A candidata oficial continua pelo fluxo versionado do GitHub, com assinatura e homologação no aparelho. |
| MCP | A CLI registrou o servidor local `pgs-dev`. A negociação, a listagem, a rejeição de argumentos inesperados e a execução dos 29 testes pelo protocolo passaram. As operações expostas são compilar o site e executar os testes simulados do Hundo. |
| IA | Qwen2.5-Coder-1.5B em CPU por llama.cpp respondeu localmente. Duas revisões independentes retornaram com Qwen e Copilot Student sobre o mesmo trecho fictício. A alternância para o Copilot funcionou com o modelo local desligado quando o modo nuvem foi explicitamente selecionado. |

### Execução

#### Gerar um APK pelo Android Studio

No Windows, rode `./tools/setup-android-studio.ps1` na raiz do repositório. Após reabrir o Android Studio, abra **PGS no Android Studio** no menu Iniciar. Use **Tools → PGS** no editor ou procure os mesmos atalhos no menu Iniciar.

- **Gerar APK de teste** usa a `main` do GitHub. Envie e integre as alterações antes de clicar. Com código novo, a ação abre um pedido, acompanha o GitHub Actions e abre a pasta do APK assinado após conferir o SHA-256. Se a candidata já corresponde à `main`, reaproveita o arquivo. O release fica em rascunho até a homologação.
- **Gerar APK de teste com Root** executa o mesmo fluxo e inclui o instalador e o módulo Root. Use quando precisar testar essa variante.
- Enquanto o fluxo anterior estiver na `main`, ele ainda vai compilar o pacote Root junto com o APK padrão.
- **Gerar prévia Android** compila os controles com Android API 36 e Build Tools 36.0.0. Verifica a assinatura de desenvolvimento e mostra o caminho de `pgs/build/pgs-preview.apk` e o SHA-256. O resultado é a prévia dos controles para desenvolvimento.
- **Preparar candidata assinada** consulta a `main`, o release anterior, o recibo, a assinatura e a disponibilidade da próxima versão. Salva um pedido desativado em `.local/` para revisão, sem submeter alterações. Somente depois de autorizar a versão e o uso da entrada, aplique os dados em `build-request.json` pelo fluxo oficial. O workflow trata compilação, assinatura e retenção em rascunho. [PGS AUTO BUILD](https://github.com/LucianoToscano/PGS/actions/workflows/pgs-build.yml) · [Guia do pedido de build](PGS_AUTO_BUILD.md)

O repositório tem regras na `main` para impedir exclusão e reescrita do histórico. A página oficial está vinculada na seção About do GitHub. [Página oficial](https://lucianotoscano.github.io/PGS/)

Clone o PGS e execute na raiz com Node 24. Instale as dependências do site com `npm ci` na pasta `website`. Para repetir os testes de navegador, use `npx playwright install chromium` e `npm test` dentro de `website`.

```powershell
node tools/pgs-dev.mjs check hundo
node tools/pgs-dev.mjs check site
# Use uma instalação real do Python e os pacotes Android do guia de compilação.
node tools/pgs-dev.mjs check android
```

No Windows x64, rode o instalador local em uma janela. Ele baixa aproximadamente 1,1 GB, verifica os dois SHA-256 e serve o modelo no endereço local `127.0.0.1:8787`. Nas próximas execuções, tire `-Install`. Encerre com Ctrl+C. Se já houver Ollama local, defina `$env:PGS_LOCAL_AI = 'ollama'` e use um modelo baixado localmente.

```powershell
./tools/start-pgs-local-ai.ps1 -Install
# Em outra janela, a partir do mesmo repositório:
node tools/pgs-dev.mjs ask exemplo-publico.txt
node tools/pgs-dev.mjs ask exemplo-publico.txt --cloud
node tools/pgs-dev.mjs review exemplo-publico.txt --cloud
codex mcp add pgs-dev -- node (Join-Path (Get-Location) 'tools/pgs-dev.mjs') mcp
```

`ask` usa o modelo local. Com `--cloud`, permite alternância para Copilot quando o local falha. `review --cloud` consulta os dois de forma independente e mostra modelo, tokens e créditos reportados, quando disponíveis. Use `--cloud` com conteúdo que possa ser enviado ao Copilot. A CLI reporta o uso da consulta, e o painel do GitHub é a fonte do saldo da conta. As operações MCP utilizam o checkout confiável em que foram configuradas e aceitam apenas os comandos predefinidos.

O MCP registrado funciona por entrada e saída padrão no notebook. Para o ChatGPT normal chamar os testes, valide o plano, a associação Workspace–Platform, um Secure MCP Tunnel privado e uma chamada a partir do ChatGPT web. A conexão de dispositivo do Codex é um fluxo próprio. [Secure MCP Tunnel](https://developers.openai.com/api/docs/guides/secure-mcp-tunnels) · [MCP no ChatGPT](https://help.openai.com/en/articles/12584461-connecting-custom-mcp-servers-in-chatgpt)

O conector do Remote Desktop Commander respondeu nesta sessão, mas retornou zero computadores na conta conectada. O plano gratuito do fornecedor inclui até 10 mil chamadas mensais. O consumo do ChatGPT segue as condições da assinatura da OpenAI. Uma sessão de revisão ou de compilação local não precisa do Desktop Commander. [Planos do Desktop Commander](https://desktopcommander.app/help/account-billing/plans-and-tool-call-limits)

## Prioridade 2 — cotas, benefícios e custo

| Recurso | Estado e uso |
| --- | --- |
| GitHub Education | Cupom estudantil ativo, verificado até 25/03/2028. O portal apresenta GitHub Pro, Copilot e 180 horas mensais de Codespaces. O CLI não confirmou a lista de Codespaces com os escopos atuais. [Benefícios da conta](https://github.com/settings/education/benefits) |
| GitHub Copilot Student | Ativo. O painel mostrava 200 créditos incluídos antes dos testes e excedente adicional desativado, com orçamento de US$ 0. CLI, revisão e política MCP habilitadas. [Painel do Copilot](https://github.com/settings/copilot/features) |
| Benefícios de parceiros | O catálogo oferece Azure for Students (US$ 100), MongoDB Atlas (US$ 50 em crédito), licenças educacionais JetBrains e um ano de domínio `.me` da Namecheap. Ativação individual, saldo, cartão, renovação e condições dos parceiros precisam de confirmação no painel de cada fornecedor. [Student Developer Pack](https://education.github.com/pack) |
| GitHub Models | A documentação oficial informa que catálogo, playground e API de inferência foram encerrados. O acesso confirmado para revisão é o Copilot Student. [GitHub Models](https://docs.github.com/en/github-models) |
| Arena API | Existe um segredo para a Arena no GitHub. O saldo zero foi informado pelo responsável. Sem chamada de geração ou cobrança nesta etapa. O saldo e o escopo devem ser confirmados no painel antes de habilitar. [API e erros](https://platform.arena.ai/docs/errors) |
| OpenRouter e Groq | Opções de inferência com cotas. OpenRouter expõe limites da chave e variantes gratuitas. Groq publica limites por modelo. Saldo e autenticação da conta ainda precisam ser verificados. [OpenRouter](https://openrouter.ai/docs/api_reference/limits) · [Groq](https://console.groq.com/docs/rate-limits) |
| Gemini e Hugging Face | Gemini oferece nível gratuito para alguns modelos, sujeito a limites e condições de uso de dados. Hugging Face serviu o modelo público baixado e oferece inferência hospedada com créditos próprios, que não foram consumidos no teste. [Gemini](https://ai.google.dev/gemini-api/docs/pricing) · [Hugging Face](https://huggingface.co/docs/inference-providers/pricing) |
| OpenAI, Claude e DeepSeek | APIs com preços próprios. Usar somente com saldo promocional confirmado ou orçamento expressamente aprovado. [OpenAI](https://platform.openai.com/pricing/) · [Claude](https://claude.com/pricing) · [DeepSeek](https://api-docs.deepseek.com/quick_start/pricing) |
| Ollama e llama.cpp | Ollama permanece compatível como backend opcional. O teste usou o pacote CPU de 25,6 MB do llama.cpp com o GGUF de 1,1 GB. A alternativa local não requer conta de provedor. [Ollama](https://docs.ollama.com/windows) · [Qwen](https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF) |
| Cloudflare Workers AI | Candidato a terceiro provedor, condicionado à confirmação do plano e do comportamento quando a cota gratuita acabar. Para fila/webhooks, reutilize os Workers existentes da Central. Banco ou hospedagem novos só se houver uma necessidade que o R2 ou os Workers atuais não atendam. [Workers AI](https://developers.cloudflare.com/workers-ai/platform/pricing/) |

**Economia esperada.** Cada execução elegível fora do Work elimina uma execução equivalente no Work caso essa execução originalmente fosse delegada ao Work. Dez execuções deslocadas por semana representam até dez execuções do Work evitadas. O teste local fica em R$ 0 de consumo de API, excluindo energia e download. O Copilot usa sua cota incluída, sem excedente habilitado. A economia efetiva em reais depende da cobrança e do volume anteriores, que ainda precisam ser medidos.

## Próximos checkpoints

1. Verificar o controle remoto com o notebook registrado e um segundo dispositivo. Depois, fazer a primeira chamada do ChatGPT web via MCP Tunnel privado, se a plataforma disponibilizar as permissões de uso e gerenciamento. Registrar a latência e o resultado de cada teste.
2. Confirmar os benefícios de parceiros com utilidade imediata. Adicionar um provedor remoto à rota somente após validar a conta e a cota, com despesa adicional de API desativada. Medir quantas revisões e compilações migraram do Work em uma semana.
3. Versionar o registro no GitHub, no Drive e na Central e conferir as três cópias após cada atualização. O arquivo mestre é fonte de continuidade, e o catálogo de tarefas e o Automation Studio continuam sendo usados para registrar o trabalho e orquestrar fluxos existentes.

## Prompt de retomada

> Abra o Arquivo Mestre de Infraestrutura PGS e retome o primeiro checkpoint pendente. Confirme o notebook nas Conexões do Codex, teste de outro dispositivo e valide uma chamada ao MCP por túnel privado a partir do ChatGPT web. Reaproveite Central, GitHub, Cloudflare e Drive. Preserve o teto de R$ 0 em novas despesas, registre resultados e atualize o Arquivo Mestre antes de encerrar.
