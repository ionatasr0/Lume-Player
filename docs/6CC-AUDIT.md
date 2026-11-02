# Auditoria pré-implementação — Onda Native Engine 6CC

Base remota conferida por fetch em 2026-11-02: `origin/novo-onda`, commit `b462ff231567011fe0401000b5e3102f77e3b7c2`. Branch criada: `labs/aaudio-6cc`. As branches anteriores de correções e `labs/audiotrack-engine` não são a base desta operação. Árvore limpa antes da auditoria.

## Componentes existentes

- UI: Kotlin/Jetpack Compose, `ui/*`; `playback/Playback.kt` conecta um MediaController ao serviço e controla fila, seek, play/pause, anterior/próxima e retomada.
- `PlaybackService.kt`: único ExoPlayer criado em onCreate, MediaSession no mesmo método; notificações, botões Bluetooth e comandos externos chegam à mesma sessão. Foco e becoming-noisy são gerenciados pelo Media3. Wake lock local e serviço foreground de mediaPlayback já declarados.
- `engine/OndaEngine.kt`: OndaFlacDecoder (SimpleDecoder, thread própria) chama FlacFrameDecoder em Kotlin; OndaRenderersFactory herda DefaultRenderersFactory e adiciona seu renderer antes dos renderers do sistema. A saída é DefaultAudioSink/AudioTrack.
- `FlacFrameDecoder.kt`: parser STREAMINFO e decoder de frames Kotlin, não libFLAC. Pode permanecer para consulta, mas não será chamado pelo motor experimental.
- Não existem JNI, libFLAC, código C/C++, configuração NDK ou CMake nesta árvore. Não há biblioteca nativa existente a reutilizar legitimamente. Será introduzida uma distribuição oficial fixada de libFLAC; nenhum motor legado será restaurado.
- Equalizer e BassBoost Android são criados pelo serviço e recebem alterações dos Labs. Serão desconectados, assim como skip-silence e fades automáticos; nenhuma cadeia DSP antiga entrará no 6CC.
- Risco de fallback: onPlayerError procura OndaFlacException, desativa o decoder Kotlin e executa prepare/seek/play automaticamente. Deve ser removido, não apenas contornado.
- Destruição: onDestroy salva retomada, cancela scope e libera player/session. onTaskRemoved mantém o serviço enquanto há reprodução. As rotas de controles convergem ao mesmo player.

## Decisão de integração

Preservar ExoPlayer como controlador de timeline, filas, foco e relógio da MediaSession. Substituir a fábrica por uma implementação explícita de RenderersFactory, sem DefaultRenderersFactory, DefaultAudioSink, OndaRenderersFactory ou fallback. FLAC usará libFLAC via JNI na thread de SimpleDecoder; outros codecs poderão usar MediaCodec para produzir PCM, sempre no mesmo tipo de sink AAudio exclusivo da operação. Apenas um renderer de áudio pode ser selecionado pelo track selector; uma trava nativa de propriedade também rejeitará streams concorrentes.

O sink nativo terá buffer SPSC pré-alocado, callback sem JNI/decodificação/arquivos/locks e falha explícita se AAudio não abrir. Mono será duplicado para estéreo; conversões não amplificam. Compartilhamento, formato, taxa, burst e xruns reais serão consultados. SHARED/NONE será o padrão conservador; EXCLUSIVE/LOW_LATENCY serão opções de diagnóstico, sem promessa de superioridade. Sem DSP nesta operação.

## Ambiente

JDK 17, SDK Android 36 e Gradle 8.13 disponíveis. NDK/CMake ainda não instalados. Compilador C++ host disponível. Sem /dev/kvm ou aparelho Android anexado: testes de hardware, Bluetooth, tela desligada, latência e consumo reais não podem ser declarados aprovados. Haverá testes host com libFLAC real, backend AAudio simulado e instrumentação executável em dispositivo.
