# Onda — polimento sobre o Explorer Beta

Branch `claude/onda-polish`, a partir de `feat/onda-explorer-beta` (`33ec1e0`). O nativo e as importações do Explorer não mudaram: tudo aqui é interface (HTML, CSS, JS).

## O que mudou

**Pastas no estilo Musicolet.** A aba Pastas volta a ser a lista de pastas da biblioteca, agora com uma lista só: as subpastas e, logo abaixo, as músicas daquela pasta.
- Tocar numa música toca na hora, e a fila passa a ser a pasta.
- O título mostra o nome da pasta e, abaixo, "N subpastas · N músicas · duração".
- Embaixo do título ficam:
  - voltar;
  - o caminho clicável (só as pastas-mãe);
  - a lupa ("Buscar nesta pasta": filtra as subpastas e as músicas);
  - o menu "⋯".
- "⋯" da pasta: Tocar com subpastas, Adicionar à fila, Fixar no Início, a ordem das músicas (nome do arquivo, número da faixa, mais recentes, salva em `onda:folder-sort`), Adicionar músicas…, Autorizar outra pasta…, Selecionar arquivos….
- "⋯" de cada subpasta: Tocar, Aleatório, Tocar com subpastas, Adicionar à fila, Fixar no Início. Nas músicas fica o "⋯" de sempre (a seguir, playlist, informações).
- Na raiz aparecem Armazenamento interno, Cartão SD e uma linha "Adicionar músicas".
- "Voltar" (botão e voltar do Android) fecha a busca, sobe uma pasta e, na raiz, vai para o Início.

**Explorer dentro de Pastas.** O Onda Explorer virou "Pastas › Adicionar músicas" e abre no lugar da lista, com seta de voltar.
- Cores só pelas variáveis do tema: funciona no claro e no Glass (antes era preto fixo).
- Uma ação principal por tela: "Autorizar outra pasta" na raiz e "Adicionar esta pasta" dentro de uma pasta.
- "Selecionar arquivos", "Atualizar", "Favoritar pasta" e "Selecionar todos" foram para o "⋯". "Adicionar selecionados" só aparece com algo marcado.
- "Cartão SD" no lugar do id do volume (`082c-dea0`).
- Caminho em uma linha: Fontes › … › pasta-mãe › pasta.
- Busca e filtros legíveis: a busca com o fundo do tema e o texto "Buscar nesta pasta"; os filtros "Só áudio" e "Ordenar" com seta visível.
- A explicação longa ficou em "Saiba mais".
- Linhas no mesmo desenho das Pastas, e o coração favorita a pasta.

**Menus "⋯" como folha.** Abrem na base da tela, acima do player e da barra, com véu escuro; tocar fora fecha. Nenhuma lista corta o menu.

**Suas pastas.** A faixa de pastas saiu da lista de Músicas.
- No Início, a estante "Suas pastas" mostra primeiro as fixadas, depois as tocadas há pouco (`onda:recent-folders`) e, sem nenhuma das duas, as que têm mais músicas. Tem um botão "Ver pastas".
- A mesma estante aparece no topo de Pastas.

**Biblioteca mais limpa.**
- A busca mora só em Pesquisar.
- "+ Playlist" saiu (em Playlists continua o "Criar…").
- "Somente FLAC" foi para o "⋯" ao lado da ordem.
- A sugestão "Faltou alguma música?" ocupa uma linha, só aparece na Biblioteca com menos de 10 músicas e leva ao Explorer. O X a dispensa de vez.

**Explorador antigo fora da interface.**
- Saíram o cartão "Seu som já está no aparelho? / Identificar músicas" e o atalho das Configurações.
- Boas-vindas: "Todo o aparelho" abre o Explorer e pede o acesso aos áudios; com o acesso, a busca automática roda em segundo plano. "Pastas que eu escolher" abre o seletor de pasta do Android pelo Explorer.
- Continuam a busca automática (`autoScan`), o seletor de arquivos e a revisão de "Localizar originais de versões anteriores".

## Verificação

- `tests/onda-polish.test.js` (novo):
  - subpastas, ordem, duração e estante;
  - nomes do Explorer;
  - Explorer sem cores fixas;
  - explorador antigo fora e boas-vindas ligadas ao Explorer;
  - Biblioteca sem busca e com FLAC no menu.
- `tests/explorer.test.js` (JSDOM) passa sem mudanças: os ids do Explorer foram mantidos. Rodou aqui no Chromium, com o mesmo arquivo de teste.
- `tests/integration/alpha9.mjs`: a nova busca de originais entra por "Localizar originais", porque o botão antigo saiu.
- `tests/integration/onda012-browser.cjs` foi atualizado para a sugestão nova.
- No Chromium, com a biblioteca semeada como a do escaneamento nativo, nos temas escuro, claro e Glass: Início, Pastas (raiz, subpasta, menus, tocar, busca, voltar), Explorer, Biblioteca, Músicas com o filtro e Pesquisar. Sem erros de página.

## Etapa 2: nada entra sozinho

A biblioteca passa a ter só o que a pessoa escolhe.

