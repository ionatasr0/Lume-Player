# Etapa 8 — Revisão final da 1.0 beta

Branch: beta/1.0-revisao, PR para beta/1.0. Base: Etapa 7 (beta/1.0-videos). Inclui as Etapas 4 a 7 enquanto os PRs delas não entram.

## Checklist

| Item | Resultado | Como foi conferido |
| --- | --- | --- |
| Tokens centralizados, sem cor solta | Passou | Teste onda20022: nenhum CSS além de design-tokens.css usa cor fixa |
| Navegação nas duas formas, com ícone do app | Passou | beta10-navigation-browser |
| Miniplayer guarda e volta; estado entre telas e na rotação | Passou | beta10-miniplayer-browser |
| Início, Pastas, Biblioteca e Pesquisar nas duas orientações | Passou | beta10-screens-browser |
| Player de música nas duas orientações; EQ abre o Audio Lab | Passou após correção | beta10-player-browser (correção abaixo) |
| Configurações com GitHub, desenvolvedor, versão, dispositivo e FAQ | Passou | beta10-settings-browser |
| Vídeos do aparelho e player de vídeo com gestos, travar e PiP | Passou | beta10-videos-browser |
| Áreas seguras nas duas rotações horizontais | Passou no navegador | Recuos simulados em beta10-screens e regras com `--safe-left`/`--safe-right` nas telas novas; falta conferir no aparelho |
| Rótulos de acessibilidade em botões só de ícone | Passou | Varredura de todos os botões visíveis nas 8 telas, nas duas orientações: nenhum sem nome |

## Correções nesta etapa

- **EQ do player.** Abria o equalizador de 10 bandas. Agora abre o Audio Lab (ou o Audio Lab Pro, quando ele está no comando); sem Audio Lab disponível, continua abrindo o equalizador. O equalizador de 10 bandas segue em Configurações.

## Versão

versionName 1.0-beta, versionCode 33 (manifest, build.gradle, ponte, package.json, build.py, diálogo Sobre). O nome usa hífen porque também vira o nome do APK. Notas em `docs/RELEASE-1.0-beta.md`.

## PRs da 1.0 beta

| PR | Etapa | Branch | Situação |
| --- | --- | --- | --- |
| #18 | 1 — Tokens e temas | beta/1.0-tokens | Incorporado |
| #19 | 2 — Navegação | beta/1.0-navegacao | Incorporado |
| #20 | 3 — Miniplayer | beta/1.0-miniplayer | Incorporado |
| #21 | 4 — Telas principais | beta/1.0-telas | Aberto |
| #22 | 5 — Player de música | beta/1.0-player | Aberto, depende do #21 |
| #23 | 6 — Configurações | beta/1.0-configuracoes | Aberto, depende do #22 |
| #24 | 7 — Vídeos | beta/1.0-videos | Aberto, depende do #23 |
| (este) | 8 — Revisão final | beta/1.0-revisao | Aberto, depende do #24 |

Ordem de incorporação: #21, #22, #23, #24 e este. Cada um foi feito em cima do anterior.

## Resumo para a auditoria

Web (app/src/main/assets/www):
- Camadas novas, carregadas antes de android-motion.css e design-tokens.css: player-beta.css/js, settings-beta.css/js, videos-beta.css/js.
- android-video.js reescrito (mantém as exportações antigas).
- app.js: inicialização das camadas, origem da fila (`markPlaybackOrigin`), galeria de vídeos, "Ouvir só o áudio", EQ → Audio Lab.
- design-tokens.css: cores do trilho do progresso e da alça do player.

Android:
- MainActivity: `deviceInfo`, `openLink` (só repo e issues), `copyText`, `deviceVideos`, `openDeviceVideo`, `requestVideoPermission`, `videoPip`, `enterPip`, `screenBrightness`, `setScreenBrightness`, `mediaVolume`, `setMediaVolume`, `chooseSubtitle`; rotas `native-video-thumb/`; PiP automático; brilho restaurado ao fechar o vídeo.
- DeviceVideos.java novo; ExternalOpen.registerVideo.
- Manifest: READ_MEDIA_VIDEO e supportsPictureInPicture; versão 1.0-beta (33).

Pontos de atenção:
- O código Android das Etapas 6 e 7 não foi compilado neste ambiente (sem Android SDK). A sintaxe passou no javac; os símbolos do Android não puderam ser conferidos.
- Testes que dependem de jsdom não rodaram aqui (pacote indisponível no ambiente). O teste 86 e o onda014152-browser já falhavam antes da Etapa 5.
- Legenda com o mesmo nome do vídeo não carrega sozinha (Android 13+ exige o seletor).

## Testar no aparelho

Seguir os roteiros das Etapas 4 a 7 e, em especial:
1. Build e instalação por cima da 0.200.22.10b2.
2. Permissões de vídeo e de áudio, negando e permitindo.
3. PiP, brilho e volume no player de vídeo.
4. As duas rotações horizontais com navegação por gestos e por 3 botões.
5. TalkBack em todas as telas.
