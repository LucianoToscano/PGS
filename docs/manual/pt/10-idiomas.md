# 10 — Idiomas e traduções

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `docs/PGS_LANGUAGES.md`, `docs/en/PGS_LANGUAGES.md`,
  `docs/pt-BR/PGS_LANGUAGES.md`, `docs/PGS_V039_LOCALIZATION.md`, `docs/PGS_BRANDING_AUDIT.md`

## Os 11 idiomas da interface

O PGS tem seletor global de idioma da interface, com 11 catálogos. A opção `system` segue o idioma do dispositivo;
qualquer outra fixa o idioma do PGS.

| Opção no seletor | Idioma | Código salvo |
| --- | --- | --- |
| Sistema / System | Seguir o dispositivo | `system` |
| Deutsch | Alemão | `de` |
| English | Inglês | `en` |
| Español | Espanhol | `es` |
| Français | Francês | `fr` |
| Português | Português brasileiro | `pt-BR` |
| Русский | Russo | `ru` |
| Italiano | Italiano | `it` |
| 繁體中文 | Chinês tradicional | `zh-Hant` |
| Nederlands | Holandês | `nl` |
| ภาษาไทย | Tailandês | `th` |
| 한국어 | Coreano | `ko` |

Os nomes dos idiomas aparecem na própria língua, para facilitar a recuperação de uma seleção feita por engano. A
opção Sistema é traduzida para o idioma ativo.

## Como mudar o idioma

1. Abra **Settings → Display & Performance → Language → PGS language**
(em português: **Configurações → Exibição e desempenho → Idioma → Idioma PGS**).
2. Escolha o idioma.
3. Feche completamente o jogo e abra-o novamente. A troca **não** encerra o
jogo automaticamente e só tem efeito após o reinício.

A seleção importada de um backup também exige reinício. O tradutor não muda durante a sessão, inclusive após
recriação de uma Activity.

## Comportamento da preferência

- A escolha é **global** para o aplicativo. Trocar a conta do jogo ou ativar/desativar as configurações
  compartilhadas não troca o idioma.
- Uma instalação sem escolha salva segue o sistema. Idiomas do dispositivo não disponíveis usam inglês. Todas
  as variantes de português usam o catálogo brasileiro; as variantes de chinês usam o catálogo tradicional
  disponível.
- A escolha é gravada de forma atômica em `pgs-language-v1.properties`, separada dos perfis de conta. Falhas
  de gravação mantêm a escolha anterior e apresentam uma mensagem.
- Exportações explícitas de configurações incluem `pgsLanguage`. Importar um backup antigo sem esse campo
  preserva a escolha atual. Valores inválidos são recusados antes da aplicação do backup.
- A mudança usa apenas o tradutor do PGS: não modifica `Locale.setDefault`, os recursos do jogo, coordenadas,
  formatos de protocolo ou identificadores internos.

## O que é traduzido — e o que não é

Menus, botões, opções fixas, descrições de acessibilidade, confirmações e mensagens locais de interface usam os
catálogos. Nomes de Pokémon, contas, favoritos e rotas, respostas de serviços externos, erros técnicos e registros
de diagnóstico mantêm seus valores originais.

A opção não altera o idioma do Pokémon GO nem cria uma tradução dos nomes de Pokémon nos filtros.

## Busca de configurações

A busca usa simultaneamente os rótulos e descrições traduzidos e seus equivalentes em inglês. Os resultados abrem
os mesmos controles e mantêm os mesmos identificadores. A normalização de busca ignora acentos latinos, preservando
sinais relevantes nos demais alfabetos.

## Manutenção das traduções

Os arquivos editáveis estão em `pgs/i18n/*.json`. O `en.json` contém as chaves canônicas em inglês, com valor
idêntico à chave. Todos os demais catálogos precisam conter **exatamente o mesmo conjunto de chaves**.

Depois de editar os JSONs, execute na raiz do repositório:

```sh
python -B tools/i18n_catalog.py
python -B tools/check.py
```

O gerador cria `I18nCatalog.java` e uma classe por idioma em `pgs/src/dev/pgs`. Esses arquivos são versionados para
que a compilação Android funcione offline, sem depender dos recursos do APK hospedeiro.

Use `I18n.t` para textos fixos e `I18n.format` para mensagens com dados. Prefira argumentos indexados (`%1$s`,
`%2$d`) quando a tradução puder precisar de outra ordem. Preserve os marcadores, os tipos dos argumentos, a
precisão e `%%`. Os dados passados como argumentos permanecem opacos. `I18n.options` é exclusivo de listas fixas da
interface; não deve ser aplicado a nomes ou dados do usuário.

Mantenha os códigos de preferência, nomes de campos JSON, fases de máquinas de estado, URLs, comandos, bitmasks e
identificadores nativos em suas formas canônicas. Traduza os rótulos no ponto em que são exibidos. Campos de busca
conservam separadamente a chave canônica e o texto exibido.

## Verificação em CI

A verificação de CI rejeita classes geradas desatualizadas, chaves ausentes/extras, duplicações e alterações
incompatíveis nos marcadores de formato. Os testes exercitam seleção e fallback, persistência em um novo processo,
preferência independente das contas, importação de backups antigos, busca bilíngue, argumentos preservados e
formatos inválidos. O teste de catálogos compila as tabelas reais em Java e verifica o conteúdo de todos os idiomas
após a geração.

Na v0.0.7, cada catálogo tinha 1.428 mensagens; a integração upstream v0.3.11 acrescentou 52 mensagens fixas nos 11
catálogos. Detalhes nativos de diagnóstico e textos do instalador Root podem permanecer em inglês.

A compilação Android e a verificação de assinatura e empacotamento complementam esses testes. A instalação, a
legibilidade em cada tamanho de tela, a leitura por tecnologias assistivas e a execução do jogo precisam ser
observadas em um dispositivo; testes sem dispositivo não substituem essas observações.
