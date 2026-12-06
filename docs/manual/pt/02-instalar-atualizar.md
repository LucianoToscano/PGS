# Secção 2 — Instalar e atualizar

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `README.md`, `README.pt-BR.md`, `docs/en/BUILDING.md`, `docs/PGS_UPDATE_POLICY.md`, `docs/PGS_AUTO_BUILD.md`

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
