# Secção 4 — Política de atualização e assinatura

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `docs/PGS_UPDATE_POLICY.md`, `docs/en/PGS_UPDATE_POLICY.md`, `docs/pt-BR/PGS_UPDATE_POLICY.md`, `docs/PGS_AUTO_BUILD.md`, `docs/en/BUILDING.md`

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
