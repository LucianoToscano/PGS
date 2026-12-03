# Logos oficiais — PGS · Pokémon GO Spoofers

Identidade oficial adotada em 30/11/2026. Os originais PNG são copiados sem redesenho, sem compressão com perdas e sem alteração de pixels. O CI verifica o SHA-256 em `tools/pgs_branding_audit.py`.

| Uso | Arquivo no repositório | Resolução | SHA-256 original |
|---|---|---|---|
| Escudo / favicon / navegação / botão flutuante | `website/public/pgs-shield.png` | 1536 × 1536 | `2ec36185070caa74c8b950319e21d7003edebb59bc6db6509ecf59f968716066` |
| Logo principal — assinatura branca vazada com texto fino | `website/public/pgs-full.png` | 4096 × 4096 | `ff6b4ea72b6b519894c21804eb03e7b01a799b7fd3ce5a2c3dc6c6e5d5cbb01b` |
| Wordmark horizontal complementar | `website/public/pgs-wordmark.png` | 4096 × 1704 | `8ad6e5d80075145154ebfc343d91469da970fa7cfa729b9f6e31479307d4b29e` |

## Arquivos originais do Google Drive

- [01 - Logos e Assinaturas (identidade oficial)](https://drive.google.com/drive/folders/12y3GCFLBNQ38u0vfwQJ5-DbAppTr3AOn)
- [02 - Logos Alternativos (identidade anterior preservada)](https://drive.google.com/drive/folders/1yelSGb2dDbRlpq3lvjwfFKSZk93jb3j8)
- Escudo branco: https://drive.google.com/file/d/1VdMvI-UnKt6WXF8ZjauiDptEAnkyYRBL/view?usp=drivesdk
- Logo principal: https://drive.google.com/file/d/1r5u6AxT6e19TZDVqqyH4DFa8__AANaSw/view?usp=drivesdk
- Wordmark: https://drive.google.com/file/d/1-QTkF2sxFsHsILOYfCZZ0yUIDXUSV_Di/view?usp=drivesdk

## Atualização de 30/11/2026 — escudo transparente da Central e do aplicativo

O novo arquivo oficial para o botão flutuante do aplicativo é `pgs/branding/pgs-shield.webp`: WebP RGBA, 1254 × 1254, fornecido diretamente pelo responsável. SHA-256 `bbe9c2fbf0e864ab48f6a122358d206443a0ff7113dc7544b20c5187f0ae9e76`. O mesmo original é servido na Central PGS pelo caminho `/central/pgs-logo-oficial-37e4409d.webp`. O PNG anterior e os demais recursos do website ficam preservados; não houve pedido de troca da assinatura completa ou do site público. O APK v0.0.8 assinado permanece intacto; esta alteração entra na próxima candidata após CI.

## Como usar

- A assinatura completa é a imagem principal nos READMEs, na página inicial e na prévia social. Para ícones pequenos, use o escudo branco da mesma família.
- As três cópias PNG em `pgs/branding/` são idênticas às de `website/public/`. As versões SVG de compatibilidade incorporam o escudo oficial.
- A próxima compilação usa o WebP transparente no botão flutuante de 48 dp, mantendo sombra lateral, amostragem, fallback textual, arraste, clique, indicador de estado e joystick.
- O instalador Root usa um monograma próprio; não altera o ícone do jogo instalado.
- A versão, o package Android e o certificado de assinatura são independentes destas imagens.

**Validação pendente:** execução do CI, publicação do website, compilação e verificação em aparelho. APKs anteriormente publicados não são modificados.
