# Auditoria — motor experimental AudioTrack (Labs)

Branch: `labs/audiotrack-engine` · HEAD `93a2b9c` ("Prototype isolated Labs-only direct MediaCodec to AudioTrack PCM renderer"), árvore limpa.
Base: `5f4719f` (Pastas V2 / player). Desde a base, a branch tem 7 commits: um *flavor* `labs` com outro applicationId, rótulo e autoridade do provider próprios, build/CI só do Labs e o protótipo `app/src/labs/java/…/LabsDirectAudioTrack.kt` (160 linhas). O protótipo **ainda não é chamado por nenhum código**: não toca nada no APK atual.
Esta auditoria não altera código.

## 1. Mapa do motor atual (o que o novo motor precisa substituir ou respeitar)

```
UI Compose / WebView ──JSON──► MainActivity.Bridge.command (main.post)
NativePlayerSession (Channel) ─┘            │
Widgets / notificação (Intents) ─► PlaybackService.onStartCommand
                                            ▼
                         PlaybackService.handle()  ← única política (fila, repetir, aleatório,
                                            │          sono, fade, favoritos, histórico)
                         OndaAudioController ─► ExoPlayer (um Player, um looper)
                                            │      ├─ NativeSources (onda-track:// → URI real)
                                            │      ├─ FlacDecoderCompatibility (seletor/adaptador)
                                            │      └─ OndaAudioSink ─┬─ processed: DefaultAudioSink PCM16
                                            │                        │    └─ OndaDspAudioProcessor (Forçar volume,
                                            │                        │       Audio Lab, limiter, SpectrumTap)
                                            │                        └─ faithful: DefaultAudioSink float
                         MediaSession ◄─ SessionTransport (ForwardingPlayer sobre o ExoPlayer)
                            └─ notificação, tela bloqueada, Bluetooth/AVRCP, Android Auto, botões de mídia
```

| Responsabilidade | Onde está hoje | Depende de quê |
| --- | --- | --- |
| Sessão de mídia, comandos externos | `PlaybackService` (sessão em `onCreate`) + `SessionTransport` | Um `Player` do Media3: posição, duração, `isPlaying` e metadados vêm do ExoPlayer |
| Fila / timeline | `OndaAudioController.synchronize` (diff sem reiniciar o áudio) | `addMediaItem`/`moveMediaItems`/`replaceMediaItem` do ExoPlayer |
| Foco de áudio, "fone desconectado", wake lock | Builder do ExoPlayer (`setAudioAttributes(...,true)`, `setHandleAudioBecomingNoisy`, `WAKE_MODE_LOCAL`) | ExoPlayer |
| Primeiro plano / notificação | `MediaSessionService` + `DefaultMediaNotificationProvider` | Estado do Player |
| Normalização | `VolumeNormalizer` → `applyVolume()` → `player.volume` | `Player.setVolume` |
| Fade de saída, temporizador | `fader`/`sleeper` no handler → `applyVolume()` | `Player.setVolume` |
| EQ do sistema | `NativeEqualizer` (`DynamicsProcessing` no `audioSessionId`) | `onAudioSessionIdChanged` do ExoPlayer |
| Audio Lab, Forçar volume | `OndaDspAudioProcessor` na cadeia do `DefaultAudioSink` processado | `AudioProcessor` do Media3 |
| Espectro (Lab) | `SpectrumTap.capture` dentro do processador | Só funciona no caminho processado |
| Caminho fiel (float) | `OndaAudioSink` + `HiResPolicy` + `FloatPcmCheck` | Troca de sink no `configure` |
| Diagnóstico | `PlaybackDiagnostics` (`AnalyticsListener`) | Eventos do ExoPlayer |
| Histórico, Sua Onda | `sampleListening`/`ListeningStats` via `position()` | `player.currentPosition` |

**Consequência:** um motor que não seja um `Player` do Media3 nem um `AudioSink` fica fora de tudo isso. Notificação, tela bloqueada, Bluetooth, foco de áudio, EQ, normalização, fade, temporizador, histórico e diagnóstico param de funcionar ou passam a mostrar o estado errado.

## 2. `LabsDirectAudioTrack.kt` — problemas encontrados

Gravidade: **C** = crítico (som duplicado, travamento, perda de áudio), **A** = alto, **M** = médio.

