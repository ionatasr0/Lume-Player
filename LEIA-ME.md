# Onda — recomeço (branch `novo-onda`)

O Onda recomeçou do zero: **100% Kotlin**, interface em **Jetpack Compose** e reprodução com **Media3**.
Nada de JavaScript, WebView ou Java. O CI recusa qualquer arquivo `.java`, `.js`, `.html` ou `.css`.

## O que tem
- **Barra flutuante** com 5 abas: Início, Pastas, Álbuns, Artistas e Playlists. A aba ativa mostra o nome.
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
