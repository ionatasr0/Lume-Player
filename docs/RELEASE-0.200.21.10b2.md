# Onda Player 0.200.21.10b2 (build 2 de 21/10)

`versionName` **0.200.21.10b2**, `versionCode` **27**. Instala por cima da b1. Mesma chave e mesmo `applicationId`.

## Pedidos do aparelho

| Pedido | Como ficou |
|---|---|
| Fade só na saída | O experimento virou **Fade de saída**: nos últimos segundos (0,5 s a 12 s) o volume desce até o fim. O começo da música não muda mais (o fade de entrada saiu, inclusive ao voltar da pausa). Músicas curtas ou de duração desconhecida não recebem fade. |
| Passada de música travando | Medido com 400 músicas e a CPU desacelerada 4×: o trabalho de script por troca de música caiu de **~2.000 ms para ~100 ms**. Motivos e correções abaixo. |
| Passada por gesto travando | O gesto usa o mesmo caminho da troca pelo botão (já otimizado na b1: a capa não segue o dedo). Com a troca mais leve, deslizar também ficou leve. |
| Pastas mais destacadas | A aba **Pastas** vem logo depois de **Todas**. Em "Todas" aparece no topo a fileira **Suas pastas**, com atalho direto para cada uma. |
| Mover pastas | Em Pastas, o botão **Organizar** mostra setas para subir e descer cada pasta. A ordem fica salva e vale também para a fileira e para o Início. |
| Cartão no Início | Dentro de uma pasta, **Fixar no Início**. A pasta aparece em **Suas pastas** no Início, com capa e número de músicas, e um toque abre a pasta. |
| Player subindo/descendo | Ao abrir o player, o trabalho de estilo caiu de **~450 ms para ~75 ms**. Ao fechar, de **~300 ms para ~50 ms** (mesmas condições). |

## O que travava (e o que mudou)

1. **Cada play/pausa/troca redesenhava a biblioteca inteira.** Isso refazia o HTML de todas as linhas, todos os álbuns e as pastas. Agora só as duas linhas que mudam (a que tocava e a nova) são atualizadas.
2. **Fila, Início e Biblioteca eram redesenhados mesmo escondidos atrás do player.** Agora ficam marcados para redesenhar e são atualizados quando aparecem: a fila ao abrir "Próximas músicas", o Início e a Biblioteca quando o player desce, com o app ocioso.
3. **Agrupar álbuns normalizava todos os nomes de novo a cada vez.** Agora o resultado fica guardado por faixa.
4. **Animações liam o CSS (`getComputedStyle`) a cada troca.** Agora a leitura fica guardada.
5. **Abrir o player recalculava o estilo da página inteira duas vezes:**
   - `inert` no fundo: trocado por `aria-hidden`, com o foco do teclado preso no player;
   - a classe `bar-hidden`, que muda uma variável herdada: não muda mais só por abrir o player, já que o dock some de qualquer jeito.

## Testes
- `tests/onda200.test.js`: novos casos b2 para pastas (ordem, mover, fixar), fade só na saída e regras de desempenho, para que nada volte a redesenhar tudo.
- `tests/integration/onda200-browser.cjs`: aba Pastas depois de Todas; atalho em Todas; Organizar com a ordem salva; Fixar no Início; abrir pelo Início; Fade de saída.
- `Onda200Test` (Robolectric): curva do fade só na saída.
- Também passam onda01424, home, 012, 014, 0141, 0142, 01421, 01422, 01423, player-layout, launch, library-engine e 013.

## Conferir no aparelho
1. Trocar de música várias vezes seguidas, pelo botão e deslizando a capa, com a biblioteca grande.
2. Abrir e fechar o player várias vezes (tocando no mini player e arrastando).
3. Fade de saída com 6 s: deixar a música acabar. A próxima deve começar no volume normal.
4. Pastas: Organizar, fixar uma no Início e abrir pelo cartão.
