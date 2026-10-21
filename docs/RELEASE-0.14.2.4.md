# Onda Player 0.14.2.4 — Compartilhar, cortar, velocidade e Onda Labs

Base: `main` com a 0.14.2.3 aprovada (commit `9b65864`). `versionName` **0.14.2.4**, `versionCode` **25**, mesmo `applicationId` e mesma chave de teste. Tudo funciona offline.

## O que tem de novo

| Pedido | Como ficou |
|---|---|
| 1. Compartilhar o que está tocando ou salvar na galeria | **Mais → Compartilhar** abre um cartão vertical (story 1080×1920) com a capa desfocada no fundo, a capa grande, o título, o artista, o álbum e a barra de progresso. **Compartilhar** abre o compartilhamento do Android (WhatsApp, Instagram etc.). **Salvar na galeria** grava em *Imagens/Onda*. O cartão só leva a imagem, nunca o áudio. |
| 2. Cortar áudio | **Mais → Cortar áudio**: você escolhe o início e o fim (arrastando ou com ±1 s), ouve o trecho e salva. Começa no ponto atual com 30 s. Vira uma música nova em *Música/Onda* (AAC .m4a), feita no aparelho pelo Media3 Transformer. A música original não muda. Com **Também usar como toque do celular** marcado, o trecho vira o toque. Na primeira vez, o Android pede "Alterar configurações do sistema"; depois disso é só tocar em **Definir como toque**. |
| 3. Adicionar a uma playlist no player | Botão **Playlist** na faixa de baixo do player. Abre a mesma janela de playlists da biblioteca, com a música que está tocando. |
| 4. Velocidade da reprodução | **Mais → Velocidade**: 0,5×, 0,75×, 1×, 1,25×, 1,5× e 2×, sem mudar o tom da voz. A escolha fica salva e vale para as próximas músicas, a notificação e o app fechado. Quando a velocidade não é 1×, o botão **Mais** mostra o valor (ex.: "1,5×"). As letras sincronizadas acompanham a velocidade. |
| 5. Próximas músicas | Capas maiores (52 px), título e artista em letra maior, a música atual vira um cartão em destaque e as que já tocaram ficam mais apagadas. Ao abrir a fila, ela já rola até a música atual. No topo aparece o total (ex.: "12 faixas na fila · 48 min") e o que falta depois da atual. A alça de arrastar ficou maior e o X de remover ficou mais fácil de tocar. No toque, as setas ↑↓ saíram da linha para dar espaço. Para mudar a ordem, arraste pela alça ou use "Tocar a seguir" segurando a faixa. Pelo teclado, as setas continuam funcionando. |
| 6. Tocar e segurar numa faixa | Segurar (meio segundo) qualquer faixa da biblioteca, da fila, das tocadas recentemente ou do histórico abre as opções dela: playlists, adicionar à fila, tocar a seguir, editar, salvar no Onda etc. Uma vibração curta confirma. Rolar a lista não abre o menu, e soltar não toca a música. No computador, o botão direito faz o mesmo. |
| 7. Onda Labs | Atalho **Onda Labs** no Início, logo depois de Sua Onda, e uma página própria com a grade de experimentos. O primeiro é o **Onda Mix**, marcado como "Em breve". Ao abrir um experimento, a página mostra um palco vazio onde ele monta a própria tela. Como criar um experimento: [ONDA-LABS.md](ONDA-LABS.md). |
| Cartões animados no Início | Onda Labs e Sua Onda ficam lado a lado num carrossel (dois por linha no tablet). No Labs, um frasco com o líquido balançando, bolhas e notas musicais saindo pela boca. Na Sua Onda, uma onda correndo de ponta a ponta do cartão, um fone boiando nela e notas subindo. Só SVG e CSS, que param fora da tela e com Animações desligado. |

## Rodada 2 (pedidos do aparelho)

- **Início:** os cartões grandes "Playlist preferida" e "Artista preferido" saíram. No lugar, depois de Onda Labs/Sua Onda, vem **Suas playlists favoritas**, uma fileira de capas que desliza para o lado. A preferida (Personalizar) aparece primeiro, e o último quadrado cria uma playlist nova.
- **Últimas tocadas** em duas colunas: capa e nome em cartões compactos. Tocar no cartão toca a música; segurar abre as opções.
- **Correção: música removida voltava (sem capa).** Ao remover, o Onda apagava a música e a capa guardada, mas a próxima atualização das pastas ou do "Todo o aparelho" achava o arquivo de novo e o trazia de volta com a capa quebrada. Agora o Onda lembra o que você removeu (pelo id, pelo conteúdo e pelo endereço do arquivo) e as buscas automáticas pulam essas músicas. Para trazer de volta: **Configurações → Músicas removidas**, ou escolher a música de novo na revisão de "Procurar músicas". O arquivo original nunca é apagado.
- **Capa que não carrega** vira uma capa neutra, em vez do ícone de imagem quebrada.
- Testes: `tests/integration/onda01424-home-browser.cjs` (`npm run test:home`) reproduz o bug: remove, atualiza a pasta, reabre o app e confere que a música não volta; depois restaura pelas Configurações. Também confere a ordem e o layout do Início.

