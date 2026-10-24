# Operação FLAC nativo

Branch: `labs/flac-nativo`, PR para `labs/kotlin-migration`. Base auditada: `eecc0b4` (Onda 1.0.3, build 39).
Referência do Media3: código-fonte da tag **1.11.1**, a versão em `app/build.gradle`, lida direto do repositório androidx/media.

## Resumo

- **O FLAC já tocava de forma nativa.** O caminho é Media3/ExoPlayer, o extrator FLAC do Media3 e o decodificador FLAC do Android (MediaCodec). Não há conversão para MP3 ou AAC na reprodução, e o elemento HTML `<audio>` não toca música no app Android. O arquivo original é lido no lugar, sem cópia nem alteração.
- **Havia perda de fidelidade, mas não por transcodificação.** Dois pontos:
  1. **Arquivos de 24 bits eram reduzidos para 16 bits no decodificador.** O app montava o AudioSink com `setEnableFloatOutput(false)`. Com isso, o Media3 não pede saída float ao decodificador, e o decodificador FLAC do Android entrega PCM de 16 bits. Os 8 bits de baixo são descartados, sem dither.
  2. **A normalização de volume vem ligada por padrão e altera as amostras de toda música, inclusive FLAC de 16 bits.** Isso é recurso, não defeito. Mas significa que, no padrão do app, nenhum arquivo chega ao Android exatamente como está no disco.
- **O que esta operação muda.** Um segundo caminho do próprio Media3, o **caminho fiel**, com saída float, ligado pelo ajuste **Saída em alta resolução**. Ele só entra quando normalização, Forçar volume, Audio Lab e velocidade diferente de 1× estão desligados, porque o Media3 não aplica processadores próprios na saída float.
- **Diagnóstico da reprodução** em Configurações › Seu som. Mostra o que realmente aconteceu com a música tocando: formato do arquivo, decodificador escolhido, PCM entregue ao Android, caminho, taxa do mixer do Android e saída em uso.
- **Não foi testado no aparelho.** Este ambiente não tem Android SDK. O código Android não foi compilado: a sintaxe foi conferida, os tipos do Media3 não. A última seção traz o roteiro do aparelho.

## Etapa 1 — Auditoria

### 1. Criação do ExoPlayer

Tudo em `OndaAudioController.java` (base `eecc0b4`):

- **Linha 29:** `new ExoPlayer.Builder(context, new LoudnessRenderers(...))`. É um player só, criado pelo `PlaybackService`.
- **Linhas 46–51:** `LoudnessRenderers.buildAudioSink`, com `DefaultAudioSink.Builder(context).setEnableFloatOutput(false)` e `setAudioProcessors(new OndaDspAudioProcessor(...))`.
- **Linha 37:** offload desligado (`AUDIO_OFFLOAD_MODE_DISABLED`). O áudio sempre passa por PCM no app, para os efeitos de sessão funcionarem.
- **Linha 124:** `DefaultMediaSourceFactory` com `ResolvingDataSource`. O item `onda-track:///<id>` (linha 137) vira, ao abrir, o URI real do arquivo.

### 2. Caminho de um `.flac`

1. **MediaStore ou SAF.** A biblioteca guarda só a referência (`nativeSource.uri`), em `NativeMusicFiles`. "Tocar sem adicionar" registra o URI em `ExternalOpen`.
2. **JS → nativo.** No Android, `createNativeMedia` (`android-media.js`) troca o `<audio>` por um proxy:
   - `src` só guarda o valor e não toca nada (linha 45);
   - os comandos vão para `OndaAndroid.command` (linha 26);
   - o `<audio>` só é usado para vídeo (`nativeBacked: !video`, linha 44).
3. **`PlaybackService` → `OndaAudioController.synchronize`.** Cada faixa vira `MediaItem` com `onda-track:///<id>`.
4. **`ResolvingDataSource` → `OndaAudioController.sourceUri`.** O URI `content://` original é aberto pelo `DefaultDataSource` (ContentResolver).
5. **Extrator.** O `DefaultExtractorsFactory` reconhece FLAC pela assinatura e usa o FlacExtractor do Media3. O `Format` sai com `audio/flac`, taxa, canais e `pcmEncoding` igual à profundidade da fonte (`FlacStreamMetadata.getFormat`, Media3 1.11.1, linha 262).
6. **Decodificador.** O `MediaCodecAudioRenderer` abre um decodificador `audio/flac` do Android, normalmente `c2.android.flac.decoder`. O nome real aparece no diagnóstico novo.
7. **AudioSink → AudioTrack**, no `DefaultAudioSink` do Media3.

### 3 e 4. Conversões: decodificação normal x perda

