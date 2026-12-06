# Apêndice B — Comunidade e forks

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `docs/PGS_COMMUNITY_REVIEW.md`, `docs/PGS_BRANDING_AUDIT.md`, `docs/PGS_OFFICIAL_LOGOS.md`, `docs/PGS_AUTO_SYNC.md`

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
