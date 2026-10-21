# Onda Player 0.14.2 — letras que não se perdem e movimento polido

## Versão e base

- `versionName`: **0.14.2** · `versionCode`: **21** (instala por cima da 0.14.1, versionCode 20, com a mesma chave `signing/onda-test.keystore`).
- Branch `onda-0.14.2`, sobre `onda-0.14.1-letras-share` (PR #2). Letras e Onda Share continuam.
- Motor de áudio inalterado: `PlaybackService` segue com **android.media.MediaPlayer**. Sem dependências novas, sem rede.
- Quatro commits, um por item: pausas, verso não volta, horizontal, animações.

## 1. Pausas da letra (`android-lyrics.js`, `android-share.js`, `android-lyrics.css`)

`parseLrc` marca `isPause: true` em linhas vazias ou só com pontuação/símbolos (`...`, `…`, `—`, `-`, `♪`, `♫`, `•`; regra: nenhuma letra nem número em qualquer alfabeto). A pausa continua na linha do tempo (tira o destaque do verso anterior na hora certa e recebe a rolagem), mas aparece como um marcador **•••** de 20 px com opacidade baixa; enquanto está ativa, os três pontos pulsam devagar. No Share as pausas não aparecem nem podem ser escolhidas, e o limite de 4 linhas conta só versos com texto. Letra sem tempos: linhas em branco viram um respiro de 14 px.

## 2. O verso destacado não volta para trás (`android-lyrics.js`, `android-media.js`)

Novo relógio `advanceClock(exibido, amostra, reset)`: enquanto toca sem seek, o tempo exibido só avança — uma amostra do MediaPlayer que chega atrás do valor interpolado é segurada até o áudio alcançar. Volta para trás apenas com **seeking/seeked**, fim, troca de faixa (`emptied`/`loadstart`), toque num verso, ou queda real maior que **1,5 s**. O `currentTime` do bridge agora emite `seeking` → `timeupdate` → `seeked`, como um elemento de mídia de verdade.

## 3. Letra na horizontal (`android-player-polish.css`)

Em qualquer altura na horizontal: fonte `clamp(16px, 4.2vh, 22px)`, padding vertical 5 px, line-height 1,3 e padding inferior da lista de 22 % (era 40 %). Tablet deitado (≥ 900 × 601) passa a usar as duas colunas dos celulares deitados: letra à esquerda, música e controles à direita.

| Tela | Área da letra | Versos visíveis |
|---|---|---|
| 360 × 800 | 247 px | 3 (versos longos quebram em 2 linhas) |
| 800 × 360 | 137 px | 3 |
| 1280 × 800 (tablet) | 520 px | 10 (antes: 4, coluna estreita) |
| 800 × 1280 (tablet em pé) | 677 px | 12 |

## 4. Movimento (`android-motion.css`, `android-motion.js`, ajustes em letras e fundo)

Tokens únicos em `android-motion.css` (lidos também pelo JS): `--ease-out` `cubic-bezier(.22,1,.36,1)`, `--ease-in`, `--ease-in-out`, `--ease-spring`, `--dur-fast` 140 ms, `--dur-med` 280 ms, `--dur-slow` 420 ms, `--dur-lyric` 350 ms, `--dur-ambient` 1400 ms, `--stagger` 30 ms.

- **Letras:** verso ativo vai de `scale(1)` a `scale(1.04)` a partir da esquerda, com cor/opacidade em 350 ms. A opacidade dos outros versos depende da distância (1 → 0,62 → 0,47 → 0,37 → 0,31; passados × 0,82); só ~11 versos em volta do ativo são reescritos quando ele muda. A rolagem até o verso usa animação própria (ease-out quártico, 380–720 ms conforme a distância) no lugar do `smooth` do navegador; um toque cancela na hora. Ao abrir as letras, só os versos visíveis entram em cascata (fade + 14 px, 30 ms entre eles, no máximo 14).
- **Player:** ao abrir, cabeçalho, capa/letra, título, barra, controles e queixo sobem em cascata junto com a folha (que já tinha entrada de 340 ms e saída de 180–300 ms). Capa ↔ Letras ↔ Vinil: quem chega entra com fade + escala/deslocamento; quem sai some na hora, e o modo muda sem atraso. Começar a arrastar o player conclui na hora qualquer entrada ainda em andamento.
- **Troca de faixa:** a capa anterior sai deslizando por baixo da nova dentro da moldura (para a esquerda em Próxima, para a direita em Anterior); título e artista entram com slide curto; no mini player, título e capa também.
- **Botões:** afundam para 0,94 em 90 ms e voltam com leve elástico (player, mini player e botões de diálogos). Play/pausa: o ícone novo entra girando de leve.
- **Progresso:** ao arrastar, o ponto cresce 1,6× e a trilha engrossa (scale). A barra cheia não anima mais a largura a cada atualização (era reflow por quadro).
- **Diálogos** (Share, EQ, adicionar letra e os demais): entram com fade + subida curta em 420 ms e saem em 140 ms; enquanto saem não recebem toques. WebView sem suporte a `@starting-style` só abre e fecha, sem animação.
- **Fundo ambiente:** troca de capa em crossfade de 1,4 s — a capa nova entra por cima e a anterior só some depois, sem "buraco" escuro no meio. A primeira capa aparece em 420 ms.

Regras: só `transform` e `opacity` se movem (cor dos botões/versos troca por transição de pintura); nada anima blur, largura, altura ou `top`; nenhuma leitura de layout por quadro. Com **Animações** desligado ou `prefers-reduced-motion`: nada se desloca nem escala, só trocas de opacidade de até 140 ms. Nada do movimento envia comando de áudio.

## Testes

- `npm test`: 176 testes (o `music-discovery` File/Blob falha só no Node 22 local; o CI usa Node 24); novos em `tests/onda0141.test.js` (pausas, Share só com versos, relógio que não volta) e `tests/onda0142.test.js` (opacidade por distância, easing da rolagem, tokens, só transform/opacity, movimento reduzido, nenhum comando de áudio, versão 0.14.2/21).
- Navegador (Chromium): `onda014`, `onda0141` (agora espera o layout depois de girar — corrige a falha intermitente "space to read lyrics" — e confere a fonte na horizontal e o crossfade do fundo), `onda013`, `onda012`, `player-layout`, `library-engine`, `launch`.
- `tests/integration/onda0142-browser.cjs` (`npm run test:motion`): roda tudo com animações ligadas e desligadas e confere cascatas, verso ativo 1,04, opacidade por distância, rolagem em quadros (reduzido: salto direto), capa anterior saindo, ícone de play, progresso, diálogo entrando/saindo sem bloquear toques; desligado = só opacidade.

### Arraste do player

Durante o arraste o app escrevia `--pull-progress` no painel inteiro; como variável CSS herdada, isso recalculava o estilo de todo o player a cada quadro, e a alça animava a largura (layout). Agora a variável fica só na alça, que estica por `scaleX`. Entradas de animação em andamento terminam na hora quando o dedo começa a arrastar, e a rolagem da letra vai direto ao destino durante o gesto.

Trabalho no thread principal durante um arraste real de 60 quadros (gesto do app, música tocando, Chromium por software, 390 × 844, média de 2 execuções; antes = 0.14.1 com os itens 1–3):

| Modo | Layouts antes → depois | Recalc. de estilo (ms) | Tarefas (ms) |
|---|---|---|---|
| Clássico | 90 → 9 | 347 → 66 | 557 → 205 |
| Letras | 99 → 12 | 446 → 74 | 740 → 265 |
| Vinil | 89 → 8 | 365 → 66 | 593 → 206 |
| Clássico Glass | 96 → 10 | 399 → 53 | 582 → 181 |
| Letras Glass | 100 → 13 | 470 → 79 | 749 → 289 |
| Vinil Glass | 93 → 9 | 392 → 56 | 580 → 190 |

A mediana do tempo de quadro ficou igual ou menor em todos os modos; o p90 no Chromium por software varia em degraus de 16,7 ms entre execuções e ficou dentro dessa variação. `onda013-browser.cjs --performance` agora espera a folha parar antes de cada medição (o retorno do arraste anterior às vezes ainda estava animando e o gesto era recusado, inclusive na 0.14.1).

## Para testar no aparelho

1. Música com LRC que tenha linhas vazias ou `...`/`♪`: o **•••** aparece pequeno e pulsa na pausa; o verso anterior apaga na hora certa.
2. MP3 VBR com letra sincronizada: o destaque nunca pisca de volta para o verso anterior. Seek pela barra e toque num verso continuam voltando normalmente.
3. Celular deitado e tablet (deitado e em pé): mais versos visíveis, nada sobreposto, sem rolagem do player.
4. Abrir/fechar o player, alternar Letras, trocar Capa/Vinil nas Configurações, Próxima/Anterior, play/pausa, arrastar a barra, abrir EQ/Share/adicionar letra: tudo fluido, sem travar.
5. Arrastar o player para baixo logo depois de abrir, em Clássico, Letras e Vinil, com Glass ligado e desligado.
6. Configurações > Animações desligado (e "Remover animações" do Android): sem movimento, só fades curtos.
7. Instalar por cima da 0.14.1 sem perder biblioteca, letras guardadas, favoritas e configurações.
