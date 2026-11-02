# Onda Native Engine 6CC — implantação inicial (APK 56)

Esta é a documentação da implantação inicial. Para o APK 57, consultar [estabilização e recuperação](6CC-STABILIZATION-REPORT.md), que atualiza notificações, fila e a política de mudança de rota.

## Escopo e procedência

Branch experimental: `labs/aaudio-6cc`, criada diretamente de `origin/novo-onda` no commit `b462ff231567011fe0401000b5e3102f77e3b7c2`. Auditoria registrada **antes da implementação** em [6CC-AUDIT.md](6CC-AUDIT.md), commit `dd50a97`.

A base não contém libFLAC/JNI: o decoder era Kotlin e o sink Media3 era AudioTrack. Portanto foi introduzida libFLAC oficial **1.4.3**, com fonte local, hash SHA-256 verificado pelo CMake e licença BSD incluída no APK. O parser STREAMINFO Kotlin existente foi reutilizado. O decoder Kotlin e a fábrica antiga permanecem no repositório para consulta, sem referências de instanciação no fluxo experimental. Não houve restauração de motores de branches antigas.

A `novo-onda` remota não contém os PRs anteriores #34–#38. Eles não foram transplantados para esta operação; esta entrega segue a base explicitamente solicitada, em vez de mesclar outras branches silenciosamente.

## Arquitetura efetiva

```mermaid
flowchart TD
  UI[Compose / Playback Controller] --> Session[MediaSession / ExoPlayer: fila, foco, timeline]
  Session --> FLAC[6CC FLAC renderer]
  Session --> Codec[Outros formatos: MediaCodec para PCM]
  FLAC --> Worker[SimpleDecoder: thread de decodificação]
  Worker --> JNI1[JNI / libFLAC: validação CRC e PCM float]
  JNI1 --> PCM[ByteBuffer direto: PCM]
  Codec --> PCM
  PCM --> Sink[AAudioSink: thread de playback]
  Sink --> JNI2[JNI Engine / conversão / sanitização]
  JNI2 --> Ring[Ring SPSC pré-alocado]
  Ring --> Callback[Callback nativo: consumo, silêncio e ganho limitado]
  Callback --> Output[AAudio / dispositivo]
```

`SixCcRenderers` implementa `RenderersFactory` diretamente. Cria um único `AAudioSink` compartilhado pelos dois renderers possíveis; o track selector ativa um renderer de áudio por vez e não há renderer secundário. O selector de codecs retorna lista vazia para FLAC, impedindo que uma falha libFLAC seja encaminhada ao codec do sistema.

O renderer MediaCodec, usado somente para outros formatos suportados, também recebe esse sink AAudio explicitamente. Não utiliza DefaultAudioSink, passthrough codificado ou saída AudioTrack. O suporte do sink aceita somente PCM mono/estéreo, não áudio comprimido. Surround, FLAC acima de 24 bits e formatos fora das capacidades declaradas falham com segurança.

**Confirmação específica:** o renderer/sink AudioTrack anterior está desconectado do fluxo experimental. `PlaybackService` instancia apenas `SixCcRenderers`; não instancia `OndaRenderersFactory`, `DefaultRenderersFactory`, `DefaultAudioSink`, Equalizer ou BassBoost. O fallback prepare/seek/play por OndaFlacException foi removido. A biblioteca Media3 pode conter classes legadas empacotadas; sua presença não equivale à ativação. A única API de saída chamada pelo novo sink é AAudio.

AAudio pode usar implementações internas diferentes conforme Android e hardware. Esta operação controla a API usada pelo aplicativo; não promete MMAP, acesso direto ao DAC ou ausência de mixers internos do sistema.

## Threads, buffers e ciclo de vida

