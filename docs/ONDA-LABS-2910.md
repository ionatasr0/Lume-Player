# Operação Labs 29/10 — relatório técnico

Branch `labs/audiotrack-engine`. Base: `8134761`. Commits, um por marco:

| Marco | Commit | Conteúdo |
|---|---|---|
| A — Shuffle | `d7e3b71` | Anterior pelo histórico real, fila nunca esvazia, aleatório liga/desliga sem perder ordem |
| B — Audio Lab Pro | `395b7da` | DSP real no PCM do libFLAC (PCM16 e float32) |
| C — Slowed/Speed Up | `f91e0da` | Velocidade 0,50×–2,00× no Pro, tom mantido ou acompanhando |
| D — Labs | `dd40c3f` | Equalizador básico fixo no Labs; Pro concentra o avançado |

## 1. Causa-raiz do bug do shuffle

A fila mostrada e tocada vem da WebView (`app.js`), que a envia ao `PlaybackService`. Ao ligar o aleatório (ou escolher uma lista em aleatório), a faixa atual ia sempre para a **posição 0** e o restante era sorteado, descartando o histórico. O **Anterior** usava `nextId(..., {direction:-1})`, que no índice 0 dá a volta para o **último** item. Resultado: tocava "uma música anterior" (a última da ordem sorteada) e, como ela é a última, **nada sobrava a seguir** — a fila aparecia vazia e o Próxima seguinte terminava a fila.

Problemas relacionados corrigidos:

- Tocar uma faixa adiante na fila fazia o Anterior apontar para uma faixa nunca ouvida.
- No serviço (notificação/Compose), ligar o aleatório **substituía a ordem original pela sorteada** (`order.addAll(next)`) e desligar não restaurava nada: a ordem original se perdia.
- No serviço, Anterior no começo do aleatório pausava a música.

Correção (`queue.js`, `app.js`, `PlayerModesPolicy.kt`, `PlaybackService.kt`, `NativePlayerSession.kt`):

- `shuffledQueue` / `shuffleKeepingHistory`: ao ligar, `[já tocadas na ordem em que tocaram] + atual + [resto sorteado]`. O histórico fica materializado na própria fila, então sobrevive à recriação da interface.
- `previousInQueue` / `shufflePreviousIndex`: no aleatório, Anterior = item antes da atual. No começo da fila, recomeça a faixa (sem sortear, sem saltar para o fim). Com Repetir tudo, só volta ao fim se a última foi mesmo a que tocou antes. O modo sequencial continua como antes.
- `followInShuffle` / `follow`: escolher uma faixa adiante a coloca logo depois da atual; as puladas continuam na fila.
- Desligar no serviço usa `PlayerModesPolicy.restore` com a ordem original guardada.
- Ids estáveis (não índices) em todas as operações; faixas repetidas viram uma entrada por id, como já era (`cleanQueue`).

## 2. Processamento do Audio Lab Pro no motor libFLAC

Causa: o renderer FLAC da Labs usa um `DefaultAudioSink` próprio em float **sem processadores**. O `OndaDspAudioProcessor` só existia no sink PCM16 dos outros formatos. Os controles mudavam o estado, mas o PCM do libFLAC nunca passava pelo DSP. Forçar volume também não agia no FLAC.

Solução: `OndaFlacDspSink` (entre `OndaFlacAudioSink` e o `DefaultAudioSink`) + `OndaFlacDsp` (`app/src/labs/.../OndaFlacDsp.kt`).

- **Mesma matemática** do processador existente:
  - bancos `BiquadCascade` publicados pelo `AudioLabBackend` (gráfico 10/16/31/64, paramétrico, prateleiras, graves, pré-amp, headroom automático);
  - `RoomEffects` (reverb/crossfeed) e `SamplePeakLimiter`;
  - rampa de ganho por buffer (Forçar volume);
  - cross-fade de 5 ms entre curvas.
