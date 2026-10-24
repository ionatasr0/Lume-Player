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

## Bugs do aparelho e desempenho (rodada 2)

Bugs relatados com prints do aparelho:

- **Caixa escura atrás da capa no player.** O limite de 300dp estava só na imagem; a área da capa, dimensionada pelo layout, ficava maior e mostrava o fundo ao lado e embaixo. O limite agora vai na área, e a imagem a preenche.
- **Conteúdo aparecendo embaixo da próxima faixa.** Com a tela de ponta a ponta (targetSdk 36), o player não reservava a barra de navegação do Android. O rodapé do player e a fila agora somam `--safe-bottom`.
- **Pastas › No aparelho sem usar a largura toda.** O `body` é flex e a área das telas encolhia até a largura do conteúdo; com linhas curtas, sobrava espaço à direita. A área agora ocupa a largura toda.

Travamentos (medidos no navegador com 3000 músicas e CPU 4× mais lenta; a lentidão já existia antes da Etapa 4):

| Ação | Antes | Depois |
| --- | --- | --- |
| Abrir o app (tarefas longas) | 708 ms | 59 ms |
| Trocar entre as 5 abas | 7,5 s (pior: 2,9 s) | 0,8 s (pior: 0,2 s) |
| Rolar a busca | 3,8 s (pior: 3,6 s) | 0,3 s (pior: 0,2 s) |
| Girar a tela | 770 ms | 250 ms |

O que mudou:
- `text-compare.js`: comparadores `Intl.Collator` criados uma vez. `localeCompare` com opções criava um comparador a cada comparação em pastas, artistas, gêneros, álbuns, fixados, Explorer e ordenação. A ordem é a mesma (teste `text-compare.test.js`).
- Normalização de acentos com cache (`memoText`) em artistas/gêneros, fixados e busca.
- Lista de músicas: entram as linhas que cobrem a tela e a posição da rolagem; as próximas, em lotes de 120, quando a rolagem chega perto do fim. Linhas fora da tela usam `content-visibility:auto`.
- Galeria de vídeos: primeiros 40 cartões e o resto ao rolar; a contagem de vídeos não lê o aparelho na abertura do app (leitura feita depois, com o app livre).

## Bugs do aparelho e visual (rodada 3)

- **Faixa sobrando em cima da fila.** O cabeçalho novo do player (`display:flex`) passava por cima da regra que escondia cabeçalho e alça na página "Próximas músicas". Agora os dois saem na fila.
- **Fundo do player barrento.** A capa desfocada era rasterizada com saturação de 70% e coberta por um véu de 62–94% na cor do player (marrom no Escuro, verde no Clássico). Agora a capa entra com saturação de 150% e um véu neutro mais leve (22% em cima, 78% embaixo, onde ficam os controles); no Branco, véu claro. Com capa no fundo, botões, cartões e o trilho do progresso viram vidro translúcido. Tokens em design-tokens.css (`--color-ambient-scrim-rgb`, `--ambient-scrim-*`).
- **Letras.** Linhas em peso 800, maiores no retrato (24–32dp), a atual acesa e as outras a 34%.
- **Vinil verde no Clássico e branco no Branco.** O disco usava as cores do tema. Agora é preto em todos os temas, com sombra própria (tokens `--color-vinyl-*` e `--shadow-vinyl`).

Conferido em beta10-player-browser (novas asserções: cabeçalho e alça somem na fila; vinil escuro nos três temas) e em prints com capa colorida nos três temas, retrato e paisagem. beta10-navigation-browser e onda013-browser falham igual sem estas mudanças.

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
