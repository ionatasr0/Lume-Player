# Onda Player 0.14.2.3 — Media3

Base auditada: `onda-0.14.2.2`, commit `62ca7f6`. A main ainda contém a 0.11.1; por isso o PR para main inclui também as atualizações herdadas dessa base. Não houve merge dos PRs anteriores.

## Arquitetura

- `PlaybackService` passa a ser o único `MediaSessionService`. Uma `MediaSession` publica metadados e comandos para Android, Bluetooth e notificação. A antiga sessão, notificação manual recorrente e gerenciamento paralelo de foco foram retirados.
- `OndaAudioController` possui uma única instância de ExoPlayer, resolve URIs SAF/MediaStore, assets e arquivos legados/Vault e mantém a timeline por diferenças. Reordenação e edição de metadados não recriam o motor. Não copia os arquivos originais. A construção da timeline não consulta o provedor de cada arquivo: um ResolvingDataSource valida permissão/identidade e resolve a fonte no loader, ao abrir cada item.
- `SessionTransport` encaminha comandos Android para a mesma política usada pela ponte JSON/WebView. Bibliotecas, playlists, favoritos, ordem aleatória e repetição continuam sob as políticas existentes. Controladores externos não podem substituir a biblioteca por URIs arbitrárias.
- `PlaybackIntents` protege os comandos internos do app/widgets enquanto o serviço exportado permite a conexão padrão Media3. Não há novo serviço de áudio concorrente.
- O ExoPlayer gerencia audio focus, perda de saída/fones e wake lock local. `NativeEqualizer` continua usando DynamicsProcessing ou Equalizer Android, agora vinculado ao audioSessionId emitido pelo ExoPlayer. Offload foi desativado para preservar esse caminho de efeitos. O ganho de volume/headroom/temporizador é aplicado uma única vez.
- As letras continuam recebendo a posição real do motor pela ponte existente; não foi introduzido outro relógio. Interface, Vinyl, blur, gestos, biblioteca e armazenamento não foram reformulados.
- Destruição remove callbacks/listener, solta efeitos, MediaSession e ExoPlayer e limpa o proprietário estático. O bookmark existente permite retomar faixa/posição sem reprodução automática ao abrir o app.

## Dependências e versão

Media3 **1.11.1** (common, exoplayer, session), AGP 8.13.0 e wrapper Gradle 8.13 com SHA-256 fixado. Java 17 para construir; minSdk 26, target/compileSdk 36. `applicationId` e chave de teste mantidos. `versionName` **0.14.2.3**, `versionCode` **24** (anterior: 23).

O build passa pelo Android Gradle Plugin para incorporar corretamente os AARs/recursos/manifestos AndroidX. `python3 build.py` executa assembleDebug, testDebugUnitTest e lintDebug e verifica assinatura/alinhamento do APK. A chave incluída continua sendo de teste.

## Verificação

- `npm test`: regressões JavaScript e regras nativas.
- `npm run test:integration`: integração JSDOM; ambiente corrigido para fornecer MutationObserver/getComputedStyle utilizados pelo app.
- `:app:testDebugUnitTest`: Robolectric, ExoPlayer real e extratores MP3/FLAC com renderer de teste; fila contínua, seek, pausa/retomada, repetição, temporizador por fim de item, ordem aleatória, atualização sem reinício, arquivo indisponível, comandos e ciclos de liberação de serviço (APIs 28/35).
- `:app:lintDebug` e `:app:assembleDebug`: análise e construção Android. Relatórios publicados pelo pipeline.

A execução e os resultados efetivos são registrados no PR. Testes com renderer de teste não verificam decodificador físico, saída de áudio ou qualidade audível.

## Validação ainda necessária em aparelho

Atualização sobre instalação anterior; saída MP3/FLAC e codecs do aparelho; SD/SAF e revogação de acesso; EQ audível e troca de sessão; chamadas/audio focus, botões físicos e Bluetooth; tela bloqueada/notificação e restrições de bateria em segundo plano; timer com fade; widgets; letras durante seek/pausa/troca de modo; consumo de memória/bateria em sessão longa e múltiplos fabricantes. A revisão de recursos e os ciclos automatizados de liberação não substituem um heap profile em aparelho. Não se afirma bit-perfect nem ausência de reamostragem.

Vídeos continuam usando o elemento WebView já existente; o motor Media3 é de áudio. A compatibilidade de formatos além dos fixtures depende dos extratores/decodificadores disponíveis.

## Onda Mix

Nenhuma mixagem implementada nesta atualização. A separação entre proprietário do motor, política e transporte permite estudar um módulo independente posteriormente: 0.15.0 experimental no Labs; 0.15.1–0.15.15 testes e ajustes; 0.15.16 como meta de integração. Não há código ou dependência do SideDeck.

## Referências

- https://developer.android.com/jetpack/androidx/releases/media3
- https://developer.android.com/media/media3/session/background-playback
- https://developer.android.com/media/media3/exoplayer/listening-to-player-events

Media3 é distribuído sob Apache-2.0, com avisos de suas dependências. Os artefatos AAR e seus avisos META-INF são processados pelo AGP; não houve cópia de implementação externa. Dependências de teste não entram no APK.