- Cálculo em **double**; saída no formato de entrada. **PCM16** usa o mesmo arredondamento de antes. **Float32** é escrito sem quantização, então a fonte de 24 bits **não passa por 16 bits**.
- **Desligado** (curva inativa, volume 100%, sem rampa nem transição): o buffer do decoder vai **intacto** (mesmo objeto, mesmos bytes) ao AudioTrack. O diagnóstico mostra `dspApplied=false` e caminho fiel. Com DSP ou velocidade ≠ 1×, mostra caminho **processado**. Nada é anunciado como bit-perfect.
- Cópia direta reutilizada (sem alocação por frame). O contrato do Media3 de reenviar o mesmo buffer em escrita parcial é respeitado, e a posição do buffer do decoder acompanha 1:1.
- Flush (busca/troca de faixa) zera filtros, reverb e limitador. A curva volta sem duplicar.
- O analisador FFT recebe float (`SpectrumTap.captureFloat`).
- Equalizadores simultâneos: Labs e Pro escrevem a **mesma** configuração (`DspConfig.pro` decide qual painel manda). O equalizador do sistema (`NativeEqualizer`) continua suspenso enquanto o Lab processa.
- Mais de 2 canais: o Lab continua em `BYPASSED_UNSUPPORTED`, como antes.

## 3. Slowed e Speed Up

- Faixa 0,50×–2,00×, passo 0,01. Presets: Slowed 0,80×, Slowed leve 0,90×, Normal 1×, Speed Up 1,25×, Speed Up+ 1,50×. Há também deslizador e retorno a 1,00×.
- **Tom mantido**: `PlaybackParameters(speed, 1)`, um *time-stretch* que muda só o andamento. Vem do Sonic do Media3 nos formatos PCM16 e do `PlaybackParams` do AudioTrack no motor FLAC (float preservado).
- **Tom acompanha**: `PlaybackParameters(speed, pitch = speed)`, o efeito clássico de disco/fita (mais grave no Slowed, mais agudo no Speed Up).
- Os dois são caminhos distintos do mesmo motor de time-stretch/pitch. Não é só troca de taxa de amostragem para o modo "mantido".
- O relógio, o seek e a posição continuam sendo do Media3 (`MediaClock` com `PlaybackParameters`). O buffer do AudioTrack FLAC já era dimensionado para 2×.
- Modo salvo em `onda_audio/speedPitch`. O padrão "mantido" usa o mesmo `setPlaybackSpeed` de antes.
- Velocidade ≠ 1× tira o caminho fiel (diagnóstico "processado").

## 4. Reorganização do Labs (build Labs)

- O Audio Lab simples **não aparece mais como cartão**. Vira o **Equalizador** fixo no topo do Onda Labs: 10 bandas, graves, perfis Neutro/Graves suaves/Voz, liga/desliga, processamento real.
- O **Audio Lab Pro** concentra:
  - 16/31/64 bandas e paramétrico;
  - A/B e presets;
  - reverb/crossfeed e analisador;
  - **Slowed e Speed Up** com modo de tom.
- Abrir o Pro desmonta o painel básico. "Voltar ao equalizador básico do Labs" e `openExperiment('audio-lab')` continuam funcionando. Configurações, presets e slots A/B são os mesmos arquivos de antes, então não há migração.
- A build é identificada por `OndaFlavor` (um por source set) e exposta à WebView em `buildFlavor()`, sem chave oculta.
- A UI do Labs é a WebView existente (JS). Não foi reescrita em Compose, para respeitar a arquitetura atual.

## 5. Arquivos modificados

Labs (só entram na build Labs): `app/src/labs/.../OndaFlacDsp.kt` (novo), `OndaFlavor.kt` (novo), `OndaFlacAudioSink.kt`, `OndaRendererFactory.kt`, `OndaFlacAudioRenderer.kt`.

Standard: `app/src/standard/.../OndaFlavor.kt` (novo).

Compartilhados:

- Kotlin/Java: `PlaybackService.kt`, `PlayerModesPolicy.kt`, `NativePlayerSession.kt`, `AudioPreferences.kt`, `MainActivity.java`, `PlaybackDiagnostics.java` (ramo do motor FLAC, só ativo na Labs), `SpectrumTap.java` (método novo).
- WebView: `www/queue.js`, `www/app.js`, `www/android-media.js`, `www/android-labs.js`, `www/android-labs-audio.js`, `www/android-labs-audio-pro.js`, `www/android-player-tools.css`.

Testes: `tests/labs-shuffle-history.test.js`, `tests/labs-audiolab-reorg.test.js`, `app/src/test/.../ShuffleHistoryPolicyTest.kt`, `PlaybackServiceTransportTest.kt` (+1 teste), `app/src/testLabs/.../OndaFlacDspTest.kt`.