| # | G | Linha | Problema | Efeito |
| --- | --- | --- | --- | --- |
| 1 | C | 22, 34, 43 | `running` é um só para todas as sessões. `start()` chama `stop()`, que espera no máximo 1,5 s, e depois volta `running` para `true`. Se a thread antiga não terminou no prazo (decoder lento, cartão SD), ela continua viva. | Duas threads e dois AudioTracks tocando ao mesmo tempo |
| 2 | C | 29–51 | `start`/`stop` são `@Synchronized` e fazem `join(1500)` na thread que chamou | Chamado pela main thread (onde o serviço roda), trava a UI por até 1,5 s, com risco de ANR |
| 3 | C | 137–145 | Com pausa no meio de um buffer, o laço de escrita sai e `releaseOutputBuffer` descarta o restante | Pedaço de música perdido a cada pausa (salto ao retomar) |
| 4 | C | 144, 152–153 | No fim do arquivo, o `finally` faz `pause()` + `flush()` antes de o AudioTrack tocar o que já foi escrito | Corta o final de toda música (~100–300 ms, o tamanho do buffer) |
| 5 | A | 24, 40, 77–79 | `pendingSeekUs` é lido e zerado em dois passos | Um seek pedido nesse intervalo se perde |
| 6 | A | 82 | `SEEK_TO_PREVIOUS_SYNC` sem descartar as amostras antes do alvo | Seek impreciso (volta até o quadro de sincronia anterior) |
| 7 | A | 113–115 | Só PCM16; não pede `KEY_PCM_ENCODING = FLOAT` ao decodificador | FLAC 24 bits é reduzido a 16, o contrário do objetivo de alta resolução. Ignora a proteção `FloatPcmCheck`/`FlacDecoderCompatibility` contra decodificadores que entregam 16 bits dizendo ser float |
| 8 | A | 112 | Mais de 2 canais vira erro | Arquivos 5.1 falham, em vez de fazer downmix |
| 9 | A | 153–154 | `track?.pause(); track?.flush(); track?.release()` e `codec?.stop(); codec?.release()` dentro do mesmo `try` | Se `stop()` falhar (codec não iniciado) ou `pause()` falhar (track não inicializado), o `release()` não roda: vazamento de codec ou AudioTrack, recurso limitado no aparelho |
| 10 | A | — | Sem posição, sem fim de faixa, sem callback de erro (só `lastError`, lido por polling) | Impossível alimentar barra de progresso, letras, MediaSession, próxima faixa e histórico |
| 11 | A | — | Sem foco de áudio, sem `ACTION_AUDIO_BECOMING_NOISY`, sem wake lock, sem serviço em primeiro plano | Toca junto com outros apps e com o ExoPlayer do próprio Onda; não pausa ao tirar o fone; o Android pode encerrar em segundo plano |
| 12 | A | — | AudioTrack sem `audioSessionId` compartilhado | `NativeEqualizer` não se aplica |
| 13 | A | — | Volume não é controlado (`setVolume`) | Normalização, fade de saída e temporizador não fazem efeito |
| 14 | M | 35 | Thread sem `Process.THREAD_PRIORITY_AUDIO` | Risco de underrun com a tela ocupada |
| 15 | M | 139–141 | `WRITE_NON_BLOCKING` + `sleep(2)` | Laço de espera ativa (CPU e bateria). Com escrita bloqueante numa thread dedicada fica mais simples, e `pause()`/`flush()` liberam a escrita |
| 16 | M | 86–90 | Pausa por polling a cada 12 ms chamando `track.pause()` repetidamente | Atraso de até 12 ms + 10 ms do `dequeue`; trabalho inútil |
| 17 | M | 108–130 | Mudança de formato no meio da faixa libera o AudioTrack sem drenar | Clique ou corte na troca |
| 18 | M | 127 | Buffer fixo de `min*4`, sem `getUnderrunCount()` | Sem diagnóstico de engasgos |
| 19 | M | — | Não trata troca de saída (Bluetooth/USB) nem `onRoutingChanged` | Formato ou taxa podem ficar errados após conectar um fone |

## 3. Problemas de integração fora do motor

| # | G | Onde | Problema |
| --- | --- | --- | --- |
| I1 | C | `OndaShareFileProvider.java:17` | `AUTHORITY` continua fixo em `com.interbus.ondaplayer.share`, mas no Labs o manifest agora declara `${applicationId}.share`. O Labs monta URIs com a autoridade do app normal: o próprio provider do Labs rejeita essas URIs (linha 22). Com os dois apps instalados, o compartilhamento passa a apontar para o provider do **outro** app. Correção: `BuildConfig.APPLICATION_ID + ".share"`. |
| I2 | A | `build.py` / CI | O CI agora compila e testa **só** o flavor Labs. O app normal (`standard`) deixou de ser compilado, testado e submetido ao lint nesta branch, e as verificações de isolamento debug/release (laboratório Compose fora do release) foram removidas. Regressões no app principal passariam despercebidas. |
| I3 | A | Arquitetura | O protótipo está em `src/labs`. Qualquer referência a ele vinda de `src/main` quebra o flavor `standard`. A integração precisa de um ponto de extensão em `main` com uma implementação por flavor. |
| I4 | M | `PlaybackService` exportado | Os dois apps declaram `PlaybackService` com a ação `MediaSessionService` e `exported=true`. Isso funciona (pacotes diferentes), mas o Android mostra duas sessões. Convém um nome de canal e de notificação distinto no Labs. |