- Media3 mantém I/O, extração de frames, fila, seek, estado, foco e notificações. LibFLAC executa na thread de SimpleDecoder; não lê arquivos nem faz JNI a partir do callback AAudio.
- Frames FLAC vão em ByteBuffer direto, são decodificados em libFLAC e retornam PCM float intercalado, sem reduzir 24 bits para 16 na decodificação. CRC de frames é verificado. MD5 de arquivo completo não é usado, pois o decoder recebe frames e precisa aceitar seek.
- O produtor converte PCM u8/s16/s24/s32/float para float estéreo. Mono duplica a amostra nos dois canais, sem somá-la. A conversão usa divisores 128/32768/8388608/2147483648, sem ganho extra.
- Ring SPSC: 65.536 frames estéreo (524.288 bytes de amostras), alocado antes de abrir a saída. Índices e ganho usam atomics lock-free; somente ABIs 64-bit são construídas. Buffer cheio provoca backpressure; bytes não aceitos permanecem no ByteBuffer do renderer.
- Callback: scratch fixo de 256 frames na stack, leitura do ring, silêncio nos frames ausentes e cópia/conversão para o formato real. Sem arquivos, libFLAC, JNI, alocação, log, mutex ou espera. Faltas de PCM e contadores são atômicos. Não há DSP ativo.
- `configure` de um novo formato é aplicado após a drenagem do formato anterior. A saída anterior é fechada antes da nova abertura. Não há promessa de transição gapless.
- Seek/flush fecha o stream e descarta o ring inteiro. O próximo frame define a nova âncora de posição; o reset de SimpleDecoder chama flush da libFLAC. Não são reaproveitados buffers PCM de outra faixa.
- Pausa conserva PCM restante, pede ganho zero e pausa AAudio. Retomada usa a mesma saída. A rampa limita a variação de ganho a 1/128 por frame; a espera curta de controle ocorre na thread de playback, não no callback. Release fecha o stream antes de destruir sua memória.
- Relógio: frames PCM consumidos, descontando apenas a cauda até o último PCM entregue ao endpoint AAudio (não o silêncio posterior de underrun), com âncora de timestamp do Media3 e posição monotônica. EOF só termina após ring e endpoint drenarem.
- Um proprietário global atômico recusa uma segunda saída. As tentativas são contadas; testes verificam tanto a guarda real quanto o número de streams vivos no backend simulado.

## Abertura e falhas

Padrão conservador: **SHARED + PERFORMANCE_MODE_NONE**, estéreo e taxa solicitada. FLOAT é tentado primeiro; se não abrir, tenta PCM_I16, sempre em AAudio. Há parâmetros nativos para pedir EXCLUSIVE/LOW_LATENCY nos testes; EXCLUSIVE pode repetir em SHARED. Nenhum desses pedidos é considerado garantia de configuração ou de melhor latência.

São consultados taxa, canais, formato, compartilhamento, performance, frames por burst, tamanho real do buffer e xruns. A taxa efetiva e os canais precisam corresponder ao PCM: divergência é recusada para evitar andamento/tom incorretos. O modo de performance/compartilhamento real é aceito e registrado. O buffer solicitado é de dois bursts; o valor efetivo é consultado.

Falhas de abertura/início/decodificação interrompem a reprodução e mostram erro. O callback de desconexão apenas registra o erro atomicamente; o serviço também faz polling do erro, inclusive com playback pausado. A saída é fechada e não há fallback. Após reconectar, o usuário pode tocar em reproduzir para preparar uma nova saída AAudio.

## Segurança auditiva e DSP

- Nenhuma instância de EQ, BassBoost, Reverb, Crossfeed, skip-silence ou speed processing é ligada. A interface dos Labs informa a suspensão e desabilita os controles, preservando preferências armazenadas.
- `PcmProcessor` prepara uma interface para processamento futuro na thread produtora; nenhum efeito foi conectado.
- Amostras NaN/Inf viram zero; valores fora de [-1,1] são limitados e contados. O pico de entrada anterior à limitação é registrado, com conversão numérica limitada no diagnóstico.
- Volume digital é finito e limitado a [0,1]. Ganho muda em passos curtos. Não há normalização automática, ReplayGain, soma de canais ou aumento do volume do sistema.
- As atribuições automáticas de volume 1 em troca de faixa e o fade antigo do serviço foram retirados. Foco/ducking continuam gerenciados pelo Media3 e passam pelo mesmo limitador nativo.
- AAudio FLOAT não garante bit-perfect no dispositivo; a rampa de segurança e eventual conversão I16 também impedem tal promessa. Fidelidade foi verificada no PCM decodificado antes da rampa/saída, não no DAC físico.

## Interface e serviço

Player expandido, miniplayer, pastas, playlists, capas, metadados, fila e MediaController existentes foram mantidos. O serviço foreground de mediaPlayback, wake lock local e tratamento becoming-noisy permanecem. Notificação, Bluetooth, botões externos e retomada usam a mesma MediaSession e o mesmo controlador. Os Labs recebem o aviso de DSP suspenso e telemetria real da saída, sem reformulação visual.

O perfil automático de performance é deliberadamente conservador. Comparar NONE/LOW_LATENCY e SHARED/EXCLUSIVE exige medir no hardware antes de alterar o padrão.

## Verificações executadas

