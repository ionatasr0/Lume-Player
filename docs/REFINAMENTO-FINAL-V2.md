# Refinamento final V2

Base auditada: `labs/player-smooth-v2`, `914f71850150cd748670abd0ed77b20cd1bdc92a`, árvore limpa. Trabalho isolado em `labs/refinamento-final-v2`; sem merge na main.

## Referências e escopo

As quatro imagens fornecidas foram examinadas antes de editar. Imagens 1 e 3 são as referências aprovadas; 2 e 4 mostram a regressão. Playlist: barra voltar/PLAYLIST/busca, mosaico quadrado grande centralizado, autoria, nome, contagem e duração em coluna, duas ações principais largas, Editar/Fixar secundários e faixas. Favoritas: título em duas linhas, voltar/busca/ordenação/menu, resumo, dois botões largos, estado vazio com nota musical e importação. Os controles genéricos de categorias, busca permanente e ações em texto foram removidos somente dessas apresentações.

As duas telas já eram Compose: o problema era a reutilização indiscriminada do cabeçalho genérico em `LibraryScreen`. A nova apresentação usa o mesmo modelo, paginação, carregador de capas e comandos do controlador existente. HTML/JavaScript continua projetando dados e executando ações; não há nova fonte de playlists/favoritos. O miniplayer e a navegação inferior existentes continuam fora do conteúdo da Biblioteca.

## Alterações

- Fila: o detector fica na LazyColumn fixa, identifica o puxador ao início e consome movimento na passagem Initial após o limiar. A captura não acompanha o sistema de coordenadas da linha em movimento nem depende da permanência do puxador na composição. Mantém animação dos vizinhos, auto-scroll nas duas extremidades, um comando ao soltar, cancelamento sem comando e histórico/faixa atual imóveis.
- O comando existente `queue` continua chegando a PlaybackService/Media3: não seleciona outra faixa nem busca uma nova posição. Nenhuma alteração no serviço, decoder, DSP ou controlador de áudio.
- Letras: Mais opções esquerdo preservado; configurações à direita identificadas por `.LRC`; Letras superior oculto durante a leitura, preservando o espaço do cabeçalho. X usa `close-lyrics` e a transição de 240 ms existente. Sem alteração no parser, sincronização, letras embutidas ou arquivos externos.
- Playlist: apresentação dedicada, ações por IDs estáveis, busca local via controlador `playlist-search`, edição/fixação existentes e capas reais pelo carregador atual.
- Favoritas: apresentação dedicada para vazio e com músicas; ordenação em diálogo; filtro FLAC e importação no menu, sem excluir funcionalidade. Nenhuma reinicialização de dados.
- Biblioteca Compose permanente quando a ponte Android está disponível: sem chave experimental e sem consultar a antiga preferência `onda:library-compose`. O navegador sem ponte mantém sua interface web; falha técnica de transporte continua liberando a interface existente para evitar uma tela bloqueada. Só uma apresentação fica interativa por vez.

## Arquivos

Produto: `NativeQueueScreen.kt`, `PlayerLyricsPanel.kt`, `ExpandedPlayerScreen.kt`, `LibraryScreen.kt`, `android-compose-library.js`.
Testes: `PlayerSmoothV2Test.kt`, `OndaSmoothTest.kt`, `RefinamentoFinalV2Test.kt`, `tests/compose-library.test.js`, `tests/integration/compose-library-browser.cjs`.

## Evidência de validação

Resultados finais de compilação, testes e APK registrados abaixo após execução. Capturas de geometria produzidas por Robolectric ficam em `app/build/reports/refinamento-final/`; usam cores sintéticas de teste, sem simular capas reais. Os mosaicos no aplicativo usam as capas dos arquivos/playlists existentes. A integração Chromium verifica também o contrato de rasterização de capas.

Não houve instalação ou medição de fluidez em aparelho físico, execução real em segundo plano com alto-falante/Bluetooth, nem comparação de pixels com screenshots do mesmo aparelho. Reinício e persistência são exercitados nos testes disponíveis, não equivalem a reinstalação física do APK. O teste no aparelho do usuário continua necessário.

- 331 testes JavaScript aprovados (`npm test`).
- 300 testes Android aprovados, zero falhas/erros/skips, incluindo Media3 real em Robolectric para preservar faixa/posição após reorganização.
- Cobertura nova: movimento para cima em etapas, inversão em arraste consecutivo, cancelamento sem commit, auto-scroll para cima e para baixo, `.LRC`/Mais opções/X, ocultação de Letras, geometria e ações da playlist, favoritas vazias/com faixas, ordenação, FLAC e importação, busca local sem controles redundantes.
- Chromium: `compose-library-browser.cjs`, `compose-home-browser.cjs`, `compose-player-browser.cjs` aprovados; sem erros de página. Biblioteca permanece nativa após recarga com preferência legada `off`, sem switch de configuração.
- Integração `alpha9.mjs --native` aprovada: IDs, edição, fila, playlists, favoritos e reinício com persistência. As pontes Android são doubles explícitos nesse teste de navegador.
- Library Engine, PlayerLibraryStore, PlaybackService e OndaAudioController sem diff em relação à base.
- `python3 build.py`: BUILD SUCCESSFUL; debug e release compilados; lint com 0 erros, 99 avisos e 1 hint preexistentes; assinatura v2 e zipalign verificados; laboratório debug excluído do release.
- APK local: `Onda-Player-Refinamento-Final-V2.apk`, 16.921.706 bytes. SHA-256: `5ed4dd0ea810c6161fec8015c79ae78c5d7e473dbb4076ecadf2d4994bb23c59`. Mesmo binário do arquivo padrão em `SHA256SUMS.txt`. Assets modificados e classes das novas apresentações conferidos no pacote.
- Application ID, versão e assinatura existentes preservados; nenhuma limpeza/migração de banco ou preferências. O APK da CI poderá ter hash diferente e terá seu próprio arquivo de checksums.