## Nativo

- `NativeShare.story` recebe o JPEG 1080×1920 (validado: prefixo, tamanho e dimensões) e compartilha pelo FileProvider (`Onda-tocando.jpg`) ou salva com `MediaSaver`.
- `NativeTrimmer` usa o Media3 Transformer 1.11.1 com `ClippingConfiguration`, sem vídeo, e grava em AAC. A fonte vem de `OndaAudioController.sourceUri`, o mesmo caminho do player, então funciona com MediaStore, SAF, cartão SD, Vault e demonstrações. O progresso é enviado a cada 300 ms. O corte é cancelado se o app for fechado. Os trechos aceitos vão de 1 s a 30 min.
- `MediaSaver` cria arquivos só nas pastas *Imagens/Onda* e *Música/Onda*: no Android 10+ usa MediaStore com `RELATIVE_PATH` e `IS_PENDING`, no Android 8–9 usa o caminho público. Não altera nem apaga arquivos do usuário; só desfaz o próprio arquivo se a gravação falhar.
- Velocidade: comando `speed` no `PlaybackService` (`setPlaybackSpeed`, limitada a 0,5×–2×), guardada em `onda_audio/speed` e aplicada quando o serviço nasce. `OndaAndroid.playbackSpeed()` informa a velocidade guardada já na abertura do app.
- Permissões novas: `WRITE_EXTERNAL_STORAGE` **só até o Android 9** (`maxSdkVersion=28`), para gravar em Imagens/Música, e `WRITE_SETTINGS`, que o próprio usuário autoriza na tela do sistema, só para o toque. O teste de acesso de leitura foi ajustado para aceitar apenas essa forma limitada; `MANAGE_EXTERNAL_STORAGE` continua proibido.

## Testes

- `tests/onda01424.test.js`: regras de corte, quebra de texto do cartão, velocidade (ponte e estado), resumo da fila, registro do Labs, segurar faixa, marcação e regras nativas.
- `tests/integration/onda01424-browser.cjs` (`npm run test:player-tools`), em 360×800 com toque. Cobre:
  - Labs: atalho, página, palco e "em breve";
  - segurar faixa na biblioteca e na fila, sem tocar e sem abrir ao rolar;
  - os 4 botões da faixa de baixo sem corte e sem rolagem lateral;
  - Playlist; velocidade e o rótulo do botão Mais;
  - cartão story (compartilhar, salvar, eventos de outro pedido ignorados);
  - cortar (limites, ±1 s, pedido nativo, progresso, permissão e toque, ouvir trecho parando no fim);
  - fila (destaque, já tocadas, tamanhos, tempo).
- `Onda01424Test` (Robolectric, APIs 28 e 35): `validRange`, velocidade limitada e guardada, nomes seguros e o JPEG do story.
- Ajustados: `onda014-browser` (4 botões na faixa de baixo) e `player-layout-browser` (setas da fila pelo teclado).

## Conferir no aparelho

1. **Compartilhar:** Mais → Compartilhar → WhatsApp/Instagram Stories. Depois, Salvar na galeria e abrir a Galeria (álbum Onda).
2. **Cortar:** cortar 30 s de uma música do cartão SD e de uma da pasta Música. Conferir o arquivo em Música/Onda e tocar no Onda. Repetir com "Também usar como toque" (dar a permissão e tocar em Definir como toque) e ligar para o celular.
3. **Velocidade:** 1,5× com uma música com letra sincronizada. Bloquear a tela, trocar de música pela notificação e voltar: continua em 1,5×. Voltar para 1×.
4. **Playlist no player:** adicionar a música atual a uma playlist e criar uma nova pelo botão.
5. **Fila:** abrir com 30+ músicas (rola até a atual), arrastar pela alça, remover pelo X.
6. **Segurar:** segurar uma faixa na biblioteca, na fila, em Últimas tocadas e no histórico. Rolar a lista devagar não deve abrir o menu.
7. **Onda Labs:** abrir pelo Início e voltar pelo botão do Android.
