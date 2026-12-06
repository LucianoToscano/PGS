# 12 — Riscos, segurança e legal

- **Owner:** Luciano Toscano
- **Última revisão:** 2026-12-06
- **Fonte(s):** `THIRD_PARTY.md`, `THIRD_PARTY_LICENSES.md`, `CONTRIBUTING.md`, `docs/PGS_BRANDING_AUDIT.md`, `CHANGELOG.md` (aviso v0.2.2), `~/workspace/pgs-p0/03-governanca/SECURITY.md` (preparado, ainda não publicado)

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
