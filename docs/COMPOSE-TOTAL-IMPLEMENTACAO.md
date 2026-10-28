# Player musical em Compose — integração final

O player expandido, as letras embutidas na área da capa, o menu Mais opções, a fila e o miniplayer usam Compose automaticamente no Android. As ferramentas são coordenadas em Kotlin e reutilizam os backends nativos existentes. A WebView continua responsável por Home, Biblioteca, Pastas V2 e Audio Lab; não apresenta uma segunda interface musical como fallback.

## Base e histórico

Auditoria desta continuação: branch `labs/compose-total`, HEAD remoto e local `5359fe5c37d38faae0f0cb0eb54d29d834688da5`, árvore limpa. A branch remota `labs/player-1.0` continuava em `9ea070f190d5da143033e4c92c47d0a6473562e6`, já incorporada. Os oito commits K1 de NativeMediaRange, MusicStorage, AudioFileProbe e FloatPcmCheck foram preservados. O histórico registra Jonatas R. como autor, sem evidência que permita atribuí-los ao Grok. Nenhum trabalho paralelo foi sobrescrito e não houve merge na principal.

O número Android permanece 1.0.3/build 42; os hashes e o APK identificam esta implementação posterior. As referências usadas nesta continuação são as duas imagens aprovadas fornecidas em 27/10/2026: letras no lugar da capa e painel Mais opções. Aplicada a troca solicitada: Letras no canto superior direito, Equalizador na primeira linha do menu. Este relatório substitui as pendências de implementação do checkpoint documentado em `COMPOSE-TOTAL-AUDITORIA.md`.

## Componentes

| Componente | Implementação |
| --- | --- |
| Estado compartilhado | `NativePlayerSession`: observa os snapshots reais do PlaybackService, resolve metadados pelo catálogo, bookmark e fonte registrada e entrega o mesmo estado às duas superfícies. Comandos FIFO entram no protocolo existente; a UI não cria ExoPlayer, MediaSession ou serviço. Observação suspensa quando não há superfícies em STARTED. |
| Abertura e metadados | A seleção da biblioteca é transmitida como metadados, sem iniciar áudio. O estado ativo do serviço prevalece. Um bookmark não pode fornecer título/capa para outro ID. Duração real do serviço substitui a duração de preparação. |
| Capas e fundo | `NativePlayerArt` reutiliza AudioArt em I/O, com cache compartilhado de 12 MiB, chaves por ID/revisão/tamanho e paleta extraída uma vez por imagem. Miniatura, capa principal e próxima faixa não dependem de `<img>`. Gradiente e transição de cores preservados. |
| Player expandido | Layout fixo e responsivo, com controles reais, informações, progresso, favorito, aleatório, repetição e próxima faixa. Deslizar para baixo fecha; a página não possui rolagem. A barra de busca e a área das letras têm reconhecimento próprio. |
| Letras | `PlayerLyricsPanel`, parser Kotlin e NativeLyrics/LyricsRepository existentes. Capa reduzida e metadados no cabeçalho, verso atual branco, versos adjacentes atenuados, máscara de bordas, acompanhamento, busca por verso e compartilhamento de até quatro linhas. Alternância capa/letras dentro do player, preservando controles e PRÓXIMA FAIXA. |
| Regras de letras | Paridade com o comportamento web aprovado: pausas instrumentais, metadados LRC, múltiplos timestamps, tags por palavra, offset global, letras estáticas e limites. Prioridade original das fontes mantida; a escolha explícita de fonte pelo usuário é salva. Importação única dos ajustes antigos de sincronia, com ajustes nativos de 0,5 s entre −10 e +10 s. Sem serviço externo nem letras fictícias. |
| Mais opções | Painel próprio com altura fixa em 94,5% da área útil, cabeçalho com capa/título/artista/fechar, ícones, subtítulos, divisórias e os seis chips de velocidade. A lista pode rolar sem transformar o painel em outra modalidade de expansão. |
| Ferramentas | Timer de sono (incluindo tempo personalizado e fim da faixa), criação/adição à playlist, pasta de origem, artista, imagem de compartilhamento e galeria, corte/preview/toque, informações/edição do arquivo, velocidade 0,5×–2×, EQ e Forçar volume. Integração e apresentação em Kotlin; NativeShare, NativeTrimmer, MediaSaver, NativeEqualizer e NativeLyrics reutilizados. |
| Equalizador/Audio Lab | O EQ nativo usa o efeito existente. Se Audio Lab estiver no controle, isso é informado e há acesso à página atual do experimento correspondente. Nenhuma cadeia DSP foi reconstruída. |
| Fila | `NativeQueueScreen`: faixa atual e próximas com capas reais, duração restante, seleção, adição, remoção e reordenação por alça ou menu acessível. Alterações são enviadas à fila do serviço. A cópia local é apenas a projeção otimista da interação, não uma segunda fila persistida ou um segundo controlador. |
| Miniplayer | `NativeMiniHost`: uma ComposeView estável no FrameLayout da MainActivity, mantida ao trocar abas. Capa, título, artista, play/pausa, próxima, fila e progresso. O gesto de ocultar/restaurar é nativo, com preferência preservada. Gestos horizontais básicos mantidos; não foi implementada a transição lateral do Onda Smooth. |
| Vinil | A preferência existente é transmitida ao player nativo; disco e capa são renderizados em Compose. Rotação opcional apenas durante reprodução, com animações habilitadas e a superfície ativa. Não abre a interface musical antiga. |

