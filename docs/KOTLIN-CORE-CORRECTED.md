# Kotlin Core — base corrigida e migração ampliada

Data: 24/10/2026. Origem: `labs/kotlin-objetivo2`, **902a2010f156071ea8ccb39a9bd493f82a63612c**.
Branch de trabalho: `labs/kotlin-playback-corrected`. Versão mantida: **1.0.3 / 39**.

## Correção da base

A entrega anterior (`b205319`, `labs/kotlin-playback-emergency`) partiu de `eecc0b4`, anterior ao trabalho
FLAC/Objetivo 2 do Claude. Portanto, aquele APK não continha as mudanças posteriores de alta resolução,
detecção de PCM incorreto, chavinhas e cartões. Esta entrega substitui aquele APK para testes.

A branch nova nasceu diretamente de **902a201** e não por cherry-pick do controlador antigo.
O commit de origem contém explicitamente “ruído e música 2× na alta resolução; chavinhas visíveis;
cores dos cartões”. Foram preservados todos os arquivos desse commit, incluindo:

- `FloatPcmCheck`: detecção de buffers PCM16 anunciados como float, sem mover a posição do buffer;
- `HiResPolicy`: ordem dos bloqueios, limites e textos de diagnóstico;
- fallback PCM16 do sink antes da escrita de buffers inválidos, bloqueio de float na sessão e nome do decoder;
- os dois sinks Media3, troca com drenagem e limite de três segundos;
- preferências Kotlin, TrackInfo, diagnóstico Compose e suas integrações;
- CSS/JS, tokens das chavinhas, cores dos cartões, temas e imagens.

A igualdade dos arquivos visuais, do detector, da política e do serviço foi verificada com
`git diff 902a201 -- app/src/main/assets app/src/main/res app/src/main/AndroidManifest.xml
app/src/main/java/com/interbus/ondaplayer/FloatPcmCheck.java
app/src/main/java/com/interbus/ondaplayer/HiResPolicy.java
app/src/main/java/com/interbus/ondaplayer/PlaybackService.java` (nenhuma diferença).

## Núcleo do app migrado para Kotlin

| Componente | Contratos e comportamento preservados |
| --- | --- |
| `OndaAudioController` | Construtores Java; fila e fontes; repetição/shuffle; liberação; metadados via TrackInfo; Fidelity e renegociação na mesma posição |
| `OndaAudioSink` | Sinks processado/fiel; formato consultado antes de abrir codec; drain; proteção FloatPcmCheck; eventos/ajustes/diagnóstico |
| `OndaLoudness` | Monitores synchronized; ReplayGain; RMS; velocidades de ganho; boost separado; soft limiter; constantes e chamadas estáticas Java |
| `OndaDspAudioProcessor` | PCM16; buffers; ordem e precisão das operações; transições entre bancos; EQ/Pro; limiter; RoomEffects; espectro |
| `AudioLabBackend` | Publicação dos bancos; volatile/synchronized; revisões, status, callbacks e campos Java |

Os cinco arquivos Java de produção foram substituídos por `.kt` em `app/src/main/kotlin/com/interbus/ondaplayer`.
`Resolver`, `NativeSources`, `LoudnessRenderers` e `Fidelity` também estão no controlador Kotlin.
`@JvmField`, `@JvmStatic` e `@Throws` mantêm os acessos de Java; `@Volatile` e `@Synchronized`
conservam os contratos entre as threads. O loop de amostras não cria coleções/lambdas por amostra.

O motor externo **continua sendo AndroidX Media3/ExoPlayer 1.11.1**. Foram migradas as camadas de
controle, saída e processamento que pertencem ao Onda, sem reescrever a biblioteca Media3.
O `PlaybackService` permanece Java nesta entrega; mantém lifecycle Android, MediaSession, controles,
notificações e consumo dos novos componentes Kotlin. `NativeEqualizer`, filtros e RoomEffects não foram
reescritos. Nenhuma versão, dependência, tela, asset ou configuração Gradle do app foi alterada.

## Testes e evidências

Validação progressiva:

1. Controlador adaptado à base corrigida: compilação mista e **151 testes JVM** aprovados; **281 JS**.
2. Loudness/backend/DSP: compilação e suíte aprovadas, incluindo os dois novos testes de equivalência.
3. Sink Kotlin e pacote completo: resultados finais abaixo.

### Testes novos

As versões Java de **902a201** foram congeladas nos testes como `OndaLoudnessOriginal`,
`AudioLabBackendOriginal`, `OndaDspAudioProcessorOriginal` e `OndaAudioSinkOriginal`.
Só os nomes foram ajustados; não entram no APK de produção.

