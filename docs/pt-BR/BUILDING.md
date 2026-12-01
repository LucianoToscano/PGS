[🇺🇸 English](../en/BUILDING.md) · 🇧🇷 Português (Brasil)

# Compilação, assinatura e instalação do PGS

Este guia cobre apenas os instaladores **PGS — Pokémon GO Spoofers**. O código usa algumas interfaces técnicas de compatibilidade, mas a identidade pública e os releases pertencem ao repositório https://github.com/LucianoToscano/PGS.

## Referência publicada

| Campo | Valor |
|---|---|
| PGS | **v0.0.12** (publicada) |
| Jogo-base | Pokémon GO `0.439.0` (ARM64) |
| Nome instalado | **Pokémon GO** |
| Package | `com.nianticlabs.pokemongo` |
| Android `versionCode` | `2026111619` |
| Certificado SHA-256 | `D9:5C:6B:DF:CB:D9:1D:C5:C9:CD:E6:98:48:7C:88:E4:99:47:71:A4:75:E4:EF:DE:45:67:B8:D5:F4:4E:96:CF` |
| APK de distribuição | `PGS.apk` |
| Asset do release | `PGS.v0.0.12.apk` |
| SHA-256 do APK | `159e986961f2213c7db160ada71acf70f98a208f668770cfbd59d4022fdf1a2a` |

**Release publicado:** https://github.com/LucianoToscano/PGS/releases/tag/v0.0.12

**Workflow permanente de candidatas:** [PGS AUTO BUILD](https://github.com/LucianoToscano/PGS/actions/workflows/pgs-build.yml) · [contrato do pedido](../PGS_AUTO_BUILD.md). `release.yml` apenas verifica identidade; workflows por versão são históricos.

Não confunda um ZIP de código ou APK de prévia com o jogo completo.

## Testes do código-fonte

Execute no ambiente de desenvolvimento configurado:

```sh
python -B tools/check.py
```

O CI também executa testes nativos em Linux e compila os controles Android no ambiente do GitHub Actions. Os catálogos de idioma, regras de atualização, política de assinatura e regressões de comportamento fazem parte dos testes.

## Compilação dos controles

O projeto continua usando um diretório técnico de origem compatível com o runtime já instalado. A compilação de controles pode ser acionada por:

```sh
python -B pgs/build.py
```

Este comando depende de JDK e Android SDK compatíveis. O arquivo de preview gerado **não** é um instalador completo nem substitui o jogo. Use o workflow permanente de candidatas para gerar o APK completo assinado; ele verifica a entrada autorizada e o certificado PGS existente.

## Assinatura obrigatória

A assinatura usa exclusivamente a **chave PGS existente**. Nunca crie outra chave para um APK distribuído e nunca publique valores dos Secrets, senhas ou chaves privadas.

O workflow exige os segredos de assinatura PGS já configurados, verifica a assinatura final, o mesmo package e o crescimento de `versionCode`. Uma compilação de prévia assinada por chave de desenvolvimento não deve ser distribuída como versão funcional.

A política completa está em [PGS_UPDATE_POLICY.md](PGS_UPDATE_POLICY.md). O próximo APK após `v0.0.12` deve seguir o registro de versões e usar `versionCode` de pelo menos `2026111620`.

## Publicação segura

1. Faça a alteração em branch e execute testes automatizados.
2. Envie um `build-request.json` autorizado para a próxima versão patch na main usando o workflow permanente; mantenha o pedido desativado até a autorização. Retenha a candidata verificada em rascunho apenas se autorizado.
3. Confira `PGS.json`, `SHA256SUMS.txt`, recibos, tamanho, certificado, package, versão do jogo e arquivos Root quando disponíveis. O artefato do workflow contém recibos, não o APK jogável.
4. Teste instalação, login e atualização **por cima** do PGS anterior em aparelho real, sem desinstalar. A candidata pode ser entregue pelo atualizador para homologação direta após gates técnicos, enquanto houver uso exclusivo; E5 exige confirmação física.
5. Publique a candidata exata testada somente com autorização separada, avance o registro de versões e desative o pedido atendido.

O atualizador do aplicativo consulta exclusivamente os releases do repositório PGS e procura o asset GitHub com o nome normalizado `PGS.vX.Y.Z.apk`, conferindo o SHA-256 antes da instalação.

## Compatibilidade

O package Android permanece `com.nianticlabs.pokemongo`, o nome instalado permanece **Pokémon GO**, e o certificado continua o mesmo. Bibliotecas nativas, símbolos de ligação Java/JNI e preferências existentes só podem ser renomeados em uma migração específica com testes de atualização e backup.

Preserve as configurações existentes e valide a interface alterada na candidata. Outras instalações e projetos no aparelho não devem ser tocados.

Um APK compilado e assinado **não comprova** automaticamente instalação, login nem funcionamento físico.
