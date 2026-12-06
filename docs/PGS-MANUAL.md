# Manual do PGS

> **Documento gerado — não edite à mão.**
> Fonte canônica: `docs/manual/pt/` (uma seção por arquivo).
> Edite a seção e rode `python3 tools/build_manual.py` para regenerar.
> Idioma: PT-BR (canônico). Versão pública: v0.0.19 · interna (não é release público): v0.0.23 · jogo-base: 0.439.0.
> Gerado em 2026-12-06.

## Sumário

- 0. Capa e fonte única de verdade
- 1. O que é o PGS
- 2. Instalar e atualizar
- 3. Versões e releases
- 4. Política de atualização e assinatura
- 5. Arquitetura
- 6. Build
- 7. Jogo-base
- 8. Funcionalidades
- 9. Root e Zygisk
- 10. Idiomas e traduções
- 11. Upstream
- 12. Riscos, segurança e legal
- 13. Contribuir e governança
- 14. Manutenção
- A. Apêndice A — Histórico de releases
- B. Apêndice B — Comunidade e forks
- C. Apêndice C — Diário de migração nativa
- D. Apêndice D — Ferramentas e backends

---

# Secção 0 — Capa e fonte única de verdade


# Manual Único do PGS

**PGS — Pokémon GO Spoofers**

Manual canónico do projeto, em PT-BR, com tradução integral em EN
(`docs/manual/en/`, mesma numeração de secções). Este manual substitui,
secção a secção, a documentação dispersa do repositório; os ficheiros
antigos só são removidos depois de cada secção correspondente ser revista
e aprovada.

> **Aviso — secção gerada.** Esta capa é gerada pelo script do manual a
> partir das fontes listadas acima. **Não editar à mão:** qualquer valor
> alterado aqui à mão será sobrescrito na próxima geração e volta a
> divergir dos ficheiros de origem. Para corrigir um valor, corrija a
> fonte (a versão pública em `pgs/VERSION`, a interna em
> `build-request.json`) e regenere o manual.

## Fonte única de verdade

| Campo | Valor |
|---|---|
| Versão pública do PGS | 0.0.19 |
| Versão interna (em homologação) | 0.0.23 |
| Jogo-base | 0.439.0 |
| Código do jogo-base (`game_version_code`) | 2026111602 |
| Código Android público (`versionCode`) | 2026111626 |
| Certificado de assinatura SHA-256 | D9:5C:6B:DF:CB:D9:1D:C5:C9:CD:E6:98:48:7C:88:E4:99:47:71:A4:75:E4:EF:DE:45:67:B8:D5:F4:4E:96:CF |
| SHA-256 do APK público | d75f851d35e1a1e3446e3f58cd1de27fa4fad01dde6d034c4e8e5f442a94556a |
| Gerado em | 2026-12-06 |

## Como ler as versões (os três eixos)

O PGS tem três números de versão independentes — confundi-los é a causa
raiz de quase todos os conflitos da documentação antiga:

1. **Versão do PGS** (ex.: a versão pública acima): a linha própria do
   projeto, que começa na primeira versão pública independente. É o
   número que o atualizador interno procura nos releases do repositório.
2. **Versão interna**: a candidata privada em homologação. **Não é
   release pública** e não deve ser anunciada como tal, mesmo que já
   exista um rascunho assinado.
3. **Versão do jogo-base**: a versão do Pokémon GO sobre a qual o PGS é
   construído. Uma versão mais recente do jogo-base **não** é compatível
   até que o porte correspondente esteja concluído e verificado — ver a
   secção 7 (jogo-base) quando existir; até lá, vale o valor da tabela
   acima.

Regras que valem para todo o manual:

- O pacote Android é sempre o mesmo e o nome instalado é sempre o mesmo
  (ver secção 4). O certificado de assinatura é permanente: nunca se gera
  uma segunda chave para atualizar o PGS.
- Nenhuma outra secção do manual escreve versões à mão. Sempre que uma
  secção precisa de um número desta tabela, o gerador injeta o valor a
  partir da mesma fonte. Uma versão escrita à mão numa secção é um erro
  de manutenção e deve ser corrigida na fonte, não no texto.
- "Publicado" significa: release GitHub próprio, com notas e assets
  verificados. "Candidato" significa: compilado e assinado, mas sem
  confirmação em aparelho real. "Homologação" significa: entregue para
  aceite direto, com confirmação física ainda pendente. Um APK compilado
  e assinado, por si só, **não** prova instalação, login nem jogabilidade
  em aparelho real.

## Como este manual é mantido

- **Fonte:** secções canónicas curtas em `docs/manual/pt/` (PT-BR) e
  `docs/manual/en/` (EN), uma por secção, cada uma com dono e data de
  última revisão no topo.
- **Saída gerada:** o manual completo, gerado por script a partir das
  secções, com os valores da tabela acima injetados a partir das fontes.
  Ninguém edita a saída gerada à mão.
- **Verificação:** a verificação de versão falha se alguma secção
  contiver uma versão escrita à mão que divirja da fonte, e falha se
  uma secção EN não existir ou não corresponder à secção PT-BR com a
  mesma numeração.
- **Ficheiros antigos:** os documentos antigos do repositório não são
  apagados neste passo. Quando uma secção for aprovada, o ficheiro
  antigo correspondente deixa um redirecionamento curto para a secção
  do manual durante duas releases.

## Repositório e links oficiais

- Repositório: `LucianoToscano/PGS` (ramo principal).
- Releases oficiais: os releases do repositório acima — o atualizador
  interno consulta **somente** esses releases.
- Website e guias de funcionalidades: o site do projeto (os guias
  vivem no site; o manual referencia-os por nome, sem os copiar — ver
  secção 8 quando existir).
- Central PGS e Arquivo Mestre: vivem fora do repositório (ver secção 1);
  o manual traz apenas um resumo, nunca uma cópia.

---

# Secção 1 — O que é o PGS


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

---

# Secção 2 — Instalar e atualizar


## Requisitos

- Um aparelho Android capaz de instalar o jogo-base (ARM64). A versão
  do jogo-base suportada é a indicada na secção 0 — não instale o PGS
  sobre uma versão do jogo-base diferente sem confirmar a
  compatibilidade na secção 3.
- Espaço livre suficiente para o APK completo (o APK é o jogo inteiro
  com os controles PGS, não um pacote pequeno de controles).
- Ligação à Internet para descarregar o release e para o atualizador
  interno verificar novas versões.
- Uma conta Google (ou outro método de login aceite pelo jogo) para
  iniciar sessão após a instalação. O login é feito no próprio jogo;
  o PGS não tem um login próprio separado.

Não há nas fontes do repositório um requisito de versão mínima do Android registado como facto verificado — não se assume aqui nenhum número.

## Download oficial — só a partir dos releases do repositório

1. Abra a página de releases do repositório `LucianoToscano/PGS`.
2. Abra o release da versão pública indicada na secção 0.
3. Descarregue o asset com o nome normalizado `PGS.vX.Y.Z.apk`
   (o GitHub normaliza os espaços do nome interno `PGS vX.Y.Z.apk`
   para pontos; o atualizador verifica esse nome real de release).
4. **Não** descarregue o PGS de outras fontes, espelhos ou ficheiros
   partilhados por terceiros. O atualizador interno consulta somente
   os releases do repositório `LucianoToscano/PGS`.

Não confunda: arquivos de código-fonte (ZIP do repositório) e APKs de prévia **não** são o APK completo do jogo. A prévia de testes usa um pacote Android separado (`dev.pgs.preview`) e é uma instalação à parte.

## Verificação SHA-256 antes de instalar

Antes de instalar, compare o SHA-256 do ficheiro descarregado com o
valor publicado no release:

1. No release, abra o `SHA256SUMS.txt` e localize a linha do asset
   `PGS.vX.Y.Z.apk`.
2. Calcule o SHA-256 do ficheiro descarregado no seu aparelho ou
   computador e confirme que é **idêntico** ao valor do
   `SHA256SUMS.txt`.
3. Se o valor divergir, **não instale**. Elimine o ficheiro e
   descarregue-o novamente a partir do release oficial.
4. Reveja também os ficheiros anexos ao release (`build-info.json` e
   `PGS.json`), que registam o código Android assinado, o certificado
   e a versão do jogo-base daquela build.

O SHA-256 do APK público corrente está na tabela da secção 0. O certificado de assinatura é permanente e está na mesma tabela: um APK com outro certificado não é um PGS válido, mesmo que o nome do ficheiro seja igual.

## Instalação

1. Instale o APK descarregado e verificado.
2. Para atualizar a partir de uma instalação PGS anterior, instale
   **por cima** da instalação existente, sem desinstalar. A
   desinstalação **não** é o procedimento normal de atualização: ela
   apaga os dados e as preferências do utilizador.
3. Exceção registada: a primeira migração para a linha pública
   independente (a partir da v0.0.1) exigiu instalação manual por cima
   da instalação anterior, porque o pacote antigo não recebia o novo
   atualizador retroativamente. Isso é histórico; as atualizações
   dentro da linha atual usam o procedimento normal acima.
4. Abra o aplicativo (nome instalado: **Pokémon GO**) e inicie sessão.
5. Para a variante Root, o release inclui ainda `PGS-Root.apk`,
   `PGS-Root-module.zip` e `root-build-info.json` (quando disponíveis).
   Confira-os igualmente contra o `SHA256SUMS.txt` e leia o guia Root
   (`docs/ROOTED.md`, secção 9 deste manual).

## Atualizador interno

- O atualizador interno verifica apenas os releases do repositório
  `LucianoToscano/PGS`. Ele espera o asset `PGS.vX.Y.Z.apk` e verifica
  o SHA-256 correspondente antes de entregar a instalação ao
  instalador do Android.
- Uma nova versão só é oferecida pelo atualizador depois de publicada
  com autorização separada. Uma candidata em rascunho (draft) não é
  oferecida como atualização pública.
- A atualização interna preserva a sessão e as configurações. As
  preferências salvas, bibliotecas nativas e chaves de configuração
  existentes são mantidas entre versões, salvo migração testada
  separadamente.

## Resolução de problemas básica

| Sintoma | O que verificar |
|---|---|
| O ficheiro descarregado não instala | Confirme que é o APK completo do release (`PGS.vX.Y.Z.apk`), não o ZIP de código-fonte nem um APK de prévia. Verifique o SHA-256. |
| O Android recusa a atualização | Confirme que o APK tem o mesmo pacote (`com.nianticlabs.pokemongo`), o mesmo certificado PGS e um `versionCode` maior do que o instalado. Um certificado diferente impede a atualização por cima — nunca contorne isto desinstalando sem orientação. |
| O atualizador não oferece a versão nova | Confirme que a versão está publicada (não em rascunho) no repositório `LucianoToscano/PGS` e que o aparelho tem ligação à Internet. |
| O jogo abre mas o login falha | O login e as funcionalidades individuais têm verificação própria por versão (ver "O que NÃO está verificado", abaixo). Registe o que falhou e a versão instalada antes de tentar novamente. |
| Funcionalidade ausente ou diferente | Algumas funcionalidades dependem da versão do jogo-base e do ambiente, e podem mudar entre versões. Confirme a versão instalada na secção 0 e consulte os guias do site (secção 8). |

## O que NÃO está verificado

Esta secção regista explicitamente o que as fontes **não** confirmam.
Não se deve ler nenhuma afirmação acima como prova destes pontos:

- **Homologação E5 pendente.** A homologação em aparelho físico (E5)
  da versão pública corrente está pendente, segundo os registos de
  publicação (v0.0.8–v0.0.19: "E5 remains pending"). Um APK compilado
  e assinado não prova instalação, login nem jogabilidade em aparelho
  real.
- **Login e funcionalidades por versão.** Para a versão pública
  corrente, o login separado, o funcionamento individual das
  ferramentas, a revisão visual de idiomas e os testes Root em aparelho
  não foram verificados de forma independente (o mesmo ressalva consta
  nas notas das versões anteriores). Capturas do responsável confirmam
  a atualização interna e a abertura do aplicativo em versões
  anteriores — isso não é um registo de testes detalhado de cada
  funcionalidade.
- **Root.** O empacotamento Root passa em verificações automatizadas;
  os testes Root em aparelho, por versão, permanecem por verificar.

---

# Secção 3 — Versões e releases


## Os três eixos de versão

Quem lê o repositório encontra três números diferentes — e nenhum deles
substitui os outros:

| Eixo | Exemplo | O que identifica |
|---|---|---|
| **PGS** (`v0.0.x`) | v0.0.19 (pública) | A linha própria do projeto. É o número do release e do atualizador. |
| **Upstream** (`v0.2.x` / `v0.3.x`) | v0.3.11, v0.2.5 | A base jpitty03/PGRazor integrada. As notas v0.2.0–v0.2.5 em `docs/releases/` são notas **upstream**, não releases PGS. |
| **Jogo-base** (`0.439.0`) | 0.439.0 | A versão do Pokémon GO sobre a qual o PGS é construído. |

Regras de leitura: a versão visível do PGS não equivale à versão do
jogo-base e não substitui o `versionCode` Android. O `versionCode`
Android é um quarto número, monotónico, que impede regressões: cada
release tem de ter um código maior do que o anterior (ver secção 4).

## Versão atual

- **Pública:** v0.0.19 (ver `pgs/VERSION` e a tabela da secção 0).
  Jogo-base 0.439.0, `versionCode` 2026111626.
- **Interna (não pública):** v0.0.23, em homologação. Existe como
  candidata privada (pedido em `build-request.json`; rascunho privado
  assinado, `versionCode` 2026111632), mas **não** é release pública:
  não há tag v0.0.20–v0.0.23, não há nota de release v0.0.23 na main, e
  a aceitação completa em aparelho ainda está pendente.
- **Candidata v0.0.20:** código Android 2026111628, verificada a partir dos recibos mas **não testada em aparelho** e **não publicada**. Foi pedida uma substituição por uma nova candidata v0.0.20 com o código 2026111629 — também não é release pública. Não existe nota de release para v0.0.20, v0.0.21, v0.0.22 nem v0.0.23 em nenhuma pasta de releases.

A versão pública registrada no README e no changelog é **v0.0.19**. O README identifica **v0.0.23** como candidata interna. As evidências de uma versão anterior continuam nas respectivas notas.

## Histórico resumido — PGS v0.0.1 → v0.0.19

Todos os releases abaixo usam o jogo-base 0.439.0. O histórico completo, com notas por versão, fica no Apêndice A; aqui fica a tabela de referência.

| PGS | Android `versionCode` | Estado |
|---|---|---:|
| v0.0.1 | 2026111604 | Primeira versão pública independente |
| v0.0.2 (candidata) | 2026111605 | Candidata; release em rascunho até confirmação em aparelho |
| v0.0.3 | 2026111606 (pedido) | **Candidata planeada, nunca publicada — sem APK gerado ou publicado** (ver abaixo) |
| v0.0.4 | — | **Sem nota — buraco conhecido** (ver abaixo) |
| v0.0.5 | 2026111608 | Publicada (2026-11-28) |
| v0.0.6 | 2026111609 | Publicada (2026-11-28) |
| v0.0.7 | 2026111611 | Publicada (2026-11-30); atualização interna confirmada por capturas do responsável |
| v0.0.8 | 2026111614 | Publicada; E5 pendente |
| v0.0.9 | 2026111616 | Publicada; E5 pendente |
| v0.0.10 | 2026111617 | Publicada; E5 pendente |
| v0.0.11 | 2026111618 | Publicada; E5 pendente |
| v0.0.12 | 2026111619 | Publicada; E5 pendente |
| v0.0.13 | 2026111620 | Publicada; E5 pendente |
| v0.0.14 | 2026111621 | Publicada; E5 pendente |
| v0.0.15 | 2026111622 | Publicada; E5 pendente |
| v0.0.16 | 2026111623 | Publicada; E5 pendente |
| v0.0.17 | 2026111624 | Publicada; E5 pendente |
| v0.0.18 | 2026111625 | Publicada; E5 pendente |
| v0.0.19 | 2026111626 | Publicada; E5 pendente |

