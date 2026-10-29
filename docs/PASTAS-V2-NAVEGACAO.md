# Pastas V2 — navegação, retorno e desempenho

Base: `labs/pastas-v2-compact-playback-kotlin` (`c8330d3`). Referência preservada: `stable/playback-kotlin-2026-10-28`.
Sem alterações em `PlaybackService.kt`, Media3/ExoPlayer, MediaSession, AudioSink ou configurações de áudio.

## Navegação e retorno

- **Pasta aberta pelo Início** (ex.: "meus forró"): a primeira página mostra a seta Voltar, que volta ao Início. Subpastas abertas a partir dela continuam voltando uma pasta por vez até essa primeira página.
- **"No aparelho"**: abre direto em *Todas as músicas do aparelho*. Voltar retorna ao Início.
- **"Todas as pastas"**: a lista Interno/Cartão SD ganhou seta Voltar (antes não tinha). Voltar retorna ao Início.
- O mesmo vale para o botão Voltar do Android. Pastas abertas pela Biblioteca voltam para a Biblioteca; pastas abertas pelo player ("Tocando de") voltam para a tela de onde o player foi aberto.
- O retorno fica salvo no `SavedStateHandle` e sobrevive à recriação do processo.

Como funciona: o app web envia `origin` (`home`/`files`) em `composePastasOpen`, junto de `all:true` ou `root:true` para "No aparelho" e "Todas as pastas". `PastasViewModel` guarda `origin` e `entry` (posição da primeira página). Na primeira página, `back()` devolve `false` e `exit()` diz para onde ir.

## Interno / Cartão SD

A troca entre Interno e Cartão SD deslizava a tela inteira 14 dp para o lado, incluindo o cabeçalho e os seletores. Agora a animação de entrada só acontece quando a posição muda de fato (abrir/voltar pasta, Todas as músicas). A troca de armazenamento é instantânea e mantém a rolagem de cada armazenamento.

## Biblioteca

- Saiu a fileira de chips no topo (Músicas, Álbuns, Artistas, Playlists, Vídeos). A navegação entre seções fica nas categorias da Biblioteca e na seta Voltar.
- **Músicas** ganhou os botões **Tocar** e **Aleatório** no mesmo formato de Pastas (48 dp, principal cheio e secundário com contorno). Eles acionam os mesmos comandos de antes (`data-v2-library-play`). Sem faixas, ficam visíveis e desativados.

## Desempenho

- **Capas em Pastas**: eram pedidas a 512 px, o que fazia `AudioArt` abrir cada arquivo (MediaMetadataRetriever) antes da miniatura do sistema, e o cache de 8 MiB só comportava 8 capas decodificadas. Agora o pedido é de 256 px (miniatura do Android primeiro, com fallback para a capa embutida) e o cache usa 1/8 do heap, entre 8 e 32 MiB (cerca de 120 capas).
- **Abrir uma pasta pelo Início não relê mais todo o armazenamento** quando a pasta já está no índice. A releitura completa continua acontecendo quando a pasta é nova, na primeira abertura e quando o Android avisa que algo mudou.
- Avisos de mudança do MediaStore são agrupados em 1,5 s (antes 0,5 s), evitando releituras completas seguidas durante a rolagem.
- As pastas salvas (estrelas) são relidas quando Pastas aparece, não a cada atualização de geometria.
- O índice calcula a duração e as capas de cada pasta numa passada só.

## Testes

- `PastasNavigationTest.kt`: retorno ao Início pela primeira página, subpastas, "No aparelho", "Todas as pastas" com troca de armazenamento, hierarquia normal sem origem, persistência e seta Voltar com rótulo do destino.
- `LibrarySongsControlsTest.kt`: Tocar/Aleatório em Músicas, ausência dos chips no topo e seta Voltar nas seções.
- `tests/integration/compose-pastas-browser.cjs`: entradas do Início enviam `{all:true,origin:'home'}`, `{root:true,origin:'home'}` e a pasta com `origin:'home'`; Voltar do Android retorna ao Início.

Não houve teste em aparelho físico nem com cartão SD real. A fluidez com a coleção real ainda precisa ser conferida no aparelho.
