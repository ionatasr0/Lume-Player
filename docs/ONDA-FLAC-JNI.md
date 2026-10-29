# Onda FLAC Engine — etapa 2: libFLAC/JNI → PCM

Branch: `labs/audiotrack-engine`.

Estado atual: [etapa 3 — AudioTrack Renderer integrado à Labs](ONDA-AUDIOTRACK-RENDERER.md). Este arquivo registra o escopo histórico da sua etapa.

A Labs agora tem decodificação FLAC real pela **libFLAC 1.5.0**, chamada por JNI/C++. O resultado são blocos de PCM inteiro assinado, intercalado e little-endian, em **16 bits ou 24 bits empacotados em três bytes**, sem normalização, ganho, conversão para float, mudança de taxa ou redução de bits.

Esta etapa entrega a API de decodificação, não um novo modo de reprodução na interface. Não abre AudioTrack, não muda o PlaybackService e não aciona o protótipo LabsDirectAudioTrack. A conexão com a saída de áudio e o serviço fica para a etapa 3.

## Organização e preservação da Standard

- `onda-flac-native`: Android Library com CMake/JNI e licença da libFLAC. Dependência **somente** de `labsImplementation` no app.
- `app/src/labs/.../OndaFlacDecoder.kt`: contrato Kotlin para formatos, blocos PCM, cancelamento e resultados.
- `OndaFlacSource.decode`: adaptador de ContentResolver para `content://`/SAF/MediaStore e `file://`, já autorizados pelo Android.
- Identificação e pré-validação da etapa 1 continuam separadas em `OndaFlacEngine.inspect`.

A Standard continua usando seu caminho Media3 e seu application ID anterior. Não depende do módulo nativo em tempo de execução e não recebe `libonda_flac_jni.so` nem a licença da Labs. Um teste de empacotamento confere os dois APKs no CI. Como o módulo Android Library faz parte do projeto Gradle, preparar o projeto completo passa a incluir NDK/CMake no ambiente de desenvolvimento.

## Dependência e build

O CMake obtém o arquivo oficial durante o **build**, nunca durante o uso do app:

- Release: `https://downloads.xiph.org/releases/flac/flac-1.5.0.tar.xz`
- Tag upstream: `1.5.0`, commit `1507800de4b70e21be71f38caa0d9079d0bc6e45`.
- SHA-256: `f2c1c76592a82ffff8413ba3c4a1299b6c7ab06c734dee03fd88630485c2b920`.
- CMake Android: 3.22.1; NDK: 27.2.12479018; minSdk 26.
- ABIs: arm64-v8a, armeabi-v7a e x86_64. As três ABIs foram compiladas com NDK r27c/CMake 3.22.1 e os segmentos ELF LOAD tiveram alinhamento de 16 KiB conferido.

A libFLAC é vinculada estaticamente à ponte; seus símbolos ficam privados. CLI `flac`, `metaflac`, exemplos, testes upstream, Ogg e libFLAC++ não são construídos para o app. Não há decoder do Android/MediaCodec neste caminho. O CMake também corrige a detecção de fseeko no Android de 32 bits quando o NDK legado reporta versão de sistema 1, verificando o símbolo no header Bionic antes de habilitá-lo. As otimizações assembly/SIMD ficam desabilitadas nesta primeira integração; a implementação C é usada em todas as ABIs.

A licença BSD/Xiph está em `onda-flac-native/src/main/assets/licenses/libFLAC-COPYING.Xiph`, incluída no APK Labs. Não há link dos utilitários GPL.

```sh
sdkmanager "ndk;27.2.12479018" "cmake;3.22.1"
./gradlew :app:assembleLabsDebug :app:assembleStandardDebug
python3 tests/flac-jni/check-apk.py
```

O build precisa de acesso aos repositórios Gradle/Android e à release verificada da libFLAC na primeira execução. Depois de instalado, o decoder funciona offline.

## API e formato dos blocos

Chamar em worker de IO. A API é síncrona e não cria thread própria:

```kotlin
val cancellation = OndaFlacDecoder.Cancellation()
val result = OndaFlacSource.decode(contentResolver, uri, cancellation) { block ->
    // block.format: sampleRate, channels, bitsPerSample e bytesPerFrame.
    // block.firstSample: índice de frame PCM por canal desde o início.
    // block.frameCount: quantidade de frames PCM neste bloco.
    // block.data: bytes de propriedade do consumidor, sem reutilização posterior.
    consumePcm(block) // Implementação do chamador; não existe AudioTrack nesta etapa.
    true             // false encerra a decodificação de forma controlada.
}
```

Para uma fonte sem Android:

```kotlin
val result = OndaFlacDecoder.decode({ file.inputStream() }) { block ->
    consumePcm(block)
    true
}
```

Um frame PCM contém uma amostra de cada canal. Em estéreo, a ordem é L0, R0, L1, R1. Em múltiplos canais, segue a ordem definida pelo FLAC; não há remapeamento. O tamanho do array é `frameCount × channels × (bitsPerSample / 8)`.

Cada bloco contém um frame FLAC decodificado, limitado a 65.535 frames PCM e oito canais: no máximo 1.572.840 bytes de payload para PCM24. Não existe acumulação da música inteira no motor. A JNI usa um buffer de leitura de 64 KiB; arrays de saída são independentes para o chamador poder consumi-los sincronicamente ou mantê-los explicitamente. O chamador deve aplicar seu próprio controle de fila/memória se os mantiver.

## Abertura, validação e recursos

A fonte é aberta uma vez para o preflight e novamente, desde o início, para a libFLAC. Os dois InputStreams são fechados inclusive em erro, cancelamento ou exceção do consumidor. Não há cópia temporária do arquivo, caminhos derivados de `content://`, descritor nativo transferido, ponteiro exposto ao Kotlin ou handle persistente. A sessão nativa existe apenas durante a chamada JNI, com liberação por RAII.

A leitura é feita por callbacks do InputStream, sem exigir seek/mark/reset. Leituras curtas e retorno zero são tratados. No stream efetivamente decodificado, a JNI reconfere assinatura e envelopes dos metadados, limites de 64 MiB/4.096 blocos, STREAMINFO inicial/único e tipo 127 proibido antes de entregar os bytes à biblioteca. O STREAMINFO real também é comparado ao preflight; mudanças em parâmetros suportados ou no total/MD5 retornam `SOURCE_CHANGED`. Valores fora do formato desta etapa retornam `UNSUPPORTED_FORMAT`.

Cada frame real é conferido novamente contra taxa/canais/bits/tamanho máximo do STREAMINFO. Valores de amostra fora da profundidade original são recusados. O conteúdo dos metadados opcionais não é disponibilizado pela JNI. A libFLAC pode usar a seek table internamente, mas não há API de seek nesta etapa.

## Integridade e resultados

- `Completed(format, framesDecoded, md5Verified)`: término da fonte sem erros de decodificação, com contagem real de amostras conferida quando declarada. `md5Verified=true` somente se havia MD5 não zero e `finish()` confirmou a assinatura.
- `Cancelled(framesDecoded)`: token cancelado, thread interrompida, InterruptedIOException ou consumidor retornando false. Não representa validação completa do áudio.
- `Failed(code, message)`: falha de preflight, IO/permissão, biblioteca indisponível, formato não suportado, corrupção, contagem de amostras incompatível, mudança de fonte ou MD5 divergente.

Erros de CRC/sincronismo da libFLAC encerram a operação. O motor não emite silêncio de ocultação de erro e não tenta continuar após corrupção. Exceções lançadas pelo consumidor atravessam a JNI e são propagadas ao chamador após a limpeza, inclusive IOException do próprio consumidor.

**Os blocos entregues são provisórios até `Completed`.** Uma divergência de MD5 só é detectada ao terminar a música. Uma futura exportação deve usar arquivo temporário e confirmar o resultado antes de publicar a saída. Se o arquivo não declara MD5, `md5Verified=false`; se não declara total de amostras, a duração real é contada durante o decode. Sem essas informações, não se promete detectar a remoção de frames completos no final de uma fonte que permanece sintaticamente válida.

