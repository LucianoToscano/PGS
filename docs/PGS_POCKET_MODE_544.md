# PGS #544 — Modo bolso por proximidade

Base PGS: 931e4da3e75993495ef180879f4820cd30f49a91. Referência de comportamento: https://github.com/jpitty03/PGRazor/pull/35 (voidfrz; PR ainda aberto).

Revisão de origem: o diff de SettingsBackupRules.java contém duas declarações corrompidas de require; não importar. O wake lock parcial sem timeout também não foi adotado.

Implementação independente: opção em Exibição e desempenho > Uso de bateria, desligada por padrão, por conta, sem nova permissão ou alteração no transporte nativo. Sensor válido e janela em primeiro plano, cobertura contínua por 500 ms, sobreposição preta e brilho mínimo. Descobrir ou tocar restaura a imagem; toque suprime a nova cobertura até afastar o sensor. Perda de foco, menu aberto, desativação, encerramento do Pad e sensor inválido restauram o estado. FLAG_KEEP_SCREEN_ON só enquanto coberto; não mantém CPU acordada em segundo plano. Não é desligamento físico da tela.

Aceite: CI e compilação de controles, regressão de preferência/backup, teste no Android com sensor presente/ausente, cobertura breve/prolongada, toque, chamada, bloqueio, troca de conta, Shundo black screen, navegação e restauração de brilho. Medir consumo antes de declarar benefício. Sem APK ou homologação física nesta entrega.
