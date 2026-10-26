# Onda Player — Player 1.0 experimental

26/10/2026. Branch `labs/player-1.0`. Base: `labs/evolution-42`, `d157707c180ed329a9abed680df4f7ae1a0234b4`.

## Diagnóstico antes da alteração

A base é a continuação validada da build 42, com recuperação de capas da Evolution 42 E. O relatório da base registra CI aprovada, 301 testes JS, 233 testes nativos e APK assinado. Isso é evidência da base, não de aprovação em aparelho desta operação. Os outros checkouts existentes foram preservados.

A apresentação principal era WebView, enquanto `OndaAudioController.kt` e `PlaybackService.java` já mantinham uma única instância Media3/ExoPlayer. Havia telas Compose isoladas hospedadas em ComponentActivity. Por isso a nova apresentação usa uma Activity própria com owners de lifecycle/saved state, sem anexar Compose diretamente à Activity antiga.

`AudioArt.kt` já centralizava capas, prioridade para imagem incorporada em tamanho grande, decodificação limitada, revisão de origem e cache JPEG. `NativeLyrics`, `LyricsRepository` e `LyricsMetadata` já liam arquivos locais e tags incorporadas. O novo player reutiliza esses caminhos. Fila, timer, favoritos e modos continuam no serviço; playlists, Audio Lab, gerenciamento do arquivo e navegação continuam nos seus responsáveis existentes. Os temas são obtidos por `OndaTheme`.

As duas imagens e os HTMLs fornecidos foram consultados como referências. A nova tela não utiliza Enjoy the Silence, FLAC/44,1 kHz ou as cores ilustrativas como dados fixos.

## Arquivos modificados

- `app/src/main/kotlin/com/interbus/ondaplayer/OndaPlayerActivity.kt`: apresentação Compose, capa real, cores adaptativas, comandos do transporte existente, fila, timer e opções, leitura de letras e acompanhamento da posição.
- `app/src/main/kotlin/com/interbus/ondaplayer/PlayerLyrics.kt`: interpretação offline de timestamps LRC, múltiplos timestamps, frações, offset e letras sem sincronização.
- `app/src/test/kotlin/com/interbus/ondaplayer/PlayerLyricsTest.kt`: timestamps, offset, avanço/retrocesso e texto estático/ausente.
- `app/src/main/java/com/interbus/ondaplayer/MainActivity.java`: abertura da Activity não exportada e retorno das ações para a navegação existente.
- `app/src/main/assets/www/app.js`: abertura do player de áudio, restauração do estado nativo, origem dinâmica e rotas para playlist, pasta, artista, Audio Lab e detalhes. O player de vídeo continua no fluxo próprio.
- `app/src/main/res/values/player_ids.xml`: ID estável do host Compose.
- `app/src/main/AndroidManifest.xml`: registro da Activity privada.

## Implementação e preservação

A reprodução permanece no mesmo serviço. Não houve alteração de Media3, decoder FLAC, normalização, DSP, notificação, permissões, banco ou arquivos musicais. A tela usa os comandos privados já existentes para play/pause, anterior/próxima, busca, repetição, shuffle, favoritos e timer. A fila exibida usa a ordem nativa, inclusive shuffle, e o cartão respeita repetição e fim da fila.

Capas do player usam `AudioArt` até 1024 px; a próxima faixa pede 192 px. Trabalho de imagem e paleta é feito fora da thread principal. O cache adicional de bitmaps/paletas é limitado a 12 MiB; não substitui o cache JPEG de 8 MiB existente. Não há processamento de capa a cada tick. A posição é consultada enquanto a Activity está STARTED; essa consulta para em segundo plano.

O menu apresenta as seis ações solicitadas e mantém acesso às ferramentas anteriores. Fila e timer são Compose. Playlist, Audio Lab e detalhes reaproveitam as superfícies existentes, em vez de duplicar o gerenciamento de dados. A opção de pasta usa a localização MediaStore ou o pai do documento autorizado quando disponíveis; sem uma localização recuperável, informa a indisponibilidade.

Letras usam o leitor existente, incluindo texto local salvo pelo usuário, sidecar .lrc, tags sincronizadas e tags estáticas. O novo parser acompanha a posição real, destaca a linha ativa, permite rolagem manual e retorno ao acompanhamento. Ausência de letra apresenta a mensagem solicitada. Nenhuma API externa de letras foi acrescentada.

## Validação e limitações

A compilação local foi bloqueada por `Network is unreachable` ao obter Gradle. A validação Android deve ser identificada pela CI do commit entregue, sem contabilizar execuções canceladas como sucesso.

301 testes JavaScript passaram localmente; a integração JSDOM passou. Os resultados Android e o artefato final são registrados abaixo após a CI.

Não há aparelho/emulador Android conectado nesta sessão. Portanto NÃO foram validados fisicamente: MP3/FLAC com/sem capa, resolução percebida, troca de músicas, gestos nativos, timer real, favoritos/playlists, letras em arquivos do usuário, offline no aparelho, temas, rotação, múltiplos tamanhos, notificação e retorno de segundo plano. Também não houve medição de FPS, RAM/PSS, vazamentos ou contagem de recomposições em aparelho.

A regressão de navegador avalia as superfícies web preservadas, não comprova a aparência ou o funcionamento da nova tela Compose. A fidelidade visual precisa de comparação por captura em Android. A entrega é experimental e não equivale à aprovação definitiva da interface oficial.

## Resultado final automatizado

Commit compilado: `48ae66d0af8659917a4c4249df14d0120322f9a7`.
Árvore fonte local e remota idêntica: `bb248a42057209d29e79bc24dbd27b9d267de8d0`.
CI aprovada: https://github.com/ionatasr0/Onda-Player/actions/runs/40362491946.

- 301 testes JS: aprovados.
- Integração JSDOM: aprovada.
- 236 testes nativos: zero falhas, zero ignorados. Os três novos testes LRC passaram.
- Dez scripts de regressão de navegador: job aprovado; cobrem as telas web existentes.
- Gradle debug/release e lint: aprovados. Lint tem 0 erros, 84 avisos e 2 hints; não se declara lint sem avisos.
- APK extraído do artefato final; digest SHA-256 do ZIP conferido contra o digest do GitHub.
- Assinatura APK v2: verificada com apksigner; um signatário.

APK: `Onda-Player-Player1.0-Experimental.apk`, 14051576 bytes.
SHA-256: `6c53b22562d918a125c1be2f2575ccac8e1bb6488e29f4fc31f7221aa60e72ea`.
Artefato: https://github.com/ionatasr0/Onda-Player/actions/runs/40362491946/artifacts/12670100733.
O pacote mantém applicationId e versão da base (1.0.3, versionCode 42), com a chave de teste existente. O nome Player 1.0 identifica esta operação experimental, não uma alteração de versão de produção.

Os critérios físicos e de fidelidade visual listados acima continuam pendentes. Não se declara a substituição definitiva aprovada.
