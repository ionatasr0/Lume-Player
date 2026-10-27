# Onda V2 — Etapa 5: Player

Branch `v2/etapa-5-player`, cumulativa sobre `v2/etapa-3-inicio`, commit `5d0062813f38745664f22276114d157283777bc2`. A Etapa 4 não foi declarada implementada: esta execução atende à autorização direta para a Etapa 5 e preserva as etapas V2 existentes.

## Diagnóstico

A captura recebida mostra o player Compose experimental, que contém uma coluna com `verticalScroll` e não implementa o gesto para recolher. As etapas V2 anteriores mantinham essa tela isolada para trabalhar apenas em WebView. Não foi alterado `OndaPlayerActivity.kt`: a correção conecta a abertura do áudio ao player WebView V2 e conserva o serviço Media3 existente.

## Correções

- `app.js`: apenas o padrão da opção de apresentação `nativePlayer` mudou para `false` em `setExpanded`. A ponte nativa de transporte, fontes, fila e gerenciamento de dados não foi alterada. É a ligação de apresentação necessária para que o APK abra a superfície V2, em vez da tela experimental que aparecia na captura.
- `player-beta.css`: player e página musical limitados à altura útil do WebView, sem rolagem vertical; artista e metadados alinhados à esquerda, sob o título; Mais na linha do título; preservação dos tamanhos mínimos dos controles e de layouts horizontais.
- `player-beta.js`: reaproveita o botão Mais e seus listeners; reposiciona A seguir na horizontal, sem duplicar a fila ou recriar elementos de áudio.
- `index.html` e `android-player-tools.js`: letras, timer, playlist, pasta e artista acessíveis no menu Mais. Informações, compartilhar, cortar áudio, velocidade e volume forçado continuam disponíveis. Os botões internos de letras/timer/playlist foram preservados para chamar seus controladores existentes.
- `android-ambient.js`: amostra de 32×32 para extrair cor, cache limitado e gradiente com tokens do tema. Removidos o raster desfocado, blur de canvas e geração de data URL. Eventos tardios de capas anteriores não podem substituir o fundo atual.
- `tests/integration/beta10-player-browser.cjs`: regressão atualizada para as ações no menu, alinhamento, ausência de rolagem, abertura WebView mesmo com a ponte `openNativePlayer` disponível e arraste com eventos reais de toque CDP.

Motor, Media3/ExoPlayer, FLAC, DSP, notificações, dados, implementação de letras, permissões, fontes de capas, código nativo e build/CI permanecem intactos. O Início V2 da Etapa 3 foi preservado. Listas da fila, menus e letras mantêm sua própria rolagem quando necessária; a página principal da música não rola.

## Testes locais

- 307 testes JavaScript: aprovados, zero falhas.
- Integração JSDOM: aprovada; preservação de biblioteca, IDs, reprodução, playlists e favoritos.
- Player em Chromium: 12 combinações de tema/tamanho (390×844, 844×390, 320×740 e 740×320; dark/classic/light). Cabeçalho, capa, controles, menu, A seguir, fila, letras, Audio Lab, origem e rotação aprovados.
- Eventos de toque via CDP: deslizar para cima não rola a página; deslizar para baixo recolhe o player. Os comandos de áudio antes/depois do recolhimento são iguais; o mesmo elemento de mídia é preservado.
- Ponte de APK simulada: `openNativePlayer` existe no teste e não é chamada para abrir o áudio V2.
- QA adicional de paleta em Chromium: gradiente válido, reuso de cache, descarte de imagem atrasada, amostras limitadas, nenhum raster/data URL e modo de fundo desligado aprovados. Uma tentativa desse QA em JSDOM não interpretou a sintaxe CSS moderna do gradiente; o comportamento foi verificado no Chromium real, sem mudar o CSS para satisfazer o parser do JSDOM.
- Inspeção visual das capturas dark/390 e light/320: artista alinhado ao título, Mais ao lado do favorito, controles dentro da tela.
- `git diff --check` e sintaxe JavaScript: aprovados.

## Limites

Os testes de toque são de navegador com ponte de áudio simulada, não de aparelho Android. Não se declara teste físico no M34, reprodução real de MP3/FLAC, notificação ou medição de FPS/PSS. A substituição da superfície preserva o motor, mas a validação física do gesto e do retorno em segundo plano permanece necessária.

A compilação final, assinatura e artefatos são registrados abaixo quando confirmados pela CI.

## CI e entrega confirmadas

Commit compilado: `1e8a96bed032f4443b331c24b1579a5920493f6b`.
Árvore fonte local/remota idêntica: `51a312be610c25c33a787884a8739fe3a37b58aa`.
CI: https://github.com/ionatasr0/Onda-Player/actions/runs/40428020455.

- Job de navegador: aprovado, dez scripts incluindo a regressão atualizada do player.
- JavaScript: 307 testes aprovados e integração aprovada.
- Android: debug/release e 236 testes nativos aprovados, zero falhas/ignorados.
- Gradle: BUILD SUCCESSFUL in 4m 51s.
- Lint: zero erros, 84 avisos e 2 hints. Não se declara lint sem avisos.
- Digests dos ZIPs de APK e relatórios conferidos contra os digests do GitHub.
- APK extraído do artefato final e assinatura v2 verificada, um signatário.

APK: `Onda-Player-V2-Etapa5.apk`, 14644638 bytes.
SHA-256: `beb29c8c4ca114a29d8213008ef22f469561bf615256505728a588572d168040`.
Artefato: https://github.com/ionatasr0/Onda-Player/actions/runs/40428020455/artifacts/12700144625.

Versão, applicationId e chave de teste da base foram mantidos. Este é um APK experimental para validar no aparelho o novo fluxo WebView. A atualização deste relatório não altera os arquivos compilados. Não houve teste físico Android.
