# Security Policy / Política de Segurança

> **PT-BR abaixo. / English below.**
>
> PGS is an independent project and is not affiliated with the game publisher.
> O PGS é um projeto independente, sem afiliação com a editora do jogo.

---

## 🇧🇷 Português (Brasil)

### Como reportar uma vulnerabilidade

**Não abra uma issue pública, um PR, nem publique detalhes da vulnerabilidade.**

Reporte de forma privada por um destes canais:

1. **GitHub Security Advisory (preferencial):**
   https://github.com/LucianoToscano/PGS/security/advisories/new
   — o reporte fica visível apenas para os mantenedores até a correção.
2. **Discord do PGS:** https://discord.gg/SdwU4VnfW
   — envie mensagem privada a um mantenedor, sem detalhes técnicos no canal público.

> ⚠️ **Não existe (ainda) um e-mail de segurança publicado.**
> Até o Luciano definir um endereço oficial, use apenas os canais acima.
> Não invente nem use endereços de terceiros.

### O que incluir no reporte

- Descrição do problema e o que um atacante poderia conseguir;
- Versão do PGS afetada (ex.: v0.0.19) e versão do jogo, se relevante;
- Passos mínimos para reproduzir, sem expor dados de terceiros;
- Impacto estimado e, se houver, sugestão de correção.

### O que NÃO publicar

- Prova de conceito, exploit ou detalhes técnicos antes da correção;
- APKs, chaves de assinatura, logs privados, dados de conta ou coordenadas;
- Dados pessoais de qualquer pessoa.

### O que acontece depois

Os mantenedores confirmam o recebimento, avaliam o impacto e preparam a
correção em privado. A divulgação pública (se houver) só ocorre depois que a
correção estiver disponível, com crédito ao autor do reporte, se ele quiser.

### Escopo

Esta política cobre o código e os workflows deste repositório (app Android,
ferramentas em `pgs/` e `tools/`, website em `website/` e workflows em
`.github/workflows/`). Não cobre contas de terceiros, servidores do jogo nem
serviços externos.

---

## 🇺🇸 English

### How to report a vulnerability

**Do not open a public issue or PR, and do not publish vulnerability details.**

Report privately through one of these channels:

1. **GitHub Security Advisory (preferred):**
   https://github.com/LucianoToscano/PGS/security/advisories/new
   — the report stays visible only to maintainers until it is fixed.
2. **PGS Discord:** https://discord.gg/SdwU4VnfW
   — send a private message to a maintainer; do not post technical details
   in a public channel.

> ⚠️ **There is no published security email (yet).**
> Until Luciano defines an official address, use only the channels above.
> Do not invent or use third-party addresses.

### What to include in the report

- A description of the issue and what an attacker could achieve;
- The affected PGS version (e.g. v0.0.19) and game version, if relevant;
- Minimal reproduction steps, without exposing anyone else's data;
- Estimated impact and, if you have one, a suggested fix.

### What NOT to publish

- Proof of concept, exploit code, or technical details before a fix;
- APKs, signing keys, private logs, account data, or coordinates;
- Anyone's personal data.

### What happens next

Maintainers acknowledge receipt, assess the impact, and prepare a fix
privately. Public disclosure (if any) happens only after the fix is
available, with credit to the reporter if they want it.

### Scope

This policy covers the code and workflows in this repository (Android app,
tooling in `pgs/` and `tools/`, website in `website/`, workflows in
`.github/workflows/`). It does not cover third-party accounts, game servers,
or external services.