1. CTest nativo com libFLAC real e AAudio simulado: um executável, oito grupos principais. FLAC 16-bit/44,1 kHz e 24-bit/48/96 kHz, mono/estéreo; cada amostra comparada à fonte PCM sintética. Seis arquivos, CRC corrompido recusado e 600 resets/seeks com comparação de amostras.
2. SPSC: um milhão de frames em produtor/consumidor concorrentes, wraparound e ordem exata. Relógio com atraso de endpoint simulado e silêncio após o último PCM (regressão reproduzida e corrigida). Backpressure sem sobrescrita, mono duplicado, PCM_I16 negociado, ganho limitado, silêncio em underrun, NaN/Inf/clipping, falha de abertura, retry SHARED, desconexão, mudança de taxa, pausa/retomada e fechamento sem duas saídas vivas.
3. AddressSanitizer e UndefinedBehaviorSanitizer aprovados localmente. LeakSanitizer encontrou incompatibilidade com o rastreamento do executor ("does not work under ptrace"); a execução local aprovada usa `ASAN_OPTIONS=detect_leaks=0`. O workflow usa ASan/UBSan **e LeakSanitizer habilitado** num runner GitHub comum; seu resultado deve ser consultado antes de aprovar o APK.
4. Doze testes Kotlin aprovados: quatro verificações de isolamento/reachability e oito testes do sink com backend controlado. Cobrem backpressure, ordem write/start, posição, seek, taxa nova após drenagem, pausa/retomada, EOF, abertura/desconexão sem fallback, ganho e DSP desativado.
5. Compilação Android, lint estrito, APK e APK de instrumentação aprovados localmente. Anotações UnstableApi faltantes e um BOM literal do parser de letras foram corrigidos para manter o lint estrito; não foram criados baselines que escondam erros.
6. APK experimental 56, `3.0.0-aaudio-6cc-experimental`, com `arm64-v8a` e `x86_64`; assinatura experimental existente preservada. Testes sintéticos e fontes libFLAC não são empacotados como músicas no APK de reprodução.

## Testes preparados, mas não executados

Há **três testes instrumentados**: comparação PCM via JNI com todas as referências, streams AAudio silenciosos com mudança de taxa/pausa/duplicação/drenagem e MediaSession real com play/pause/seek/anterior/próxima/EOF. Compilaram, mas não foram executados: este ambiente não tem aparelho, emulador ou /dev/kvm.

Portanto **não estão aprovados fisicamente**: reprodução audível, Bluetooth/USB, foco real, tela desligada, estabilidade prolongada, latência, CPU/RAM do Android, xruns do hardware, reconexão física e comportamento dos fabricantes. As rotas estão implementadas, com validação digital/simulada e testes de dispositivo disponíveis. Não confundir estrutura implementada com ensaio físico concluído.

## Como reproduzir e avaliar

```sh
cmake -S app/src/main/cpp -B build/native-host -DCMAKE_BUILD_TYPE=Debug -DONDA_SANITIZE=ON
cmake --build build/native-host --target onda6cc_test -j2
ASAN_OPTIONS=detect_leaks=1 ctest --test-dir build/native-host --output-on-failure -V
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
# Somente com aparelho compatível: os testes de saída usam volume digital zero.
./gradlew :app:connectedDebugAndroidTest
adb logcat -s Onda6CC
adb shell dumpsys meminfo com.interbus.ondaplayer
```

Em hardware dedicado: verificar primeiro o PCM e a saída silenciosa; depois escuta controlada em volume baixo, sem investigar distorção com fones em volume elevado. Exercitar tela apagada/segundo plano, foco transitório/permanente e conexões/desconexões Bluetooth/USB. Registrar duração, modelo/API/ABI, rota, parâmetros reais, pico/anomalias, xruns/faltas PCM e proprietário máximo. Medir latência de saída e consumo reais separadamente: o tamanho do buffer não é medida de latência completa.

## Arquivos principais

- `app/src/main/cpp/{Core.h,Engine.*,FlacDecoder.*,Jni.cpp,CMakeLists.txt}`: ring, conversões, guarda de saída, AAudio, libFLAC e JNI.
- `engine/sixcc/*`: binding/test boundary, decoder/renderer, sink e telemetria.
- `PlaybackService.kt`: fábrica exclusiva, remoção do fallback/efeitos e falha controlada.
- `LabsScreen.kt`, `Components.kt`: efeitos indisponíveis explicitamente, status AAudio.
- `app/build.gradle.kts`: NDK 27.2.12479018, CMake 3.22.1, ABIs e testes.
- `third_party/*`, `assets/third_party/*`: fonte oficial e licença.
- `cpp/tests/*`, `src/test/*`, `src/androidTest/*`, `tools/generate-6cc-fixtures.py`: verificações e áudio sintético reproduzível.
- `.github/workflows/build-apk.yml`: sanitizers, testes, lint, APK aprovado e artefatos de verificação.

Nenhum merge automático para `novo-onda` está autorizado pelo workflow ou foi realizado. A branch destina-se a avaliação experimental e não substitui aprovação física.