| Etapa | O que acontece | Perda? |
| --- | --- | --- |
| FLAC → PCM no decodificador | Decodificação, é o normal | Não, na fonte de 16 bits. **Sim, na de 24 bits, antes desta operação:** saída em 16 bits |
| PCM → OndaDspAudioProcessor | Normalização, Forçar volume e Audio Lab em double, de volta a 16 bits | Altera as amostras quando ativos. Desligados, a saída é idêntica à entrada |
| AudioTrack → mixer do Android | O Android mistura e, se a taxa difere da saída, reamostra | Fora do app |
| MP3 ou AAC | Não existe na reprodução | — |

Sobre a redução de 24 para 16 bits, o que o Media3 1.11.1 faz:

- **`MediaCodecAudioRenderer`, linhas 1163–1168:** só pede float ao decodificador (`KEY_PCM_ENCODING = ENCODING_PCM_FLOAT`) quando `audioSink.getFormatSupport(float) == SINK_FORMAT_SUPPORTED_DIRECTLY`.
- **`DefaultAudioSink`, linhas 691–707 e 1755–1756:** com `enableFloatOutput=false`, um formato float é convertido para 16 bits e informado como `SUPPORTED_WITH_TRANSCODING`. Então o float não é pedido.
- **`MediaCodecAudioRenderer`, linhas 653–664:** sem a chave de formato, o Media3 assume PCM de 16 bits na saída do decodificador.
- **`DefaultAudioSink`, linhas 755–760:** no caminho inteiro, a cadeia é `trimming → channel mapping → ToInt16 → processadores do app → Sonic`. Mesmo um decodificador que entregasse 24 bits seria convertido para 16 antes do processador do Onda.

**A outra conversão com perda que existe no app não é reprodução.** "Cortar áudio" (`NativeTrimmer.java`, linha 51) usa o Transformer do Media3 com `AUDIO_AAC` para gerar um arquivo novo, o trecho cortado. O original não é tocado.

### 5. Media3 ou `<audio>`

**Media3.** Ver o item 2 do caminho acima. Nenhum `audio.src` recebe URL de música no Android: as músicas usam `native:<id>` (`app.js`, linha 193), que o proxy só repassa como comando ao serviço.

### 6. MediaExtractor, MediaCodec, AudioTrack, AudioSink e ajustes próprios

- **MediaExtractor e MediaCodecList (`AndroidMusicDiscovery`):** só na importação, para ler o formato real e conferir se há decodificador. Não ficam no caminho da reprodução.
- **AudioSink e processadores:**
  - o único processador próprio é o `OndaDspAudioProcessor`, que aceita só PCM 16 bits (linha 21);
  - quando normalização, volume e Audio Lab estão desligados, ele copia cada amostra intacta (linha 73).
- **Efeitos do Android na sessão (`NativeEqualizer`):** DynamicsProcessing ou Equalizer na sessão de áudio, só quando o equalizador de 10 bandas está ligado.
- **Volume do player (`setVolume`):** fade, timer e compensação do EQ, aplicados pelo AudioTrack. No volume 1,0 não há ganho.

### 7. O arquivo original é preservado?

**Sim:**
- referências do MediaStore e do SAF são lidas no lugar;
- cópias antigas e o Cofre copiam os bytes como estão;
- a importação calcula o SHA-256 do arquivo inteiro na importação completa, ou a identidade rápida na 1.0.3, e nunca regrava o original;
- nenhum caminho de reprodução escreve no arquivo.

## Etapa 2 — Correção

O motor não foi trocado. Continua um ExoPlayer só, com o mesmo `DefaultAudioSink` do Media3.

- **`OndaAudioSink.java` (novo):** um AudioSink com dois DefaultAudioSinks do Media3.
  - **Processado:** o de sempre, PCM 16 bits com o processador do Onda e o Sonic.
  - **Fiel:** `setEnableFloatOutput(true)`, sem processador próprio.
  - **Escolha do caminho:**
    - `getFormatSupport` responde pelo caminho desejado; é isso que faz o renderer pedir float ao decodificador;
    - a troca acontece em `configure`, ou seja, na troca de faixa;
    - se o caminho antigo ainda tem áudio na fila, ele termina de tocar antes do novo começar.
  - Os ajustes de sessão, volume, atributos e velocidade vão para os dois caminhos.
- **`HiResPolicy.java` (novo):** a regra pura de quando o caminho fiel pode entrar.
  - Exige: ajuste ligado, normalização desligada, Audio Lab desligado, Forçar volume em 100% e velocidade 1×.
  - Dá o motivo quando não pode, o nome do PCM e o veredito honesto: nunca diz "bit-perfect".
- **`OndaAudioController`:**
  - monta o `OndaAudioSink`;
  - `reapplyAudioPath()` prepara a faixa atual de novo, na mesma posição, quando um ajuste muda o caminho pedido. É uma pausa curta, para o decodificador negociar float ou 16 bits outra vez.
