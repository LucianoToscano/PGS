# Coleção offline PGS — candidata de homologação

Abra `tools/collection/index.html` a partir de um checkout do repositório, em navegador moderno. Se a política do navegador impedir scripts locais em file://, execute **somente no loopback**, a partir da raiz do checkout:

```sh
python -m http.server 8765 --bind 127.0.0.1 --directory tools/collection
```

Abra http://127.0.0.1:8765/. Não exponha o servidor à rede. O aplicativo não possui chamadas de rede nem armazenamento persistente; o CSP bloqueia conexões e scripts externos. O botão de exemplo contém apenas dados sintéticos.

## Contrato
Importa array JSON (incluindo o formato de exportação de 7sarus) ou objeto `{"schema":1,"records":[...]}`. Campos permitidos: dex (1–1025, obrigatório), name, speciesId (ID canônico fornecido explicitamente), cp, level ou levelHalf (duas vezes o nível), atk/def/hp (0–15), shadow, shiny, size (normal/xxl/xxs), background, specialMove, fast, charged (até dois ataques). Ausentes/-1 numéricos são desconhecidos, jamais zero. Não exporta apelidos nem identificadores de conta. Limites: 8 MiB de entrada e 20 mil registros, lotes de 250, prévia de até 100. Validação de cada registro antes de substituir a coleção em memória.

CSV geral com cabeçalho, aspas RFC 4180, proteção de fórmulas em texto; JSON preserva Unicode e caracteres de controle. PvPoke segue a ordem sem cabeçalho da origem: speciesId,fast,charged1,charged2,level,atk,def,hp. Não inventa formas ou níveis; exige identidade explícita, IVs e ataques, relata registros ignorados; os IDs ainda precisam ser conferidos no catálogo vigente do PvPoke. O segundo ataque ausente é `none`. Termos de busca do jogo em inglês, cópia manual; não executa ações no jogo.

## Evidências e escopo
- Central #283, #284, #448, #449, #140, #141, #142, #149: ferramenta independente para **arquivo local fornecido pelo responsável**, sem leitura nativa da bolsa, sem Android ou integração de menus.
- Referências: PGBR PR #22 e #251, PGBR PR #170 (prévia cancelável), 7sarus (fork de referência), commits e897afeb4f e 69e2f62c3d, branch feature/pokemon-dump. Implementação nova sem copiar binários ou alterar transportes.
- Teste do núcleo: `node pgs/test/pgs-collection-offline-test.cjs` (a suíte existente tools/check.py descobre automaticamente os arquivos -test.cjs).
- Validar a página em navegador e Android, arquivo autorizado de grande coleção, compatibilidade com a importação real PvPoke e integração de dados nativos separadamente. Nenhum APK, release ou configuração de usuário alterado.