Notas sobre a tabela:

- Os códigos 2026111610, 2026111612, 2026111613 e 2026111615 não correspondem a releases públicos: 2026111610 foi o rascunho original da v0.0.7, substituído de forma controlada pelo candidato final com o código 2026111611. Os restantes não têm release público associado nas fontes consultadas — não se inventa aqui uma atribuição.
- As versões v0.3.8-pgs.2 (código 2026111602) e v0.3.8-pgs.3 (código 2026111603) são anteriores à linha pública independente e usam a numeração antiga; a v0.3.8-pgs.3 foi assinada mas não foi testada no aparelho do utilizador.
- O CHANGELOG regista ainda a integração do upstream v0.3.9 na v0.0.7 e a integração candidata do upstream v0.3.11 (Central #529, PR #144) como "Unreleased — next PGS candidate". As secções "Unreleased" do CHANGELOG não são releases: são trabalho por publicar.

## Buraco conhecido — v0.0.4

- **v0.0.3 — candidata planeada, nunca publicada (corrigido após verificação do ficheiro).** A nota `docs/releases/v0.0.3.md` existe e diz explicitamente: "Status: preparation only. No v0.0.3 APK has been generated or published." Incluiria as migrações revistas da PR #52 (identidade de runtime coordenada). Código pedido: 2026111606 (anterior emitido: 2026111605). Os workflows `pgs-v0.0.3-candidate.yml`/`pgs-v0.0.3-release.yml` estão arquivados e a validação 46047731065 passou nas verificações de código mas parou porque o segredo `PGS_INPUT_URL` estava vazio. A divergência EN/PT-BR da nota (1.753 B vs 3.251 B) continua por reconciliar. **v0.0.4 continua sendo o único buraco sem nota.**
- **v0.0.4 — sem nota de release.** Não existe nota de release nem entrada no CHANGELOG para v0.0.4. Só existem os workflows arquivados `pgs-v0.0.4-candidate.yml` e `pgs-v0.0.4-release.yml`. Regista-se como **"sem nota — buraco conhecido"**; não se inventa conteúdo para esta versão. Se um dia for reconstruída a partir do Git/CI, a reconstrução cita as fontes exatas.
- Também não existe nota de release para v0.0.1 em `docs/releases/` (o inventário confirma a ausência); a v0.0.1 está documentada na política de atualização e nos registos de build, não numa nota própria.

## Jogo-base — 0.439.0 suportado, 0.441.0 não compatível

- **Suportado:** Pokémon GO **0.439.0** (código do jogo 2026111602).
  É a base de todas as versões v0.0.1–v0.0.19 e da candidata interna
  v0.0.23.
- **Não compatível: 0.441.0.** O upstream já atualizou para 0.441.0, mas o PGS tem **0 ocorrências** de 0.441.0 no código — o porte (Lote 0) está bloqueado a aguardar o input autorizado, com a issue #237 aberta como único registo no projeto. **Não instale nem anuncie 0.441.0 como suportado** até o porte estar concluído e verificado (ver secção 7).
- O monitor diário de versões oficiais (`docs/PGS_VERSION_MONITOR.md`) e o guia de atualização do jogo (`docs/GAME_UPDATES.md`) descrevem o processo; o estado corrente de cada versão do jogo vive nesta secção, não nesses ficheiros de processo.

## Onde confirmar uma versão

1. Tabela da secção 0 (valores gerados a partir de `pgs/VERSION` e `build-request.json`) — a fonte que vale quando houver divergência.
2. Release GitHub correspondente, com `SHA256SUMS.txt`, `build-info.json` e `PGS.json`.
3. Registo de publicação em `docs/PGS_AUTO_BUILD.md` (release ID, build, commit-fonte e código Android de cada versão v0.0.7–v0.0.19).

---

# Secção 4 — Política de atualização e assinatura


> **Fusão das três versões.** Esta secção funde as três redações da política de atualização do repositório: `docs/` (PT-BR), `docs/en/` (EN) e `docs/pt-BR/` (PT-BR). As três divergiam — sobretudo na "referência pública atual": o par EN/PT-BR parou em **v0.0.7**, enquanto a versão de `docs/` já registava **v0.0.19**. **Resolve-se aqui a favor de v0.0.19** (confirmada por `pgs/VERSION`, pela tabela de base de `docs/en/BUILDING.md` e pelos registos de publicação v0.0.8–v0.0.19). Os detalhes que só existiam numa das versões foram preservados e assinalados; nada foi descartado sem registo.

## Identidade — o que nunca muda

- O pacote Android é sempre `com.nianticlabs.pokemongo` e o nome instalado é sempre **Pokémon GO**. O ficheiro de distribuição chama-se internamente `PGS.apk` e o asset de release `PGS.vX.Y.Z.apk` (o GitHub normaliza espaços para pontos).
- PGBR, PGSharp e PGS não devem ser modificados uns pelos outros, e nenhuma outra aplicação instalada deve ser alterada por uma atualização do PGS.
- A versão visível do PGS não equivale à versão do jogo-base e não substitui o `versionCode` Android.

## Certificado permanente — nunca gerar uma segunda JKS

- O certificado de assinatura do PGS é **permanente** (SHA-256 na tabela da secção 0) e deve permanecer constante em todas as versões.
- **Nunca gere uma segunda JKS** para atualizar o PGS. Os segredos de assinatura vivem no GitHub Actions, **não** no repositório.
- O build falha se a assinatura final não corresponder ao certificado definido. O `pgs/release_apk.py` exige a variável `PGS_KEYSTORE` a apontar para a chave existente e rejeita o binário se o SHA-256 do certificado divergir. Se o ledger PGS (`pgs/PGS_LAST_VERSION_CODE`) não existir, o processo é **bloqueado** — nenhum `PGS.apk` é gerado com a assinatura PGS.
- Uma prévia assinada com chave de programador (ex.: a prévia de testes, pacote `dev.pgs.preview`) não pode ser distribuída como release funcional.

## Referência pública atual

**v0.0.19** — jogo-base 0.439.0, código Android sem Root 2026111626. Próximo código mínimo: **2026111627**. A candidata v0.0.19 foi entregue pelo atualizador para homologação direta; a homologação E5 está pendente (ver "Central e homologação", abaixo). Os registos de publicação v0.0.7–v0.0.19 em `docs/PGS_AUTO_BUILD.md` confirmam esta linha; o par EN/PT-BR da política, que parava em v0.0.7 com "próximo código mínimo 2026111612", está desatualizado e não vale.

## Workflow de candidato permanente

- O workflow permanente é `.github/workflows/pgs-build.yml`. Ele só arranca com um pedido versionado e explicitamente autorizado em `build-request.json` na main (ou repetição manual autorizada). O pedido inicial está desativado; não se ativa sem uma candidata real pedida.
- O pedido tem de nomear a próxima versão patch, o digest do APK anterior verificado e o seu `versionCode`, a versão/código do jogo fixado (pinned) e o SHA-256 da entrada, e autorizar explicitamente o uso da entrada e a eventual retenção do rascunho.
- O workflow verifica o recibo anterior, a ausência de release/tag já usada, a entrada autorizada, o certificado existente e o código Android crescente, e executa as verificações completas de código e da candidata. Os artefactos do workflow contêm **recibos, não o APK jogável**.
- Em caso de falha sem candidata ou tag existente, uma repetição explicitamente autorizada pode incrementar `retry_attempt` (inteiro de 1 a 100) no pedido. Dependências Maven mantêm os SHA-256 fixados, com espera limitada e respeito por Retry-After.
- Os workflows históricos por versão (`pgs-v0.0.2-release.yml`, `pgs-v0.0.3-candidate.yml`, `pgs-v0.0.4-*`, `pgs-v0.0.5-*`, `pgs-v0.0.6-publish.yml`, entre outros) estão **arquivados**: sem gatilho automático e com execução permanentemente desativada. O `release.yml` atual só verifica a identidade, sem build nem publicação. Nenhuma candidata é pedida restaurando um workflow desativado. Depois de tratado um pedido, o `build-request.json` volta ao esquema desativado antes de se atribuir outra versão.
- Detalhe herdado da versão EN/PT-BR (preservado): a validação da candidata v0.0.3 (execução 46047731065) passou nas verificações de código mas parou porque `PGS_INPUT_URL` estava vazio. Uma verificação antecipada informa agora os nomes das configurações em falta antes de instalar ferramentas, sem nunca imprimir valores secretos. O segredo `PGS_INPUT_URL` tem de apontar para a entrada original exata do jogo (SHA-256 esperado `c6d3c04c38ca2f2446957633b4fee8c93dcc9cebdbbaddc9cb9651722ef8f54f`). Não se substitui por um APK já modificado nem se altera o hash para aceitar outro ficheiro.

## Versionamento do código Android (ledger)

- Para cada release completo, `pgs/release_apk.py` usa `max(código_do_jogo, último_PGS + 1)` antes de assinar o APK sem Root, mantendo o `game_version_code` original para verificar a compatibilidade do módulo Root. O valor realmente assinado fica em `build-info.json` como `apk_version_code`.
- **Após concluir e verificar cada novo APK assinado**, atualize `PGS_LAST_VERSION_CODE` com o `apk_version_code` do release anterior *antes* de compilar o seguinte. O registo do código no ledger não significa que a instalação física já foi testada.
- A geração de atualizações pontuais pode usar `pgs/pgs_update.py`, que valida o APK-fonte, a assinatura, o pacote, a alteração única no manifesto e a assinatura de saída.
- Sem evidência de teste físico, uma build permanece **candidata** (ou rascunho), mesmo quando disponibilizada pelo atualizador para homologação direta autorizada. Nunca significa instalação e jogabilidade confirmadas.

## Publicação

- Cada versão publicada tem um release GitHub próprio, com notas e assets verificados. A publicação da candidata exata testada exige **autorização separada** — não há publicador automático genérico.
- **Nunca substituir APKs já publicados** para aplicar alterações de identidade: entregar pela próxima candidata versionada, mantendo pacote e certificado.
- A candidata verificada pode ser retida apenas em rascunho não publicado, se autorizado: os quatro assets verificados sem Root mais o instalador Root, o módulo ZIP e o recibo Root, quando a validação Root também passa. Se o Root falhar, a falha é assinalada explicitamente e a candidata sem Root, já verificada, pode ser conservada — sem publicar nada nem invalidar a outra.
- Exceção registada (não se generaliza): a v0.0.6 foi publicada por autorização expressa do responsável, antes do teste físico, para testar o atualizador a partir da v0.0.5. Os recibos mantêm `device_tested=false` e `publish_ready=false` à data do build. A v0.0.7 seguiu o mesmo caminho de exceção, com workflow de publicação próprio de uma só versão, entretanto arquivado.
- O workflow de aceitação de notas atualiza apenas o corpo do release publicado exato, sem tocar em ficheiros ou recibos.

## Verificação antes de distribuir

1. Confira `packageName=com.nianticlabs.pokemongo`, o certificado PGS permanente e um `versionCode` maior do que o da versão instalada.
2. Verifique a assinatura com `apksigner verify --print-certs`, a integridade ZIP e o alinhamento com `zipalign`.
3. Preserve os dados do utilizador; **nunca oriente uma desinstalação** como procedimento normal de atualização.
4. Confirme instalação e login em dispositivo real. Uma compilação aprovada **não** comprova funcionamento do jogo.
5. Verifique `PGS.json`, `SHA256SUMS.txt`, recibos de build, tamanho do APK, certificado, pacote, versão do jogo-base e assets Root, quando disponíveis.

Os testes automatizados cobrem a recusa de chaves ausentes, de `versionCode` inválido e de certificados divergentes. **Não substituem a validação de uma build completa nem a sua instalação física.**

## Retenção

- Rascunhos e recibos de candidatos anteriores mantêm-se auditáveis e não são apagados nem substituídos: um rascunho antigo só é arquivado (ex.: `archive/v0.0.7-code-2026111610`) depois de verificada a nova candidata completa, e nunca aplicado a um release público.
- Os workflows históricos mantêm-se nos caminhos existentes para auditoria; tags, releases e recibos anteriores permanecem intactos.
- A retenção de 90 dias dos snapshots de código-fonte (auto-backup) é tratada no Apêndice D; não se confunde com a retenção de candidatos, que é por rascunho e recibo, não por prazo.

## Central e homologação

- A Central usa o release oficial devolvido pela API; tocar no número abre esse release. No aplicativo, o número deve abrir as notas da versão instalada, não as da versão mais recente.
- Estados na Central: prontas exibem 100% verde, aguardando inclusão; progresso de 0% a 99% usa escala gradual. A entrega para teste direto é **Homologação** (visto verde, sem percentual), em aba própria. As concluídas exibem o escudo oficial verde, sem percentual nem visto, **somente após confirmação física E5 registada**.
- **E5 pendente.** A homologação em aparelho físico da versão pública corrente está pendente. Esta secção **não afirma homologação**: uma candidata entregue pelo atualizador para homologação direta continua a ser uma candidata até à confirmação física E5. A aceitação da atualização interna da v0.0.7 (capturas do responsável, 2026-11-30) é um caso registado, não uma homologação geral — login separado, funcionamento individual das ferramentas, revisão visual de idiomas e testes Root em aparelho não foram verificados independentemente.

---

# 05 — Arquitetura


## As três camadas

1. **Controles Java** (`pgs/src/dev/pgs`): configurações, menu, overlays, ciclo de vida, estado de localização e notificações.
2. **Pontes Java/ART compiladas:** ciclo de vida do jogo, permissões e integração de localização. O `NativeRuntimeTransport` troca configurações e eventos tipados com o recurso nativo 52.
3. **Runtime C++:** o gerenciador nativo 70 comanda os hosts nativos 60–71 e o catch-wait 58 na thread Unity verificada. Metadados nativos, observadores e leases curtos (primeiro plano/mapa) controlam as operações de jogo.

O empacotamento normal de produção **não inclui** runtime Frida nem assets JavaScript do PGS. Builds explícitos com `--research-runtime` mantêm o agente embutido e as dependências dos probes de pesquisa (survey, cena, interação e câmera). Scripts de pesquisa ficam fora do runtime de produção.

O `nonroot.py` injeta os controles e o runtime em um pacote original do jogo fornecido pelo usuário. O `release_apk.py` monta o conjunto ARM64 suportado em um único APK assinado. Arquivos do jogo são **insumos, não código do repositório**. Monitoramento de aparelho e investigações históricas ficam fora do repositório.

## Limites de compatibilidade

- Preserve nomes internos de pacotes Java, nomes serializados de propriedades, identidade de assinatura e caminhos de assets, salvo migração explícita.
- Campos, métodos, assinaturas de bytes e enums nativos são **específicos da versão do jogo**. Contratos ausentes desativam recursos em vez de autorizar escritas desconhecidas.
- Preserve a tolerância de 1.500 ms na inicialização nativa e a propagação de exceções do runtime. Falhas nativas antigas exigem investigação em aparelho; nenhuma das duas políticas prova segurança universal contra crashes.
- Auto-transfer usa o ID exato capturado e a entrada existente do inventário. Classificação desconhecida, favoritos, ovos e categorias protegidas são mantidos. A proteção de tamanho usa `PokemonCharacterSize(IGameMasterData)` e as constantes validadas `Xxs`/`Xxl`.
- O VGP emite **uma requisição por vez** sob leases de primeiro plano/backend, inclusive com outras telas do jogo abertas. Exclui o encontro manual ativo. Não forja respostas de captura/giro. Resultados desconhecidos pausam o trabalho em vez de tentar de novo às cegas.
- A limpeza de itens usa os limites configurados do inventário e pausa requisições de item com falha. O VGP espera a limpeza antes de escolher outro alvo, com espera limitada.
- Marcadores de UI são projeções normalizadas do alvo ativo do mundo, não objetos de renderização do jogo. Diferenças de câmera/layout exigem verificação em aparelho.

## Dados locais

Entradas do jogo, APKs gerados, credenciais, logs de aparelho, coordenadas, handoffs e material privado de investigação devem ficar ignorados ou fora do checkout. Logs podem conter localização e dados de conta pessoais; higienize trechos antes de compartilhar em issues.

## Runtime compilado e ciclo de pesquisa

A inicialização de produção carrega o núcleo compilado e as bibliotecas ART, prepara as pontes Java e o transporte tipado e arma o gameplay nativo. A ponte de renderização reescrita fornece um limite de thread Unity anexado. O gerenciador configura cada host e publica telemetria de prontidão/erro; callbacks mantêm verificações de dono nativo, lease e GC-root. Auditorias de build rejeitam Frida e assets JavaScript em pacotes de produção.

Os geradores de esquema nativo consomem declarações JSON neutras, não scripts de gameplay aposentados. Preserve as verificações de esquema ao atualizar metadados do jogo: um mock ou build bem-sucedido **não estabelece** compatibilidade com um novo binário do jogo.

O `runtime/bundles.json` e o `script_bundle.py` compõem deterministicamente as dependências dos probes retidos. A pesquisa usa sua ponte Frida fixada e o provisionamento Gadget; essas dependências devem permanecer disponíveis enquanto os probes as usarem. Recibos de produção e recibos de bundle de pesquisa descrevem seleções separadas.

A entrega de localização de pesquisa mantém sua inicialização na thread principal e limpeza própria. A produção usa despacho de ciclo de vida Java compilado e getters ART. As verificações de permissão afetam consultas voltadas ao jogo; as concessões reais do Android não mudam. A publicação de hooks ART e a propriedade de GC-root exigem fixtures nativas dedicadas e verificações em aparelho.

Mantenha estáveis os métodos `public static` de `Control` ao extrair classes de implementação: o transporte compilado e os chamadores de pesquisa compartilham essa API. Chaves persistidas, caminhos de configurações/estado, identidade de assinatura e caminhos de assets do runtime exigem migrações deliberadas.

## Transporte e rotas

- **Transporte tipado 52:** troca configurações/comandos e resultados entre Java e nativo; o gerenciador 70 fornece pulsos na thread Unity. A revogação cancela comandos pendentes sem replay.
- **Rotas no jogo:** o `GameRoutesController` é dono da seleção de descoberta, das execuções limitadas e da propriedade de movimento. O `GameRoutesDialog` é a entrada do menu rápido. É separado de GPX e de Autowalk de PokéStops: cada Rota nativa tem seu próprio início, progresso e ciclo de recompensa. Um endpoint de movimento sozinho não conta como conclusão.
- O host nativo de Rotas 60 compõe captura de serviço validada, definições de Rota enraizadas, descoberta, comandos one-shot, observadores de resultado e rastreamento. Estado desconhecido/obsoleto, pausas do jogo, segundo plano e movimento manual param a automação. A conclusão de recompensa é travada a partir do callback de resposta do servidor correspondente, porque o jogo limpa a Rota atual antes que a sondagem observe o flag de recompensa. Somente telas de recompensa e avaliação abertas por essa automação são dispensadas; nenhuma avaliação é enviada.
- O rastreamento de Rotas também consulta a disponibilidade do serviço de localização do SO no Unity. Enquanto um lease novo de localização sintética está ativo, somente essa consulta aninhada reconhece o provedor sintético. As concessões do Android não mudam; rede, frescor de breadcrumb e verificações de caminho permanecem ativos.

## Propriedade Java

- `VgpController`: guardas/estado/marcadores do runtime e despacho de notificações. `Control` mantém os métodos públicos de ponte e as preferências persistidas. Leituras de cooldown ocorrem antes do lock do VGP; persistência e log de eventos, depois dele. `CatchOutcomeController` é dono dos tokens de toast sob seu lock e das instâncias de toast na thread principal, com uma segunda verificação de permissão antes da exibição.
- Setters de configurações capturam um snapshot sob o lock de estado de `Control` e o enviam ao `SettingsWriter`. Um único drain serializa e grava snapshots fora da thread chamadora, coalescendo mudanças enfileiradas. Exportar/importar descarrega escritas pendentes antes de acessar o arquivo; uma falha de flush aborta o recarregamento. O segundo plano permite um flush limitado de um segundo. A morte abrupta do processo ainda pode perder a última mudança não descarregada; escritas comuns de toggle não bloqueiam mais a UI em I/O de disco.
- `SettingsPanel`: widgets de configurações, construção/atualização de seções nomeadas, tema/insets e sondagem de diálogos de item. Uma pequena interface delega ações de overlay e navegação de volta ao `Pad`. `Pad`: anexação, joystick, launcher e overlays de gameplay, e fecha o dono das configurações ao desanexar. `SettingsUi`: paleta e estilo compartilhados em um só lugar.
- O mapa é dono de projeção, gestos, rotas e seleção. `MapTileSource`: worker limitado, geração de viewport, retries e entrega de UI; `MapTileCache`: limites de memória/disco e validação de tiles; `MapPoiLayer`: marcadores, hit testing e atualização do diálogo de detalhes. Fechar o mapa fecha ambas as fontes e suprime callbacks obsoletos. O código de cache de tiles não tem dependência de `Control`.

## Contas

Os namespaces de conta são capturados uma vez na inicialização do processo. O primeiro perfil usa os arquivos existentes no lugar; os perfis seguintes usam `pgs-accounts-v1/profiles/<UUID>` e SharedPreferences com sufixo. Localização, cooldown, configurações, lugares salvos, posições de overlay, preferências de mapa/feed e rotas GPX têm escopo por perfil. O login criptografado do LivePokeMap permanece global. Somente um SHA-256 da identidade PlayerService do jogo vincula um perfil; o rótulo pode conter o nome do treinador. Nenhuma senha do jogo ou token de provedor é copiado para o store de perfis.

A troca pausa automação e movimento, descarrega escritas pendentes, registra um alvo pendente e chama o wrapper de logout do jogo. Um Future de logout bem-sucedido mais estado desconectado, ou provedor live limpo confirmado e seleção de login em cache após o retorno do wrapper, permite a seleção do alvo. Uma activity não exportada em `:pgs_restart` verifica e encerra o processo principal de saída antes de reabrir o launcher. Isso impede que callbacks obsoletos escrevam no namespace de outra conta. O processo entrante fornece sua localização estacionária preparada para o login; a automação permanece bloqueada até que a identidade PlayerService corresponda. Um login incompatível seleciona o perfil da identidade real e reinicia novamente.

## Mapa de verificação

`python -B tools/check.py` é o portão sem aparelho usado pelo CI.

| Testes | Executor |
|---|---|
| Movimento, rotas, ABI, projeção, estado de localização, câmera/direção | `build.py --test-only` |
| Política de Control, resultados de captura, export/import/reload de configurações, cooldown | `test/test_control_java.py` |
| Settings writer ordenado, coalescência e recuperação de falha | `test/test_settings_writer_java.py` |
| Parsing/filtragem de feed e regras de backup de configurações | `test/test_live_feed_java.py` |
| Parsing/validação de GPX, round-trips e armazenamento de rotas salvas | `test/test_gpx_java.py` |
| Manifesto, empacotamento, montagem de release, entrada privada, bundles de script | Demais arquivos `test/test_*.py` |
| Comportamento de runtime e fixtures de ponte | Cada arquivo `test/*-test.cjs` |
| Compilação Android e validação de lugares salvos | `build.py` completo (também no CI) |

Testes Python e Node são descobertos por convenção de nome, não por allowlist. O portão faz syntax-check de fontes de runtime individuais e de bundles compostos. Offsets nativos, renderização Android, ciclo de vida real do jogo e comportamento de servidor ainda exigem verificação focada em aparelho.

## O que não está aqui

O diário de migração nativa (lotes 4–8, observações datadas de outubro de 2026) **não** foi copiado para esta seção. Ele é histórico de execução e pertence ao **Apêndice C**. O estado atual do piloto nativo (`libpgs-core.so`, Dobby fixado, `pgs_native_api` v2 com `query_feature`) é resumido acima; o detalhe de validação em aparelho vive no Apêndice C.

---

# 06 — Build

- **Regra de versão:** nenhum valor desta seção é escrito à mão. A tabela baseline usa placeholders, resolvidos na geração a partir de `pgs/VERSION` e do perfil do jogo.

## Baseline publicado

| Campo | Valor |
|---|---|
| PGS | **0.0.19** (publicada) |
| Jogo-base | Pokémon GO `0.439.0` (ARM64) |
| Nome instalado | **Pokémon GO** |
| Package Android | `com.nianticlabs.pokemongo` |
| Android `versionCode` | `2026111626` |
| Certificado de assinatura SHA-256 | `D9:5C:6B:DF:CB:D9:1D:C5:C9:CD:E6:98:48:7C:88:E4:99:47:71:A4:75:E4:EF:DE:45:67:B8:D5:F4:4E:96:CF` |
| APK de distribuição | `PGS.apk` |
| Asset do release | `PGS.v0.0.19.apk` |
| SHA-256 do APK | `d75f851d35e1a1e3446e3f58cd1de27fa4fad01dde6d034c4e8e5f442a94556a` |

**Release publicado:** `https://github.com/LucianoToscano/PGS/releases/tag/v0.0.19`

**Workflow permanente de candidatas:** PGS AUTO BUILD (`pgs-build.yml`) · contrato do pedido em `docs/PGS_AUTO_BUILD.md`. O `release.yml` apenas verifica identidade; workflows por versão são históricos e não devem ser reutilizados. Não confunda um ZIP de código-fonte ou um APK de prévia com o jogo completo.

## Requisitos

O toolchain de empacotamento do APK suporta Windows e Linux. Instale Python 3.12+, Node.js 22+, JDK 17+ e o Android SDK. Os scripts Python de build usam somente a biblioteca padrão; a compilação nativa também exige Git, CMake 4.4.4 e Ninja 1.13.2. Os executáveis do SDK são selecionados para o host; não renomeie ferramentas Linux para `.exe` ou `.bat`. Os pacotes padrão do SDK são `platforms;android-36.1` e `build-tools;36.1.0`. O CI usa API 36 / Build Tools 36.0.0. O núcleo de gameplay exige NDK `27.3.13750724`; a ponte ART exige NDK `29.0.14206865`. Instale os dois: eles atendem a requisitos de compilador diferentes.

## Checkout novo

Na raiz do repositório, com Python 3.12 selecionado como `python` e `sdkmanager` no PATH (Windows):

```powershell
$env:ANDROID_SDK_ROOT = 'C:\Android\Sdk'
$env:ANDROID_HOME = $env:ANDROID_SDK_ROOT
$env:PGS_ANDROID_PLATFORM = 'android-36'
$env:PGS_BUILD_TOOLS = '36.0.0'
python -m pip install "cmake==4.4.4" "ninja==1.13.2"
sdkmanager "platforms;android-36" "build-tools;36.0.0" "ndk;27.3.13750724" "ndk;29.0.14206865"
$env:ANDROID_NDK_HOME = Join-Path $env:ANDROID_SDK_ROOT 'ndk/27.3.13750724'
$env:PGS_ART_NDK = Join-Path $env:ANDROID_SDK_ROOT 'ndk/29.0.14206865'
$env:PGS_NATIVE_DEPS = Join-Path (Get-Location) 'pgs/build/native/deps'
python -B tools/prepare_native.py --download
```

No Linux, use os exports equivalentes (`ANDROID_HOME`, `ANDROID_SDK_ROOT`, `PGS_ANDROID_PLATFORM`, `PGS_BUILD_TOOLS`, `ANDROID_NDK_HOME`, `PGS_ART_NDK`, `PGS_NATIVE_DEPS`) e o mesmo `sdkmanager` (acrescente `sources;android-36`), seguidos de `python -B tools/prepare_native.py --download`.

Execute cada comando com sucesso antes de continuar. No Windows com várias versões de Python, use `py -3.12` no lugar de `python`, de forma consistente. O `--download` explícito permite buscar as fontes fixadas de LSPlant, DexBuilder, parallel_hashmap, xz-embedded e Dobby com SHA verificado. Somente os submódulos Git necessários são inicializados. Árvores de dependência modificadas ou com pin incorreto são rejeitadas; o setup nunca as redefine. Mantenha essas variáveis para os builds seguintes. `PGS_NATIVE_DEPS` seleciona o cache de dependências; `--cache PATH` também é aceito pelo setup e pelo `art_build.py`. Sem override, um checkout novo usa `pgs/build/native/deps`; checkouts existentes podem reutilizar o cache verificado `.artifacts/native-migration`.

Verificação offline de pré-requisitos, sem buscar nem compilar: `python -B tools/prepare_native.py`, `python -B pgs/art_build.py --check` e `python -B tools/check.py`. Os dois primeiros verificam commits/gitlinks de dependências, limpeza de fontes, revisões fixadas de NDK e build tools. Builds ART mantêm objetos CMake, arquivos estáticos, mapas de link, bibliotecas sem strip e recibos de proveniência em `pgs/build/art`; preserve essas saídas e as fontes de dependência registradas para relink.

## Build local jogável

Forneça seu próprio APK/APKM/APKS original do jogo, assinado pela Niantic, ARM64. O insumo suportado é o Pokémon GO `0.439.0`. Mantenha o original no diretório ignorado `pgs/input/`. Na raiz do repositório:

```powershell
python -B pgs/nonroot.py --apk pgs/input/game.apkm
python -B pgs/release_apk.py --run pgs/build/nonroot/RUN-ID --output pgs/build/release
```

Use o diretório de execução impresso pelo primeiro comando. O segundo comando mescla o split de configuração ARM64 apenas de bibliotecas, remove requisitos de instalação por split, rotula o aplicativo instalado como Pokémon GO (o menu no jogo continua PGS), alinha e assina o **PGS.apk** e grava checksums. Ele rejeita splits de recurso/código em vez de descartá-los em silêncio. Nenhum comando instala nada no telefone. Cada nova candidata de APK único precisa de verificação de instalação/lançamento e de atualização no lugar em um aparelho real. Builds por split existentes permanecem no diretório de execução como opção de rollback. Preserve uma instalação testada até que a nova candidata seja verificada.

## Seleção de runtime em telefones e no MuMu

O build padrão do jogo seleciona gameplay de produção compilado, incluindo os hosts de recursos padrão. Ele empacota núcleo compilado e bibliotecas ART, controles/pontes Java e chamadas DEX reescritas. Auditorias de assets de produção rejeitam Frida e JavaScript do PGS. As bibliotecas do jogo permanecem ARM64; o MuMu traduz essas bibliotecas enquanto seu processo Java Android roda como x86-64. Pontes Java/ART compiladas são donas da integração de localização e ciclo de vida. O transporte nativo tipado 52 troca configurações e eventos, inclusive entre host e namespaces de convidado traduzidos no MuMu. O limite de renderização verificado comanda o agendamento Unity nativo e a orquestração de hosts. Snapshots obsoletos revogam leases de recursos; nenhum daemon root ou controlador externo é necessário.

O Frida só está disponível por seleção explícita de `--research-runtime`, para probes suportados de survey, cena, interação e câmera. Scripts de pesquisa retidos, a ponte fixada e o provisionamento Gadget suportam esses builds; eles são excluídos dos APKs normais de produção. Veja `nonroot.py --help` para as flags de pesquisa compatíveis. A informação de build do release registra as arquiteturas nativas empacotadas separadamente da arquitetura ARM64 do jogo.

## Arquivos de fonte/ferramentas

`python -B tools/source_bundle.py` arquiva o código-fonte rastreado da árvore de trabalho (com `--include-working-tree`, inclui código novo em allowlist sob `pgs/native`, `pgs/art`, `pgs/src`, `pgs/test`, `tools/dex_bridge` e módulos nomeados de build). Ele falha de forma clara se código em allowlist seria omitido. A opção não prepara nem commita arquivos; revise o arquivo antes de distribuí-lo. Ambos os modos rejeitam caminhos de credenciais/gerados e symlinks/junctions. Insumos, chaves de assinatura, evidências de aparelho e histórico de retenção permanecem locais.

## Assinatura

O build local de desenvolvimento cria um keystore ignorado `build/pgs-development.jks` com alias `pgs` e senha de desenvolvimento; configure um keystore dedicado com senha forte para releases. Builds de pré-release não migram configurações ou identificadores de pré-releases anteriores. Para assinatura explícita, defina `PGS_KEYSTORE`, `PGS_KEY_ALIAS`, `PGS_STORE_PASSWORD` e `PGS_KEY_PASSWORD`. Senhas são passadas às ferramentas de assinatura do Android por referências de variável de ambiente, não por valores de linha de comando. Uma chave ou senha configurada ausente falha o build. **Mantenha o mesmo certificado entre atualizações.** A saída do `build.py` chamada `pgs-preview.apk` é uma prévia de controles, **não o jogo**. Não a publique como release funcional do PGS.

**Certificado permanente:** use sempre a chave de assinatura PGS existente. Nunca gere um JKS substituto para um APK distribuído e nunca exponha GitHub Secrets, chaves privadas ou senhas. O workflow usa os Secrets de assinatura PGS já configurados e valida o certificado final, o package inalterado e o `versionCode` crescente. Uma prévia assinada com chave de desenvolvedor não deve ser distribuída como release funcional. A próxima candidata após a baseline deve seguir o registro de versões e usar um `versionCode` **estritamente maior** que `2026111626`.

## GitHub Actions: candidatas assinadas e publicação

Use o workflow permanente PGS AUTO BUILD e seu contrato de pedido. A baseline publicada é a da tabela acima; a próxima candidata deve seguir o registro de versões e usar um `versionCode` estritamente maior.

- Mantenha o `build-request.json` desativado até que um novo build seja explicitamente autorizado. Envie um pedido validado de próximo patch para a main com o digest do APK anterior verificado, o perfil do jogo, a autorização de insumo e a retenção opcional de rascunho. Um retry manual autorizado na main segue o mesmo portão.
- O workflow executa verificações de código, verifica o insumo original e o assinante PGS existente, constrói o APK não-root e valida separadamente o instalador Root e o módulo. Quando a retenção é autorizada, ele retém a candidata verificada em um **rascunho não publicado**. Seu artefato de workflow contém recibos de verificação, não o APK jogável.
- Verifique package, versionCode, certificado, perfil do jogo, hashes, recibos e consistência do módulo Root. Teste instalação, login, atualizações no lugar e funcionalidades alteradas em aparelho real. Enquanto o uso permanecer exclusivo, uma candidata tecnicamente verificada pode ser entregue pelo atualizador para aceitação direta; E5 exige confirmação física.
- Obtenha aprovação separada antes da publicação ou do avanço do registro de versões. Publique a candidata exata verificada, com notas bilíngues versionadas, não um build substituto. Preserve o release antigo e redefina o pedido atendido para o esquema desativado.

Os Secrets de assinatura existentes nas Actions são `PGS_KEYSTORE_BASE64`, `PGS_KEY_ALIAS`, `PGS_STORE_PASSWORD` e `PGS_KEY_PASSWORD`. Nunca rotacione a chave de assinatura em uma atualização comum nem exponha valores de secrets. O insumo original é resolvido pelo seu digest fixado nos releases não publicados deste repositório, com `PGS_INPUT_URL` como fallback configurado. O arquivo `.github/workflows/release.yml` é um workflow de verificação apenas de identidade. Os workflows mais antigos específicos por versão (incluindo v0.0.2) são históricos e não devem ser reutilizados para uma nova candidata. O workflow de publicação da v0.0.7 está fixado naquela versão exata; uma publicação futura exige seu próprio procedimento aprovado.

## Discord: anúncios de release

Crie um webhook de entrada no canal Discord `1562582290536726598` em **Edit Channel → Integrations → Webhooks**. Salve sua URL como o Secret de Actions do repositório **DISCORD_RELEASE_WEBHOOK**. Não commite a URL. O workflow **Discord release announcement** publica releases publicados (incluindo pré-releases rotulados) com notas de release, link do GitHub, links para o APK não-root, o APK do instalador Root e o ZIP do módulo quando presentes, e o link opcional de suporte Ko-fi. Ele verifica o canal do webhook antes de enviar. Rascunhos não são anunciados. Releases criados com `GITHUB_TOKEN` não disparam outro workflow de evento de release. Sem o secret, o passo de anúncio registra um aviso e não envia nada. Para anunciar um release existente após a configuração, execute manualmente **Discord release announcement** com sua tag; execuções manuais e reexecuções podem publicar outro anúncio, então verifique o canal antes de tentar novamente. Isso publica uma mensagem de canal; não faz crosspost para seguidores do canal. Para mencionar um cargo de assinantes, defina a variável de Actions `DISCORD_RELEASE_ROLE_ID` com seu ID numérico (Discord Developer Mode → clique com o botão direito no cargo → Copy Role ID). Somente esse cargo pode ser mencionado; deixe a variável sem definir para enviar sem menção.

## Instalação e atualizações

Instale o APK único com o instalador de pacotes do Android ou use `adb install -r PGS.apk` a partir de um computador. Nunca desinstale um build PGS funcional apenas para contornar um erro de assinatura; use um build assinado com sua chave existente. Um jogo da loja oficial não pode ser substituído no lugar por um build assinado de forma diferente. Dados locais do aplicativo podem ser perdidos se você optar por desinstalá-lo. O SDK mínimo é Android 9 (API 28), mas os hooks nativos de gameplay só são suportados no build ARM64 fixado do jogo. Nenhuma compatibilidade com emulador, versão futura ou todos os aparelhos é implícita.

## Retenção e insumo hospedado

O `cleanup.ps1` remove arquivos APK gerados obsoletos reconhecidos após o empacotamento e preserva registros de diagnóstico, chaves, insumos e dependências de runtime. Copie `build-retention.example.json` para o `build-retention.json` ignorado em um novo checkout; o empacotamento também o inicializa se ausente e fixa a primeira candidata concluída (não um rollback testado). Fixe builds implantados e um rollback testado antes de substituí-los. Nunca commite histórico de retenção específico de aparelho. O workflow permanente procura nos releases não publicados o SHA-256 exato do insumo carregado, conforme fixado pelo perfil do jogo, e pode usar o fallback `PGS_INPUT_URL` explicitamente configurado; ele rejeita múltiplos assets de rascunho correspondentes e verifica os bytes baixados por `tools/private_input.py` e checksum. Mantenha o pacote original do jogo no rascunho não publicado `build-inputs`; não o publique nem o transfira para outro repositório. Para uma atualização do jogo, verifique o novo pacote original e atualize o perfil do jogo e as bindings de compatibilidade juntos, antes de autorizar uma candidata. Nunca exponha chaves de assinatura ou arquivos de insumo privados no CI de código ou em assets de release.

## Atualizações da versão do jogo

Veja a seção 07 (Jogo-base) e `docs/GAME_UPDATES.md`: perfil de versão, verificações de binding geradas e fluxo de comparação de assinaturas antiga/nova.

## Conflitos resolvidos e em aberto

- **Resolvido (fusão):** as três versões de BUILDING divergiam — `docs/BUILDING.md` (completo, sem tabela baseline) vs. `docs/en/BUILDING.md` e `docs/pt-BR/BUILDING.md` (curtos, com tabela baseline). Esta seção funde as duas: o conteúdo completo de `docs/BUILDING.md` mais a tabela baseline dos guias curtos.
- **Resolvido (fusão):** os guias curtos traziam valores hardcoded (versão, certificado, hashes). A tabela agora usa placeholders resolvidos na geração, conforme a regra de fonte única de versão do Manual (§0).
- **Em aberto:** a distinção entre o `versionCode` do jogo original e o `versionCode` do PGS precisa de atenção na leitura: o insumo do jogo tem seu próprio código de versão, diferente do `2026111626` do PGS. Não confunda os dois.

---

# 07 — Jogo-base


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

---

# 08 — Funcionalidades


## Regra desta seção (fase 1)

Esta seção é **somente um índice com resumo de 1–2 linhas por guia**. Os guias completos vivem no site, em `website/src/featureGuides.js` (EN) e `featureGuides.pt-BR.a–d.js` (PT-BR), e **não foram copiados** para cá: copiar à mão criaria uma segunda cópia que voltaria a divergir. A fonte canônica continua sendo `featureGuides*.js`. A geração de arquivos `.md` a partir dos guias fica para a **fase 2** (gerador a partir do código do site).

Os guias são abertos no site por `?guide=<id>` (ex.: `lucianotoscano.github.io/PGS/?guide=cooldown`). O índice do wiki (`docs/PGS_WIKI_INDEX.md`) também aponta para eles por URL.

## Índice dos guias

| Guia (`id`) | Resumo |
|---|---|
| `location-joystick` | Joystick relativo à câmera, teleporte e caminhada ociosa; toque no mapa do jogo anda, teleporta ou faz os dois com toque duplo. |
| `world-map` | Mapa-múndi no app: viewport, gestos, busca de lugares, camadas próximas e seleção de destinos. |
| `hotspots-favorites` | 15 hotspots curados (14 + Ronton, Kiritimati, v0.3.13) e lugares favoritos, cada teleporte com estimativa de cooldown antes. |
| `autowalk-gpx` | Autowalk por rotas GPX salvas: planejamento, execução e armazenamento de rotas. |
| `in-game-routes` | Rotas no jogo: descoberta, execução limitada e recompensas; separado de GPX e de Autowalk de PokéStops. |
| `mateo-gift-exchange` | Troca de presentes com o Mateo em Rotas, nas configurações de Go Plus, Stops e Itens. |
| `cooldown` | Overlay e histórico de cooldown: estimativa local, não garantia; registro do tempo desde a última ação. |
| `catching` | Captura: Quick Catch, avaliação de arremesso (Nice/Great/Excellent), Always Curveball, Always Hit e bônus experimental de AR+. |
| `auto-throw` | Arremesso automático e Catch on Map: arremessa por você, com ordem de prioridade de até três berries. |
| `transfer-rules` | Transferência de novas capturas abaixo de 90% IV, com regras de sempre manter (shiny, lendário, evento, fantasia, fundo, XXS, XXL, 0% IV) e Keep for PvP por ranking de liga. |
| `virtual-go-plus` | Virtual Go Plus: captura Pokémon selvagens próximos só com bolas vermelhas e gira PokéStops; começa desligado e para quando o app vai para segundo plano. |
| `vgp-plus` | VGP+: regras de bola, berry, arremesso, doce e bola automática, captura Pokémon de incenso e pode girar discos de ginásios próximos. |
| `gym-slotter` | Gym Slotter e Berry Feeder: ocupa vagas de ginásio e alimenta berries nos ginásios. |
| `buddy-emotion` | Buddy Emotion Engine: constrói o humor do companheiro com snapshots, carinho e alimentação de berries com reserva. |
| `daily-incense-session` | Sessão diária de incenso: caminhada iniciada manualmente de até 15 minutos, com detecção de pássaro galariano que para a caminhada e o VGP e alerta para captura manual. |
| `remote-gym-feeding` | Alimentação remota de ginásios: um lote para os ginásios defendidos, usando Nanab, Razz e Pinap opcional acima das reservas. |
| `gift-batch` | Lote de presentes: envia e abre presentes com contagens confirmadas de enviados/abertos e botão de parada. |
| `batch-evolution` | Evolução em massa: prévia de um lote marcado e evolução de cada Pokémon elegível uma vez, sem a cutscene; sem Lucky Egg automático. |
| `shundo-sniper` | Shundo Sniper (experimental): teleporta para Pokémon 100% IV e verifica cada um por shiny, segurando um shiny até o fim do cooldown. |
| `go-wild-safari` | Go Wild (novembro de 2026): preferências de Safari Ball, desligadas por padrão, para Pokémon Mighty no VGP+ e na bola automática. |
| `event-boxes` | Abertura de caixas de evento: o abridor de caixas do Halloween 2026 permanece listado para quando suas caixas estiverem no mapa. |
| `inventory-cleanup` | Limpeza de inventário: limites configurados de itens e pausa de requisições de item com falha. |
| `friend-gifts` | Presentes de amigos: abre e envia presentes, com stickers opcionais, e inicia o envio/abertura de presentes. |
| `egg-incubation` | Incubação de ovos: auto-incubação somente com a incubadora ilimitada, por menor ou maior distância. |
| `battles` | Batalhas: Team Rocket, ginásios, raids e Dynamax, cada um com suas opções de ataque. |
| `auto-raid` | Auto-Raid: encontra a raid correspondente mais próxima já carregada pelo jogo, viaja até ela, espera jogadores suficientes, batalha e tenta a captura bônus; nunca usa Remote Raid Pass. |
| `smart-battling` | Smart Battling: preenche o time com counters e troca durante batalhas de ginásio e Rocket. |
| `smart-healing` | Smart Healing: usa a mistura de poções e revives que menos desperdiça. |
| `skip-cutscenes` | Pular cutscenes: Quick Catch e evolução em massa dispensam as telas pós-captura e a cutscene de evolução. |
| `battery-local-time` | Bateria e hora local: exibição da hora local e do contador de encontros nas configurações de Localização e Mapa. |
| `research` | Pesquisa de campo: auto-claim de pesquisas concluídas, exclusão das tarefas marcadas e captura de encontros de pesquisa aguardando, sem a tela de encontro. |
| `hide-overlay` | Ocultar overlay: esconde o painel do PGS na tela do jogo. |
| `livepokemap-feeds` | Feeds do LivePokeMap: avistamentos remotos a partir de assinatura própria separada, ou PoGoCoordinates. |
| `settings-search` | Busca de configurações: digite em Search settings no topo das Configurações para ir direto a qualquer configuração. |
| `settings-backup` | Backup de configurações: exportação/importação de `PGS-settings.json` na pasta de arquivos externos do jogo; copie o arquivo para outro lugar antes de desinstalar. |
| `pgs-root` | PGS Root: instalador e módulo Zygisk para o jogo oficial — ver seção 09. **Não lançado** (ver seção 09). |
| `accounts` | Contas: troca de conta com namespaces isolados por perfil, reinício do processo e verificação de identidade — ver seção 05. |

## Cobertura e lacunas

- Total indexado: **37 guias**. A contagem do inventário (~30 guias) era uma estimativa anterior; os 37 `ids` acima são a lista da fase 1.
- Nem toda funcionalidade tem guia: o Shiny Scanner (experimental, verificação de shinies em 80 m sem capturar) e o Spawn Booster (experimental, 80 m) são descritos no conteúdo do site (`content.en.js`), mas não têm `id` próprio nesta lista. Se ganharem guia no site, entram aqui na revisão seguinte.
- Divergências de conteúdo entre o guia do site e o comportamento real (por exemplo, o guia `pgs-root` dizer "não lançado" enquanto o FAQ do site cita ativos Root na v0.0.19) são registradas na seção correspondente (09), não resolvidas por esta seção.

### Modo de bolso e menu rápido

Com o modo de bolso ligado, cobrir o sensor por meio segundo abre uma janela preta em tela cheia. Toque nela ou descubra o sensor para voltar. Um toque mantém a tela disponível até o sensor ser descoberto. O brilho e as barras da janela do jogo são preservados. O teste de uso em aparelho está pendente.

O menu rápido já oferece **Enviar e abrir presentes** e **Capturar somente shinies**. Cada entrada pode ser ocultada e reordenada nas configurações. O treino do líder consulta o resultado no máximo uma vez por segundo.

### Frutas, favoritos e tarefas diárias

Em VGP+, escolha até três frutas padrão em ordem de preferência. A primeira em estoque é usada. A regra Premium usa Fruta Frambo Dourada e a regra Candy usa Fruta Caxí. Os favoritos acompanham a conta principal enquanto as configurações globais estão ligadas. Ao desligá-las, cada perfil volta à sua lista.

A Rota Diária espera o mapa por até cinco minutos. Com o mapa visível, procura a rota por até 30 segundos. O treino aguarda até 45 segundos após a última tentativa de iniciar a batalha. Os limites de presentes aparecem no estado da operação. A homologação em aparelho e a execução completa na localização real estão pendentes.

---

# 09 — Root e Zygisk


## Estado: PGS Root não está lançado

**O PGS Root não está lançado.** O guia do site o classifica como "PGS Root (not released)" e o README do instalador (`pgs/root-installer/README.md`) abre com "módulo Root ainda não lançado" e descreve o diretório como código histórico do instalador experimental. Não trate o instalador Root nem o módulo como release pública, e não afirme lançamento.

> **Divergência em aberto (não resolvida nesta seção):** `docs/ROOTED.md` afirma que a v0.0.6 publica `PGS-Root.apk`, `PGS-Root-module.zip` e `root-build-info.json`, e o FAQ do site afirma que a v0.0.19 inclui os ativos Root com recibo e checksums. Essas afirmações conflitam com o "não lançado" do README do instalador e do guia do site. Até decisão do responsável, vale o estado **não lançado**.

O restante desta seção descreve o produto Root **como documentado nas fontes**, não como disponibilidade.

## O que é o PGS Root

O PGS Root é um instalador separado (`dev.pgs.root`) para o aplicativo oficial do Pokémon GO, assinado pela Niantic. Ele carrega um módulo Zygisk e o instala por meio de Magisk 27+, KernelSU ou APatch. KernelSU e APatch também precisam de um provedor Zygisk. O `PGS.apk` corrigido (patched) continua sendo o build não-root. Os builds com e sem root são mantidos juntos na main e produzidos pelo workflow autorizado de candidatas PGS AUTO BUILD. O suporte com root continua **experimental**: a instalação de hooks nativos ainda pode falhar em alguns aparelhos Samsung. Instalar o módulo não modifica o APK do jogo nem seu certificado de assinatura.

Se o overlay funcionar mas os recursos nativos continuarem indisponíveis, verifique `native-bootstrap-pending` e `native-runtime-health` no Run log. O loader tenta bibliotecas de sistema já carregadas quando o símbolo padrão do loader Android não está disponível; ele nunca carrega um segundo runtime do jogo. Um motivo de símbolo indisponível ou namespace-open-null precisa de um log específico do aparelho. Se o bootstrap tiver sucesso mas o `native-runtime-start` relatar `scheduler-install` / `invoke-hook` com `invokeRc=-1`, o gameplay nativo não iniciou; o Re-check no instalador só lê o status e não tenta esses hooks novamente. Se o Shundo Sniper relatar espera de conta, abra Switch account para detalhes; uma restauração de conta inacabada mantém a automação pausada até o jogo reiniciar e verificar a conta.

## Instalação

1. Instale o `PGS-Root.apk` e abra-o.
2. Verifique o status e conceda acesso root ao instalador no seu gerenciador de root.
3. Confirme que a versão oficial do jogo corresponde à versão exibida pelo instalador.
4. Toque em Install, revise o resultado e reinicie quando solicitado.
5. Abra o Pokémon GO. O painel PGS aparece quando o módulo inicia com sucesso.

Para desligar, desative o módulo `pgs` no seu gerenciador de root e reinicie. Desinstalar somente o APK do instalador **não** desinstala o módulo. Para instalação manual, instale o `PGS-Root-module.zip` pelo instalador de módulos do seu gerenciador de root e reinicie. Use a versão oficial do jogo suportada por aquele release. Você também pode instalar o `PGS-Root.apk` para verificações de status e reinícios automáticos de troca de conta; não é preciso instalar o módulo novamente pelo APK. Sem o APK do instalador, as trocas de conta exigem fechar e reabrir o jogo manualmente. O `PGS.apk` é o jogo corrigido não-root separado, não o APK companheiro Root. O runtime exige a versão exata do jogo empacotada e o certificado oficial de assinatura. Um jogo mais recente não é aceito automaticamente só porque os nomes das pontes Java continuam iguais: o gameplay nativo também depende do build do jogo suportado. Status de root e configuração do Zygisk, por si só, não provam que a injeção teve sucesso; o Run log no jogo registra a inicialização.

## O que o instalador faz

- Mostra o status do aparelho com honestidade: acesso root, gerenciador de root (Magisk 27+, KernelSU, APatch), provedor Zygisk, o módulo PGS instalado e a instalação oficial do Pokémon GO (versão + assinatura).
- Instala o módulo embutido com um toque explícito em **Install**, pelo gerenciador detectado: Magisk `magisk --install-module <zip>`; KernelSU `<ksud|/system/xbin/dusk|/data/adb/ksud> module install <zip>`; APatch `<apd> module install <zip>`.
- Exibe a saída completa do comando em um log na tela e relata erros claros. Oferece **PGS: On / Off** e um botão **Reboot** sempre disponível. Mudanças pendentes de módulo mostram **Reboot to activate**, inclusive após reabrir o instalador. Nada reinicia automaticamente. Todo o trabalho root roda fora da thread principal, com espera limitada de processo; um comando de gerenciador de root com timeout pode continuar em segundo plano; a detecção é somente leitura.

## PGS: On / Off

Um módulo construído com o interruptor de lançamento carrega um marcador vazio de capacidade `pgs/toggle-v1`; o instalador usa esse marcador para distinguir um módulo com suporte a toggle de um módulo mais antigo. Uma vez instalado esse módulo, o PGS pode ser ligado e desligado **sem reinstalar nem desativar o módulo** no gerenciador de root:

- **Off** é um interruptor *suave*: o instalador cria um flag vazio `pgs/injection-off` no módulo ativo. Na próxima inicialização a frio do jogo, o loader Zygisk vê o flag e recusa injetar, enquanto o módulo continua habilitado. **On** remove o flag, e o próximo lançamento injeta novamente.
- Como o flag é lido uma vez por início de processo, a mudança só vale no próximo lançamento do jogo. O instalador, portanto, **força a parada do jogo** ao mudar o interruptor; **nenhum reboot** é necessário para ligar ou desligar o PGS. (Um reboot único ainda é necessário na primeira instalação ou atualização do loader, como em qualquer módulo Zygisk.) **Reboot** é sempre oferecido quando há acesso root — primeira instalação, atualização de loader ou habilitação do Zygisk. Enquanto um módulo recém-instalado ou atualizado está preparado mas ainda não ativo, o status mostra um rótulo de ativação pendente até um reboot.

O módulo nunca é entregue no estado Off — uma instalação nova usa On por padrão. Ao **atualizar** um módulo que está Off, o `customize.sh` do módulo carrega a escolha Off do módulo ativo para a atualização; se não puder preservar essa escolha, ele **aborta a instalação** em vez de ligar o PGS de volta em silêncio. Isso vale tanto para atualizações instaladas direto pelo gerenciador de root quanto para as instaladas por este APK. Diretórios de preparação são apagados e reextraídos pelo gerenciador antes de o `customize.sh` rodar, então o módulo ativo é a única fonte de verdade do interruptor.

## Build

Use o SDK, o JDK, os NDKs fixados e o ambiente de assinatura descritos na seção 06 (Build). Na raiz do repositório: `py -3.12 -B pgs/rooted.py pgs/input/game.apkm --download --output dist/release`. O `--skip-build` reutiliza o DEX existente somente após validar seus fingerprints de origem. O `--module-only` produz o ZIP do módulo para desenvolvimento sem o instalador. O APK/APKM de origem deve ter o certificado confiável do jogo; a validação de pontes roda antes do empacotamento.

Cada execução vive em `pgs/build/rooted/<run>/` e registra módulo, payload, DEX, hashes do instalador, versão do jogo suportada e arquiteturas no `report.json`. A saída de release contém `PGS-Root.apk`, `PGS-Root-module.zip`, `root-build-info.json` e entradas de checksum para ambos os downloads Root no `SHA256SUMS.txt`. O PGS AUTO BUILD verifica ambas as variantes e pode reter arquivos de candidatas autorizadas em um rascunho privado. A publicação continua sendo um passo autorizado separadamente. O `cleanup.ps1 -RootedOnly` mostra uma prévia da limpeza com root; adicione `-Apply` para executar. O empacotamento invoca essa limpeza após concluir seu relatório. Arquivos copiados `input-*.apk` são descartáveis após a verificação de um módulo completo. As três pastas de execução mais recentes e as entradas `pinnedRootedRuns` no `build-retention.json` local protegem as saídas de módulo/instalador. Mantenha fixados a candidata implantada e um rollback testado. A limpeza preserva relatórios, insumos originais, código e chaves, e grava um recibo em `build/cleanup/`.

O `rooted_installer.py` expõe `build_installer(module_zip, target, version, folder) -> Path` (APK do instalador assinado), usando o tooling offline de SDK/JDK do projeto e a mesma chave do APK corrigido; `rooted.package()` constrói esse instalador após montar o módulo e registra ambos os hashes em seu relatório. Para um build standalone a partir de uma execução existente: `py -3.12 -X utf8 pgs/rooted_installer.py pgs/build/rooted/<run>/report.json`. O `InstallerConfig.java` é **gerado por build** por `rooted_installer.build_installer` (alvo do jogo, versão do PGS, nome do asset do módulo e o digest do certificado Niantic confiável reutilizado de `nonroot.NIANTIC_CERT_SHA256`) e não é versionado, da mesma forma que o `build.py` gera o `BuildVersion.java`.

## Inicialização e binding nativo

O loader Zygisk seleciona somente o processo principal do jogo, lê o DEX e o payload antes da especialização e então inicia o runtime Java como UID do jogo. O runtime verifica o alvo do jogo, instala as pontes Java e chama a inicialização compartilhada do PGS. Uma instalação parcial de pontes permanece inativa e encaminha as chamadas originais. No MuMu, os hooks ART usam a ABI x86_64 real do processo, determinada a partir de `/proc/self/exe`. O gameplay usa o núcleo ARM64 traduzido. O carregamento nativo com root aguarda a mensagem de renderização do Unity para que o jogo estabeleça primeiro seu namespace de biblioteca traduzida.

O bootstrap nativo primeiro mantém sua busca existente por `dlopen(..., RTLD_NOLOAD)`. Se a separação de namespace do Android impedir essa busca, ele descobre uma imagem carregada exata e única e usa o loader do Android com o namespace dessa imagem. Ele mantém o `RTLD_NOLOAD`, nunca carrega à força outro runtime IL2CPP e deixa loaders não suportados indisponíveis. O mecanismo segue a seleção de namespace por endereço do chamador no dynamic linker do Android e no libdl. A inicialização nativa é confirmada por `native-bootstrap-ready` seguido de `native-scheduler-ready`. Esses marcadores estabelecem o binding e a inicialização do scheduler; o comportamento dos recursos ainda exige verificações de gameplay. Mudanças compartilhadas também exigem uma verificação de regressão de aparelho com APK corrigido antes de um release público. As verificações nativas standalone podem ser reproduzidas contra um núcleo revisado com `py -3.12 -B pgs/native_harness.py runtime_bootstrap runtime_bootstrap_namespace --serial DEVICE_SERIAL --adb PATH_TO_ADB`; esses harnesses não operam o jogo e seus recibos registram o hash real da biblioteca e a saída do teste.

### Encadeamento de hooks ARM64

O payload do loader Root não lançado corrige um crash de inicialização observado com o Vector em um OnePlus 15 com Android 17. O motor ART privado do PGS pode instalar um salto de 12 bytes (ADRP/ADD/BR) antes de o Vector instalar seu salto de 16 bytes (LDR/BR/endereço) na mesma função. Um backup que retorna à função original no byte 12 executaria então o literal de endereço do Vector. O build ART agora reloca pelo menos 16 bytes em ARM64, de modo que esse backup retome além do patch posterior. As fontes fixadas de fornecedor e o motor de hooks de gameplay não mudam. Isso corrige a sequência de sobrescrita observada; não estabelece compatibilidade com todo motor de hooks, largura de patch, ordem de módulos ou aparelho.

Após compilar o ART com o `art_build.py`, habilite a regressão standalone no diretório CMake ARM64 gerado (`cmake -S pgs/art -B pgs/build/art/RUN/arm64-v8a/cmake -DPGS_ART_CHAIN_TEST=ON`, compile o alvo `pgs_art_chain_test`, envie-o para `/data/local/tmp/` e execute-o; substitua `RUN` pelo diretório do build concluído). A fixture instala o hook Dobby ART de produção em sua própria função e então substitui essa entrada por um salto absoluto de 16 bytes que encadeia pelo primeiro hook. Ela verifica o backup original e ambas as substituições. Roda em um processo separado, não precisa de root e é excluída do payload. Desabilitar somente a correção de relocação em um build de controle separado reproduz SIGILL no telefone testado. Ambas as ABIs ART compilam; a validação de inicialização live cobre a configuração ARM64 do OnePlus, não o MuMu nem o gameplay não-root.

## UI Root

O Run log abre dentro do jogo e salva o segmento atual do log na pasta de arquivos externos do jogo. **Save log + settings (.zip)** inclui esse log e um snapshot `settings.json` de uma linha com as preferências de recursos; a exportação em texto simples também está disponível. O snapshot de configurações exclui tokens de login, dados de conta e locais salvos. Os logs incluem motivos de falha de hook, prontidão de conta e VGP+, saúde da execução nativa, detalhes do telefone e indicadores passivos de root. Root oculto pode não ser detectado; a sessão também identifica o runtime com root explicitamente.

O backup de configurações também usa a pasta de arquivos externos, em `PGS-settings.json`; copie o arquivo para outro lugar antes de desinstalar o jogo. A importação lê o mesmo caminho e pergunta antes de substituir as configurações. Trocas de conta são enfileiradas de forma durável e aplicadas antes de o Unity iniciar no próximo processo. O instalador fornece um helper de reinício em primeiro plano para reabrir o jogo após a saída do processo antigo. Instalações somente de módulo, sem o instalador, exigem fechar e reabrir o jogo manualmente. O helper aceita somente requisições cujo package chamador é o jogo oficial e não realiza operações de root ou de dados de conta. O APK oficial do jogo não precisa de activities do PGS adicionadas ao seu manifesto. A API Zygisk fixada é a v5, cuja tabela de compatibilidade upstream exige Magisk 27 ou mais recente. Versões mais antigas do Magisk são rejeitadas pelo instalador. KernelSU/APatch exigem um provedor compatível com a API v5.

## Limitações

- O root continua experimental; a instalação de hooks nativos ainda pode falhar em alguns aparelhos Samsung.
- **O status do Zygisk é melhor esforço.** Para Magisk, ele lê `magisk --sqlite`; para KernelSU/APatch, procura o módulo provedor `zygisksu`/`rezygisk`. Quando nenhum pode ser lido, ele relata "Unknown" em vez de adivinhar. O Zygisk desligado não é bloqueado na instalação — o módulo instala, mas o PGS não carrega até o Zygisk estar ativo.
- **A instalação é bloqueada somente por root + um gerenciador suportado.** Uma versão de jogo incompatível, uma assinatura de jogo não confiável ou um jogo ausente são relatados como avisos, não bloqueios: o portão de versão/assinatura é aplicado em runtime pelo `RootedRuntime`, e o módulo pode ser instalado antes do jogo.
- O build e a instalação/reboot do instalador foram exercitados na instância 1 do MuMu com KernelSU e Zygisk Next; On/Off, bloqueio de módulo antigo, reboot pendente após reabrir o instalador e Off sobrevivendo a atualização/reboot foram exercitados na instância 2 do MuMu com root, com KernelSU e Zygisk Next. A instalação em aparelho com Magisk/APatch e telefones físicos com root permanecem não verificados. Veja o recibo interno para hashes de candidatas e evidências de gameplay.

---

# 10 — Idiomas e traduções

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

---

# 11 — Upstream (jpitty03/PGRazor): política de integração


## Princípios

1. **Paridade antes de portar.** Nenhuma versão upstream é integrada às
   cegas: o delta é revisado commit a commit, comparado com a base PGS e
   adaptado à estrutura migrada do projeto.
2. **Preservar a identidade PGS.** Pacote Android (`com.nianticlabs.pokemongo`),
   certificado permanente, origem do atualizador, nomes de artefatos, espaços
   de configurações e dados de conta não mudam por causa de um port.
3. **Nada é publicado pelo port.** Toda integração é candidata de origem
   (source) até passar por CI, revisão, build assinado e aceite em aparelho.
   Nenhum documento de integração afirma homologação em dispositivo.
4. **Monitoramento é só leitura.** O workflow `PGS AUTO SYNC` consulta
   apenas a referência pública `refs/heads/main` do repositório de origem
   registrado em `NOTICE`, sem baixar ou executar código ou APKs, sem
   escrever no repositório e sem mesclar alterações. Quando o SHA muda, o
   resultado é `review_required`: revisão humana em branch independente.
5. **O que não se importa, registra-se.** Funcionalidades recusadas ou
   adiadas ficam documentadas com o motivo (ver "Não importado" abaixo),
   para que uma futura integração comece do ponto certo.

## Regras de mapeamento de origem

Use a estrutura de diretórios existente do PGS, pacote Java `dev.pgs`,
bibliotecas nativas `libpgs-core.so` e `libpgs-art.so`, prefixo de assets
`assets/pgs`, funções nativas `pgs_*` e constantes `PGS_*`. Alguns tipos já
migrados têm grafia exata (por exemplo, `PGS_MetaApi`,
`PGSRuntimeTransportSample`): use as declarações reais, não uma substituição
global às cegas. Preserve arquivos sem identidade obsoleta nos nomes,
proveniência externa, avisos de copyright, pacote Android, certificado
permanente, configurações de build e atualizador, dados de conta e o feed
público Hundo.

## Estado por versão upstream

| Versão upstream | Estado em 2026-12-06 |
| --- | --- |
| v0.3.9 | **Integrada.** PR #95, merge na main em `82d94836…`; localização PR #97. Delta de 12 commits, 100 caminhos alterados. Publicada na PGS v0.0.7 (build assinado 46454169215). |
| v0.3.10 | **Integrada como candidata, com recusa explícita.** Documento `docs/PGS_UPSTREAM_V0310.md` (tag `dbb0be05…`, 2026-12-01). Egg Preview, Vivillon postcards, autowalk/notificação e updater portados; **LiveShare e seus produtores nativos de registro de captura não foram importados** (ver abaixo). |
| v0.3.11 | **Integrada.** Central #529 / PR #144. Delta de 15 commits (tag `a50ce945…`), base main `501bb8fe…`. EZ Button Dailies, fundos de captura, quick controls, reorder de menu, mapa GPX, clipboard teleport, hora local de favoritos, regras premium independentes, correções Rocket e atualizações Root. 52 mensagens adicionais nos 11 catálogos. Publicada na PGS v0.0.19. |
| v0.3.12 / v0.3.13 | **Integração em lotes, ~70%.** 7 lotes (Central R1247): lotes 1–5 mesclados (#233, #234, #235, #238, #239, CI 5/5); lote 6 (#240, exportação in-app) em draft, em revalidação (CI 4/5); lote 7 (#242, Mateo/rotas) em draft (CI 5/5 no head atual). |
| v0.3.14 | **0% integrada.** Lançada em 2026-12-06 às 05:41 UTC. Nenhum lote de port iniciado. |
| v0.2.0–v0.2.5 | **Eixo histórico, não releases PGS.** Notas preservadas em `docs/releases/v0.2.x.md` com aviso de que não são releases PGS (ver Apêndice A). |

## Lote 0 — base do jogo 0.441.0 (bloqueado)

O upstream v0.3.13 já atualizou para o jogo 0.441.0 (commit `ef0bc217`),
que muda bindings (Unity player W→X, 6º argumento de
`InventoryGuiContext`, offsets de presente/Pokébola, diálogo de pedido de
amizade do Auto-Raid). O PGS tem **0 ocorrências** de `0.441.0` no código;
a base suportada continua sendo o jogo **0.439.0**.

O Lote 0 (atualizar a base do jogo para 0.441.0 antes dos lotes 8–10) foi
autorizado pelo responsável em 2026-12-06, mas a execução está
**bloqueada no passo 1: não há input autorizado de 0.441.0 disponível em
nenhuma fonte acessível** (build-inputs de draft não listáveis, nenhum input
local, nenhum asset público). A preparação está completa em
`~/workspace/pgs-pgrazor-lotes/lote-0-4410/` (PORT-PLAN,
CANDIDATE-PROFILE-NOTES, DRAFT-PR, EXECUTION-STATUS). A triagem mediu
**588 bindings** que mudam de 0.439.0 para 0.441.0, e o `quest_card_cpp`
do PGS não tem equivalente upstream. Nenhuma compatibilidade com 0.441.0
é afirmada até que o Lote 0 seja executado e validado.

## Lotes planejados

| Lote | Escopo | Estado |
| --- | --- | --- |
| 0 | Base do jogo 0.441.0 | Autorizado; bloqueado aguardando input autorizado |
| 8 | Restante da v0.3.12 | Planejado, após o Lote 0 |
| 9 | Restante da v0.3.13 | Planejado, após o Lote 8 |
| 10 | v0.3.14 | Planejado, após o Lote 9 |
| 11 | Fechamento (revisão final, documentação, limpeza) | Planejado |

Próxima fila após os lotes (Central): #575 Nearby, #578 performance,
#320 jogo 0.441.0 e #576 contas — ordem a confirmar pelo responsável.

## Não importado (decisões registradas)

- **LiveShare upstream (v0.3.10):** não importado. O upstream usa o padrão
  habilitado e envia posição/atividade/capturas/apelido para
  `live.faustusfoundry.com` após um aviso; o protocolo do servidor está em
  repositório privado upstream. Uma revisão separada exigiria opt-in explícito
  (padrão desligado), propriedade/destino verificados, escopo, minimização de
  dados, retenção limitada, exclusão/revogação, comportamento offline/falha
  e nenhuma transferência de localização real, ID de conta ou token. O PGS
  construiu, em vez disso, seu próprio backend LiveShare privado (ver
  Apêndice D). Não ligar compartilhamento silenciosamente nem afirmar
  compatibilidade com base no título da release.
- **PR #12 upstream (pacote de 70 arquivos):** somente a camada visual de
  IVs foi portada; o restante exige revisão própria. Não importar
  integralmente (ver Apêndice B).
- **PR #2 upstream:** fechado sem merge; pacote antigo e amplo. Não
  reaplicado (ver Apêndice B).

## Gates de integração

Antes de qualquer merge: todos os checks de origem, modelo nativo host e
sintaxe de folhas, fixtures de presente/lote/transporte, compilação Android
e inventário de branding/referências. Verificar que não há branding legado
indesejado nem endpoint de rede novo. A validação em aparelho (login,
funcionalidades individuais, Root) é um gate separado e não é substituída
por CI. Não marcar "Validar" antes da entrega assinada real e dos gates
aplicáveis.

---

# 12 — Riscos, segurança e legal


> Secção nova. Não existe fonte a fundir: nenhum documento do repositório
> trata de riscos, segurança ou reporte de vulnerabilidades (confirmado no
> inventário de 2026-12-06). O conteúdo abaixo é factual e cauteloso; não
> afirma garantias que não existem.

## Riscos de uso

### Banimento da conta do jogo

O PGS modifica o comportamento do jogo (teleporte, captura automática,
spoofing de localização). O uso pode levar a aviso, suspensão ou banimento
da conta do Pokémon GO, por decisão da Niantic. O próprio changelog
upstream registra, sobre o Shundo Sniper: o teleporte constante "aumenta o
risco de um aviso ou banimento na conta, então use uma conta alternativa"
(tradução livre do aviso original em inglês).

Não há garantia de segurança da conta, nem forma de o projeto garantir que
uma conta não será punida. Quem usa o PGS assume esse risco. Recomendações
de prudência que constam do projeto: não usar a conta principal para
funções de teleporte constante e não afirmar, em nenhum canal, que o uso é
"seguro" ou "indetectável".

### Takedown e redistribuição do APK modificado

O PGS é distribuído como um APK modificado do Pokémon GO, com o pacote
`com.nianticlabs.pokemongo`. O código, a arte, os nomes e os assets do jogo
pertencem aos seus respectivos detentores de direitos (Niantic / The
Pokémon Company). A licença MIT do PGS cobre **apenas o código original
do PGS** — não o jogo, não os seus assets e não os componentes de terceiros
listados em `THIRD_PARTY.md`.

Consequências práticas:

- O projeto pode receber pedidos de remoção (takedown) do jogo, de assets
  ou de marcas; não há garantia de disponibilidade contínua das releases.
- Não redistribua o APK modificado por canais próprios nem o apresente
  como produto oficial. Os únicos downloads oficiais são as releases do
  repositório `LucianoToscano/PGS` (ver secção de instalação do manual).
- Não modifique o pacote, o certificado de assinatura nem a origem do
  atualizador: são a identidade que distingue o APK PGS de outros builds.

## Reporte privado de vulnerabilidades

**Não existe `SECURITY.md` no repositório** (confirmado em 2026-12-06).
Um `SECURITY.md` foi **preparado** no P0, em
`~/workspace/pgs-p0/03-governanca/SECURITY.md`, e ainda **não foi publicado**
no repo. Até ser publicado, valem as regras que ele propõe:

1. **GitHub Security Advisory (preferencial):**
   `https://github.com/LucianoToscano/PGS/security/advisories/new` — o
   reporte fica visível apenas para os mantenedores até a correção.
2. **Discord do PGS:** `https://discord.gg/SdwU4VnfW` — mensagem privada
   a um mantenedor, sem detalhes técnicos no canal público.

**Não abra issue pública, PR, nem publique detalhes da vulnerabilidade.**

> **Não existe e-mail de segurança publicado.** Até o responsável definir
> um endereço oficial, use apenas os canais acima. Não invente nem use
> endereços de terceiros.

### O que incluir no reporte

- Descrição do problema e o que um atacante poderia conseguir;
- Versão do PGS afetada (ex.: v0.0.19) e versão do jogo, se relevante;
- Passos mínimos para reproduzir, sem expor dados de terceiros;
- Impacto estimado e, se houver, sugestão de correção.

### O que acontece depois

Os mantenedores confirmam o recebimento, avaliam o impacto e preparam a
correção em privado. A divulgação pública (se houver) só ocorre depois que
a correção estiver disponível, com crédito ao autor do reporte, se ele
quiser.

### Escopo

A política cobre o código e os workflows do repositório (app Android,
ferramentas em `pgs/` e `tools/`, website em `website/` e workflows em
`.github/workflows/`). Não cobre contas de terceiros, servidores do jogo
nem serviços externos.

## O que NUNCA publicar

- Chaves de assinatura, segredos, credenciais ou tokens;
- Logs privados, dados de conta ou coordenadas (suas ou de terceiros);
- Prova de conceito, exploit ou detalhes técnicos de uma vulnerabilidade
  antes da correção;
- Dados pessoais de qualquer pessoa;
- APKs ou assets do jogo.

O construtor de artefatos de origem falha se arquivos gerados/privados
estiverem visíveis no Git. As regras de exclusão de `tools/source_bundle.py`
são preventivas e não substituem a revisão de conteúdo sensível antes de
commits.

## Licenças de terceiros

Ver `THIRD_PARTY.md` e `THIRD_PARTY_LICENSES.md`. Resumo dos componentes
com licenças próprias: Dobby (Apache-2.0), React/React DOM/Scheduler (MIT,
site), Frida Gadget 17.24.2 (baixado sob demanda, não commitado),
frida-java-bridge (LGPL-2.0 WITH WxWindows-exception-3.1), LSPlant e
DexBuilder (LGPL-3.0), parallel-hashmap (Apache-2.0), XZ Embedded (0BSD),
dexlib2 (BSD-3-Clause), Guava/failureaccess (Apache-2.0), JSR-305
(BSD-3-Clause), PvPoke (MIT), sprites de PokeAPI/sprites e ícones/nomes de
PokeMiners/pogo_assets (arte do jogo, fora da MIT do PGS). Mantenha a
proveniência e os avisos de licença intactos em qualquer contribuição.

## Homologação em aparelho (E5)

A homologação física (E5) está **pendente** e **não há matriz** recurso ×
testado em aparelho / só mock. Nenhuma secção deste manual afirma
homologação que não aconteceu. O estado "pendente" é registrado nas notas
de release (ex.: v0.0.19) e não deve ser lido como aprovação.

---

# 13 — Contribuir e governança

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

---

# 14 — Manutenção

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

---

# Apêndice A — Histórico de releases


## Como ler este apêndice

Há **três eixos de versão** misturados no repositório, e este apêndice os
separa explicitamente:

1. **PGS 0.0.x** — releases do PGS (esta tabela, primeira parte).
2. **Upstream 0.2.x** — notas do projeto de origem, preservadas em
   `docs/releases/v0.2.x.md`. **Não são releases PGS**; só o arquivo
   `v0.2.0.md` traz o aviso no topo. Estão listadas na segunda parte,
   marcadas como upstream.
3. **Jogo** — a versão do Pokémon GO suportada (0.439.0 na pública atual;
   0.441.0 em port no Lote 0, ver secção 11).

A versão **pública atual é a v0.0.19** (`pgs/VERSION` = 0.0.19). A versão
**interna é a v0.0.23** (branch `build/v0.0.23-vgp-catalog-validation`,
head `258ab2db`, 2026-12-04; candidato privado assinado, build
47322658044) — **não é uma release pública**: não há tag v0.0.20–v0.0.23
nem nota de release no `main`.

## Eixo PGS

| Versão | Estado | Detalhes verificados |
| --- | --- | --- |
| v0.0.1 | Publicada (base) | APK completo assinado usado como entrada da v0.0.2; Android code 2026111604 |
| v0.0.2 | Candidata — testes físicos pendentes | Identidade PGS nos controles Java; `versionCode=2026111605`; mesmo certificado; package `com.nianticlabs.pokemongo` |
| v0.0.3 | **Candidata planeada, nunca publicada** | Nota existe (`docs/releases/v0.0.3.md`): PR #52, código pedido 2026111606, sem APK gerado/publicado; validação 46047731065 parou por `PGS_INPUT_URL` vazio |
| v0.0.4 | **Sem nota — buraco conhecido** | Não existe `docs/releases/v0.0.4.md` em nenhuma pasta. Só restam os workflows arquivados `pgs-v0.0.4-candidate/release.yml`. O CHANGELOG salta de v0.0.5 para v0.0.2 sem explicar o buraco |
| v0.0.5 | Publicada — 2026-11-28 | APK assinado, `versionCode=2026111608`; feed Hundo configurado; login Google no build; instalação/abertura confirmadas pelo responsável; sign-in e update no app não verificados |
| v0.0.6 | Publicada — 2026-11-28 | APK assinado, `versionCode=2026111609`; Root installer e módulo; update no app da v0.0.5 confirmado; 9 follow-ups da primeira auditoria aceitos; 5 itens funcionais/Root sem logs detalhados separados |
| v0.0.7 | Publicada — 2026-11-30 | Upstream v0.3.9 integrado (PRs #95, #97, #98); `versionCode=2026111611`; jogo 0.439.0; 11 catálogos de 1.428 mensagens; aceite do atualizador confirmado por capturas do responsável; SHA-256 `551b02f3…` |
| v0.0.8 | Publicada | Nota existe em `docs/releases/v0.0.8.md`. O APK v0.0.8 assinado permanece intacto após a atualização de logo de 30/11/2026 |
| v0.0.9 | Publicada | Nota existe em `docs/releases/v0.0.9.md` |
| v0.0.10 | Publicada — 2026-12-01 | PR #116 integrada (main `e30d3dcc…`); build assinado completo; release 464279713; Android code 2026111617; LiveShare backend v1 em homologação restrita; E5 não realizado |
| v0.0.11 | Publicada | Nota existe em `docs/releases/v0.0.11.md` |
| v0.0.12 | Publicada | Nota existe em `docs/releases/v0.0.12.md` |
| v0.0.13 | Publicada | Nota existe em `docs/releases/v0.0.13.md` |
| v0.0.14 | Publicada | Nota existe em `docs/releases/v0.0.14.md` |
| v0.0.15 | Publicada | Nota existe em `docs/releases/v0.0.15.md` |
| v0.0.16 | Publicada | Nota existe em `docs/releases/v0.0.16.md` |
| v0.0.17 | Publicada | Nota existe em `docs/releases/v0.0.17.md` |
| v0.0.18 | Publicada | Nota existe em `docs/releases/v0.0.18.md`; release anterior à v0.0.19 (ID 464899560; SHA-256 `5c02fbb2…`) |
| v0.0.19 | **Pública atual** | Upstream v0.3.11 (EZ Dailies, VGP+, menu reordenável, GPX, clipboard, hora local); jogo 0.439.0; Android code 2026111626; fonte `ae238e04…`; APK 187.405.334 bytes, SHA-256 `d75f851d…`; aceite E5 pendente |
| v0.0.20 | **Candidata, não publicada** | Registrada em `docs/PGS_AUTO_BUILD.md`: código 2026111628 (depois 2026111629). Não há `docs/releases/v0.0.20.md` nem entrada no CHANGELOG |
| v0.0.21–v0.0.22 | Sem registro | Não há notas de release nem tags |
| v0.0.23 | **Interna, não pública** | Branch `build/v0.0.23-vgp-catalog-validation` (head `258ab2db`, 2026-12-04); candidato privado assinado (build 47322658044); `pgs/VERSION` na branch ainda é 0.0.19; único arquivo no main que a menciona é `build-request.json`. PR #241 propõe corrigir as referências para "interna v0.0.23 / pública v0.0.19" |

Notas:

- As notas v0.0.8–v0.0.18 existem em `docs/releases/` e em
  `docs/pt-BR/releases/`, mas o conteúdo detalhado de cada uma ainda não foi
  reconciliado nesta fusão — a divergência EN/PT-BR é conhecida (ex.: a
  v0.0.3 PT-BR tem 3.251 bytes contra 1.753 da EN; a v0.0.19 diverge em
  praticamente todas as linhas entre EN e PT-BR).
- `docs/en/releases/` só tem `v0.0.2.md` — pasta órfã; as demais notas EN
  vivem em `docs/releases/`, que é, na prática, a pasta canónica.
- O `README.md` ainda anuncia a v0.0.7 como "Latest public release" e o
  `CHANGELOG.md` ainda lista a v0.0.7 como última publicada — ambos
  desatualizados frente à v0.0.19 (ver inventário §3.1). A PR #241 tenta
  corrigir isso.
- O site contradiz-se internamente: `content.*.js` diz v0.0.19 e
  `uiText.js` diz v0.0.7.

## Eixo upstream (não são releases PGS)

| Versão | Conteúdo (resumo) |
| --- | --- |
| v0.2.0 | Research (auto-claim/delete), IVs na lista de armazenamento, Hide overlay, início de rota GPX, copiar coordenadas |
| v0.2.1 | Catch chance, Auto ball, VGP+ auto ball, exibição de IVs, PvP keep, feed PoGoCoordinates, capturas de incenso no VGP+ |
| v0.2.2 | Skip cutscenes, Smart healing, Shundo Sniper (experimental), renomeação de "Location & overlays" para "General Settings" |
| v0.2.3 | Economia de bateria, variedade de arremesso, lista catch-only do VGP+, tela escura do Shundo Sniper |
| v0.2.4 | Relógio local, "Battle until defeated", evoluir antes de transferir, Smart battling; jogo 0.435.2 |
| v0.2.5 | Diagnósticos de hooks, logs com fabricante/modelo do telefone, menos logging repetitivo |

O CHANGELOG EN preserva essas secções com links para as notas completas;
o CHANGELOG PT-BR **não** tem as secções v0.2.x — divergência a corrigir
na fusão do CHANGELOG (inventário §3.4).

---

# Apêndice B — Comunidade e forks


## Revisão da comunidade (27/11/2026)

A revisão cobriu a origem upstream v0.3.8 (`1106592a…`), compatível com o
perfil Pokémon GO 0.439.0 / 2026111602, consultando issues, PRs e forks
públicos do jpitty03/PGRazor. As mudanças da rodada formam uma **candidata PGS**;
não constituem uma nova versão oficial do PGS.

| Inventário | Quantidade |
| --- | --- |
| Issues reais | 13 (10 abertas, 3 fechadas) |
| PRs | 9 (4 abertos, 4 incorporados, 1 fechado sem merge) |
| Entradas na coleção de forks | 29 |
| Forks acessíveis | 27 |
| Entradas indisponíveis (404) | 2 — arquivadas, não são pendências ativas |
| Branches acessíveis enumeradas | 78 |
| Pontas distintas de histórico | 43 (21 ancestrais da base, 22 divergentes) |

A coleção de issues continha 22 objetos porque inclui também os 9 PRs. A
segunda página de forks estava vazia. As 78 branches foram comparadas por
histórico; a revisão detalhada de código concentrou-se nas mudanças
candidatas — **não** equivale a uma auditoria linha a linha de todos os
forks. Os nomes externos foram conferidos novamente em 28/11/2026. O
inventário de branches (`PGS_FORK_INVENTORY.json`) preserva nomes, commits
e diferenças, distinguindo a cobertura histórica das referências oficiais
atuais.

## O que foi integrado dessa rodada

| Alteração | Origem |
| --- | --- |
| IVs reais em capturas VGP+ | PR 18 (Fixuuu), issue 9 |
| Camada visual dos IVs | Trecho isolado do PR 12 (Hugo Alves/Pokematrix), issue 7 |
| Atualização após power-up | Implementação PGS da issue 8 |
| Trava direcional do joystick | PR 10 (7sarus) |
| Intervalo LivePokeMap e backup Global | PR 17 (Fixuuu) |
| Localização real para VGP | Implementação PGS da issue 3 (auto-battle não reproduzido) |
| Atalho de presentes | Implementação PGS da issue 19 (bit 8192, máscara 16383) |
| Recuperação de alimentação do buddy | Commit `0d1b600` (Fixuuu), branch `feature/device-regression` |
| Silver Pinap e preferências antigas | Correção PGS (707 → 708, com migração) |
| Ferramentas de build no Linux | Commit `f3a15385` (DevPGSV) |

A licença MIT e os avisos de terceiros permanecem preservados. Os autores
são identificados pelas fontes; ajustes de integração e fixtures adicionais
pertencem à manutenção deste fork.

## Destino de todos os PRs upstream da rodada

| PR | Decisão |
| --- | --- |
| 1, 5, 6, 11 | Já incorporados à base (overlays, CMake/Windows, interface/busca, ART/Vector). Não reaplicados |
| 10, 17, 18 | Integrados com as correções descritas acima |
| 12 | Somente a camada IV foi portada (head `31c6f2b3`). O pacote de 70 arquivos continua exigindo revisão própria; o grupo de regras por tags repete a confusão Silver Pinap 707/708; a condição `iv_valid` exige soma maior que zero antes de verificar nundo, impedindo a correspondência de 0/0/0. **Não importar integralmente** |
| 2 | Fechado sem merge; pacote antigo e amplo, com funções depois reimplementadas upstream. Não reaplicado |

## Destino das issues (resumo)

Integradas: 3 (localização real VGP), 7/8/9 (camada/refresh/origem dos
IVs — falta observação em aparelho), 19 (atalho de presentes). Fechadas
sem ação: 4 (limiar global 0–100 já existe), 15 (sem reprodução técnica
conclusiva), 22 (autor confirmou a versão nova). Funções novas
identificadas, não concluídas: 13 (exportação CSV/JSON/PvPoke), 14
(exclusão de postcards), 16 (escolha de ataque carregado), 20 (listas e
alcance ampliado). A exibição `ivOwned` da issue 21 já existe.

## Outros grupos de forks (decisões)

- **DevPGSV `feature/linux-build`:** portabilidade mínima integrada.
  Docker/limpeza/assinatura adicionais fixam o jogo 0.437.0 e não são
  necessários ao build 0.439.0.
- **DevPGSV `feature/http-api`:** 139 arquivos (servidor local,
  credenciais, exportação). Requer integração própria dos contratos.
- **`feature/device-regression`:** só o buddy foi isolado; o restante
  precisa de portabilidade e aparelho real.
- **`feature/shiny-scanner`:** branch antiga em JavaScript; o scanner atual
  é compilado — não reintroduzir o runtime antigo.
- **7sarus:** preferido o PR 10 isolado; `feature/overlay-hide` reverteu
  parte do gesto e desativa packaging nonroot; `feature/pokemon-dump`
  precisa de integração independente; o `main` remove x86_64 e desfaz o
  updater — **não substituir o PGS por esse main**.
- **Petit-Prince-dev:** grande redesign francês/root; remove multicontas,
  rotas e pesquisa. Não importar o conjunto.
- **dojistarman/PGRazor-Savant, randrew87/PGRazorX, ar5hil/Rasiel,
  belalsalah74 Auto-Max, Benjaminlooi ART/Vector:** ver a tabela completa
  em `docs/PGS_COMMUNITY_REVIEW.md`; nenhum foi importado integralmente.
- **15 forks sem commits fora do histórico já incorporado:** ReneeAraujo,
  celestialeye, JxstMichie, vantrox, Axe2230, arisuryohei911-dot, kunal2801,
  dhanush-c-c, gloiae, gv2598, foxartic, privacyportalUK, Archit-barge,
  NPSummers e Slumpz2460.
- **Duas referências externas arquivadas** (identidade não confirmada):
  resposta 404 em 28/11/2026. Para código e downloads atuais, use o
  repositório oficial PGS e as releases oficiais. Nenhuma contribuição é
  atribuída aos forks não verificados.

## Monitoramento contínuo de forks

O mesmo agendamento do `PGS AUTO SYNC` compara referências públicas de
branches com o inventário histórico de 27/11/2026, consulta até duas
páginas de forks públicos e prioriza os repositórios já catalogados
(limites: 100 repositórios, 300 branches por repositório, seis consultas
simultâneas). A variável opcional `PGS_FORK_WATCH_ADDITIONAL` aceita nomes
públicos `owner/repository` separados por vírgulas. `new`, `changed` e
`not_listed` são sinais para auditoria; `unavailable` não prova remoção.
O inventário histórico não é reescrito nem considerado homologação. Não há
download de código, merge ou publicação automática.

## Branding e logos

A auditoria de identidade de 27/11/2026 (PR #33) migrou textos de UI e
notificações, os 11 catálogos de idioma (1.332 textos na época), web/README,
o script de anúncio de release no Discord (restrito ao arquivo
`PGS.vX.Y.Z.apk` do repositório PGS e à presença de `SHA256SUMS.txt`) e os
backups novos com formato `PGS settings`. O `.github/FUNDING.yml` deixou
de apontar para o Ko-fi do projeto original — não há conta de doação PGS
cadastrada; o gate de CI reprova o reaparecimento desse destino. Sem
reutilização do webhook, canal ou cargo Discord antigo: configurar
`PGS_DISCORD_RELEASE_WEBHOOK` e `PGS_DISCORD_CHANNEL_ID` separadamente.

**Legado intencional (não é esquecimento):** diretório `pgs/`, classes
`dev.pgs`, componentes DEX, paths `assets/pgs/`, bibliotecas `libpgs-*.so`,
símbolos JNI, interfaces internas `PGSNative*`, variáveis `PGS_*`,
preferências salvas (`pgs-map`, `pgs-overlays`), tema `pgs-theme`, a logo
dentro do jogo com o botão original e a lógica do joystick, além do
histórico de contribuição e das referências precisas ao projeto-base e a
forks terceiros, para preservar atribuição. Não é seguro fazer substituição
global nas chaves ou símbolos de protocolo: renomeá-los sem migração, JNI
e testes de atualização pode impedir o PGS de abrir ou apagar
configurações. O Root não é publicado como APK PGS.

**Legado que é esquecimento (a corrigir):** `docs/PGS_REPOSITORY_SETTINGS.md`
pergunta "Why does code search still show the previous project's name?" —
resíduo de rebranding sem resposta canónica. O `README.md` e o `uiText.js`
do site ainda anunciam a v0.0.7 (ver Apêndice A).

**Logos oficiais** (identidade adotada em 30/11/2026; originais PNG no
Google Drive, não no repo — dependência externa):

| Uso | Arquivo no repo | SHA-256 |
| --- | --- | --- |
| Escudo / favicon / navegação / botão flutuante | `website/public/pgs-shield.png` (1536×1536) | `2ec36185…` |
| Logo principal (assinatura branca vazada) | `website/public/pgs-full.png` (4096×4096) | `ff6b4ea7…` |
| Wordmark horizontal | `website/public/pgs-wordmark.png` (4096×1704) | `8ad6e5d8…` |

Os originais estão nas pastas do Drive "01 - Logos e Assinaturas
(identidade oficial)" e "02 - Logos Alternativos (identidade anterior
preservada)". Em 30/11/2026, o escudo transparente da Central e do
aplicativo passou a ser `pgs/branding/pgs-shield.webp` (WebP RGBA,
1254×1254, SHA-256 `bbe9c2fb…`), servido na Central PGS. O CI verifica os
SHA-256 em `tools/pgs_branding_audit.py`. O gate de CI bloqueia novos
textos antigos em superfícies públicas, links de APK upstream e regressão
de versão/certificado.

**Verificação e limites da revisão:** as regressões executam classes Java
e módulos C++ de produção, com controles negativos que falham com o código
anterior. Fixtures simulam chamadas do jogo, Canvas, hooks e relógio. Não
comprovam renderização Unity, trampolins no aparelho, instalação, login,
resposta do servidor ou ausência de punições. Nenhum teste automatizado
desta revisão captura/transfere Pokémon reais, alimenta buddy real ou envia
presentes. O artefato mantém `device_tested: false` até existir observação
correspondente.

---

# Apêndice C — Diário de migração nativa e notas de engenharia


> **Isto é histórico, não estado atual.** Este apêndice resume um diário de
> execução e notas de trabalho. Não descreve como o runtime funciona hoje —
> isso é a secção 5 (Arquitetura) e `docs/ARCHITECTURE.md`. Não copie
> observações datadas deste apêndice como se fossem o comportamento atual.

## O diário: `docs/NATIVE_MIGRATION.md`

O maior ficheiro `.md` do repo (80.260 bytes, 1.502 linhas, 46 headings):
o diário do piloto de migração nativa, com observações datadas de
2026-10-26 a 2026-10-29 e lotes 4–8.

| Parte do diário | Conteúdo |
| --- | --- |
| Primeira fronteira e inventário de migração de funcionalidades | Mapeamento das funcionalidades a migrar para código nativo compilado |
| Instruções de build e gates de migração | Como compilar o piloto; estado de validação em 2026-10-26; gates de release |
| Fronteira de credenciais | Separação entre credenciais e código migrado |
| Lotes 4–8 (observações de 2026-10-27) | Execução lote a lote do piloto |
| Checks de piloto (2026-10-27) | Inventário, IV e contas; presentes recebidos; berries de encontro; raid/ginásio/Dynamax; política de ação Rocket; controlador de combate Rocket; presentes/stickers enviados; execução de auto-transferência |
| Funcionalidades 24–47 | Conclusão direta de captura (24); política, requests e marcadores VGP (25, 26, 28); gate de comando de Rotas no jogo (27); inspeção e resultados de candidato VGP (29, 30); cena e descoberta de inventário VGP (31); inventário pré-arremesso e cooldown de giro VGP (32); controlador VGP consolidado (33, 34); inspeção de fatos de auto-transferência (35); conclusão de resumo ordinário (36); conclusão/recuperação de detalhes pós-captura (37, 38); canvas de captura e polling de inventário (39); descoberta de candidato de captura (40); amostragem contínua de câmera (41); entrega compilada de localização Android (lote 42); handoff compilado de login Google (lote 43); snapshots de POI do mapa (42, lote 44); estado e ações de Rotas (43, lote 45); descoberta e migração de cache de Rotas (lote 46); captura de serviço de Rotas (lote 47) |
| Continuação noturna após o lote 47 | "Em progresso; não é uma afirmação de conclusão" |
| Cutover compilado (2026-10-29 20:54Z) e verificação de cutover de produção (21:42Z) | Integração do cutover só-compilado; artefato local instalado final (21:46 UTC); limpeza do repositório e padrão compilado |

**Desfecho registrado no diário:** o cutover de produção compilado
aconteceu em 2026-10-29. A partir daí, hosts nativos e pontes Java/ART
compiladas substituem as fábricas JavaScript de produção (ver secção 14).

## Notas de engenharia (`docs/engineering/*`)

23 ficheiros, 151.074 bytes no total. São **notas de trabalho de tarefas
específicas**, não documentação canónica. Foram inventariadas por
nome/tamanho/tema; a fusão completa exigiria leitura integral de cada uma.
Agrupadas por tema:

### Mapa — #558 (4 ficheiros)

- `map-fullscreen-vector-558.md` (2.984 B)
- `map-visual-rework-558.md` (3.025 B)
- `map-vector-lightweight-558.md` (2.660 B)
- `map-review-preview-558.md` (1.556 B)

### Quest card / quest preview / quest tweaks (9 ficheiros)

- `quest-tweaks-preview-525.md` (20.473 B) — o maior do grupo; tarefa #525
- `quest-tweaks-limbo-action-proposal.md` (7.250 B) — proposta limbo
- `quest-preview-v014-shared-reader.md` (4.678 B)
- `quest-preview-v013-field-failure.md` (2.652 B)
- `quest-preview-v012-homologation-feedback.md` (2.108 B)
- `quest-card-v017-foreground.md` (2.665 B)
- `quest-card-v018-icon-only.md` (2.119 B)
- `quest-card-v016-egg-construction.md` (1.349 B)
- `quest-card-reward-binding.md` (1.288 B)

### Upstream v0.3.11 (4 ficheiros)

- `upstream-v0311-java-automation.md` (1.153 B)
- `upstream-v0311-java-ui.md` (1.610 B)
- `upstream-v0311-native.md` (1.285 B)
- `upstream-v0311-root-tests.md` (1.194 B)

### VGP Explorer nativo — #496 (1 ficheiro, o 2.º maior `.md` do repo)

- `vgp-explorer-native-496.md` (67.806 B)

### Avulsos (5 ficheiros)

- `native-asset-manager-537.md` (17.810 B) — gestor de assets nativos #537
- `arena-review-cff0690.md` (1.522 B)
- `updater-policy-505.md` (1.527 B) — política do updater #505
- `qa-release-map-regressions-2026-12-02.md` (1.067 B) — regressões de mapa
  na release (2026-12-02)
- `joystick-v013-quest-correction.md` (1.293 B) — correção joystick v0.13 /
  quest

### Notas de uma tarefa (não são secções)

- `docs/PGS_V009_P0_BACKUP_INVENTORY.md` (7 linhas) e
  `docs/PGS_POCKET_MODE_544.md` (9 linhas, Central #544 — modo bolso por
  proximidade) são notas de uma tarefa: no manual, uma linha de histórico,
  não uma secção.

## O que fica fora do manual

As notas de `docs/engineering/*` ficam como notas de trabalho; o manual
referencia-as aqui, não as copia. O `design.md` fica como documento de
design separado (o mock com `v0.1.8`, versão que nunca existiu como
release, corrige-se lá, não no manual).

---

# Apêndice D — Ferramentas e backends




## Hundo feed — coletor (`tools/hundo-feed/`)

Publica o formato JSON PGS `v:1` existente. Trocar de provedor ou de
cobertura de mapa exige apenas uma atualização de servidor; o APK e a URL
pública do feed permanecem os mesmos.

- **Configuração do servidor:** instale `hundo_feed.py` em
  `/opt/hundo-feed/hundo_feed.py`; configure `/etc/hundo-feed.env` pelo
  exemplo, preservando `HUNDO_OUT`; use `HUNDO_PROVIDER=pogocoordinates`
  e `POGO_TOKEN` com o valor bearer sem o prefixo. Mantenha o modo do env
  em 600. Reinicie com `systemctl restart hundo-feed`.
  roda várias fontes em um processo, cada uma com seu intervalo e back-off,
  para que um cooldown longo de um provedor nunca trave as outras. Após
  cada rodada, o coletor publica a lista mesclada: `hundos` tem uma linha
  por encounter ID (fontes anteriores vencem duplicatas) e `spots` tem
  spawns de fontes sem encounter ID.
- **Modo exato (produção):** `POGO_COORDINATE_MODE=exact` usa oito grandes
  regiões mundiais e `/reveal/{code}` para coordenadas exatas. O rollout de
  marcadores aproximados causou misses repetidos no Pixel (um alvo com mais
  de 26 minutos restantes tinha o marcador a 329,5 m do local revelado); a
  produção voltou ao modo exato. A saída marca a lista com
  `coordinate_precision=exact`.
- **Modo mapa (diagnóstico):** `POGO_COORDINATE_MODE=map` coleta
  coordenadas aproximadas do marcador (`apx_lat`, `apx_long`) em uma lista
  separada `map_candidates`, excluída de `hundos`. Comparações ao vivo
  mediram offsets de aproximadamente 149 a 475 metros. Builds PGS
  existentes ignoram `map_candidates`. Um teste de regressão impede que
  marcadores aproximados voltem a entrar em `hundos`.
- **VIP:** a tabela de associação VIP lista 500 resultados de mapa por
  lookup e allowance alta de revelação de coordenadas **sem quota numérica
  documentada**; 1.500 alvos de coordenadas exatas permanecem não
  verificados. Um teste de 50 reveals com espaçamento de 1 s atingiu
  HTTP 429 após 28 reveals com sucesso. A configuração implantada ficou em
  25 novos reveals exatos por ciclo de 120 s, com espaçamento de 2 s.
  São configurações locais do coletor, não quotas documentadas do provedor;
  cooldowns 429 continuam valendo e o throughput sustentável de longo prazo
  não está estabelecido.
- **Provedor legado:** `HUNDO_PROVIDER=livepokemap` mantém o coletor
  original; restaurar essa configuração não estabelece que o provedor está
  saudável — a antiga conta de produção retornava HTTP 403.
- **Verificação:** `python3 -B -m unittest discover -s tools/hundo-feed
  -p 'test_*.py'`. Os testes usam fixtures, sem requisições de rede ou
  credenciais. Evidências de deploy ao vivo e recibos de limpeza pertencem
  a artefatos internos, não a notas públicas de release.

## LiveShare — backend privado v1 (`tools/liveshare/cloudflare/`, tarefa 523)

Implementação independente a partir da interface pública do cliente
upstream v0.3.10 (commit `dbb0be05…`). **Não é o código privado do servidor
original.** Não há chamadas externas nem importação de dados.

- **Contrato:** `POST /v1/register` (id e secret aleatórios, `display_name`,
  `interval_s=15`; requer `LIVE_ENABLED=true`, credencial de inscrição
  individual `X-PGS-Enrollment` e consentimento por escopo; pelo menos um
  escopo autorizado; sem consentimento explícito, a instalação original não
  é aceita); `POST /v1/events` (Bearer secret, até 100 eventos; aceita
  `pos`, `catch` e `bye`; mantém só a última posição, não a trajetória);
  `PATCH /v1/me` (apelido opcional); `DELETE /v1/me` (revoga e apaga dados
  ativos); `DELETE /v1/me/position` e `/v1/me/catches` (revogação individual
  e irreversível); `GET /v1/me` (consulta privada, até 100 capturas
  recentes); `GET /v1/admin/map` (Bearer `ADMIN_SECRET` separado, mapa
  privado, máx. 500 posições/capturas; sem painel público); `GET /healthz`.
- **Privacidade:** sem localização física, conta do jogo, e-mail,
  identificador de aparelho ou token de jogo no esquema. O servidor não pode
  provar a origem virtual das coordenadas: o cliente PGS deve validar isso.
  Apelidos não devem conter dados pessoais. O IP é usado transitoriamente
  pela infraestrutura para limitar inscrições, não gravado no D1 pelo
  Worker. Posição deixa de ser visível após 120 s; capturas após sete dias;
  limpeza física no cron de cinco minutos; instalações inativas expiram em
  30 dias. HTTPS obrigatório em produção; tokens armazenados somente como
  hash; não registrar corpos ou cabeçalhos.
- **Homologação (01/12/2026):** Worker `pgs-liveshare`, URL
  `https://pgs-liveshare.lucianotoscano.workers.dev`, deploy
  `338071ae…`, banco isolado `pgs-liveshare-homolog`, migrações 0001–0003
  aplicadas. `LIVE_ENABLED=false` até revisão e testes do cliente; sem
  deploy automático. Gate de runtime isolado: 22/22 casos; smoke HTTP
  fechado: 9/9. A entrega da candidata v0.0.10 (PR #116, release 464279713)
  ajustou `LIVE_ENABLED=true` apenas para homologação restrita a convite
  individual e consentimento explícito; nenhum convite válido foi emitido,
  nenhum registro real, banco verificado vazio.
- **Integração Android:** menu único "Compartilhamento no mapa ao vivo" em
  Contas e backup (a entrada separada "LiveShare PGS" foi removida após
  revisão de homologação). Consentimento explícito off por padrão e por
  escopo, endpoint PGS exclusivo, nenhuma inscrição ou transmissão antes do
  consentimento, nenhuma localização física, revogação limpa filas e não
  reenvia nem registra de novo automaticamente. Sem fallback para Faustus
  Foundry. Cadastro automático limitado permanece fechado por padrão na
  configuração versionada. Capturas automáticas, histórico no app e
  homologação ponta a ponta em aparelho continuam pendentes.
- **Painel privado do operador:** console em `GET /admin`
  (`admin-panel.mjs`), sem dependências externas; o operador informa o
  `ADMIN_SECRET` só na memória da sessão para consultar o mapa e emitir
  convites individuais de 10 minutos. **Não confundir liberação controlada
  de cadastro com homologação E5.**

## MapLibre preview (`tools/maplibre-preview/`)

Aplicativo separado `dev.pgs.map.preview` para avaliar o MapLibre Native real sem alterar o pacote, a assinatura, o atualizador, o código ou os dados do jogo. **Não é a versão oficial do PGS.** Não solicita localização, credenciais ou feed; usa apenas cartografia pública OpenFreeMap e a coordenada explicitamente selecionada. A rede vê a área visualizada. Nenhum download offline em lote.

- MapLibre Native 13.7.1 fixado, ARM64, AGP 8.13.2, Gradle 8.13; min SDK 28. Target 34 é provisório para esta prévia local, não decisão do produto. Não vincular essas dependências ao build oficial sem medir APK, memória, recursos, JNI, conflitos AndroidX e ciclo de vida.
- Paletas claro/escuro próprias; 15 camadas vetoriais; fonte TileJSON `https://tiles.openfreemap.org/planet`, glifos Noto Sans. Sem teleporte, POI real, automação, login, integração Unity, ícone oficial ou afirmação 1:1.
- O CI gera APK de prévia **debug independente** e verifica composição/bytes. O artefato não deve entrar no atualizador. Compilação não prova renderização; homologação em aparelho (rede/desconexão, zoom, rotação, background, atribuição, memória) continua pendente.
- Segunda etapa: módulo `controls` compila as classes reais de `pgs/src` (WorldMapDialog, MapPoiLayer, MapProjection, rotas, sprites) num app de teste separado `dev.pgs.vector.preview`, com camada vetorial opt-in e verificação de 3 pontos de referência (tolerância de 3 pixels). PR #145 integrada (PgsAssetManager compartilhado); exatidão dos sprites nativos no jogo ainda precisa de validação runtime. #558 em andamento.

## Auto-backup (`PGS AUTO BACKUP`)

Cria uma cópia temporária do código-fonte rastreado na main, usando as
regras de exclusão de `tools/source_bundle.py`. Não recebe Secrets, não
modifica branches e não inclui histórico Git, APKs ou chaves de assinatura.
As regras de exclusão são preventivas e não substituem revisão de conteúdo
sensível antes de commits.

- **Execução:** manual (Actions → PGS AUTO BACKUP → Run workflow → main)
  ou semanal, aos domingos às 11:43 UTC (08:43 em Fortaleza), habilitada
  por padrão. Configure `PGS_AUTO_BACKUP_ENABLED=false` para desativar o
  agendamento.
- **Arquivos:** `PGS-source-tools.zip` (snapshot de fonte e ferramentas),
  `SHA256SUMS.txt` (hash verificado antes do upload) e `SOURCE_COMMIT.txt`
  (commit exato do snapshot). Verificação em Linux:
  `sha256sum -c SHA256SUMS.txt`.
- **Retenção:** o artefato fica disponível por 90 dias (sujeito ao limite
  de retenção do GitHub). O ZIP não substitui backup completo de Git,
  credenciais, releases ou armazenamento externo. Não restaure sobre uma
  árvore de trabalho com alterações locais.

## Auto-sync (`PGS AUTO SYNC`)

Monitoramento upstream **somente leitura** (ver secção 11): consulta a
referência pública `refs/heads/main` do repositório de origem em `NOTICE`,
sem baixar ou executar código ou APKs, sem escrever no repositório e sem
mesclar alterações.

- **Execução:** manual (Actions → PGS AUTO SYNC → Run workflow) ou
  diária, às 10:17 UTC (07:17 em Brasília/Fortaleza), habilitada por
  padrão. Configure `PGS_AUTO_SYNC_ENABLED=false` para desativar o
  agendamento.
- **Interpretação:** `unchanged` (SHA igual à referência auditada) ou
  `review_required` (SHA diferente, precisa de análise em branch
  independente). Falhas de rede e referências inválidas falham o job, sem
  inventar resultados. Este monitor não verifica versões do Pokémon GO, não
  integra alterações automaticamente e não publica artefatos.
- **Forks e branches:** o mesmo agendamento compara referências públicas
  de branches com o inventário histórico de 27/11/2026 (ver Apêndice B).
  Nenhum segredo, API paga ou permissão de escrita é necessário.

---