Docs: este arquivo e `docs/ONDA-AUDIOTRACK-RENDERER.md`.

### Impacto na Standard

- A correção do aleatório (A) está em código compartilhado e **também vale na Standard**. É correção de bug; a interface não muda.
- O modo de tom tem padrão idêntico ao comportamento anterior.
- A interface do Labs (D) e a seção de velocidade (C) só mudam quando `buildFlavor()==='labs'`.
- Nenhum teste preexistente teve o resultado esperado alterado.

## 6. Testes

Automatizados executados neste ambiente (sem SDK Android, sem npm):

- `npm test`: 294 aprovados. Os 19 restantes dependem de `jsdom`, que não pôde ser instalado aqui; são os mesmos 19 da base, sem regressão.
- Novos testes da fila: 8/8. Cobrem SH-01, SH-02, SH-03, SH-04, SH-05 e SH-08, além do caso exato do bug e de pular adiante.
- Núcleo Java do DSP (javac): AudioLabCoreTest, AudioLabProCoreTest e AudioLabStage4CoreTest, todos aprovados (inclui `SpectrumTap`).
- Chromium headless (Playwright), com a interface real do Labs/Pro/velocidade em build Labs e Standard simuladas: 16/16 verificações.

No CI do GitHub: compilação Kotlin, Robolectric (Labs e Standard), testes jsdom, lint, JNI/FLAC, APKs Labs e Standard e isolamento da Standard (resultado na seção 8).

**Não executados (exigem aparelho):**

- SH-06 (notificação/fone Bluetooth) e SH-07 (recriar a interface) no aparelho. A transição pela MediaSession está coberta só em Robolectric.
- AL-01 a AL-05 audíveis.
- AL-07 consumo real.
- SP-01 a SP-08 audíveis.
- Regressão no aparelho (gapless, latência, segundo plano, USB/Bluetooth).

`OndaFlacDspTest` mede amostras reais do PCM (Goertzel, faixa, NaN, precisão de 24 bits, escrita parcial, flush, cross-fade), mas não substitui a escuta.

## 7. Desempenho

- Desligado: nenhum custo além de uma checagem por buffer (o buffer é repassado).
- Ligado: estimativa em JVM desktop (Xeon 2,1 GHz), não no aparelho. Com reverb, crossfeed e limitador, 10 bandas custam ≈0,5% de um núcleo e 31 bandas ≈1,0%, em 48 kHz estéreo. Em celular espera-se algumas vezes mais. **Não medido no aparelho.**
- Sem alocação por frame. Um `ByteBuffer` direto é reaproveitado e o processamento roda na thread de reprodução do Media3, nunca na principal.
- Latência de ajuste: ~48 ms de debounce da UI + o PCM já enfileirado no AudioTrack (alvo de 160 ms).

## 8. Limitações e pendências

- Histórico do aleatório: a lista "o que tocou" vive na memória da WebView e do serviço. A ordem da fila (que já contém o histórico) é persistida, mas Repetir tudo + Anterior no começo pode recomeçar a faixa após recriar o app.
- A fila Compose não mostra o "dar a volta" do Repetir tudo (mostra só o que vem até o fim). Comportamento anterior, mantido.
- Tom acompanhando no FLAC depende do `AudioTrack.setPlaybackParams` do aparelho. Se o aparelho recusar, o Media3 ignora o pitch e o tom fica mantido.
- Bit-perfect USB continua capacidade futura. O mixer do Android pode reamostrar depois do AudioTrack.
- CI `Compilar APK` run 40940575066 (commit `430c9f2`): **verde**. Executou testes JS + jsdom, integração JSDOM, `assembleLabsDebug`, `testLabsDebugUnitTest` (inclui os testes compartilhados e os novos `ShuffleHistoryPolicyTest`, `PlaybackServiceTransportTest`, `OndaFlacDspTest`), `lintLabsDebug`, `assembleStandardDebug` e a conferência de isolamento da Standard; também o job de navegador. O workflow de decodificação JNI/FLAC passou. A run anterior falhou só por download do libFLAC em xiph.org no runner.
- O CI não roda `testStandardDebugUnitTest`; os testes compartilhados rodaram na variante Labs.
- APK: Actions › run 40940575066 › artefato `Onda-Player-APK`.
