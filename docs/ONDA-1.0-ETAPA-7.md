# Etapa 7 — Vídeos

Branch: beta/1.0-videos, PR para beta/1.0. Base: Etapa 6 (beta/1.0-configuracoes, PR #23), sobre as Etapas 5 (#22) e 4 (#21).

## Biblioteca › Vídeos

- Lista os vídeos da memória do aparelho pela MediaStore. Só leitura: nada é copiado, movido, apagado ou cadastrado na biblioteca. Cada vídeo vira um registro da sessão apenas quando é aberto, pelo mesmo caminho do "Abrir com Onda".
- Permissão: READ_MEDIA_VIDEO no Android 13 ou mais novo; leitura de armazenamento nas versões anteriores. Sem permissão, a tela explica e mostra Permitir acesso.
- A linha Vídeos da Biblioteca conta os vídeos do aparelho mais os que já tinham sido adicionados.
- Cabeçalho com contagem, ordenação (Mais recentes, Nome, Duração) e filtro por pasta.
- Grade 16:9 com raio 14, duração em pílula preta a 70%, título e pasta. Duas colunas na vertical, quatro na horizontal.
- Estados vazios: sem permissão, sem vídeos, sem resultado na pasta ou na busca.
- Os vídeos escolhidos manualmente nas versões anteriores continuam abaixo, em "Adicionados ao Onda", com o botão Escolher vídeos.

## Player de vídeo

- Vertical: vídeo 16:9 no topo com barra de 3dp sempre visível; controles por cima (fechar, legendas, velocidade, mais; −10, tocar/pausar, +10; tempo, busca e tela cheia). Abaixo: nome, metadados (pasta, resolução, formato, tamanho), Ouvir só o áudio, Legendas, Miniatura (PiP) e "Mais da pasta".
- Horizontal: tela cheia sem hotbar nem miniplayer. Topo com voltar, nome, metadados, CC, velocidade e mais; centro com −10, tocar/pausar e +10; rodapé com busca e a fileira travar tela, Ouvir só o áudio, proporção (Ajustar / Preencher / Original), PiP e girar.
- Gestos: toque mostra e esconde (somem em 3 s tocando); toque duplo nas laterais pula 10 s; arrastar na vertical muda o brilho (esquerda) ou o volume (direita); arrastar na horizontal busca mostrando o tempo de destino; pinça alterna Ajustar e Preencher.
- Travar tela: esconde tudo e ignora gestos; só o cadeado fica na borda esquerda.
- PiP: botão e menu; ao sair do app com o vídeo aberto, entra em PiP sozinho. Em PiP só o vídeo aparece.
- Legendas: o usuário escolhe um arquivo .srt ou .vtt; o CC liga e desliga.
- Ouvir só o áudio: o mesmo arquivo vai para o player de música (sem entrar na biblioteca) e o vídeo fecha.
- Abrir um vídeo pausa a música; ao fechar, ela não volta sozinha. O vídeo continua de onde parou.

Não foi feito: carregar sozinho um .srt com o mesmo nome na mesma pasta. No Android 13 ou mais novo, ler arquivos que não são mídia exige escolher pelo seletor; por isso a legenda é sempre escolhida pelo usuário.

## Android

- DeviceVideos.java (novo): lista da MediaStore (até 2000 vídeos), registro para tocar e miniatura em `native-video-thumb/<id>.jpg` (cache em `cache/video-thumbs`).
- ExternalOpen.registerVideo.
- MainActivity: `deviceVideos()`, `openDeviceVideo(id)`, `requestVideoPermission()` (resposta em `__ondaVideoPermission`), `videoPip(auto,largura,altura)`, `enterPip()`, `screenBrightness()`, `setScreenBrightness(nível)`, `mediaVolume()`, `setMediaVolume(nível)`, `chooseSubtitle(id)` (resposta em `__ondaSubtitle`, até 1 MB). PiP automático em onUserLeaveHint e aviso em `__ondaPip`. O brilho volta ao do sistema e o PiP automático desliga quando o vídeo fecha.
- Manifest: permissão READ_MEDIA_VIDEO e `supportsPictureInPicture` na MainActivity.

Nada disso foi compilado neste ambiente (sem Android SDK); a sintaxe foi conferida com javac. Conferir no build.

## Arquivos

- app/src/main/assets/www/android-video.js (player reescrito, mesmas exportações de antes mais as novas), videos-beta.js e videos-beta.css
- app/src/main/assets/www/app.js, index.html e sw.js
- app/src/main/java/com/interbus/ondaplayer/DeviceVideos.java, ExternalOpen.java e MainActivity.java
- app/src/main/AndroidManifest.xml
- package.json
- tests/videos-beta.test.js e tests/integration/beta10-videos-browser.cjs

## Verificação

Navegador: galeria nos três temas e duas orientações (colunas, durações, sem rolagem lateral), filtro por pasta, ordenação, estado sem permissão e retorno da permissão, abertura com pausa da música e registro do vídeo, layout vertical e horizontal, velocidade, proporção, brilho, volume, alvo da busca por arrasto, travar e destravar, legenda carregada e exibida, PiP, Ouvir só o áudio indo para o player de música e desligamento do PiP e do modo vídeo ao fechar. O servidor de teste não aceita pedidos parciais, então a busca por arrasto é conferida pelo tempo de destino, não pela posição final.

Regressões de navegação, temas, miniplayer, telas, player e Configurações continuam passando. O teste antigo onda014152-browser já falhava antes desta etapa (espera um elemento da abertura que mudou).

## Testar no aparelho

1. Abrir Biblioteca › Vídeos, negar e depois permitir o acesso.
2. Conferir miniaturas, durações, ordenação e filtro por pasta com vídeos reais.
3. Abrir um vídeo com música tocando; girar; usar brilho, volume, busca, pinça, travar e destravar.
4. Sair do app com o vídeo tocando e conferir o PiP; voltar.
5. Escolher um .srt e um .vtt.
6. Ouvir só o áudio de um clipe e conferir que ele não entra na biblioteca.
7. Fechar o vídeo e conferir que o brilho voltou ao do sistema.