**Pastas tem duas abas: "Na biblioteca" e "No aparelho".**
- **Na biblioteca:** as pastas da biblioteca, como na etapa 1.
- **No aparelho:** tudo o que o Android indexou, sem passar pela biblioteca.
  - "Todas as músicas do aparelho" mostra uma lista só, de todas as pastas. Também dá para navegar por Armazenamento interno, Cartão SD e pastas autorizadas.
  - Tocar numa música toca na hora e não muda a biblioteca. A fila é a pasta ou a lista atual (até 1000 músicas).
  - A caixa à esquerda marca a música. "Selecionar tudo" marca todas, e "Adicionar N à biblioteca" adiciona as marcadas. Sem nada marcado, o botão vira "Adicionar a pasta" (com a opção de incluir subpastas) ou, na lista geral, "Adicionar todas".
  - As linhas mostram título, artista e pasta, lidos do MediaStore.

**Adição automática desligada por padrão.**
- Configurações › Biblioteca ganhou "Adicionar músicas novas sozinho", desligado por padrão.
- Desligado, "Todo o aparelho" nas boas-vindas só abre "No aparelho" e pede o acesso. A busca ao abrir e ao voltar ao app também não adiciona nada.
- As músicas que já estavam na biblioteca continuam lá.
- As pastas que a pessoa escolheu em Configurações › Biblioteca de músicas continuam sincronizando como antes, porque foram escolhidas por ela.

**Nativo** (`NativeExplorer`, `ExternalOpen`, `MainActivity`):
- A listagem do MediaStore agora traz título, artista, álbum e duração (`<unknown>` vira vazio). Também aceita `all:true` para a lista única, sem subpastas.
- `explorerPreview` valida cada local pelo mesmo caminho da importação (`file(location)`) e registra a música como no "Abrir com Onda": só na memória do processo, sem referência gravada na biblioteca.
- Teste novo no Robolectric: `flatDeviceListAndPreviewPlayWithoutTouchingTheLibrary`.

**No aparelho (próxima auditoria):**
- "Todas as músicas" com biblioteca grande (milhares de faixas). Hoje a lista consulta o MediaStore inteiro uma vez por volume.
- Tocar do aparelho com a tela apagada e pelos controles da notificação.
- Fechar e reabrir o app: as faixas do aparelho saem da fila, porque o registro é temporário.
- Músicas do aparelho ainda tocam sem capa (aparece uma capa padrão).

## Etapa 3: abertura nova e toque sem flash azul

**Abertura (2,4 s, tocar pula).**
- **0 a 560 ms:** o fone cai do alto, acelerando como com gravidade.
- **560 ms:** o fone bate, amassa e quica. Saem quatro gotas e três ondulações se abrem embaixo, como numa superfície de água.
- **600 ms:** a onda sobe entre as conchas como água num copo: passa um pouco do ponto, balança e assenta. Uma segunda onda, mais clara, corre em sentido contrário.
- **1000 ms:** entra o nome "onda.". **1150 ms:** entra "Aperte o play. Desligue o resto.". **1350 ms:** aparece a assinatura "JoojDevs", pequena, na base da tela.

Como antes, só `transform`/`opacity` em elementos HTML, então roda na GPU enquanto o app carrega. Usa as cores do tema (claro e escuro) e respeita as chaves "Abertura animada" e "Animações" e o movimento reduzido do Android. Os quadros foram conferidos no Chromium em câmera lenta (¼ e ½ da velocidade).

**Flash azul ao tocar.** O Android pinta de azul o elemento que recebe o toque quando a página não define a cor de destaque. Antes ela só era definida para botões, links e campos. Por isso a lista da Biblioteca (que trata o clique na lista inteira), os rótulos e os menus "⋯" piscavam.
- Agora isso vale para a página toda.
- No lugar do azul, linhas, cartões e itens de menu escurecem levemente com a cor do tema enquanto o dedo está em cima.

## Para a próxima auditoria (no aparelho)

- Abertura num aparelho de entrada: queda e respingo sem engasgo enquanto a biblioteca carrega. Conferir também a assinatura acima da barra de gestos.
- Tocar na Biblioteca, em Pastas, nos menus e no Explorer: nenhum flash azul.

- Pastas com cartão SD real, muitos níveis e pastas com centenas de músicas (rolagem e tempo da lista).
- Tocar pela pasta: a fila é a pasta. Conferir também o aleatório e "Tocar com subpastas".
- Menus "⋯" em telas pequenas, com teclado aberto e com o voltar do Android.
- Boas-vindas nas duas escolhas: permissão negada, permissão aceita (a busca em segundo plano roda) e seletor de pasta cancelado.
- Explorer no tema claro e no Glass, com o nome do cartão SD e com pasta autorizada revogada.

## Ainda não feito (próximas etapas)

- Capa das músicas tocadas direto do aparelho.
- **Listas grandes:** virtualizar a lista de músicas (`renderLibraryNow` ainda desenha todas as linhas) e lembrar a rolagem por pasta.
- **Biblioteca:**
  - páginas de artista, álbum e gênero mais ricas;
  - índice A–Z;
  - ordem lembrada por categoria;
  - "Adicionadas recentemente";
  - resultados do Pesquisar agrupados e buscas recentes.
- **Testes antigos de navegador** (`onda200-browser.cjs`, `onda014-browser.cjs`) ainda esperam a aba "Pastas" da versão 0.200 e o diálogo antigo nas boas-vindas. Eles não rodam no CI.
