# Miniplayer, fila, Pastas favoritadas e rapidez

Base: `labs/pastas-v2-compact-playback-kotlin` (`30b09ff`). Sem alterações em `PlaybackService.kt`, Media3/ExoPlayer, MediaSession, AudioSink ou configurações de áudio.

## Miniplayer ao fechar o player

Causa: o miniplayer fica invisível enquanto o player está aberto (`SmoothPlayerHandoff.expanded`). Ao fechar, a superfície do player encolhia até o lugar do miniplayer, mas sem título nem botões. O miniplayer só voltava em `onDestroy`, depois que a janela do player já tinha sumido. Por um instante ficava um buraco, e depois o miniplayer aparecia de uma vez: o "pisca".

Correção:
- No primeiro quadro do fechamento, o miniplayer real volta a ser desenhado por baixo. Ele fica coberto pela superfície opaca que está encolhendo.
- No último trecho da animação, a superfície e a capa compartilhada somem gradualmente, revelando o miniplayer que já está ali.
- Se a pessoa segurar o player no meio do fechamento, o miniplayer volta a ficar escondido.
- `finish()` também libera o miniplayer, para o caso de saídas sem animação. Um player reaberto rápido não fica mais escondido pelo `onDestroy` atrasado da instância anterior.

## Fila

- **"Fica aqui"**: enquanto uma música é arrastada, o lugar onde ela vai ficar aparece como um espaço com fundo e contorno na cor de destaque. A música erguida segue o dedo por cima desse espaço.
- **Vibração leve** ao pegar a música e a cada troca de posição.
- **Cancelava sozinho**: o arrasto era desfeito sempre que a música tocando mudava, inclusive quando uma faixa terminava no meio do gesto. Agora ele só é cancelado se a própria música arrastada sair da fila ou começar a tocar.
- **Desfazia sozinho depois de soltar**: se o serviço demorava mais de 2 s para confirmar a nova ordem, a fila voltava à ordem antiga. O prazo passou para 5 s.
- **Ia muito rápido**: a rolagem automática nas bordas chegava a cerca de 770 dp/s. Agora a área da borda é maior (72 dp) e a velocidade cresce de forma proporcional até 520 dp/s.
- A lista "A seguir" só é recalculada quando a fila ou a faixa atual mudam.

## Pastas favoritadas

Tocar numa pasta favoritada (na lista ou no cartão da Biblioteca) abre a mesma página de Pastas, com **Tocar**, **Aleatório** e **Estrela**. Voltar retorna para Pastas favoritadas, não para o início da Biblioteca. Álbuns e outras seleções da Biblioteca também passaram a usar os botões Tocar/Aleatório no formato de Pastas.

## Tempo até começar a tocar

- **Pastas**: as músicas iam para o player em lotes de 40, e cada lote esperava uma ida e volta ao WebView antes do próximo. Numa pasta de 1.000 músicas eram 25 esperas antes do primeiro som. Agora os lotes, de 100, são preparados fora da thread principal e enviados juntos; só o último é aguardado.
- **Biblioteca e fila**: depois de trocar de faixa, o redesenho do Início e da Biblioteca passou para logo depois do comando de tocar. Antes, esse trabalho atrasava o comando. As configurações continuam sendo salvas na hora, para a fila e a origem das músicas nunca ficarem defasadas.

## Gestos e resposta imediata

- Deslizar entre Início, Biblioteca e Pastas aceita também um deslize curto e rápido, com a mesma regra dos cartões do player (distância ou velocidade). O deslize longo continua igual.
- Os cartões de pasta do Início e o miniplayer respondem ao toque na hora, com uma leve redução de escala.

## Testes

- `QueueHandoffGesturesTest.kt`: espaço "Fica aqui" durante o arrasto, arrasto que sobrevive à troca de faixa, miniplayer liberado no primeiro quadro do fechamento e deslize rápido versus lento.
- `tests/integration/compose-pastas-browser.cjs`: Pastas favoritadas abre Pastas com `origin:'files'` e volta para a mesma lista.

Não houve teste em aparelho físico. A sensação de velocidade e o fim do "pisca" precisam ser conferidos no celular.

## Correções seguintes

- **"No aparelho" abria a última pasta**: com *Todas as músicas do aparelho* aberta, a página ainda considerava a última pasta visitada como pasta atual e mostrava o nome dela no topo. Agora *Todas as músicas* nunca tem pasta atual, e "No aparelho" no Início sempre abre essa lista do zero.
- **Entrada nas pastas brusca**: abrir uma pasta desliza a lista da direita e voltar desliza da esquerda, com um esmaecimento curto (260 ms, desaceleração suave). Antes eram 14 dp sem esmaecimento.
- **Piscada e "Lendo armazenamento…" ao baixar o player**: ao voltar para o app, Pastas relia todo o armazenamento. Agora só relê quando o Android avisou que algo mudou. Releituras em segundo plano não mostram mais o aviso nem desativam Tocar/Aleatório; o aviso só aparece na primeira leitura.
- **Letras**: cada abertura do player começa na capa (girar a tela mantém as letras). Fechar o player com as letras abertas volta para a capa e faz a mesma animação de fechamento de sempre.
- **Fila pelo miniplayer abria o player junto**: o botão de fila abre só a fila, por cima do app. Ao fechá-la, ela desce e o miniplayer aparece, sem passar pelo player expandido.