O compartilhamento só prepara a imagem e abre o seletor do Android quando solicitado. O corte reutiliza o Transformer existente e salva outro arquivo; não modifica o áudio original. Uma exportação em andamento continua sujeita ao ciclo de vida do backend existente e é cancelada se a Activity for destruída.

## Playlists e preservação dos dados

`PlayerLibraryStore` usa SQLite nativo como autoridade das playlists. A importação do IndexedDB é feita em staging, preservando IDs, nomes, ordem das faixas, timestamps, capas binárias e templates. O marcador de conclusão só é gravado junto com a confirmação transacional da quantidade importada. Interrupção ou erro não ativa dados parciais; os registros originais não são apagados.

A Biblioteca web lê a mesma autoridade nativa por um adaptador de armazenamento. Edições usam revisão otimista para impedir que um editor antigo apague uma adição feita no player. O IndexedDB é mantido como backup e recebe os registros ao retornar da interface nativa. Falha na leitura do banco antigo adia a importação, em vez de considerá-lo vazio. O catálogo nativo adicional contém somente uma projeção de metadados para seleção e resolução das ferramentas, sem copiar arquivos musicais ou substituir o Library Engine.

O JavaScript desse adaptador pertence à integração da Biblioteca ainda web e à exportação inicial dos dados. As ferramentas do player não consultam nem executam lógica JavaScript. A navegação para Pastas/Audio Lab entrega somente um destino já resolvido em Kotlin ao navegador das telas preservadas.

## Limites da integração e limpeza

O miniplayer não é inserido no DOM. A shell fornece apenas a geometria de seu espaço e preferências de apresentação; a ComposeView usa o estado nativo. A posição é obtida de offsets de layout dentro do contêiner, sem copiar a transformação animada do antigo cartão. Diálogos web e vídeo ocultam essa superfície. O recorte da Home existente considera esse espaço reservado, mesmo com o placeholder HTML invisível.

No Android, os inicializadores de player, letras, fila, menu, animações da capa e gestos web substituídos não são executados. As rotas antigas de retorno para ferramentas/fila e as bridges exclusivas de letras, story e corte foram removidas da MainActivity. Os módulos HTML/CSS/JS ainda necessários ao produto de navegador e aos sistemas compartilhados permanecem no repositório; não são uma alternativa de player musical no APK.

Há um ajuste mínimo no PlaybackService: um comando de fila publica uma nova projeção somente quando fila/repetição/aleatório realmente mudam, inclusive em pausa. Isso evita estado antigo na UI e não altera reprodução, seleção de fontes, DSP, configuração do ExoPlayer ou sessão. O teste de projeção confere repetição em pausa e a mesma MediaSession. NativeModeStore existente faz a reconciliação das alterações com a Biblioteca, sem reenviar estado antigo durante a adoção de uma atualização nativa.

