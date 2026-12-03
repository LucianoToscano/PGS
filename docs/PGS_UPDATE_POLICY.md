# Continuidade das atualizações do PGS

O PGS **não** muda de identificador. O arquivo se chama `PGS.apk`, mas o pacote e o nome instalado continuam sendo `com.nianticlabs.pokemongo` e **Pokémon GO**, respectivamente. PGBR, PGSharp e PGS não devem ser modificados.

## Identidade de assinatura definitiva

Certificado SHA-256 do PGS: `D9:5C:6B:DF:CB:D9:1D:C5:C9:CD:E6:98:48:7C:88:E4:99:47:71:A4:75:E4:EF:DE:45:67:B8:D5:F4:4E:96:CF`.

Este certificado deve permanecer constante. Os segredos de assinatura estão no GitHub Actions, **não** no repositório. Nunca gere uma segunda JKS para atualizar o PGS. O build falha se a assinatura não corresponder.

## Referência pública atual — v0.0.19

[PGS v0.0.19](https://github.com/LucianoToscano/PGS/releases/tag/v0.0.19) — jogo 0.439.0, Android sem Root 2026111626. Candidata entregue pelo atualizador para homologação direta; E5 pendente. Próximo código mínimo: 2026111627.

## Release, Central e homologação

Cada versão publicada deve ter release GitHub próprio com notas e assets verificados. A Central usa o release oficial retornado pela API; tocar no número abre aquele release. No aplicativo, o número deve abrir as notas da versão instalada, não a versão mais recente. Prontas exibem 100% verde, aguardando inclusão; progresso de 0% a 99% usa escala gradual. Entrega para teste direto é Homologação (visto verde, sem percentual), em aba própria. Concluídas exibem o escudo oficial verde, sem percentual nem visto, somente após confirmação física E5 registrada. Não substituir APKs já publicados para aplicar alterações de identidade: entregar pela próxima candidata versionada, mantendo pacote e certificado.

## Versões Android

| PGS | Jogo base | Android `versionCode` |
| --- | --- | ---: |
| v0.3.8-pgs.2 | Pokémon GO 0.439.0 | 2026111602 |
| **v0.3.8-pgs.3** | Pokémon GO 0.439.0 | **2026111603** |
| **v0.0.1** | Pokémon GO 0.439.0 | **2026111604** |
| **v0.0.2 (candidata)** | Pokémon GO 0.439.0 | **2026111605** |
| v0.0.5 | Pokémon GO 0.439.0 | 2026111608 |
| **v0.0.6** | Pokémon GO 0.439.0 | **2026111609** |
| **v0.0.7** | Pokémon GO 0.439.0 | **2026111611** |
| **v0.0.8** | Pokémon GO 0.439.0 | **2026111614** |
| **v0.0.9** | Pokémon GO 0.439.0 | **2026111616** |
| **v0.0.10** | Pokémon GO 0.439.0 | **2026111617** |
| **v0.0.11** | Pokémon GO 0.439.0 | **2026111618** |
| **v0.0.12** | Pokémon GO 0.439.0 | **2026111619** |
| **v0.0.13** | Pokémon GO 0.439.0 | **2026111620** |
| **v0.0.14** | Pokémon GO 0.439.0 | **2026111621** |
| **v0.0.15** | Pokémon GO 0.439.0 | **2026111622** |
| **v0.0.16** | Pokémon GO 0.439.0 | **2026111623** |
| **v0.0.17** | Pokémon GO 0.439.0 | **2026111624** |
| **v0.0.18** | Pokémon GO 0.439.0 | **2026111625** |
| **v0.0.19** | Pokémon GO 0.439.0 | **2026111626** |

O último código de build PGS verificado é registrado em [`pgs/PGS_LAST_VERSION_CODE`](../pgs/PGS_LAST_VERSION_CODE). Para cada novo release completo, `pgs/release_apk.py` usa `max(codigo_do_jogo, ultimo_pgs+1)` antes de assinar o APK não-root, mantendo o `game_version_code` original para verificar a compatibilidade do módulo Root. O valor realmente assinado é acrescentado ao `build-info.json` em `apk_version_code`.

**Após concluir e verificar cada novo APK assinado**, atualize `PGS_LAST_VERSION_CODE` com o `apk_version_code` do release anterior *antes* de compilar a seguinte. A geração de updates pontuais também pode usar `pgs/pgs_update.py`, que valida APK fonte, assinatura, package, alteração única no manifesto e assinatura de saída.

## Verificação antes de distribuir

1. Confira `packageName=com.nianticlabs.pokemongo`, o certificado PGS e `versionCode` maior ou igual à versão instalada.
2. Verifique assinatura com `apksigner verify --print-certs`, integridade ZIP e alinhamento com `zipalign`.
3. Preserve os dados do usuário; nunca oriente uma desinstalação como procedimento normal de atualização.
4. Confirme instalação e login em dispositivo real. Uma compilação aprovada **não** comprova funcionamento do jogo.

A versão v0.3.8-pgs.3 foi gerada e assinada em [GitHub Actions #45963966748](https://github.com/LucianoToscano/PGS/actions/runs/45963966748), com SHA-256 `1e42c50f84afe5edf9570dfa808ba5e4be99b64d3ae28199b7316981c7414d4c`. É uma versão inicial limpa para quem já desinstalou a antiga. Não foi testada no aparelho do usuário.

## Proteção do caminho de release completo

O código `pgs/release_apk.py` agora distingue o PGS pelo seu ledger `PGS_LAST_VERSION_CODE`: exige a variável `PGS_KEYSTORE` apontando para a chave existente, gera `PGS.apk` e rejeita o binário se o SHA-256 do certificado não for o definido para PGS. Se o ledger PGS não existir, o processo é **bloqueado**; não será gerado nenhum `PGS.apk` com a assinatura PGS.

O fluxo herdado `Android release (non-root and rooted)` não deve ser usado para novas distribuições PGS. O arquivo `.github/workflows/release.yml` hoje apenas verifica a identidade do PGS. Para candidatas completas use o workflow permanente `.github/workflows/pgs-build.yml`, conforme [PGS AUTO BUILD](PGS_AUTO_BUILD.md); a publicação requer autorização separada. Os fluxos específicos das versões anteriores permanecem históricos.

Os testes automatizados cobrem a recusa de chaves ausentes, de `versionCode` inválido e de certificados divergentes. **Eles não substituem a validação de uma build completa e sua instalação física.**

## Nova linha pública de versões PGS

A primeira versão pública independente é `v0.0.1`. O nome de distribuição solicitado é `PGS v0.0.1.apk`; a geração interna segura continua usando `PGS.apk` antes de renomear a cópia verificada para o release. O Android identifica o app pelo pacote `com.nianticlabs.pokemongo`, não pelo nome do arquivo.

O APK `v0.3.8-pgs.3` tem `versionCode=2026111603`. O primeiro release completo `v0.0.1` deve usar `versionCode >= 2026111604`, mantendo o mesmo certificado. A versão visível do PGS (`v0.0.1`) não equivale à versão do jogo-base (`0.439.0`) e não substitui o `versionCode` Android.

A partir de `v0.0.1`, o atualizador consulta **somente** os releases do repositório `LucianoToscano/PGS`, valida a entrada de arquivo versionada e exige o SHA-256 correspondente antes de encaminhar ao instalador Android. O antigo APK não recebe essa configuração retroativamente: o primeiro upgrade desta linha requer a instalação manual do novo APK por cima da instalação PGS compatível.

Sem evidência de teste físico, uma build permanece **candidata**, mesmo quando disponibilizada pelo atualizador para homologação direta autorizada; nunca significa instalação e gameplay confirmados.

## Nomes de arquivos do GitHub e continuidade futura

O arquivo no artefato Actions tem o nome solicitado `PGS v0.0.1.apk`. Ao anexar um APK ao GitHub Release, o próprio GitHub normaliza espaços em nomes de assets para pontos: `PGS.v0.0.1.apk`. O atualizador PGS verifica esse **nome real de release**, a URL do repositório `LucianoToscano/PGS` e o checksum SHA-256 da lista de release antes da instalação. Os nomes externos não alteram o package Android nem a chave.

A candidata PGS v0.0.1 foi verificada com o certificado definitivo e o Android `versionCode=2026111604`. O ledger de continuidade registra esse código para que a próxima build use **2026111605 ou maior**. A versão pública seguinte deverá ser `v0.0.2`, mediante nova compilação e testes; o registro do ledger não significa que a instalação física já foi testada.

O release v0.0.1 permanece em **draft** até confirmação real de instalação e login. As verificações automatizadas comparam as entradas originais do APK e preservam integralmente as bibliotecas nativas e outros DEX do jogo, exceto o controle Java PGS atualizado e o `versionCode`.

## Candidata v0.0.2 — rebranding incorporado ao APK

A reconstrução da `v0.0.2` usa **somente** o APK completo e assinado `v0.0.1`, confirmado com SHA-256 `23c0c4e9f9e87676038856e76b16613c91bf4bbd04a5c8cc9eb4f317d6926ef4` (Actions #45973576985). Atualiza o DEX PGS e o campo interno da versão, mantendo o restante dos arquivos do jogo integralmente igual, verificado por hashes de cada entrada. Nenhum download do APKMirror é efetuado. O novo `versionCode=2026111605` impede regressão; a próxima geração deverá usar código **2026111606 ou maior**.

O novo workflow `.github/workflows/pgs-v0.0.2-release.yml` produz `PGS v0.0.2.apk` e os recibos verificáveis, exigindo o certificado PGS permanente, package `com.nianticlabs.pokemongo` e jogo-base `0.439.0`. O fluxo antigo de `v0.0.1` fica arquivado e não pode recompilar automaticamente a versão antiga. O GitHub Release de `v0.0.2` é criado **somente como rascunho** até testes em aparelho real.

O símbolo interno e o joystick são mantidos exatamente como na base anterior. A conta Ko-fi do projeto original foi removida das opções de patrocínio PGS, sem configurar uma conta substituta não autorizada.

## Permanent candidate workflow

See [PGS AUTO BUILD](PGS_AUTO_BUILD.md) for explicit next-version requests, private input and signed draft-only retention. No candidate is requested by restoring the disabled workflow.
