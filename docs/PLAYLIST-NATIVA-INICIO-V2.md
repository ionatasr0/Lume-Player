# Nova playlist nativa, Início em Kotlin e boas-vindas opcionais

Base: `labs/audiotrack-engine` (`bfef0d3`). Sem alterações em `PlaybackService.kt`, Media3/ExoPlayer, MediaSession, AudioSink ou no motor FLAC.

## Nova playlist (3 etapas, Compose)

Arquivos: `PlaylistCreator.kt` (regras e telas), `ComposePlaylistHost.kt` (tela cheia sobre o WebView, Voltar, foto).

1. **Escolher**: nome, capa (Onda, escura, clara, foto ou a capa atual ao editar) e duas fontes:
   - **Pastas**: o mesmo índice da aba Pastas (Interno e Cartão SD), pastas favoritadas primeiro. O botão **+** de cada pasta marca a pasta inteira, com subpastas; vira ✓ quando todas estão na playlist. Pastas com parte das faixas mostram "3 de 12 faixas".
   - **Biblioteca**: todas as faixas, com busca.
   - A barra de baixo mostra "8 faixas · 26 min" e de onde vieram, com **Revisar**.
2. **Dentro da pasta**: caminho (Pastas › Downloads › …), voltar, **Todas (N)**, subpastas e faixas com marcação.
3. **Revisar**: arrastar pela alça para ordenar (com vibração), tirar faixas, embaralhar, **Mais** para voltar a escolher. Se faltar o nome, o botão leva de volta ao campo. Depois de criar: **Tocar**, **Abrir** ou **Fechar**.

Editar uma playlist abre a mesma tela com as faixas e a capa dela, e com **Excluir**.

### Como salva

O banco de playlists continua no WebView. A tela nativa envia `{name, cover, items}` para `window.__ondaPlaylistNative`:

- faixas da biblioteca vão pelo id;
- arquivos das Pastas que ainda não estão na biblioteca vão como entrada do Explorer e **entram na biblioteca** pelo mesmo caminho do "Adicionar" das Pastas (`importNative`), porque uma playlist só guarda faixas da biblioteca. A tela de revisão avisa quantas vão entrar.
- Um arquivo das Pastas que já está na biblioteca (mesmo `uri`) usa a faixa existente: nada é duplicado.

As capas novas (`onda-destaque`, `onda-escura`, `onda-clara`) ficam em `V2_COVER_TEMPLATES` (`android-covers.js`); as 8 capas azuis antigas continuam válidas. Uma foto é reduzida no aparelho (quadrado, até 1024 px, JPEG) antes de ir para o WebView.

## Início 100% Kotlin

O topo do Início (onda + "onda." e a lupa) agora é desenhado pelo Compose, na mesma posição da barra do WebView, que fica escondida enquanto o Início nativo está na tela. A lupa abre a pesquisa como antes. Se o Início nativo falhar, a barra do WebView volta.

## Boas-vindas opcionais

Configurações › Você › **Boas-vindas** (desligada por padrão):

- desligada: o Início fica só com as pastas e a recepção nunca abre sozinha;
- ligada: o Início mostra a saudação ("QUINTA · O DIA NO SEU RITMO" / "Bom dia, Jooj!"), atualizada a cada minuto, e a recepção abre na primeira vez;
- **Abrir a recepção** reabre a recepção quando a pessoa quiser.

## Testes

- `PlaylistCreatorTest.kt`: regras de seleção (ordem, pasta inteira, mover, resumo, carga para o WebView), saudação, e a tela: pasta inteira → revisar → criar; aba Biblioteca.
- `ComposeHomeTest.kt`: topo nativo, lupa e saudação só com boas-vindas ligadas.
- `tests/playlist-native.test.js`: abrir o editor nativo, salvar importando arquivos das Pastas na ordem escolhida, tocar, editar, excluir, capas V2, boas-vindas desligadas por padrão.
- `tests/compose-home-native.test.js`: posição do topo nativo e ação da lupa.

Não houve teste em aparelho físico.