- `PlaybackCoreEquivalenceTest`: 12.000 blocos de mudanças de normalização, boost, ReplayGain e reset,
  comparando ganhos bit a bit; bordas de limite e parsing; PCM comparado byte a byte contra Java em
  8/44,1/96 kHz, 1/2/6 canais, 60 blocos por combinação, com transições de EQ/Pro, efeitos, boost e flush.
  Confere também status, revisões, quadros e filtros efetivamente aplicados.
- `AudioSinkMigrationTest`: delegates Media3 gravam a sequência de chamadas da implementação Java e
  Kotlin. Confere PCM16 mal anunciado como float reconfigurado antes da escrita, identificação do decoder,
  bloqueio persistente na sessão, float válido, ajustes, lifecycle e drenagem sem consumir o buffer pendente.
- `KotlinPlaybackInteropTest`: fontes externas FLAC, API estática Java, Resolver, acesso adiado e rejeição
  de fontes inválidas. `Media3AudioTest`: extração FLAC/MP3 e bytes originais com normalização on/off.

`tests/flac-native/run.sh` passou a usar o bytecode misto produzido pelo Gradle (antes compilava só
arquivos Java que já não existem). `run.py` compila o checker/stubs existentes e inclui o runtime Kotlin.
Não baixa nem monta um compilador Kotlin alternativo. O checker e os fixtures permanecem iguais aos da
base corrigida. Continua exigindo JDK, toolchain Android do projeto e ffmpeg.

### Resultado final

**BUILD SUCCESSFUL**, partindo de `./gradlew clean` e executando `python3 build.py`:

| Verificação | Resultado |
| --- | --- |
| Assemble debug/release | Ambos aprovados, compilação mista Java/Kotlin |
| Testes JVM/Robolectric | 156 testes em 41 suítes; 0 falhas, 0 erros, 0 ignorados |
| JavaScript (`npm test`) | 281 aprovados, 0 falhas |
| Integração JSDOM (`npm run test:integration`) | Aprovada |
| Lint debug/vital release | Aprovados; debug com 0 erros e 53 avisos |
| `npm run test:flac-native` | Todas as verificações passaram com bytecode Kotlin real e ffmpeg |
| Assinatura/zipalign | Assinatura v2 válida, 1 signatário; alinhamento aprovado |
| Isolamento de variantes | Laboratório Compose debug fora do release |
| Inspeção do APK | CSS/JS corrigidos idênticos a 902a201; FloatPcmCheck presente; oráculos Java fora do DEX |
| Diferença contra a base | Assets, recursos, manifesto, serviço, detector, política e Gradle inalterados |
| `git diff --check` | Aprovado |

Os fixtures incluem FLAC 16/44,1, 24/48 e 24/96; MP3 e AAC. O checker verificou saída PCM
idêntica com processamento desligado, alterações esperadas com normalização/boost, preservação de
amostras em float e detecção de PCM16 mal anunciado como float nos cinco formatos.
São testes de amostras em JVM/ffmpeg; não substituem o MediaCodec e a saída física no aparelho.

APK: `Onda-Player-1.0.3-Kotlin-Core-Base-Corrigida.apk`.
SHA-256: `b00fc74ea07d7c9a569bb37addf77db2a9ae5ecae9895e33f5e6be90a60596fa`.

## Problemas de ambiente e avisos

- JDK local usa o módulo compilador real e launcher `javac` local, como na rodada anterior; proxy e
  SDK foram configurados somente no ambiente local. Nada disso foi levado ao código do aplicativo.
- O build incremental encontrou R classes duplicadas após trocar de base. O resultado entregue foi
  validado com limpeza dos intermediários, sem remover dependências para contornar o problema.
- Avisos de interoperabilidade Kotlin 2.4 para tipos Java package-private remanescentes e APIs de áudio
  deprecated são registrados pelo compilador; não foram resolvidos reescrevendo componentes fora do escopo.
- Tentativa de teste Playwright bloqueada: Chromium ausente e download retornando arquivo inválido.
  Não se afirma validação visual em navegador nesta rodada. Assets e recursos foram comparados à base.

## Limites e próximo passo

Robolectric, delegates gravadores e ffmpeg não são o codec/DAC físico do Galaxy M34. Não se declara
correção acústica nova, bit-perfect, compatibilidade com todo codec ou ganho de desempenho medido.
A correção de ruído existente foi preservada e seu fluxo foi coberto por regressão automatizada.

Testar o novo APK no aparelho: FLAC 16/24 bits e MP3; alta resolução on/off; normalização on/off;
Forçar volume; Audio Lab/Pro/EQ; velocidade; troca de faixa; segundo plano; notificação/Bluetooth;
SAF/MediaStore/abertura externa. Conferir o diagnóstico e as chavinhas nos três temas.

A próxima conversão de maior risco é `PlaybackService`, agora que os componentes de áudio estão
Kotlin e compilam com o serviço Java. Deve manter os mesmos testes de sessão/notificação e ser seguida
por validação em aparelho. Não alterar codec/algoritmos e lifecycle ao mesmo tempo sem evidência.
