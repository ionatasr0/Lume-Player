# Etapa 5 — Player de música

Branch: beta/1.0-player, PR para beta/1.0. Base: Etapa 4 (beta/1.0-telas, PR #21), ainda não incorporada em beta/1.0 quando esta etapa foi feita. Versão preservada em 0.200.22.10b2.

## Mudanças

- Cabeçalho: fechar (círculo de 44dp) à esquerda, "TOCANDO DE" com a origem da fila no centro e EQ à direita. Nesta etapa o EQ ainda abria o equalizador de 10 bandas; a Etapa 8 fez ele abrir o Audio Lab. A logo e a saudação saem do player.
- Origem da fila: ao tocar a partir de uma lista (pasta, álbum, artista, playlist, favoritas, busca, Início), o nome da tela ou do título visível fica guardado e aparece no cabeçalho. Sem origem conhecida, mostra "Minha Biblioteca".
- Capa limitada a 300dp no retrato e 316dp na paisagem, raio 24.
- Título em uma linha (26dp no retrato, 28dp na paisagem), favoritar em círculo de 44dp, artista e selo de qualidade na mesma linha. Status, álbum, onda decorativa, origem do arquivo e volume do player ficam escondidos no modo música.
- Progresso com trilho de 4dp, preenchimento e bolinha de 14dp na cor do texto; tempos em 11,5dp.
- Tocar/pausar com 66dp no retrato e 58dp na paisagem.
- Letras, Timer, Playlist e Mais viram quatro botões iguais de 44dp, raio 14, fundo do player.
- Próxima faixa: card de 66dp e raio 22 no rodapé do retrato. Na paisagem, o mesmo botão entra na fileira de ações como quarto botão, mais largo, e Mais vai para os três pontos do cabeçalho (abre o mesmo menu).

Cores novas (trilho do progresso e alça) ficam em design-tokens.css, com equivalentes Escuro, Clássico e Branco. Motor de áudio, Media3, Audio Lab, letras e fila não foram alterados; o modo Letras continua com o layout próprio.

## Arquivos

- app/src/main/assets/www/player-beta.css e player-beta.js
- app/src/main/assets/www/app.js (inicialização e registro da origem ao tocar uma lista), index.html, design-tokens.css e sw.js
- package.json
- tests/player-beta.test.js e tests/integration/beta10-player-browser.cjs

## Verificação

Navegador com 12 combinações de tema e tamanho (390×844, 844×390, 320×740, 740×320): ordem e tamanho do cabeçalho, logo escondida, capa, favoritar, artista e selo na mesma linha, tocar/pausar, quatro ações numa linha de 44dp, posição da próxima faixa, sem rolagem horizontal e sem comandos de reprodução disparados pelo layout. Também: três pontos abrem o menu Mais, a próxima faixa abre a fila de dentro da fileira, a rotação devolve o card ao rodapé e mantém o mesmo nó de mídia, o modo Letras abre e fecha, e tocar uma pasta mostra o nome dela em "TOCANDO DE".

Regressões: navegação, miniplayer, telas, temas e splash continuam passando. Os testes que dependem de jsdom não rodaram neste ambiente (pacote indisponível); o teste 86 já falhava antes desta etapa.

## Testar no aparelho

1. Abrir o player com música tocando nos três temas, nas duas orientações.
2. Tocar uma pasta, um álbum, uma playlist e uma busca; conferir "TOCANDO DE" em cada caso.
3. Girar o aparelho com o player aberto: a música não reinicia e a próxima faixa muda de lugar.
4. Na paisagem, abrir Mais pelos três pontos e a fila pela próxima faixa.
5. EQ abre o equalizador (Audio Lab a partir da Etapa 8); Letras, Timer e Playlist funcionam como antes.
6. TalkBack: fechar, EQ, três pontos e favoritar com rótulos.
