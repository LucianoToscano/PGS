# Localização dos recursos de origem v0.3.9

Revisão de interface em 30/11/2026. As mudanças não alteram o protocolo nativo, chaves de preferências, nomes de rotas do usuário, IDs de Pokémon, pacote Android, assinatura ou arquivos de identidade.

- 71 novas chaves canônicas em 11 catálogos, incluindo rótulos das automações, Auto Max, PokéStop Tour, gatilhos VGP+, contador e Ovo da Sorte.
- Português (Brasil): rótulos e instruções revisados, escolhas, títulos, confirmação, mensagens GPX e campos numéricos.
- 25 chaves de ajuda, descrições ou escolhas complementares receberam tradução PT-BR e fallback inglês explícito nos demais idiomas; não se afirma tradução integral dos 11 idiomas.
- Mensagens nativas dinâmicas e resumos de contagem/progresso ainda podem aparecer em inglês. Mantêm-se os dados de jogo sem tradução arbitrária.
- Todos os catálogos Java são regenerados com a mesma ordem, escaping e blocos do gerador do projeto. A CI deve confirmar igualdade, placeholders e compilação dos controles.

O build da candidata v0.0.7 já estava autorizado e em execução a partir de `81729bbcf976ec61800ad7d7d8f2801a4c63c346` antes desta revisão. Estas alterações ficam em uma PR separada: nunca atribuir a tradução a um APK com outro commit nem substituir uma candidata retida. Caso a tradução precise entrar na mesma publicação, gerar e homologar uma nova candidata conforme o fluxo autorizado de versões.

## English

This is a source-only localization follow-up; the existing signed-candidate run is pinned to an earlier commit. Portuguese labels and help were expanded and core labels translated in the existing language set. Secondary English fallback and dynamic runtime text remain explicit limitations. No release or physical-device acceptance is implied.

## Revisão complementar antes da segunda candidata

Traduzidas as 25 chaves anteriormente marcadas como fallback em alemão, espanhol, francês, russo, italiano, chinês tradicional, neerlandês, tailandês e coreano. Acrescentados 25 modelos de texto para estados e contagens, totalizando 1428 chaves por catálogo. Resumos do Auto Max, Tour e VGP+ usam os valores estruturados; mensagens nativas conhecidas passam pela tradução exata. O indicador de fundo especial do IV usa a linguagem selecionada no PGS, por marcador opcional na configuração de apresentação, com compatibilidade para o formato anterior. Não alterados nomes de GPX, números ou IDs do jogo. Detalhes nativos ainda não catalogados mantêm o texto original, evitando substituir dados arbitrários ou diagnósticos; revisão visual e por falantes nativos pendentes.

## Estado publicado — 30/11/2026

PR #98 mesclada, build 46454169215 aprovado e APK público v0.0.7, código 2026111611, inclui os 11 catálogos de 1428 mensagens. Capturas e confirmação do responsável em 30/11/2026 demonstram o download pelo atualizador da v0.0.6 e a abertura do PGS v0.0.7. Homologação da atualização interna concluída. Login separado, funcionamento individual das ferramentas, revisão visual de idiomas e testes Root em aparelho não foram verificados independentemente. Os recibos originais permanecem intactos.