- **`PlaybackService`:**
  - comando `hires`, guardado em `onda_audio/hiRes`, **desligado por padrão**;
  - "speed", "normalize", "boost", "audioLab" e "hires" reaplicam o caminho;
  - registra o `PlaybackDiagnostics`.
- **`PlaybackDiagnostics.java` (novo):** ouve `onAudioDecoderInitialized`, `onAudioInputFormatChanged` e `onAudioTrackInitialized` do Media3. Além disso, lê:
  - a taxa do mixer (`PROPERTY_OUTPUT_SAMPLE_RATE`);
  - a saída de mídia em uso (Android 13+), com as taxas e formatos que ela aceita;
  - no Android 14+, se a saída aceita mixer bit-perfect.
- **Interface:**
  - `audio-fidelity.js`, com Saída em alta resolução e Diagnóstico da reprodução logo abaixo de Normalização de volume;
  - estilos em `settings-beta.css`;
  - ponte `playbackDiagnostics()`.

Ficou como estava:
- controles, fila, Media3 Session (notificação, Bluetooth e tela bloqueada) e reprodução em segundo plano;
- equalizador de 10 bandas (efeito de sessão, funciona nos dois caminhos), Audio Lab, normalização, velocidade e fade;
- toda a interface.

**Por que vem desligado:** o caminho novo mexe na saída de áudio e não pôde ser testado em aparelho. Depois do roteiro abaixo, dá para ligar por padrão.

**O que não muda:** com normalização, Audio Lab, Forçar volume ou velocidade em uso, o áudio continua em 16 bits. O Media3 1.11.1 não aplica processadores próprios na saída float.

## Etapa 3 — Fidelidade

- **Taxa e profundidade da fonte:** lidas do arquivo pelo `AudioFileProbe` na importação. Na reprodução, o diagnóstico mostra o que o extrator informou.
- **PCM entregue ao AudioTrack:**
  - no caminho processado, sempre PCM 16 bits;
  - no fiel, PCM float 32 bits para fontes de 24 bits (24 bits cabem sem perda em float 32) e PCM 16 bits para fontes de 16 bits;
  - o diagnóstico mostra o valor real, pelo `onAudioTrackInitialized`.
- **Reamostragem:**
  - o Media3 não reamostra com velocidade 1×; o AudioTrack é aberto na taxa da fonte;
  - o Android reamostra quando essa taxa difere da saída em uso. Na maioria dos aparelhos, o mixer é de 48 kHz: 44,1 kHz e 96 kHz são convertidos pelo sistema;
  - o diagnóstico mostra a taxa do mixer e avisa quando há conversão.
- **DAC USB:**
  - o Android entrega ao DAC o que o mixer produz;
  - aparelhos com Android 14+ podem oferecer mixer bit-perfect para USB (`setPreferredMixerAttributes`). O diagnóstico mostra se a saída oferece, mas o Onda **ainda não pede** esse modo;
  - sem ele, há mistura e possivelmente reamostragem do sistema, mesmo no caminho fiel.
- **Equalizador e Audio Lab:**
  - o Audio Lab e a normalização processam em double e voltam a 16 bits arredondando, sem dither; por isso bloqueiam o caminho fiel;
  - o equalizador de 10 bandas é efeito do Android na sessão e altera o áudio nos dois caminhos.
- **Bit-perfect:** **não é afirmado.** O caminho fiel garante que o Onda entrega ao Android as amostras decodificadas sem reduzir bits nem processar. O que o Android faz depois (mistura, reamostragem, volume do sistema) depende do aparelho e da saída.

## Etapa 4 — Testes

### Arquivos reais

Gerados por `tests/fixtures/flac/generate.py` (numpy + ffmpeg), 3 segundos cada:

| Arquivo | ffprobe | O que o AudioFileProbe do app lê |
| --- | --- | --- |
| `flac-16-44100.flac` | flac, s16, 44100 Hz, 16 bits, 2 canais | FLAC 44100 Hz 16 bits 2 canais |
| `flac-24-48000.flac` | flac, s32 (24 bits), 48000 Hz, 2 canais | FLAC 48000 Hz 24 bits 2 canais |
| `flac-24-96000.flac` | flac, s32 (24 bits), 96000 Hz, 2 canais | FLAC 96000 Hz 24 bits 2 canais |
| `mp3-44100.mp3` | mp3, 192 kbps, 44100 Hz | MP3 (taxa e canais vêm do MediaExtractor na importação) |
| `aac-44100.m4a` | aac, 192 kbps, 44100 Hz | não lê MP4 (o formato vem do MediaExtractor na importação) |

O conteúdo:
- 2 s de tons em -12 dBFS, com um tom de 3 kHz em -110 dBFS por baixo;
- no último segundo, só esse tom, como a cauda de um fade.

### `tests/flac-native/run.sh` (JVM, código do app)

