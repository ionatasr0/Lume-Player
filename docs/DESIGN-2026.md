# Onda — design 2026

Branch `feat/onda-design`, a partir de `feat/audio-lab-stage4` (`bbb1a1e`). Versão do app e dependências não mudaram. O Audio Lab não foi tocado.

## O que mudou

**Ícone do app.** Fone com onda no verde da marca (`#d0e89d`) sobre `#0d100a`.
- Ícone adaptativo (`mipmap-anydpi-v26`) com desenho vetorial dentro da zona segura de 66 dp e camada monocromática para os ícones temáticos do Android 13+.
- `drawable-nodpi/ic_launcher.png` continua como capa padrão dos widgets.
- Ícones web (svg, 192, 512 e maskable) atualizados; o 512 passou de 97 KB para cerca de 39 KB.

**Abertura.** A logo monta em camadas (arco, conchas e onda correndo), depois entram o nome e a frase.
- Total de 1,7 s, com o mesmo `android-launch.js`: tempo, pular com toque e acessibilidade iguais.
- Só `transform`/`opacity` em elementos HTML. A abertura antiga movia `<g>` dentro do SVG, o que o Chromium faz no processador principal; por isso engasgava enquanto o `app.js` carregava.
- As regras antigas de desenho e blur em `android-fluid.css` foram removidas.

**Entrada dos ícones.** Ao sair a abertura (ou no primeiro quadro, se ela estiver desligada), os blocos do Início e os ícones da barra entram em cascata de 45 ms (`android-cascade.js`, Web Animations API).

**Ajustes › Interface.** "Abertura animada" e "Entrada dos ícones", abaixo de "Animações e gracejos". Ficam desativadas quando a chave geral está desligada; o movimento reduzido do Android continua mandando. Salvas como `launchAnimation` e `iconCascade` (padrão ligado).

**Barra de baixo com 5 abas, só ícones.** Início · Pastas · Biblioteca · Configurações · Pesquisar. Os nomes ficam em `aria-label` e texto oculto para leitores de tela.
- `navigation.js`: Pastas, Biblioteca e Pesquisar dividem a `files-screen`; a tela só some quando nenhuma aba ativa a usa. O deslizar segue a nova ordem.
- O botão voltar do Android sobe na árvore de pastas, sai de um artista ou gênero e, nas abas raiz, volta ao Início.

**Pastas em árvore.** Armazenamento interno ou cartão SD › pastas › subpastas, com a contagem de músicas abaixo de cada uma. "Músicas desta pasta" abre a tela de pasta que já existia (tocar, aleatório, fixar). Com busca, continua a lista simples. Não pede permissão nova: usa o caminho que cada faixa já guarda.

**Biblioteca.** Categorias: Playlists, Álbuns, Músicas, Artistas, Gêneros, Favoritas, Vídeos. Artistas e Gêneros têm lista com contagem e uma tela com "Ouvir tudo" e "Aleatório".

**Gênero.**
- Lido no escaneamento nativo: coluna `GENRE` do MediaStore no Android 11+ e tag do arquivo via `MediaMetadataRetriever` no enriquecimento.
- Lido nos arquivos importados: ID3 `TCON` e Vorbis `GENRE`.
- Códigos ID3 numéricos viram nomes ("(17)" vira "Rock").
- Músicas já escaneadas só ganham gênero na próxima atualização da biblioteca; a tela vazia de Gêneros avisa isso.

**Miniplayer.** Cartão próprio acima da barra.
- Fundo com um toque da cor da capa, calculado uma vez por capa (8×8 pixels, mesma função do player expandido).
- Título e artista em uma linha; progresso numa linha de 2 px, sem bolinha, que volta ao arrastar.
- Usa `:has()`: um WebView antigo mantém o dock anterior, de um cartão só.

## Verificação

- Testes novos em `tests/onda-design.test.js`: árvore de pastas, agrupamento por artista e gênero, limpeza de gênero ID3 e leitura do gênero no nativo e no JS.
- Testes atualizados para a nova estrutura: `navigation`, deslizar, pastas, coleção e abertura (`onda014152`, `onda200`, `onda20022`).
- No Chromium, com uma biblioteca semeada como a do escaneamento nativo: árvore, artistas, gêneros, Pesquisar, Ajustes, voltar, miniplayer e abertura, nos temas escuro e claro, sem erros de página.
- CI: suíte Node, integração JSDOM e Gradle (compilação, Robolectric e lint).

## Para a próxima auditoria (no aparelho)

- Fluidez da abertura e da cascata num aparelho de entrada, com a biblioteca grande carregando.
- Ícone no lançador (redondo, squircle, temático do Android 13+) e capa padrão do widget.
- Gênero após "Procurar músicas" em Android 10 (só tag do arquivo) e 11+ (MediaStore).
- Árvore com cartão SD real, pastas com muitos níveis e nomes repetidos.
- Voltar do Android em cada aba; deslizar entre as 5 abas sem conflito com as listas horizontais.
- Miniplayer no Glass, no claro e com capas muito escuras ou claras.

## Pendências conhecidas

- `sync_web.py` e `android_*_patch.py` são o importador antigo da versão web e reescreveriam partes desta interface; não rodam no build do APK.
- A limpeza de CSS (`claude/css-prune`) foi calculada sobre a Etapa 2. Precisa ser refeita sobre esta versão e provada por equivalência antes de integrar.
