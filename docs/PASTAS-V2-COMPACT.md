# Pastas V2 Compact

Base auditada: `labs/pastas-v2-full-compose`, `f4716858cec5c03ec9bb9b7f66b709cfa4648815`, sem alterações pendentes. Branch isolada: `labs/pastas-v2-compact`.

## Diagnóstico das capturas

As duas capturas do usuário mostram a marca do shell acima da raiz SD e da pasta Download. A logo não pertence a PastasScreen: ela é `.app-shell > .topbar > .mobile-brand`, em index.html. main-screens.css mantinha o cabeçalho compartilhado em display:flex também na rota folders. Em retrato, a soma dos paddings e conteúdo reservava 100 px CSS; em paisagem, 74 px. ComposePastasHost recebia um viewport começando depois dessa área, e PastasScreen acrescentava mais 20 dp.

A barra de status já é tratada em WebViewPresentation.installInsets: o FrameLayout recebe os insets do sistema e os consome para seus filhos. Não era necessário somar outro statusBarsPadding no Compose ou outro safe-top ao viewport.

## Correção

- `main-screens.css`: regra restrita a `body[data-section=folders]` remove a topbar inteira do fluxo com display:none. Isso elimina logo, contêiner, paddings e altura reservada, em qualquer armazenamento ou profundidade, inclusive enquanto um diálogo está aberto. Não depende de chave experimental, profundidade do diretório ou acknowledgement nativo.
- `PastasScreen.kt`: padding superior da lista de 20 para 12 dp; intervalo entre cabeçalho interno e mosaico de 24 para 16 dp. Áreas de toque, tamanhos de cabeçalhos, tipografia, mosaicos, botões e reserva inferior foram mantidos.
- ComposePastasHost e o adaptador de geometria existentes passam a receber y=0 automaticamente após o colapso do shell; não precisaram ser modificados. A área segura Android permanece aplicada uma única vez.
- A hierarquia de Voltar já estava implementada corretamente e foi preservada. Não houve alteração de ViewModel, dados, permissões, Library Engine, FLAC, Media3, fila, inclusão/favoritos, miniplayer ou navegação inferior.

## Antes/depois medido

| Caso | Topbar antes | Topbar depois | Início do viewport antes → depois |
| --- | --- | --- | --- |
| Retrato 360×740, 390×844, 412×915 | 100 px CSS | 0 | 100 → 0 |
| Paisagem 844×390 | 74 px CSS | 0 | 74 → 0 |
| Retrato com safe-top CSS simulado de 24 px | 124 px CSS | 0 | 124 → 0 |

As quatro dimensões foram executadas nos temas dark, classic e light: 12 combinações. A altura da Home foi medida antes e depois de cada visita e permaneceu igual. As posições e dimensões de miniplayer e navegação também permaneceram iguais. Os links de marca não ficaram visíveis em Pastas.

Os testes Compose verificaram raiz Interno e SD, pasta musical, diretórios comuns e quatro níveis de navegação (Music/A/B/C), retorno até a raiz/Home e alternância de armazenamento. O título da raiz fica dentro dos primeiros 24 dp da área útil; o controle Voltar interno, dentro dos primeiros 12 dp, com pelo menos 44 dp de toque. Em tela 360×740, a última faixa pôde ser rolada para cima da reserva inferior existente de 170 dp.

As evidências locais estão em `app/build/reports/pastas-compact/`: before-shell.json, after-shell.json e capturas do shell, da raiz, SD, pasta interna e última faixa em tela pequena. As capturas Compose foram inspecionadas visualmente; usam arquivos e placeholders de teste. O navegador verifica a geometria do shell e da ponte, sem fingir que renderiza a camada Compose. A comparação com as capturas do usuário considerou a faixa de logo e o espaço recuperado, sem tratar imagens de aparelhos distintos como equivalentes em pixels.

## Arquivos adicionais

`PastasCompactTest.kt` e `tests/integration/pastas-compact-browser.cjs` fornecem as verificações acima. A CI executa o novo teste de navegador e inclui suas evidências no artefato de relatórios. Este documento e SHA256SUMS.txt registram a entrega.

Não houve instalação em aparelho físico nem medição de FPS. A validação no dispositivo com a coleção musical real permanece pendente.

## Entrega verificada

- `python3 build.py`: debug/release compilados; 321 testes Android aprovados, zero falhas/erros/skips. Lint: 0 erros, 113 avisos e 1 hint, sem aumento em relação à base. Assinatura v2, zipalign e separação do laboratório debug/release verificados.
- `npm test`: 333 testes JavaScript aprovados, zero falhas.
- Chromium: pastas-compact (12 combinações + área segura), compose-pastas, compose-home e compose-library aprovados, sem erros de página.
- Conferência de escopo: somente main-screens.css e PastasScreen.kt diferem na pasta de produto. Os demais arquivos alterados são teste, CI, este relatório e checksum.
- APK: `Onda-Player-Pastas-V2-Compact.apk`, 17.062.731 bytes. SHA-256: `032a9e7b8e7edeca8d79aa64f595efbf70f8fed8d3856cdfb3a93e1191315dcb`. Asset CSS conferido byte a byte no pacote. Application ID, versão e chave preservados. O checksum do APK gerado na CI pode diferir e acompanha seu próprio artefato.
