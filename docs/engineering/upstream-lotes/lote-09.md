# Lote 9 · revisão de paridade da v0.3.13

A tag de referência é [a4bb16a](https://github.com/jpitty03/PGRazor/releases/tag/v0.3.13). A comparação inclui a main do projeto após a #240 (`a6ffaa6`) e o manual na #247. Este lote depende da #247 para usar as mesmas seções e os mesmos geradores. A Central #578 trata do treino e a #320 dos testes de compatibilidade. Nearby (#575) e contas (#576) pertencem a outros itens.

| Item | Implementação e evidência | Cobertura restante |
| --- | --- | --- |
| Modo de bolso · 4e866b8 | `ProximityPocketMode.apply` usa uma janela própria, recebe o toque e conserva o foco da atividade. `PocketModePolicy` mantém o intervalo de 500 ms. `PocketModePolicyTest` exercita toque, retirada do sensor e reinício. | Testar barras, recorte de câmera, perda de foco e restauração no aparelho. |
| Pular cenas e diálogo de amizade na reide · ef0bc21 | O perfil selecionado nesta branch é 0.439.0. A #243 identifica o perfil 0.441.0 como candidato não verificado. | As extensões para a nova base estão pendentes. |
| Menu rápido · bd2a3a8 | `QuickMenu.CUSTOMIZABLE` já tem 17 entradas. O ID 13 abre `GiftBatchDialog` por `Pad.onGifts`. O ID 16 alterna `SmartCatchSettings.setShinyOnly`. `ControlSettingsTest` e `SettingsBackupRulesTest` cobrem ordem e visibilidade. | Exercitar os dois atalhos no aparelho. |
| Mateo · 0850c62, 3b23f87, bd69110 | A #242 contém a janela de busca associada à rota e à troca. O seu histórico já inclui a #240. | Pin e retirada do cartão Vivillon, encontro em ginásio fechado e cache das cenas seguem pendentes. A #242 ainda depende de auditoria. |
| Treino · 53b8e3f | `dailies.cpp` usa `TrainingResultPoll`, com relógio monotônico e reinício por sessão. `dailies_policy_test.cpp` cobre primeiro ciclo, limite e reinício. | Otimização parcial. O lote limita consultas pelo resultado. O cache de outras cenas e a medição de fluidez em aparelho estão pendentes. |

Os testes locais exercitam a política Java, o controlador com simulações e a política C++. O adaptador de janela compila contra a API 36. A compilação local não simula o gerenciador de janelas Android. Os dois manuais foram regenerados e os 11 catálogos foram conferidos. A verificação de CI do commit está na aba Checks da PR. Nenhuma etapa desta matriz recebeu E5.