Roda aqui com JDK e ffmpeg (`npm run test:flac-native`). Usa o código real do app: AudioFileProbe, OndaDspAudioProcessor, OndaLoudness e HiResPolicy. O `BaseAudioProcessor` é copiado do Media3 1.11.1. O decodificador do Android não roda na JVM: o ffmpeg decodifica os mesmos arquivos, e os dois modos de saída do decodificador do Android são reproduzidos (float, e 16 bits descartando os 8 bits de baixo).

**Leitura do formato:** os três FLAC com taxa e bits corretos; MP3 reconhecido.

**Saída float:** preserva 100% das amostras nos três FLAC (0 diferentes).

**Saída 16 bits, em 24/48 e 24/96:**
- 95–97% das amostras mudam, com erro RMS de -94,9 dBFS;
- a cauda de 3 kHz em -110 dBFS vira um degrau de 1 bit (-94,3 dBFS de distorção, não o tom original).
- No FLAC de 16 bits, nada muda.

**Processador do Onda:**
- desligado, a saída é idêntica à entrada, bit a bit;
- com a normalização ligada (padrão), 66,5% das amostras são alteradas (ganho final +2,43 dB neste arquivo);
- Forçar volume em 150% altera as amostras;
- o processador recusa entrada float.

**Regra do caminho fiel:** 9 verificações, incluindo o veredito que não fala em bit-perfect.

Resultado: **todas as verificações passaram.**

### Outros testes

- `tests/audio-fidelity.test.js` (novo, `npm test`): linhas do diagnóstico nos casos fiel, processado, ocioso e MP3.
- `tests/integration/flac-diagnostics-browser.cjs` (novo, com ponte simulada): o ajuste envia `hires`, e o diagnóstico mostra arquivo, decodificador, PCM, caminho, conversão do mixer e saída, sem rolagem horizontal.
- `app/src/test/java/.../HiResPolicyTest.java` (novo, JUnit): roda na CI com Gradle; não roda aqui.
- **Regressões:**
  - `npm test`: 254 aprovados; as 9 falhas são as mesmas da base, porque dependem do jsdom, que não existe neste ambiente;
  - testes de navegador: configurações, player, Pastas 1.0.3, Explorer 2 e telas passaram.

### O que não foi possível testar aqui

- **Compilar o Android:** não há SDK. A sintaxe do Java passou no javac; os tipos do Media3 não puderam ser conferidos.
- **Reproduzir no aparelho:** o nome real do decodificador, se ele aceita saída float, o AudioTrack em float, o mixer e os DACs USB.
- **A troca de caminho durante a reprodução:** a espera do fim da fila e o preparo de novo na mesma posição.

## Roteiro no aparelho

Os arquivos de `tests/fixtures/flac` podem ser copiados para o aparelho. Músicas reais de 16/44,1, 24/48 e 24/96 também servem.

1. **Padrão do app** (normalização ligada, alta resolução desligada). Tocar o FLAC 24/96 e abrir Configurações › Seu som › Diagnóstico da reprodução. Esperado:
   - Arquivo: FLAC · 96 kHz · 24 bits;
   - Saída do decodificador: PCM 16 bits;
   - Caminho: Processado · Saída em alta resolução desligada.
2. **Desligar Normalização** e ligar **Saída em alta resolução**. A música dá uma pausa curta e continua do mesmo ponto. Esperado:
   - Saída do decodificador: PCM float 32 bits;
   - Entregue ao Android: PCM float 32 bits · 96 kHz;
   - Caminho: Fiel;
   - Resultado: Entregue ao Android sem reduzir bits.

   Se continuar em PCM 16 bits com o caminho Fiel, o decodificador do aparelho não aceita saída float. É informação do aparelho: anotar o nome do decodificador.
3. Repetir com o **FLAC 24/48 e o FLAC 16/44,1**. No de 16 bits, o esperado é PCM 16 bits, com o resultado "sem reduzir bits".
4. **MP3 e AAC:** tocam nos dois caminhos. No fiel, podem aparecer em float, porque o decodificador entrega float.
5. **Ligar Audio Lab, normalização, Forçar volume ou velocidade 1,25×** com alta resolução ligada. O caminho volta para Processado, com o motivo, e o efeito funciona na hora.
6. **Fila com faixas de 16 e de 24 bits misturadas,** com o caminho fiel: a passagem entre faixas não pode cortar o fim da anterior.
7. **Equalizador de 10 bandas** nos dois caminhos.
8. **Notificação, Bluetooth, tela bloqueada e app em segundo plano** durante a troca de caminho.
9. **DAC USB:** anotar a Saída (tipo, nome e taxas aceitas), a taxa do mixer e o Bit-perfect do Android.

Anotar, para cada arquivo: formato original, decodificador, saída do decodificador, PCM entregue, caminho, mixer, saída e qualquer erro ou corte.