`OndaFlacEngine.DECODER_AVAILABLE` agora consulta se a biblioteca JNI pode ser carregada. `AUDIO_OUTPUT_AVAILABLE` permanece `false`. Fontes de 4–32 bits continuam identificáveis pelo parser, mas a decodificação desta etapa aceita exclusivamente 16/24 bits e 1–8 canais. Não há conversão silenciosa de profundidades diferentes.

O cancelamento é observado antes e durante a pré-validação e a cada leitura/bloco nativo. Um provedor SAF bloqueado dentro de `read()` ainda precisa retornar ou atender à interrupção para a tarefa encerrar. Cancelar não fecha o recurso de outro thread nem interrompe playback existente.

## Testes reprodutíveis

```sh
# Linux/macOS: JDK 17 com JAVA_HOME, compilador C++, CMake e FFmpeg instalados.
python3 tests/flac-jni/run.py
# Suíte Kotlin comum, sem exigir JNI Linux no classpath do teste Android:
./gradlew :app:testLabsDebugUnitTest --tests '*OndaFlac*'
```

O runner compila a mesma ponte C++ usada no Android, a vincula à mesma libFLAC e a carrega numa JVM real com `-Xcheck:jni`. As dependências Kotlin 2.2.21/JUnit têm versões e SHA-256 fixados no script.

Validação realizada nesta entrega: **46 testes aprovados**, incluindo os 26 testes da etapa 1, quatro testes Kotlin da nova API e 16 testes de integração nativa. As comparações percorrem todos os bytes, não apenas metadados ou amostras selecionadas:

| Fonte | Profundidade | Canais | Frames PCM decodificados |
|---|---:|---:|---:|
| FLAC real 44,1 kHz | 16 bits | 2 | 132.300 |
| FLAC real 48 kHz | 24 bits | 2 | 144.000 |
| FLAC real 96 kHz | 24 bits | 2 | 288.000 |
| Vetores extremos 48 kHz | 16 bits | 1 e 2 | 10.007 por arquivo |
| Vetores extremos 48 kHz | 24 bits | 2, 6 e 8 | 10.007 por arquivo |

Os FLAC reais são comparados com PCM de referência do FFmpeg. Os vetores gerados são comparados diretamente com os inteiros originais, incluindo extremos positivo/negativo, -1, zero e bytes inferiores não nulos em PCM24. Todos os oito casos concluíram com bytes idênticos e MD5 confirmado.

Também passaram `assembleLabsDebug`, `assembleStandardDebug` e os 30 testes Gradle `*OndaFlac*`. As assinaturas dos dois APKs foram verificadas e o teste de empacotamento confirmou JNI/licença somente na Labs e alinhamento ELF de 16 KiB nas três ABIs.

Também foram verificados reads parciais/zero, fontes sem seek, corrupção/truncamento, MD5 ausente/divergente, total desconhecido/incorreto, cancelamento, propagação de exceções, alteração de fonte/metadados, fechamento de recursos e 12 decodificações concorrentes/repetidas. A validação em JVM não equivale a executar a biblioteca em aparelho Android; o teste final no dispositivo continua necessário antes de ativar o caminho no player.

## Próxima etapa

Conectar o consumidor PCM ao AudioTrack, definindo formatos por versão do Android, buffers e estado de saída. Depois integrar play/pause/seek/fila ao serviço e garantir um único motor ativo. PCM24 empacotado exige uma política explícita de saída conforme a API/dispositivo; não deve ser presumido compatível com todo Android 8+.

Referências primárias: [API do stream decoder](https://xiph.org/flac/api/group__flac__stream__decoder.html), [release 1.5.0](https://xiph.org/flac/2025/02/11/flac-1-5-0-released.html), [fonte/licenças](https://github.com/xiph/flac/tree/1.5.0), [NDK r27 e páginas flexíveis](https://github.com/android/ndk/wiki/Changelog-r27).
