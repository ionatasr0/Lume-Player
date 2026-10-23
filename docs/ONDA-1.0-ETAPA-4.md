# Etapa 4 — Telas principais

Branch: beta/1.0-telas, PR para beta/1.0. Base: Etapa 3 incorporada em f516bd5c14fc90d7b5bc9da64a8f49f4de654302. Versao preservada em 0.200.22.10b2, originada da execucao 39890175464 / commit 6117235, com splash de agua e correcao do flash azul.

## Mudancas

- Wordmark a 46dp do topo no retrato e 22dp na paisagem, respeitando areas seguras. Conteudo horizontal comeca depois do trilho.
- Inicio conserva a estrutura vertical. Na paisagem usa saudacao de 42dp, Personalizar a direita e cards Onda Labs/Sua Onda lado a lado com intervalo de 10dp e altura minima de 196dp.
- Pastas usa seletor de 46dp, botoes Tocar/Aleatorio e linhas de 64dp com seta. Na paisagem, introducao de 290dp e lista a direita, separadas por 28dp. A busca, a arvore, os menus e a fila da pasta continuam operacionais. No aparelho conserva o Explorer e sua adicao explicita.
- Biblioteca conserva categorias em bloco no retrato, com linhas de 54dp. Na paisagem, categorias em duas colunas com botoes de 48dp e painel de fixados de 270dp. Os quatro atalhos usam os dados e a persistencia existentes.
- Pesquisar usa campo de 48dp, linhas de 66dp no retrato e duas colunas de linhas de 62dp na paisagem. Cabecalho horizontal integra titulo, busca, ordenacao e menu. Selos exibem os formatos fornecidos pelos arquivos; formato desconhecido nao recebe selo inventado.
- Trocar para a aba Biblioteca retorna a sua colecao de categorias. Rotacao muda apenas a apresentacao, sem recriar busca, seletor ou audio.
- Teclado funciona no seletor de fontes por setas, Home e End. Controles mantem area de toque minima de 44dp e rotulos em portugues.

Cores ficam em tokens semanticos com equivalentes Escuro, Classico e Branco. Espaco inferior continua 190dp no retrato e 110dp na paisagem. Media3/ExoPlayer, DSP, letras e acesso nativo aos arquivos nao foram modificados.

## Arquivos

- app/src/main/assets/www/main-screens.css e main-screens.js
- app/src/main/assets/www/app.js, index.html, design-tokens.css e sw.js
- package.json
- tests/main-screens.test.js e integration/beta10-screens-browser.cjs
- tests/onda-polish.test.js (contagem de musicas exclui arquivos temporarios e videos)

## Verificacao

260 testes automatizados, integracao JSDOM da biblioteca e navegador com 12 combinacoes de tema/dimensao (390x844, 844x390, 320x740, 740x320). As quatro telas sao verificadas em cada combinacao. Biblioteca de teste com 48 arquivos, quatro formatos e duas pastas. Cobertura de busca, ordenacao, fixacao de artista, selecao de fonte, fila da pasta, rotacao com consulta e rolagem preservadas e areas seguras simuladas. Os controles de layout nao enviam comandos de transporte; Tocar envia a fila esperada pelo caminho de reproducao existente.

Regressoes: navegacao, miniplayer, temas/contraste e splash. A ponte Android e simulada nos testes de navegador.

## Testar no aparelho

1. Abrir as quatro telas nos tres temas, girando nas duas posicoes horizontais.
2. Pesquisar, ordenar e abrir o menu de uma faixa; girar com uma busca preenchida e com a lista rolada.
3. Entrar numa subpasta, pesquisar e tocar; alternar Na biblioteca/No aparelho. Conferir que ouvir no aparelho nao adiciona automaticamente.
4. Fixar um artista, album, musica e playlist; testar os atalhos e confirmar persistencia apos reabrir.
5. Com musica tocando, navegar e girar; guardar/restaurar o miniplayer. Conferir splash de agua e ausencia do flash azul.
6. Conferir gestos do sistema, navegacao de tres botoes e TalkBack, incluindo rotulos dos controles.

Pendente: homologacao fisica Android de audio continuo, permissoes/arquivos reais, areas seguras OEM e TalkBack. A Etapa 5 (player de musica) nao faz parte desta entrega.
