# Secção 0 — Capa e fonte única de verdade

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `pgs/VERSION`, `build-request.json`, `docs/en/BUILDING.md` (tabela de base publicada), `docs/PGS_UPDATE_POLICY.md`
- **Estado:** gerado — não editar à mão (ver "Como esta secção é mantida", abaixo)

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
| Versão pública do PGS | {{PGS_PUBLIC_VERSION}} |
| Versão interna (em homologação) | {{PGS_INTERNAL_VERSION}} |
| Jogo-base | {{GAME_VERSION}} |
| Código do jogo-base (`game_version_code`) | {{GAME_VERSION_CODE}} |
| Código Android público (`versionCode`) | {{PUBLIC_VERSION_CODE}} |
| Certificado de assinatura SHA-256 | {{SIGNING_CERT_SHA256}} |
| SHA-256 do APK público | {{PUBLIC_APK_SHA256}} |
| Gerado em | {{GENERATED_DATE}} |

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