Nenhuma mudança em OndaAudioController, Audio Lab/Pro, Fade, DSP, decodificadores, Library Engine, registro de arquivos ou configuração da reprodução em segundo plano. Favoritos e controles externos continuam usando os proprietários existentes.

## Validação

Resultados locais da entrega:

- `npm test`: 327 aprovados, zero falhas.
- Gradle `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug`: sucesso; 257 testes Android, zero falhas/erros.
- Lint: zero erros, 88 avisos. Entre os avisos novos há dois StaticFieldLeak conservadores sobre singletons que recebem exclusivamente `applicationContext`; não guardam Activity. Não foi executado profiler de memória.
- Integração JSDOM geral e integração da entrada Compose: aprovadas. Abertura automática, ausência de seletor, nenhum fallback musical em falha e nenhuma alteração de transporte ao abrir.
- Geometria do miniplayer: contêiner estável apesar da transformação do filho, ocultação para diálogo e atualização após mudança de viewport; aprovada em JSDOM.
- UI Compose: controles/seek, exclusão de gestos na barra, fechamento para baixo, ausência de rolagem da página, letras, menu/EQ/velocidade, fila, miniplayer e swipe básico. Nove combinações de tema e dimensões no player normal. Capturas de letras, menu e fila examinadas.
- Persistência: importação interrompida não ativa dados parciais, preservação de IDs/capas/timestamps/ordem, deduplicação e bloqueio de editor antigo; aprovados. Fixture de paridade LRC conferida tanto no Kotlin quanto no JavaScript.
- `tests/flac-native/run.py`: todas as verificações com arquivos FLAC/MP3 e classes reais compiladas aprovadas.
- APK: assinatura v2, alinhamento de 4 bytes e igualdade dos assets atuais com os empacotados verificados; classes dos componentes nativos presentes no DEX.
- Chromium local não executado: download do navegador bloqueado pela política de rede. O fluxo de shell permanece na CI, cujo resultado remoto é separado destes resultados locais.

Capturas usam fixtures de teste, não simulam uma reprodução física.

APK: `Onda-Player-Compose-Total-Experimental.apk`, 16.420.108 bytes.
SHA-256: `60ac5ddb175928773b16907cb9bea865c121044ba68efa51125c5acee6cfd509`.

Não foram realizados testes no M34, Bluetooth, tela bloqueada física, permissões SAF/SD reais ou exportação por codecs do aparelho. Não há medição de FPS, Perfetto ou latência de abertura que sustente promessa de ganho de desempenho. O refinamento de abertura a partir do miniplayer, transições laterais de capas, animações de menus e demais ajustes de fluidez pertence ao Onda Smooth.

## Arquivos

Principais arquivos novos: `NativePlayerSession.kt`, `NativePlayerTools.kt`, `PlayerLibraryStore.kt`, `PlayerToolsUi.kt`, `PlayerLyricsPanel.kt`, `NativeQueueScreen.kt`, `NativeMiniHost.kt`, `android-player-library.js` e `android-native-chrome.js`.

Integrações atualizadas: `OndaPlayerActivity.kt`, `ExpandedPlayerScreen.kt`, `PlayerLyrics.kt`, `MainActivity.java`, o caso observacional de fila em `PlaybackService.java`, `player_ids.xml`, `app.js`, `android-media.js`, `playlists.js`, `miniplayer.css`, `player-beta.css` e o cálculo de reserva do miniplayer em `android-compose-home.js`.

Testes: `ExpandedPlayerTest.kt`, `PlayerLibraryStoreTest.kt`, `PlayerProjectionTest.java`, `NativeQueueEditsTest.kt`, `PlayerLyricsParityTest.kt`, `PlayerLyricsTest.kt`, fixtures de paridade, `player-library.test.js`, `native-chrome.test.js`, integração Alpha9 e atualização dos testes antigos que exigiam bridges removidas. Os históricos de auditoria e correspondência dos hashes locais/publicados são mantidos na documentação.
