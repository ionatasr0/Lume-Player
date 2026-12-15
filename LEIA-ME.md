# Onda Player — recomeço (branch `novo-onda`)

O Onda Player recomeçou do zero: **100% Kotlin**, interface em **Jetpack Compose** e reprodução com **Media3**.
Nada de JavaScript, WebView ou Java. O CI recusa qualquer arquivo `.java`, `.js`, `.html` ou `.css`.

## Visual novo (branch `newonda`)
- **Fontes**: Bricolage Grotesque nos títulos e nas letras, Sora nos nomes, botões e números, Inter no texto pequeno.
  Bricolage e Sora (licença SIL OFL) são baixadas pelo GitHub Actions antes de compilar, para `app/src/main/res/font`.
  Para compilar no computador, coloque `bricolage_grotesque.ttf` e `sora.ttf` nessa pasta.
- **Temas**: Grafite, Preto AMOLED, Verde lodo, Claro e **Retrô** (branco café, destaque ferrugem, títulos em Shrikhand e texto em Space Mono — baixadas pelo CI, licença SIL OFL). Escolha em *Ajustes › Aparência*.
- **Entrada animada** (`ui/Splash.kt`): a ondinha se desenha e o "onda." sobe letra por letra; no Retrô, o rádio cai, a antena abre e saem ondas de rádio. Desligue em *Ajustes › Aparência › Animação de entrada* (o modo leve também pula).
- **Base fixa**: miniplayer em faixa (a linha verde é o progresso) e as abas Início, Pastas, Playlists e Labs, com a pesquisa no botão ao lado.
- **Início**: parede de álbuns, filtros por pasta, botão verde *Tocar aleatório* e etiqueta *Tocando* no álbum atual.
- **Player**: enxuto — capa grande, título, onda de progresso, controles e seletor Player | Letras | Labs. A fila fica no botão do topo; o formato (FLAC 16/44,1) vai em texto miúdo ao lado do artista e o caminho do som fica no Labs.
- **Letras**: sem blur — as linhas vão ficando mais transparentes conforme se afastam da atual.
- **Fila**: arrastar uma música até *Tocando agora* toca ela na hora.
- **Pastas**: onde a pasta mora em linguagem de gente (Memória interna, Cartão SD). **Playlists**: convite quando não há nenhuma.

## O que tem
- **Base fixa** com 4 abas: Início, Pastas, Playlists e Labs. Álbuns e Artistas viraram modos do Início: o botão *Organizar* escolhe Álbuns, Faixas ou Artistas e quantos por linha (2×2 a 4×4; faixas de 1×1, a lista, a 4×4).
  Em *Ajustes › Barra de navegação* dá para esconder abas e arrastar para mudar a ordem (o Início fica sempre).
- **Início**: continuar ouvindo (capa com blur), pastas, atalho do Onda Labs e tocadas recentemente.
- **Pastas**: favoritadas em cartões e todas em lista; a estrela favorita a pasta.
- **Álbum / Artista / Pasta / Playlist**: a capa ocupa o topo e se dissolve num fundo feito dela mesma, desfocado.
- **Player**: o mesmo detalhe da capa com blur, controles limpos, Labs, Fila e Timer.
- **Onda Labs**: equalizador de 10 bandas (com estilos prontos e ajuste manual), graves reforçados,
  fade de saída e pular silêncios. Os efeitos valem para tudo que toca.
- Favoritas, playlists, playlists automáticas (Favoritas, Adicionadas, Mais tocadas, Recentes) e busca.
- **Letras ao vivo**: acompanham a música linha por linha e, quando a letra tem tempo por palavra
  (Enhanced LRC ou TTML), **palavra por palavra**. Fontes, nesta ordem: arquivo `.ttml`/`.lrc` ao lado
  da música, letra dentro do arquivo e, se permitido, o [LRCLIB](https://lrclib.net) online — o que vem
  da internet fica salvo no aparelho.
- **Ajustes** (botão no Início): Letras, Onda Labs, Barra de navegação e Rede e privacidade.
  A rede vem **desligada**: sem ela, nada sai do aparelho.

## Estrutura
```
app/src/main/kotlin/com/interbus/ondaplayer/
  MainActivity.kt          permissões e tela
  data/                    biblioteca (MediaStore), dados do usuário, ajustes
  playback/                PlaybackService (ExoPlayer + MediaSession + efeitos) e ponte com a interface
  ui/                      tema, ícones, capas/blur, telas
```

## Compilar
O GitHub Actions compila a cada envio: aba **Actions › execução mais recente › Artifacts › Onda-APK**.
Localmente: `./gradlew :app:assembleDebug` (precisa do Android SDK 36).
- **Labs no player:** Player, Letras e Labs trocam no mesmo lugar (deslizando), com as chaves do equalizador, graves, slowed, reverb, surround e modo diversão. A tela completa continua em "Abrir completo".
- **Player retrô:** no tema Retrô, o player, as letras e a fila também ficam no papel café: capa de encarte com sombra, visor LCD com VU (toque ou arraste para buscar) e letra palavra por palavra com marca-texto âmbar.
- **Modo Pro:** 32 barrinhas roláveis, ajuste fino de 0,5 dB na banda escolhida e a curva para pintar no "Desenhar".
- **Barra de abas em cápsula:** só ícones, com a pílula da aba ativa que acompanha o arrastar das páginas; arrastar o dedo pela barra troca de aba.
- **Editor de playlist:** tela cheia com capa em mosaico, nome, reordenar pela alça e adicionar por música, álbum, pasta ou artista.
- **Widgets:** 2×2, 4×1 e 4×2, com capa e controles, nas cores do tema Retrô ou do Onda normal.

## 2.0.1 e 2.0.2 (branch `claude/fluidez-faixas-labs`)
- **Fluidez:** capas decodificadas no tamanho certo, fundo desfocado pronto (sem blur da GPU a cada quadro), player abrindo com a capa já carregada, abas distantes sem passar pelas do meio, busca e gravação de favoritas fora da thread da tela.
- **Menu ⋮ das músicas:** *Editar informações* (nome do arquivo, título, artista, álbum e capa), *Ocultar* (com Desfazer; a lista fica em *Ajustes › Pastas e biblioteca*) e *Excluir do aparelho* (com confirmação). Editar grava nas etiquetas de MP3, FLAC, M4A e OGG e confere que o áudio ficou idêntico antes de salvar; nos outros formatos só o nome muda. Excluir e editar pedem a confirmação do Android 11+.
- **Onda Labs:** quatro partes (Equalizador, Efeitos, Fone e palco, Reprodução) e o cartão *Ligado agora*, com *Desligar efeitos*.
- **Instalar por cima:** mesmo `applicationId` (`com.interbus.ondaplayer`), mesma assinatura (`signing/onda-test.keystore`) e o mesmo `versionCode` da main.
- **Equalizações salvas:** *Salvar esta EQ* no equalizador de 10 bandas e no Modo Pro, com *Renomear* e *Apagar*.
- **Perfil do fone:** o neutro do app é a curva **JM-1** (antes, Harman).
- **Nome oficial:** **Onda Player** (ícone, widgets, textos do app).
