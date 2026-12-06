# Secção 1 — O que é o PGS

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `README.md`, `README.pt-BR.md`, `docs/PGS_WIKI_INDEX.md`, Arquivo Mestre PGS (Google Drive, resumo — ver "Arquivo Mestre e Central" abaixo)

## O que é o PGS

O **PGS — Pokémon GO Spoofers** é um projeto Android independente, com
controles de localização, joystick, mapas e ferramentas complementares
para o Pokémon GO. O aplicativo instalado chama-se **Pokémon GO** e usa o
pacote `com.nianticlabs.pokemongo`; o PGS é a camada de controles e
ferramentas sobre o jogo-base, não um jogo próprio.

Funcionalidades (conforme o README do repositório):

- Controles de localização, joystick, coordenadas, mapas, rotas GPX e
  estimativas de cooldown.
- Estatísticas de sessão, contador de encontros, exibição de IV,
  captura e opções de transferência.
- Auxiliares de PokéStop, itens, presentes, companheiro (buddy) e
  batalhas.
- Mapas de Pokémon e feeds, automação opcional e utilitários de
  navegação.
- Busca nas configurações, temas claro/escuro, preferências salvas e
  **12 opções de idioma** (idioma do sistema + 11 idiomas).

Os guias detalhados de cada funcionalidade (cerca de 30 guias — mapa,
captura, VGP+, Mateo, rotas, presentes, entre outros) vivem no site do
projeto, não em ficheiros `.md` do repositório. O manual referencia-os
na secção 8; não os copia, para não criar uma segunda cópia divergente.

## O que o PGS não é

- **Não é o jogo.** O PGS depende de uma versão específica do
  Pokémon GO como jogo-base (ver secção 0 e secção 3). Mudar o
  jogo-base exige um porte verificado; uma versão mais recente do jogo
  não funciona automaticamente com o PGS.
- **Não é afiliado à editora do jogo.** O PGS é um projeto
  independente. Pokémon GO e os seus assets não estão cobertos pela
  licença MIT do projeto.
- **Não garante resultados no servidor nem isenção de restrições de
  conta.** Funcionalidades experimentais dependem da versão do jogo e
  do ambiente. O teletransporte constante, por exemplo, aumenta o risco
  de aviso ou banimento da conta — o próprio CHANGELOG recomenda o uso
  de uma conta alternativa para o Shundo Sniper.
- **Não é um substituto do projeto original (upstream).** O PGS é
  construído sobre o trabalho upstream (jpitty03/PGRazor) e mantém compatibilidade
  com os seus controles, bibliotecas nativas, símbolos Java/JNI e chaves
  de preferências salvas, para que as atualizações preservem os dados
  do utilizador.

## Projetos relacionados

| Projeto / peça | Relação com o PGS |
|---|---|
| **jpitty03/PGRazor (upstream)** | Base de código da qual o PGS deriva os controles. As integrações upstream são acompanhadas por versão (v0.3.9, v0.3.10, v0.3.11 e seguintes) e por lotes de inclusão — ver secção 11. |
| **PGBR** | Projeto anterior, em migração para dentro do PGS (ver Arquivo Mestre, abaixo). |
| **PokeSearch** | Projeto anterior, em migração para dentro do PGS. |
| **PvPPokeGo** | Projeto anterior, em migração para dentro do PGS. |
| **BDPG** | Biblioteca central de dados do PGS (ver abaixo). Não vive no repositório: vive no Drive, com manifesto e mapa-mestre próprios. |
| **Central PGS** | Sistema de acompanhamento de tarefas e homologação, fora do repositório (ver abaixo). |

PGBR, PGSharp e PGS não devem ser modificados uns pelos outros: cada
instalação existente no aparelho deve ser preservada. A política de
assinatura (secção 4) proíbe explicitamente modificar outras aplicações
instaladas.

## Arquivo Mestre e Central — resumo de 1 página

> **Isto é um resumo. O Arquivo Mestre não foi copiado para o
> repositório.** A fonte canónica é o documento externo "Arquivo Mestre
> PGS.md" no Google Drive (modificado em 2026-12-03). Se este resumo e
> o Arquivo Mestre divergirem, vale o Arquivo Mestre — e o resumo deve
> ser corrigido, não o contrário.

- **Link externo (Google Drive):**
  `https://drive.google.com/file/d/1aevHU4NLUb_GBcwyK7bWHQFXr259F92d/view`
  ("Arquivo Mestre PGS.md").
- **O que o Arquivo Mestre regista:** a versão pública como referência,
  a candidata interna em homologação, a biblioteca central de dados
  **BDPG** e o plano de migração de PGBR, PokeSearch e PvPPokeGo para
  dentro do PGS.
- **BDPG:** biblioteca universal de dados do PGS, com manifesto
  (revisões r5–r8) e cerca de 1.475 registos. O mapa-mestre da
  biblioteca (ficheiro de 16 MB no Drive) é a fonte dos dados; no
  repositório não há menções à BDPG nos ficheiros `.md`. À data do
  Arquivo Mestre, a integração funcional do manifesto BDPG no Android
  ainda estava pendente.
- **Central PGS:** o acompanhamento de tarefas e de homologação vive na
  Central (`https://pgs-central.appwrite.network/`), com 565 tarefas
  registadas no Arquivo Mestre. No repositório, a Central aparece apenas
  como números de tarefa citados (ex.: #529, #575, #576, #578, #320) e
  num único ficheiro de auditoria (`docs/pt-BR/central/auditoria-2026-12-02.md`).
  O estado de cada tarefa vive na Central, não no repo — o manual não
  duplica esse estado.
- **Logos oficiais:** os originais estão no Google Drive, não no
  repositório (`docs/PGS_OFFICIAL_LOGOS.md`).

## Para onde ir a seguir

- Instalar ou atualizar: secção 2.
- Entender os números de versão: secção 3.
- Regras de atualização e assinatura: secção 4.
- Funcionalidades em detalhe: secção 8 (índice dos guias do site).
- Contribuir: secção 13.
