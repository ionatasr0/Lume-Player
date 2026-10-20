# Onda Player 0.14.2.1 Alpha — notificação, segurar para pular e temporizador

- `versionName` **0.14.2.1-alpha** · `versionCode` **22** (instala por cima da 0.14.2, mesma chave).
- Branch `onda-0.14.2.1`, sobre `onda-0.14.2`. Motor continua **MediaPlayer**; sem dependências novas, sem rede.

## Notificação: Aleatório e Favoritar

- Android 13 ou mais novo: o player de mídia do sistema mostra Anterior, Play e Próxima mais dois botões vindos de ações personalizadas da sessão (`PlaybackState.CustomAction`): **Aleatório** e **Favoritar**. A posição dos dois botões extras depende do fabricante.
- Android 8 a 12: a notificação recebe as mesmas ações (Aleatório | Anterior | Play | Próxima | Favoritar); recolhida mostra os três do meio.
- Ícones mudam com o estado: setas simples/em quadrado cheio para Aleatório, coração vazio/cheio para Favoritar.
- Aleatório pela notificação mantém a música atual tocando e embaralha o resto; desligar volta à ordem original (faixas adicionadas depois ficam no fim).
- Funciona com o app fechado: o serviço guarda o que mudou (`NativeModeStore`) e o app aplica uma vez ao abrir ou na hora, se estiver aberto. Favoritar ou ligar o aleatório no app também atualiza a notificação.

## Segurar Anterior/Próxima

- Segurar **Próxima** avança 5 s; segurar **Anterior** volta 5 s. O primeiro salto vem em 0,42 s e continua a cada 0,38 s enquanto o dedo fica no botão; uma bolha mostra o total (+10 s, −15 s…).
- Soltar depois de segurar não troca de faixa. O toque curto continua igual. Arrastar o dedo para longe cancela.
- Vale no player expandido e no mini player. Nunca passa do início nem do fim (para 0,5 s antes do fim).

## Temporizador

- Botão **Timer** ao lado de **Letras**. Opções: 15 min, 30 min, 45 min, 1 h, 1 h 30, 2 h e **Fim desta música**; **Desligar temporizador** aparece quando está ativo.
- Quem conta é o serviço nativo (funciona com a tela apagada e o app fechado). Nos últimos 12 s o volume desce até zero e a música pausa; o volume volta ao normal para a próxima vez.
- "Fim desta música" para quando a faixa acaba e deixa a próxima pronta, sem tocar.
- Se o prazo acabar com a música já pausada, o temporizador só desliga. O botão mostra o tempo restante (ex.: "25 min").
- Escolhido antes do primeiro play, vale assim que a música começar.

## Testes

- `tests/onda01421.test.js`: pulo de 5 s, rótulos do timer, fila com aleatório/ordem/favoritas, mudanças da notificação lidas uma vez, timer pelo serviço, `PlayerModesPolicyTest` (Java), ações da notificação e do serviço.
- `tests/integration/onda01421-browser.cjs` (`npm run test:extras`): segurar no player e no mini player, toque curto, Timer completo, favorita/aleatório nos dois sentidos, layout em 360×800, 800×360, 320×568 e 1280×800.
- Suítes anteriores (onda014, onda0141, onda0142, onda013, player-layout, library-engine) passando.

## Para testar no aparelho

1. Notificação e tela bloqueada: tocar Aleatório e Favoritar; abrir o app e ver o coração e o botão Aleatório iguais.
2. Fechar o app (tirar dos recentes) com música tocando, favoritar pela notificação, abrir o app: a música está nas Favoritas.
3. Segurar Próxima/Anterior no player e no mini player; tocar rápido continua trocando de faixa; nada de menu ao segurar.
4. Timer de 15 min com a tela apagada: o volume desce e pausa. "Fim desta música": para no fim e a próxima fica pronta.
5. Bluetooth/fone: os botões do fone continuam funcionando como antes.
