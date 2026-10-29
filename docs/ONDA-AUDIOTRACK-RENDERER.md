# Onda FLAC Engine — etapa 3: AudioTrack Renderer

Branch: `labs/audiotrack-engine`.

A variante **Labs usa automaticamente o novo renderer para FLAC nativo de 16/24 bits**, dentro do mesmo ExoPlayer, relógio, fila e MediaSession já existentes. A decodificação FLAC é feita pela libFLAC 1.5.0 via JNI, e o PCM é entregue ao AudioTrack pelo AudioSink do Media3. Os demais formatos continuam no caminho anterior. A Standard usa a fábrica anterior e não inclui classes do renderer nem a biblioteca JNI.

## Arquitetura

```
URI local/SAF → Media3 FlacExtractor → frames FLAC com timestamp
→ OndaFlacMediaDecoder / SimpleDecoder → OndaFlacFrameDecoder / JNI / libFLAC
→ PCM16 ou float32 exato para fonte de 24 bits
→ OndaFlacAudioSink / OndaFlacDspSink (Audio Lab, só quando ligado) / DefaultAudioSink / AudioTrackAudioOutputProvider
→ AudioTrack em modo stream, escritas não bloqueantes
```

O Media3 continua responsável por transporte, agendamento, retenção de buffers parcialmente escritos, relógio do AudioTrack, audio focus, pausa ao desconectar o fone e publicação de estado Android. Não existe outro player/session concorrente. `LabsDirectAudioTrack`, o protótipo antigo baseado em MediaCodec, continua sem ser chamado.

`OndaAudioController` recebeu apenas a seleção da fábrica por source set e um hook de diagnóstico. `app/src/standard/.../OndaRendererFactory` devolve os renderers anteriores. A fábrica Labs insere `OndaFlacAudioRenderer` e impede seleção de MediaCodec para FLAC: erro de JNI/formato/saída não vira redução silenciosa de FLAC24 para PCM16.

## PCM 24 bits sem redução para 16

A fonte de 16 bits produz PCM16 little-endian. Para a fonte de 24 bits, o novo caminho produz float32 little-endian com:

```
float = amostra_int24 / 8388608
```

Todo inteiro assinado de 24 bits e essa escala binária são exatamente representáveis em IEEE float32. Os bits inferiores são preservados; não há quantização para PCM16, normalização ou DSP no decoder. Esse formato de saída permite usar a mesma política em Android 8+ sem depender da introdução posterior de PCM24 empacotado no AudioTrack.

O sink é configurado com `setEnableFloatOutput(true)` e só aceita suporte direto para os formatos emitidos. A conversão para float acontece uma vez no callback C++ da libFLAC, diretamente no ByteBuffer de saída. PCM16 continua PCM16.

O volume, normalização por ganho, fade e efeitos do sistema ainda podem modificar o som conforme as configurações existentes. O mixer Android, Bluetooth e hardware podem reamostrar ou converter depois do AudioTrack. Isso não é uma promessa de saída DAC bit-perfect. Operação Labs 29/10: o caminho FLAC Labs passou a ter a mesma cadeia do Audio Lab/Forçar volume (`OndaFlacDsp`), entre o renderer e o `DefaultAudioSink`, calculada em double e escrita de volta em **PCM16 ou float32** — a fonte de 24 bits não passa por 16 bits. Com o Lab desligado e o volume em 100%, o buffer do decoder vai intacto ao AudioTrack e o diagnóstico informa `dspApplied=false` / caminho fiel; com qualquer efeito, velocidade ou ganho, informa caminho processado. Outros formatos e a Standard mantêm seu DSP anterior. A velocidade usa PlaybackParams do AudioTrack (veja `docs/ONDA-LABS-2910.md`).

## Buffers e latência

- O SimpleDecoder usa oito buffers de entrada e oito de saída, com backpressure e uma thread de decode administrada pelo Media3.
- Entradas JNI e saídas PCM usam ByteBuffers diretos. Os buffers de saída são reutilizados; não há ByteArray por frame no caminho de reprodução.
- Um frame comprimido está limitado a 4 MiB. O PCM de um frame fica limitado pelo STREAMINFO a 65.535 amostras por canal, até oito canais, com no máximo 2.097.120 bytes para float32.
- O alvo do AudioTrack é 160 ms de PCM, respeitando o maior entre esse alvo e o mínimo real do dispositivo com reserva para 2×. O tamanho é alinhado a um número inteiro de frames PCM.
- O tamanho permanece estável nas transições compatíveis. O diagnóstico expõe tamanho real, eventos de underrun reportados pelo sink, inicializações de AudioTrack, pausas e flushes.

Esse alvo é tamanho de buffer, não latência acústica medida. Latência final, estalos e robustez sob carga dependem do dispositivo, rota, provedor SAF e do agendamento Android. Devem ser medidos no aparelho; os testes automatizados verificam fluxo, precisão e estados.

## Pausa, retomada e buscas

Pausa chama `AudioSink.pause()` e mantém os buffers, inclusive a posição de uma escrita parcial. Retomar continua o mesmo conteúdo. A fila limitada do decoder aplica backpressure enquanto a saída está parada.

