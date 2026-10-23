# Onda 1.0 Beta - Etapa 2: navegacao e base corrigida

Base funcional indicada pelo usuario: execucao 39890175464, commit 61172357c74900782b1a67fcf6a3e4ab9b89e316 (claude/onda-polish, 0.200.22.10b2).

A reaplicacao dos temas preserva a splash de agua (queda, respingos, ondulacoes, preenchimento e assinatura JoojDevs), o bloqueio global do flash azul e a reproducao temporaria de No aparelho. Nao transporta alteracoes de DSP da base usada na primeira entrega.

## Implementacao local

- Um unico elemento de navegacao, com identidade do app sem acao e cinco abas: Inicio, Pastas, Biblioteca, Configuracoes e Pesquisar.
- Barra flutuante no retrato e trilho esquerdo na paisagem, sem animacao da troca de posicao.
- Icones de 20 px, alvos de toque de pelo menos 44 x 44, rotulos em portugues e teclado horizontal/vertical.
- Areas seguras consideradas nos dois lados; conteudo horizontal com inicio em 96 px mais a area segura esquerda.
- Mesmos elementos DOM, aba, sessao e rolagem apos mudar a orientacao.
- Miniplayer separado da navegacao para evitar que seu container posicione o trilho; novos gestos de guardar pertencem a Etapa 3.
- Versao interna mantida em 0.200.22.10b2. Media3/ExoPlayer preservado.

## Verificacao executada antes da interrupcao da publicacao

- npm test: 256 testes aprovados.
- npm run test:integration: aprovado.
- beta10-navigation-browser.cjs: 12 cenarios (tres temas e quatro tamanhos), sem erros JavaScript; abas, geometria, teclado, rolagem, continuidade do DOM e ausencia de comandos de transporte; simulacao das duas areas seguras horizontais.
- beta10-water-browser.cjs: splash nos tres temas, partes da animacao e movimento reduzido aprovados.
- beta10-tokens-browser.cjs: seis cenarios, sem erros JavaScript ou falhas de contraste nos textos visiveis examinados.
- Ponte Android e areas seguras simuladas; continuidade de audio real e comportamento no aparelho ainda precisam de homologacao.

## Estado da entrega

A publicacao foi interrompida. Este checkpoint contem o codigo local. As branches remotas beta/1.0 e beta/1.0-tokens ainda apontam para as entregas anteriores. Ainda nao existe PR ou APK da Etapa 2.

Antes de publicar, repetir as verificacoes, consolidar os temas sobre a base correta preservando o historico e abrir beta/1.0-navegacao com PR para beta/1.0. Aguardar testes, compilacao, lint e assinatura Android. O APK anterior da Etapa 1 nao contem esta correcao.

## Teste no aparelho apos a compilacao

1. Conferir a splash de agua e tocar na Biblioteca sem flash azul.
2. Abrir cada uma das cinco abas nos tres temas.
3. Girar nas duas posicoes horizontais e retornar ao retrato; conferir aba, rolagem, areas seguras e reproducao.
4. Abrir e fechar o player: a navegacao deve sumir no player e retornar a mesma aba.
