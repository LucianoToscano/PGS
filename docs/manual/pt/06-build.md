# 06 — Build

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `docs/BUILDING.md` (guia completo); `docs/en/BUILDING.md` e `docs/pt-BR/BUILDING.md` (guia curto com tabela baseline); `docs/PGS_AUTO_BUILD.md` (workflow permanente)
- **Regra de versão:** nenhum valor desta seção é escrito à mão. A tabela baseline usa placeholders, resolvidos na geração a partir de `pgs/VERSION` e do perfil do jogo.

## Baseline publicado

| Campo | Valor |
|---|---|
| PGS | **{{PGS_PUBLIC_VERSION}}** (publicada) |
| Jogo-base | Pokémon GO `{{GAME_VERSION}}` (ARM64) |
| Nome instalado | **Pokémon GO** |
| Package Android | `com.nianticlabs.pokemongo` |
| Android `versionCode` | `{{PUBLIC_VERSION_CODE}}` |
| Certificado de assinatura SHA-256 | `{{SIGNING_CERT_SHA256}}` |
| APK de distribuição | `PGS.apk` |
| Asset do release | `PGS.v{{PGS_PUBLIC_VERSION}}.apk` |
| SHA-256 do APK | `{{PUBLIC_APK_SHA256}}` |

**Release publicado:** `https://github.com/LucianoToscano/PGS/releases/tag/v{{PGS_PUBLIC_VERSION}}`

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

Forneça seu próprio APK/APKM/APKS original do jogo, assinado pela Niantic, ARM64. O insumo suportado é o Pokémon GO `{{GAME_VERSION}}`. Mantenha o original no diretório ignorado `pgs/input/`. Na raiz do repositório:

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

**Certificado permanente:** use sempre a chave de assinatura PGS existente. Nunca gere um JKS substituto para um APK distribuído e nunca exponha GitHub Secrets, chaves privadas ou senhas. O workflow usa os Secrets de assinatura PGS já configurados e valida o certificado final, o package inalterado e o `versionCode` crescente. Uma prévia assinada com chave de desenvolvedor não deve ser distribuída como release funcional. A próxima candidata após a baseline deve seguir o registro de versões e usar um `versionCode` **estritamente maior** que `{{PUBLIC_VERSION_CODE}}`.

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
- **Em aberto:** a distinção entre o `versionCode` do jogo original e o `versionCode` do PGS precisa de atenção na leitura: o insumo do jogo tem seu próprio código de versão, diferente do `{{PUBLIC_VERSION_CODE}}` do PGS. Não confunda os dois.
