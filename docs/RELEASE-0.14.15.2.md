# Onda Player 0.14.15.2

versionName **0.14.15.2** · versionCode **31** (instala por cima da 0.14.15.1). Foco: estética e velocidade.

## Abertura
- Começa no primeiro quadro da tela (`android-launch-early.js`), antes do app terminar de carregar por trás.
- A onda do logo se desenha, o "onda." entra, as ondas sobem, a frase aparece; na saída, o app sobe por baixo.
- Continua respeitando "Animações" desligado e o movimento reduzido do Android. Toque para pular.

## Deslizar entre as telas
- No Início, deslize para a esquerda → Minha Biblioteca; para a direita → Configurações (e de volta).
- A tela acompanha o dedo; arrasto curto volta para o lugar; na ponta (sem tela vizinha) ela resiste.
- **Correção**: no celular o gesto era cancelado logo no começo. Ao capturar o toque, o Chrome tira a "captura implícita" do elemento tocado e esse aviso subia até a superfície do gesto, que se cancelava. Agora só a captura da própria superfície conta. O mesmo foi corrigido no gesto das abas.

## Player
- Capa um pouco menor (até 80% da largura) em telas altas no retrato.
- Nome da música numa linha só: quando passa das bordas, rola sem emenda, volta ao começo e **espera 6,5 s** antes de rolar de novo. O texto do elemento continua o nome uma vez só (a cópia é do `::after`).

## Vídeos (MP4)
- Biblioteca → **Vídeos**: miniaturas (um quadro do vídeo, gerado no aparelho e guardado no cache), duração, formato e tamanho.
- "Escolher vídeos" abre o seletor do Android só com vídeos. A busca automática continua só de áudio, para não encher a biblioteca com vídeos da câmera.
- **Player de vídeo** próprio: tela cheia sem as barras do sistema, tela acesa, toque mostra/esconde os controles, toque duplo nas laterais volta/avança 10 s, velocidade (1× a 2×), preencher a tela, girar e continuar de onde parou. Abrir um vídeo pausa a música.
- Vídeos ficam à parte: não entram em Músicas, álbuns, pastas, fila nem Mais tocadas. ⋮ → "Tirar do Onda" (o arquivo continua no aparelho).

## Abrir com Onda
- O Onda aparece em "Abrir com" para áudio e vídeo (FLAC, MP3, OGG, MP4…) vindos de outros apps: WhatsApp, Arquivos, Drive.
- Áudio toca no player com título, artista e capa do arquivo. Ele não entra na biblioteca nem é copiado.
- Vídeo abre no player de vídeo.
- O Onda passou a ser uma tarefa única (`singleTask`): abrir um arquivo de fora não cria um segundo Onda.

## Velocidade
- Trocar de música não varre mais a lista inteira para achar a linha atual; a fila usa um mapa por id.
- As pastas (Início) ficam guardadas até a biblioteca mudar.
- Os controles de tempo são procurados uma vez só, em vez de a cada atualização.
- Listas longas (músicas, álbuns, vídeos) só desenham o que está na tela.
- Medido com CPU 4× mais lenta e 400 músicas:
  - script ao trocar de música: ~340 ms → ~170 ms;
  - recálculo de estilo ao abrir o player: ~173 ms → ~121 ms;
  - recálculo de estilo ao fechar o player: ~105 ms → ~85 ms.

## Arquivos
- Novos (web): `android-launch-early.js`, `android-marquee.js`, `android-video.js`, `android-video.css`, `android-fluid.css`.
- Novos (nativo): `ExternalOpen.java`, `NativeThumbs.java`.
- Alterados: `MainActivity` (Abrir com, `videoMode`, `videoOrientation`, miniaturas, seletor de vídeos), `NativeMediaStream`, `OndaAudioController`, `AndroidManifest` (filtros VIEW, `singleTask`), `navigation.js`, `interface-motion.js`, `android-launch.js`, `music-discovery-ui.js`, `app.js`, `index.html`.
- Testes: `tests/onda014152.test.js`, `tests/integration/onda014152-browser.cjs` (com `tests/fixtures/onda-test-video.webm`), `Onda014152Test.java`.

## Para conferir no aparelho
- No WhatsApp, abra um FLAC ou MP4 → "Abrir com" → Onda Player (dá para marcar "Sempre").
- Vídeo: girar, tela cheia, toque duplo nas laterais.
- Deslizar no Início para a Biblioteca e para as Configurações.