Na busca, o Media3 invalida os buffers da geração anterior e faz flush da saída antiga. O número de amostra real devolvido pelo frame FLAC permite achar o primeiro sample na posição solicitada. A busca binária consulta o alvo do Media3 em tempo de renderer e avança somente o position do ByteBuffer; preserva o sufixo do frame que pertence depois do alvo. Isso corrige o comportamento padrão do SimpleDecoder que descartaria um frame inteiro iniciado antes da busca. O sinal de primeira amostra é preservado quando frames anteriores ao alvo são descartados.

O JNI faz flush do estado de bitstream por frame, preservando STREAMINFO, de modo que frames independentes possam ser decodificados após avanço/retrocesso sem carregar dados residuais. O handle é privado, protegido pelo mesmo monitor em decode/release, e liberado depois de encerrar a thread do decoder.

CRC/header inválidos abortam o frame; silêncio de ocultação de erro da libFLAC não é emitido. A assinatura MD5 de música inteira não é prometida no caminho por frames com buscas. A API de verificação/decodificação integral da etapa 2 mantém sua conferência MD5, inclusive para uma futura exportação.

## Gapless

Faixas com mesma taxa, canais e codificação de saída podem compartilhar o AudioTrack. O decoder é reaberto quando o STREAMINFO muda; o sink mantém a saída compatível, sem flush na transição automática. Os timestamps e offsets de stream continuam sendo administrados pelo Media3.

Alterações de taxa/canais/codificação, mudança de rota, ausência do próximo arquivo, políticas de timer/pausa ao fim ou falha de leitura podem exigir uma interrupção. A garantia de continuidade física depende também do aparelho e de a próxima faixa estar carregada em tempo.

## MediaSession, notificação e controles externos

O `PlaybackService`, `SessionTransport`, `DefaultMediaNotificationProvider`, permissão de controllers e as ações de favorito/aleatório continuam sendo os mesmos. O renderer expõe os eventos de áudio ao ExoPlayer, inclusive sessão de áudio, formato de saída e estado. Assim, tela bloqueada, headset/Bluetooth e MediaController usam os mesmos comandos que a interface.

Foram testados uma conexão real MediaController ↔ MediaSession em Robolectric e o encaminhamento de play, pause, seek, próxima e anterior, com a atualização da identidade da faixa. As regressões do PlaybackService também conferem publicação de pausa/retomada, avanço automático e busca sem repetição indevida.

## Diagnóstico e teste no aparelho

Na Labs, toque FLAC16/44,1, FLAC24/48 e FLAC24/96, e abra o diagnóstico de reprodução. Esperado:

- Decoder: `onda-libFLAC-1.5.0`.
- Fonte 24 bits: `PCM float 32 bits` entregue ao AudioTrack, com 24 bits úteis preservados.
- Campo `engine`: `Onda FLAC Engine`, renderer `libFLAC → AudioTrack`, taxa/canais, buffer e contadores reais.

Exercitar pausa/retomada rápida, busca para frente e para trás, próxima/anterior, notificação, tela bloqueada e headset. Para gapless, usar duas partes consecutivas de áudio com taxa/canais/profundidade iguais, normalização e fade desligados. Conferir continuidade audível e o contador de inicializações do AudioTrack. Repetir sob carga e em USB/Bluetooth conforme as rotas usadas.

`AUDIO_OUTPUT_AVAILABLE` agora indica presença do caminho integrado junto da JNI carregável. Não mede disponibilidade física da rota ou sua precisão; a configuração real é conferida quando o AudioTrack é criado.

## Verificação automatizada

```
python3 tests/flac-jni/run.py
./gradlew :app:testLabsDebugUnitTest --tests '*OndaFlac*' --tests '*PlaybackServiceTransportTest'
./gradlew :app:testStandardDebugUnitTest --tests '*PlaybackServiceTransportTest'
./gradlew :app:assembleLabsDebug :app:assembleStandardDebug :app:lintLabsDebug :app:lintStandardDebug
python3 tests/flac-jni/check-apk.py
```

- Suíte JNI real: 50 testes, incluindo os testes anteriores e quatro novos testes de frames. Todas as amostras das oito fontes de referência são comparadas, incluindo extremos/bytes inferiores de 24 bits, mono, estéreo, seis e oito canais, frames acessados fora de ordem, corrupção e limites de memória.
- Suíte Labs: 42 testes selecionados, incluindo os 30 de preflight/API anteriores, sete de renderer/sink e um MediaController/MediaSession, além de quatro regressões do serviço.
- Standard: quatro regressões do PlaybackService, com a fábrica original.

As suítes compartilham testes de preflight; seus números não devem ser somados como testes exclusivos. O teste do AudioTrack usa a implementação real do sink Media3 com o Android simulado pelo Robolectric, não uma medição física de áudio. As amostras da JNI são conferidas em uma JVM real com `-Xcheck:jni`.

Referências de implementação: APIs oficiais [DecoderAudioRenderer](https://developer.android.com/reference/androidx/media3/exoplayer/audio/DecoderAudioRenderer), [DefaultAudioSink](https://developer.android.com/reference/androidx/media3/exoplayer/audio/DefaultAudioSink), [AudioTrack](https://developer.android.com/reference/android/media/AudioTrack), fontes Media3 1.11.1 e [API libFLAC](https://xiph.org/flac/api/group__flac__stream__decoder.html).

Validação final: APKs Labs e Standard compilados e assinaturas verificadas; lint Labs/Standard sem erros; isolamento da JNI e das classes do renderer conferido no APK Standard; três ABIs da Labs com alinhamento ELF de 16 KiB.
