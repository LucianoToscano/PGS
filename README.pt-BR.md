<p align="center">
  <img src="website/public/pgs-full.png" width="360" alt="PGS — Pokémon GO Spoofers">
</p>

<h1 align="center">PGS</h1>
<h3 align="center">Pokémon GO Spoofers</h3>

<p align="center">
  <strong>🌐 Idiomas:</strong>
  <a href="README.md">🇺🇸 English</a> ·
  <strong>🇧🇷 Português (Brasil)</strong>
</p>

<p align="center">Projeto independente para Android, com controles de localização, joystick, mapas e ferramentas auxiliares para Pokémon GO.</p>

<p align="center">
  <a href="https://github.com/LucianoToscano/PGS/actions">Compilações</a> ·
  <a href="https://github.com/LucianoToscano/PGS/releases">Releases</a> ·
  <a href="https://discord.gg/SdwU4VnfW">Discord PGS</a> ·
  <a href="https://lucianotoscano.github.io/PGS/">Site</a>
</p>

## Versão do PGS

| Propriedade | Valor |
|---|---|
| Última build de validação interna | **PGS v0.0.23** — candidata assinada, em homologação |
| Última versão pública | **[PGS v0.0.19](https://github.com/LucianoToscano/PGS/releases/tag/v0.0.19)** |
| Versão registrada na linha pública | **0.0.19** (`pgs/VERSION`) |
| Versão de referência | [PGS v0.0.2](https://github.com/LucianoToscano/PGS/releases/tag/untagged-268fa715660bc21061a4) |
| Jogo-base do release público | Pokémon GO **0.439.0** |
| Nome instalado | **Pokémon GO** |
| Identificador Android | `com.nianticlabs.pokemongo` |

Em 06/12/2026, o responsável forneceu uma captura mostrando a v0.0.23 e o painel de configurações aberto. Validação interna não equivale a release público; a abertura do painel não comprova gameplay nem aceite Root. O hash do APK instalado e a atualização sobre a versão anterior continuam sem verificação. O registro privado da Central (`versoes/atual.json`) acompanha a última build interna válida independentemente dos releases publicados. A versão do PGS é distinta da versão do jogo-base.

## Baixar e instalar

1. Acesse o [release público PGS v0.0.19](https://github.com/LucianoToscano/PGS/releases/tag/v0.0.19).
2. Baixe `PGS.v0.0.19.apk` e confira o SHA-256 em `SHA256SUMS.txt`: `d75f851d35e1a1e3446e3f58cd1de27fa4fad01dde6d034c4e8e5f442a94556a`.
3. Consulte `build-info.json`, `PGS.json` e as [notas da v0.0.19](docs/releases/v0.0.19.md). CI e compilação assinada passaram; a homologação física integral não está comprovada pelas notas.
4. Para Root, o mesmo release público inclui `PGS-Root.apk`, `PGS-Root-module.zip` e `root-build-info.json`. Confira os arquivos em `SHA256SUMS.txt` e consulte o [guia Root](docs/ROOTED.md). Testes Root separados em aparelho continuam sem comprovação.

Não faça downgrade de uma candidata interna mais recente para a versão pública anterior. Não confunda arquivos de código-fonte ou pacotes de prévia com o APK completo. As entradas originais de compilação devem permanecer privadas.

O histórico de aceite da v0.0.7 permanece preservado nas [notas daquela versão](docs/releases/v0.0.7.md).

## Automação do projeto

- [PGS AUTO BUILD](docs/PGS_AUTO_BUILD.md) — candidatas assinadas mediante autorização.
- [PGS AUTO BACKUP](docs/PGS_AUTO_BACKUP.md) — cópias do código-fonte e checksums.
- [PGS AUTO SYNC](docs/PGS_AUTO_SYNC.md) — monitoramento somente leitura da origem.

## Site e guias

- [Site do PGS](https://lucianotoscano.github.io/PGS/)
- [Guias de recursos](https://lucianotoscano.github.io/PGS/?guide=all)
- [Workflow Website](https://github.com/LucianoToscano/PGS/actions/workflows/pages.yml)
- [Verificações de código-fonte](https://github.com/LucianoToscano/PGS/actions/workflows/ci.yml)

## Recursos

- Controle de localização, joystick, coordenadas, mapas, rotas GPX e cooldown.
- Estatísticas e contador de encontros; opções de IV, captura e transferência.
- Ferramentas de Poképaradas, itens, presentes, companheiro e batalhas.
- Mapas e feeds de Pokémon, automações e ferramentas de navegação.
- Busca nas configurações, tema claro/escuro, preferências salvas e **12 opções de idioma** (sistema + 11 idiomas).

Funcionalidades experimentais dependem da versão do jogo e do ambiente e não garantem resultados ou ausência de riscos para a conta.

## Documentação do PGS

| Assunto | 🇺🇸 English | 🇧🇷 Português (Brasil) |
|---|---|---|
| Compilação | [Build guide](docs/en/BUILDING.md) | [Compilação](docs/pt-BR/BUILDING.md) |
| Assinatura e atualizações | [Updates](docs/en/PGS_UPDATE_POLICY.md) | [Atualizações](docs/pt-BR/PGS_UPDATE_POLICY.md) |
| Idiomas do jogo | [Languages](docs/en/PGS_LANGUAGES.md) | [Idiomas](docs/pt-BR/PGS_LANGUAGES.md) |
| Contribuição | [Contributing](CONTRIBUTING.md) | [Como contribuir](CONTRIBUTING.pt-BR.md) |
| Histórico de versões | [Changelog](CHANGELOG.md) | [Registro de alterações](CHANGELOG.pt-BR.md) |
| GitHub e workflow Website | [Repository settings](docs/en/PGS_REPOSITORY_SETTINGS.md) | [Configurações do repositório](docs/pt-BR/PGS_REPOSITORY_SETTINGS.md) |

Outros materiais técnicos: [Arquitetura](docs/ARCHITECTURE.md), [revisão de melhorias da comunidade](docs/PGS_COMMUNITY_REVIEW.md), [artes oficiais](docs/PGS_OFFICIAL_LOGOS.md) e [configurações do repositório / Pages](docs/PGS_REPOSITORY_SETTINGS.md). Esses documentos adicionais ainda não estão todos traduzidos.

Os arquivos de código, bibliotecas nativas, símbolos Java/JNI, preferências de instalações anteriores e registros de procedência permanecem preservados para não prejudicar atualizações. Documentos históricos não são releases atuais do PGS.

## Comunidade

**Discord:** https://discord.gg/SdwU4VnfW

**GitHub:** https://github.com/LucianoToscano/PGS

**Site:** https://lucianotoscano.github.io/PGS/

O workflow Website publica pelo GitHub Pages; isso não altera o aplicativo Android instalado. A nova identidade será incluída no próximo build, preservando o comportamento do botão e do joystick.

## Licença

As contribuições do PGS e o código herdado sob MIT estão disponíveis sob a [licença MIT](LICENSE), com os avisos originais de copyright e permissão preservados. Consulte [NOTICE](NOTICE), [avisos de terceiros](THIRD_PARTY.md) e [licenças de terceiros](THIRD_PARTY_LICENSES.md). Pokémon GO e seus recursos não são abrangidos por essa licença. O PGS é independente e não possui vínculo com a desenvolvedora do jogo.

Pokémon GO and its assets are not covered by this license.