## 4. Concorrência e ciclo de vida no motor atual (riscos que a integração não pode piorar)

- **Thread única de política:** `PlaybackService.handle` roda na main thread (`main.post` no Bridge, `onStartCommand`). O novo motor não pode bloquear essa thread (ver item 2) e deve devolver eventos para ela (`Handler(mainLooper)`), como o ExoPlayer faz.
- **Thread de áudio do Media3:** `OndaAudioSink`, `OndaDspAudioProcessor`, `AudioLabBackend.applied/flushed` e `SpectrumTap.capture` rodam na thread de reprodução. Os campos que a UI lê são `@Volatile`; o `SpectrumTap` usa um *seqlock* com escritor único. Um motor próprio que também chame `SpectrumTap.capture` precisa ser o **único** escritor.
- **Troca de caminho fiel/processado:** `OndaAudioSink.configure` drena o sink antigo por até 3 s (`DRAIN_LIMIT_NS`), com dois AudioTracks vivos nesse intervalo. Um terceiro sink precisa entrar nessa mesma troca, sem criar um quarto AudioTrack em paralelo.
- **`reapplyAudioPath`:** faz `stop` + `prepare` + `seek`, com uma pequena pausa audível por desenho. O novo motor herda essa troca se for um sink.
- **`onDestroy`:** a ordem atual é salvar → parar amostragem → sessão → controller → estatísticas. O motor Labs precisa ser liberado dentro de `controller.close()`, nunca depois de `super.onDestroy()`.
- **Foco/EQ:** `NativeEqualizer.attach` depende de `onAudioSessionIdChanged`. Um AudioTrack próprio precisa usar o **mesmo** `audioSessionId` do player (`AudioTrack.Builder.setSessionId`).

## 5. Recomendação de integração

**Caminho recomendado: o motor Labs como `AudioSink` (terceiro caminho do `OndaAudioSink`), não como player paralelo.**

- O ExoPlayer continua dono de decodificação, timeline, seek preciso, gapless, foco de áudio, "fone desconectado", wake lock e MediaSession. Notificação, Bluetooth, widgets, histórico e diagnóstico continuam funcionando sem mudanças.
- O que é novo fica no sink: AudioTrack próprio (float/24 bits, `setSessionId`, prioridade de áudio, buffer configurável, `getTimestamp` para a posição, `getUnderrunCount` no diagnóstico, preparo para `AudioMixerAttributes`/bit-perfect no Android 14+ com USB).
- Ponto de extensão: em `main`, uma interface `OndaEngineSinks` (ou função `labsSink(context): AudioSink?`). Em `src/standard`, ela devolve `null`; em `src/labs`, devolve o sink experimental. `LoudnessRenderers.buildAudioSink` passa o sink para o `OndaAudioSink`, e uma chave em Onda Labs escolhe o caminho. `PlaybackService` não precisa mudar.
- O decodificador direto atual (MediaExtractor/MediaCodec) só faria sentido num motor completo do tipo `SimpleBasePlayer`. Nesse caso seria preciso reimplementar fila, seek, foco, ruído, wake lock e todos os estados do `Player`, e isso entra em conflito com "uma sessão, um player" do `OndaAudioController`.

**Antes de qualquer integração:**
1. Corrigir I1 (autoridade do provider) e I2 (CI compila e testa `standard` e `labs`).
2. Se o protótipo continuar existindo como ferramenta de bancada, corrigir os itens 1–5 e 9 dele.

## 6. Próximos passos propostos (ordem)

1. CI com os dois flavors + autoridade do provider via `BuildConfig`.
2. Interface `OndaEngineSinks` em `main` + implementação nula em `standard`.
3. `LabsAudioTrackSink` em `labs`: AudioTrack float, `setSessionId`, escrita bloqueante em thread de áudio, posição por `getTimestamp`, `playToEndOfStream` com drenagem real, `flush`/`reset`/`release` idempotentes.
4. Chave "Motor AudioTrack (Labs)" no Onda Labs → `OndaAudioSink` escolhe o terceiro caminho no próximo `configure` (mesmo mecanismo de `reapplyAudioPath`).
5. Testes: drenagem sem cortar o fim, pausa sem perder amostras, seek, troca de formato, liberação em erro (Robolectric + testes puros da política), mais o diagnóstico mostrando caminho, formato e underruns.
6. Validação no aparelho: FLAC 16/24 bits, 44,1/48/96 kHz, Bluetooth, fone com fio, USB DAC, tela desligada por 30 min.
