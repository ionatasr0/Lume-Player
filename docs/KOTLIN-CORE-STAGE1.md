# Operação Kotlin Core — Etapa 1/5

Data: 24/10/2026. Base: `labs/kotlin-migration`, commit `eecc0b4169e46a54a0d2a90b0c5192a9a1f7a8d2`.
Trabalho exclusivo: `labs/kotlin-playback-emergency`. Versão preservada: **1.0.3**, versionCode **39**.

## Escopo e contratos

Migrado `app/src/main/java/com/interbus/ondaplayer/OndaAudioController.java` para
`app/src/main/kotlin/com/interbus/ondaplayer/OndaAudioController.kt`, incluindo as classes aninhadas
`Resolver`, `LoudnessRenderers` e `NativeSources`.

Preservados os quatro construtores utilizados pelo app/testes; `player()`, `indexOf()`, `synchronize()`,
`select()`, `repeat()`, `shuffle()`, `pauseAtEnd()`, `clear()`, `referencesLegacy()` e `close()`.
`@JvmField` mantém os campos Java `loudness`, `audioLab` e `NativeSources.opened`;
`@JvmStatic` mantém `metadata()` e `sourceUri()`; `@Throws` conserva os contratos de exceções de
`Resolver.resolve()`, `NativeSources.resolve()`, `synchronize()` e `sourceUri()`.
A classe usa `internal` no Kotlin e membros acessíveis pelo Java, seguindo as migrações existentes.
Os consumidores Java continuam sem conversão nem adaptação de produção.

Mantidos: criação e liberação idempotente do único ExoPlayer; atributos de áudio, foco, noisy e wake mode;
vídeo desabilitado e offload desabilitado; `DefaultAudioSink` PCM16 com `OndaDspAudioProcessor`;
diff da fila sem reiniciar a faixa ativa; metadados, repetição e shuffle sem embaralhar duas vezes;
resolução adiada no loader; cópia defensiva do JSON; mapas concorrentes; retenção e liberação de
referências externas; ordem das fontes e falhas quando o original não está disponível.

Nenhuma mudança em Gradle, versão, dependências, layouts, assets, WebView, telas ou algoritmos DSP.
`PlaybackService`, `OndaLoudness`, `OndaDspAudioProcessor`, `AudioLabBackend` e `NativeEqualizer`
permanecem em Java nesta etapa.

## Arquivos inspecionados

- Os seis componentes prioritários acima e `NativeSources` (antes aninhado no controlador Java).
- Consumidores diretos: `PlaybackService`, `NativeTrimmer`, testes `Media3AudioTest` e `Media3SessionTest`.
- Resolução e persistência: `NativeMusicFiles`, `ExternalOpen`, `OndaVault` e os pontos de integração em `MainActivity`.
- Testes de DSP/normalização/efeitos: `LoudnessTest`, `AudioLabTest`; testes existentes de sessão,
  notificação, abertura externa, biblioteca e bridge JavaScript.
- Configuração: Gradle raiz/app, wrapper, `build.py`, `package.json` e workflow de compilação.

## Investigação FLAC — conclusões limitadas ao que foi verificado

1. `NativeSources.factory()` cria `DefaultMediaSourceFactory` sobre `ResolvingDataSource` e
   `DefaultDataSource`. O URI `onda-track:///ID` é trocado pelo URI de origem com `spec.withUri(source)`.
   Não há encoder nem escrita de áudio neste caminho; não se força MIME MP3/AAC no `MediaItem`.
2. `sourceUri()` prioriza `ExternalOpen`, depois assets demo, referências MediaStore/SAF e fallback
   legado autorizado/Vault. Os demos são MP3, mas isso não força o formato de outros arquivos.
3. Arquivos legados podem ter extensão `.mp3` sem que os bytes sejam MP3: o teste existente lê os
   bytes reais com extratores Media3 e confere `audio/flac`. A extensão não prova transcodificação.
   O Vault copia bytes e calcula SHA-256; não recodifica.
4. Foi localizado encoder AAC em `NativeTrimmer.start()` para exportar um **novo recorte .m4a**,
   acionado pelo recurso de corte. Não integra o transporte normal e não substitui o arquivo original.
5. A cadeia DSP é criada incondicionalmente. `PlaybackService.onCreate()` aplica a preferência
   de normalização depois de criar o controlador; o comando `normalize` altera apenas `OndaLoudness`.
   `OndaDspAudioProcessor` continua processando Audio Lab e espectro independentemente dessa preferência.
6. `OndaLoudness.update()` com normalização desligada busca ganho de normalização de 0 dB, com
   transição gradual; o reforço de volume separado continua aplicável. Desligar normalização não
   significa desligar todo processamento, equalizador ou reforço.
7. O sink preservado desabilita float e o processador aceita somente PCM16. Isso limita a precisão
   da cadeia atual para fontes de maior profundidade, mas **PCM16 não é MP3** e não prova a causa
   de uma falha específica de FLAC. Audio Lab filtra apenas mono/estéreo com taxa >=8 kHz;
   multicanal passa pelo caminho de bypass dos filtros, mantendo a política existente.
