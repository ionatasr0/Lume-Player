# Retorno ao AudioTrack — build experimental 58

## Proveniência e preservação

Base indicada pelo proprietário: `codex/fix-queue-drag-position`, HEAD
`fcf3c77d66bf2cc7beba82432ca663ffb9fbd6b2` (2026-11-01). Recuperação em
`recovery/audiotrack-stable`, descendente direto dessa base. Nenhum reset,
force-push ou alteração das branches posteriores.

APK original disponível: [Actions push #364](https://github.com/ionatasr0/Onda-Player/actions/runs/41364303369),
[Onda-APK](https://github.com/ionatasr0/Onda-Player/actions/runs/41364303369/artifacts/13106701378).
O run #365 do PR também compilou o mesmo HEAD; o artefato do evento push foi
selecionado por sua correspondência direta com o commit, sem merge sintético.

- APK original: `Onda-novo-fcf3c77.apk`, versão 55 / `2.0.5-queue-fix-experimental`.
- SHA-256 do APK: `dfa1188cc7fcfc1ead386656b770fab7e0197ab64e172ec1d09d7f20c4848b35`.
- SHA-256 do ZIP original: `90bfc483f6363574accaff2cef12a69532c2d25b7c6c1356f571d7db7072d947`.
- Certificado SHA-256: `03b150ca08f99f2e61776ce7bb74737bfd63f51872f99eb68312a696a09ce8d0`.

A build 58 é uma nova compilação experimental com correções, não o APK original.
Mantém `com.interbus.ondaplayer`, assinatura de testes da base e nomes/formatos
dos dados persistidos. O versionCode 58 permite atualização das builds 55–57
assinadas com o mesmo certificado sem desinstalar. Fazer backup antes de testes;
uma instalação com certificado diferente precisa de um caminho de migração próprio.
Não limpar dados nem desinstalar para contornar falha de instalação.

Kotlin, Compose, biblioteca/pastas, player/miniplayer, fila/reorganização, letras,
MediaSessionService e preferências vêm integralmente da referência. A recuperação
não importa a UI nem o motor das branches antigas ou da branch AAudio.

## Auditoria do caminho de áudio

`PlaybackService` → `OndaRenderersFactory` → `OndaFlacRenderer` /
renderer MediaCodec → `EffectsAudioSink` → `DefaultAudioSink` →
`AudioTrackAudioOutputProvider` → AudioTrack.

- **FLAC:** a referência usa `FlacFrameDecoder` em Kotlin. Não possui libFLAC,
  JNI, NDK ou CMake. Esses componentes pertencem ao experimento posterior e não
  são incorporados nesta recuperação. O fallback do decodificador do sistema
  continua usando o mesmo sink AudioTrack.
- **Escala:** FLAC até 16 bits é alinhado para PCM16; FLAC 17–24 bits produz
  float32 por `amostra / 2^(bits-1)`. Não reinterpretar inteiros PCM como float,
  nem multiplicar float por 32768/8388608 na saída float.
- **DSP:** uma única passagem EQ/graves → crossfeed → reverb. O sink conserva
  a cópia já processada em escritas parciais. A prévia OndaMix toca um WAV já
  processado por seu próprio player, sem passar novamente pelo DSP de reprodução.
- **EQ/pré-amplificação:** filtros RBJ independentes por canal, ganhos ±12 dB;
  pré-amplificação atenuadora calculada pela resposta combinada de 512 pontos,
  incluindo graves. Não é um normalizador de loudness/ReplayGain.
- **Crossfeed:** mistura atrasada e passa-baixas dividida por `1 + amount`.
  Mono/multicanal não são misturados.
- **Reverb:** combs normalizam a injeção por `1-feedback`; quatro saídas são
  ponderadas em 0,25, seguidas por dois all-pass e mistura dry/wet suavizada.
- **Volume:** não há AGC, ReplayGain ou normalização de loudness nesta base.
  O volume do player é unitário, exceto fade de saída existente (apenas atenua).
  O volume do Android e efeitos externos ao app dependem do aparelho.
- **Buffers:** manter a política padrão do Media3 1.11.1: alvo PCM de 500 ms,
  respeitando o mínimo do AudioTrack, alinhamento de frames e margem para
  velocidade de reprodução. Não confundir tamanho de buffer com ganho de sinal.
- **Transições:** flush/reset/configure limpam cópia pendente e filtros;
  descontinuidade/novo offset solicitam reinicialização antes do próximo buffer.
  Pausa preserva o histórico. Os efeitos têm suavização existente, mas isso
  não comprova ausência de estalos na rota física.

## Validação e limites

### Correções desta build

- Provider AudioTrack explícito na fábrica, tanto para FLAC Kotlin quanto para
  fallback MediaCodec. Nenhuma dependência ou biblioteca AAudio/libFLAC/JNI.
- Conversões de saída PCM8/16/24/32 usam a inversa da escala de entrada,
  arredondamento e saturação apenas na borda representável. A referência
  multiplicava por `2^(bits-1)-1` e truncava: até um código PCM era perdido
  mesmo com processamento de identidade. Float32 permanece normalizado.
  DSP de PCM32 usa float e, portanto, não preserva todos os 32 bits de precisão;
  o bypass preserva os bytes, sem prometer bit-perfect no DAC.
- CRC-8 de cabeçalho e CRC-16 do frame são conferidos antes de escrever PCM.
  Frames truncados/corrompidos, profundidade diferente de STREAMINFO, predição
  fora da escala e partições inválidas falham explicitamente, sem limitar a
  amplitude para disfarçar erro de decodificação.
- Falhas de integridade/escala não acionam o fallback automático do serviço;
  o erro permanece e a reprodução é interrompida. Falhas operacionais do decoder
  ainda podem usar MediaCodec, sempre pelo AudioTrack.
- Corrigida reconstrução LPC com deslocamento negativo; adição verificada em
  Long antes de converter para Int. Amostras reconstruídas são verificadas
  antes e depois da descorrelação estéreo.
- Teste antigo de persistência do EQ agora reinicia o singleton de preferências
  para cada Application do Robolectric, eliminando dependência entre métodos.
  Isso altera apenas a preparação do teste, não a persistência no aplicativo.

As regressões novas foram executadas contra o código de produção original:
12 testes, 6 falhas reproduzidas (quantização PCM16/24; corrupção/truncamento;
profundidade incompatível; overflow; LPC). O teste de provider já passava na
referência, confirmando o backend padrão AudioTrack. Essas falhas não demonstram
a causa da explosão observada no motor experimental posterior.

Os relatórios finais de testes/lint e a proveniência do APK são publicados pelo
Actions. O pacote inclui SHA-256, certificado e commit. O gate verifica a
identidade/assinatura, a ancestralidade da base e a ausência de bibliotecas nativas
de áudio; a única `.so` esperada é a biblioteca de caminhos gráficos do Compose.

Cobertura adicional: PCM16 com todos os 65.536 códigos; extremos PCM24 e amostras
representáveis PCM32; bypass exato PCM8/16/24/32/float; float inválido; efeitos
isolados/combinados com sinal de baixo nível sem atingir os clamps; retry parcial;
40 trocas de formato com reset e ausência de cauda; FLAC16/44,1 e FLAC24/48 reais
gerados por FFmpeg e comparados com PCM independente, incluindo extremos e 1 LSB.
Os vetores não passam por uma saída física. Gerador e hashes estão em
`tools/generate-recovery-fixtures.py` e `app/src/test/resources/flac/recovery-manifest.json`.

O teste integrado `AudioTrackPlaybackTest` usa o `PlaybackService` de produção,
sem abrir Activity, com ExoPlayer/decoder reais e AudioTrack simulado. Verifica
play/pause, seek 800→200→900→0 ms, dez trocas de faixa, reprodução contínua de
FLAC16/44,1 e FLAC24/48 até o fim, manutenção do serviço ao remover a tarefa e
liberação ao destruir o serviço. Isso cobre lógica de segundo plano, não as
restrições de energia ou foreground de um Android físico.

Validação local em 2026-11-04, JDK 17, SDK 36, Gradle 8.13:
**89 testes, 0 falhas, 0 erros, 0 ignorados**. Gates:
`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`.
Compilação aprovada, assinatura do APK conferida com a original e lint com
**0 erros/fatais, 36 avisos e 1 hint**. Avisos herdados, incluindo deprecações
do Media3, permanecem no relatório e não certificam comportamento físico.

Não há dispositivo Android conectado nem `/dev/kvm` neste ambiente. Robolectric
e testes PCM não validam DAC, volume físico, latência, bateria, rotas Bluetooth/USB,
reprodução real com tela apagada ou ausência audível de estalos. A explosão de ganho
relatada na implementação posterior não foi reproduzida em hardware; não deve ser
declarada definitivamente resolvida apenas pela recuperação de backend.

## Protocolo físico pendente

Começar com volume do sistema reduzido, sem fones e sem exposição a picos.
Usar primeiro um sinal conhecido de baixo nível (por exemplo, −40 dBFS), DSP
desligado, e medir a saída antes de aumentar o volume. O teste automático nunca
envia seus vetores de amplitude máxima a uma saída física.

1. FLAC16/44,1 kHz e FLAC24/48 kHz: comparar amplitude com DSP desligado.
2. Play/pause repetidos; seek para frente/trás, início e fim; troca rápida de
   faixas iguais e de formatos diferentes; conferir ausência de cauda antiga.
3. EQ isolado (plano, corte e boost), crossfeed isolado, reverb isolado;
   depois combinações e alternância ligado/desligado. Registrar clipping e picos.
4. Reprodução contínua, segundo plano, tela apagada, foco de áudio e notificação;
   conferir retomada, fila, letras e preferências após reiniciar o processo.
5. Registrar modelo, Android, rota, arquivos/hashes, duração, ganho/volume,
   captura de saída e logs. Sem essas evidências, a aprovação física fica pendente.

FLAC até 24/192, gapless, latência/memória/bateria, bit-perfect exclusivo e driver
USB continuam sendo etapas futuras; não são certificados por esta entrega.