8. Sem aparelho/emulador com codec real, não é possível afirmar qual implementação de decoder
   foi selecionada, comprovar áudio audível, saída de 24 bits ou diagnosticar a falha relatada.
   Não se declara FLAC corrigido. A migração de linguagem, por si, não corrige codecs.

Referência primária: https://developer.android.com/media/media3/exoplayer/supported-formats
O extrator FLAC entrega frames FLAC ao decoder; o decoder e a saída PCM são etapas diferentes.
O suporte do codec deve ser verificado no dispositivo, especialmente no mínimo API 26 do app.

## Avisos e ambiente

- Kotlin 2.2.21 alerta para exposição dos tipos Java package-private `OndaLoudness` e
  `AudioLabBackend` nos construtores do controlador Kotlin. Não impede a compilação atual;
  deverá ser resolvido antes de atualizar a linguagem para 2.4. Os tipos Java não foram tornados
  públicos nem migrados prematuramente apenas para eliminar avisos.
- Lint sugere `String.toUri()` em duas chamadas do controlador. Mantido `Uri.parse()` para
  preservar as chamadas existentes sem introduzir adaptação KTX nesta migração.
- `setEnableAudioTrackPlaybackParams()` já era usado na base e está deprecated no Media3;
  foi mantido para não alterar comportamento durante a migração.
- A primeira tentativa não conseguiu acessar a rede com o proxy Java predefinido. A nova tentativa
  utilizou o proxy do ambiente. O JDK disponível tinha o módulo compilador, mas não o launcher
  `javac`; uma cópia local do JDK com launcher para `jdk.compiler/com.sun.tools.javac.Main`
  foi usada, sem alterar arquivos de build do projeto. Isso não é um stub de compilador.

## Validação

**BUILD SUCCESSFUL** com `python3 build.py` (JDK 17 local, proxy do ambiente, 2 workers).

| Verificação | Resultado |
| --- | --- |
| `:app:assembleDebug` | Passou; APK assinado gerado |
| `:app:assembleRelease` | Passou; release sem assinatura gerado |
| `:app:testDebugUnitTest` | 120 testes em 24 suítes, 0 falhas, 0 erros, 0 ignorados |
| `:app:lintDebug` / lint vital release | Passaram; lint debug: 0 erros e 49 avisos |
| `npm test` antes e depois | 278 testes, 0 falhas |
| `npm run test:integration` | Passou |
| `javap` do controlador e Resolver | Campos, construtores, métodos estáticos e checked exceptions presentes, sem nomes mangled nos métodos usados por Java |
| `apksigner verify` | Assinatura v2 válida, 1 signatário |
| `zipalign -c 4` | Passou |
| Isolamento de variantes | Laboratório Compose debug ausente do DEX/manifest release |
| `git diff --check` | Passou |

Detalhes JVM: `Media3AudioTest` 8; `KotlinPlaybackInteropTest` 2; `Media3SessionTest` 12;
`Media3NotificationTest` 4; `AudioLabTest` 11; `LoudnessTest` 5. As demais suítes de
Audio Lab Pro, Explorer, bridge, temas e Compose também passaram, totalizando 120 testes.

APK experimental: `Onda-Player-1.0.3-Kotlin-Core-Etapa1.apk` (mesma versão 1.0.3/39).
SHA-256: `6079c9af96946882bcaf62a68b3379e900e70cc04ef61f85a7f113f6c805e956`.

O critério técnico da etapa foi atingido: primeiro componente migrado, compilação mista Java/Kotlin
aprovada e suíte existente aprovada. A certificação de reprodução física/codec real permanece pendente.

Testes ajustados somente para o novo caminho/sintaxe Kotlin:
`tests/music-discovery-native.test.js` e `tests/onda014152.test.js`.

`Media3AudioTest`: expandido o teste de fontes reais para normalização ligada/desligada, verificando
MIME FLAC/MP3 no extrator e igualdade dos bytes originais. Usa **FakeRenderer**, não decoder/DAC real.

`KotlinPlaybackInteropTest` (Java): valida métodos estáticos, classes aninhadas, SAM com exceções,
URI externo FLAC preservado, resolução adiada, liberação de referências e rejeição de fontes inválidas.
Os testes existentes de Audio Lab exercitam PCM real com normalização desligada.

## Validação manual ainda necessária

No Android real: MP3 e FLAC (16/24 bits, taxas diferentes) com normalização ligada/desligada;
Audio Lab/EQ, segundo plano, tela bloqueada/Bluetooth, fila/troca/repetição/shuffle;
abertura externa, MediaStore/SAF/cartão SD e revogação de acesso. Capturar erros e o nome do decoder
para investigar qualquer falha. Robolectric verifica lógica e lifecycle, sem certificar o hardware.

## Próxima migração

Após validar o controlador, migrar `OndaLoudness` como componente pequeno e isolado, preservando
sincronização, ReplayGain, boost e curvas e executando a suíte DSP existente. Depois considerar
`PlaybackService` em uma etapa dedicada, devido ao lifecycle/MediaSession/notificações. Não misturar
essa conversão com a correção FLAC; a investigação de codec/sink deve usar evidências do dispositivo.
