# Audio Lab — Etapa 5 sobre 0.200.22.10b2

Data: 22/10/2026. Base verificada: `claude/onda-polish` em `a778b50f299623974f246b00c80633d2e2da02fb` (descende de Explorer `33ec1e0` e Audio Lab Etapa 4 `bbb1a1e`). Branch desta etapa: `feat/audio-lab-stage5-b2`.

A base já inclui as Etapas 2–4. Esta etapa corrige regressões, otimiza ajustes e acrescenta validação sobre o design mais recente; não reaplica a interface antiga. Mantém `versionName 0.200.22.10b2`, `versionCode 32`, Media3 1.11.1, assinatura e dependências. Preserva a navegação de cinco abas, Pastas/Explorer, ícones, abertura, Biblioteca e miniplayer do Claude. A branch histórica de limpeza de CSS continua fora desta entrega.

## Correções

1. **Pro religado após limitar.** Antes, o envelope do limitador ficava congelado durante o bypass. Religando com uma curva neutra, os primeiros samples podiam herdar a forte atenuação de uma configuração antiga. Agora o estado é zerado ao concluir a transição para desligado/básico; preserva a liberação normal durante A/B no Pro ativo. Testes passam primeiro por um sinal efetivamente limitado, desligam/voltam ao básico e religam; verificam que não aparece o salto/redução antiga no PCM.
2. **Taxa de amostragem e valores visuais.** Ao voltar de 8 kHz a 48 kHz, bandas do básico eram habilitadas mas continuavam mostrando “—”. Os valores salvos voltam assim que a banda é válida. O teste foi observado falhar antes da correção (`—` em vez de `+3`) e passar depois.
3. **Ajustes sem redesenhar o mesmo EQ.** Efeitos/pré-amplificador não alteram os coeficientes do EQ. O banco novo reaproveita coeficientes e margem imutáveis quando taxa, canais, enabled, Pro/básico, bass e todos os parâmetros dos filtros são iguais. Alterar filtro/taxa/canais invalida o reaproveitamento. Cada banco mantém estado mutável próprio.
4. **Continuidade durante esses ajustes.** Antes da primeira amostra do banco novo, o callback de áudio copia o estado anterior quando o desenho é o mesmo; a proporção de pré-amplificação escala os estados lineares. Isso evita reiniciar filtros graves de Q alto a cada ajuste de efeito. Não lê/copia estado mutável na thread de controle nem compartilha buffers de estado entre bancos. A transição de 5 ms continua existente.
5. **Fechamento/reabertura.** Fade remove seu listener de `audioextraschange` ao fechar; reabrir 25 vezes deixa um listener enquanto aberto e zero ao fechar. O Lab básico remove também seu listener de `change` no palco. Fechar os painéis não altera os ajustes nativos nem interrompe a música.

## Evidência automatizada

| Verificação | Evidência / limite |
|---|---|
| Suíte local Node | 252 testes passaram; inclui regras de DSP Java executadas pela JVM, migração/presets/interface, regressões da Biblioteca/Explorer/design e offline. Não é execução Android física. |
| Integração Alpha 9 | Passou: importação/referências, persistência, falhas, fila, playlists e continuidade da biblioteca. |
| Núcleos DSP anteriores | Respostas medidas de 10/16/31/64 bandas, PEQ/Q/shelves, headroom, limiter e efeitos continuam passando. |
| Continuidade de filtro | Reaplicar o mesmo EQ grave de Q 10 preserva a saída exatamente; troca de pré mantém o estado linear proporcional. Invalidar o cache não muda a saída comparada a um desenho novo. |
| Tap concorrente | Writer/reader simultâneos, sem aceitar janela estéreo rasgada; reader pode descartar uma janela concorrente. Não é prova formal de todos os interleavings/arquiteturas. |
| Testes Android novos | `AudioLabStage5Test`: religar Pro após limitação, retorno ao básico, invariância a blocos PCM de 1/7/31/128/257/960/2048 frames em 10/16/31/64 bandas + FX + limiter, troca 8/44,1/48/96/192 kHz e mono/estéreo, seek/reset/tap, confirmação obsoleta e continuidade grave. Execução via Robolectric no CI. |
| UI isolada | Chromium 151: zero deslocamentos >0,5 px em 25 edições, FFT real em worker sob CSP do app, teclado/ponteiro e fechamento. |
| UI completa b2 | `audio-lab-stage5-browser.cjs`: 360/390/768 px × escuro/claro/Glass; cinco abas preservadas; abrir pelo cartão real do Labs, 16→64→31 bandas, presets, A/B, FFT, fechar/reabrir seis vezes. Sem erros de página, sem overflow do Lab e sem novos comandos play/seek/queue. O serviço e o PCM são dublês declarados. |
| Compilação final | CI do commit final no PR executa Node, integração, `assembleDebug`, `testDebugUnitTest`, `lintDebug`, assinatura e alinhamento; publica APK e relatórios. Consultar a execução final vinculada no PR para resultado e SHA. |

## Observação de desempenho no host

Microbenchmark opcional `tests/java/AudioLabStage5Benchmark.java`; Java 17.0.20, estéreo 48 kHz, blocos de 1024 frames, todos os filtros com ganhos não zero, bass +3 dB, pré +12 dB, reverb 50%, crossfeed 60%, limitador ligado. Aquecimento de 300 blocos + 500 medições. Fonte de teste pré-calculada; inclui EQ, efeitos e limiter, mas **exclui** decoder, Media3/AudioTrack, RMS/normalização, conversão PCM, transição dupla, ponte, FFT e UI. Não é benchmark do pipeline completo nem do Galaxy M34.

| Bandas | Desenho novo p99 (µs) | Reuso para efeitos/pré p99 (µs) | DSP p50 / p95 / p99 (µs) |
|---:|---:|---:|---:|
| 10 | 684 | 3 | 72 / 134 / 217 |
| 16 | 2889 | 1 | 80 / 112 / 176 |
| 31 | 2436 | 1 | 144 / 208 / 343 |
| 64 | 1878 | 2 | 281 / 340 / 505 |

Orçamento teórico de áudio do bloco: 21.333 µs. Esses números são uma observação de host, com ruído de JIT/agendamento (não devem ordenar o custo de desenho por bandas). Não há limiar de tempo no CI e não se extrapola bateria/p99 Android. A melhoria verificável é eliminar o cálculo da curva/margem em ajustes que não mudam o EQ. 64 bandas continua experimental.

Reprodução: compilar `DspConfig`, `BiquadDesigner`, `BiquadCascade`, `RoomEffects`, `SamplePeakLimiter` e `AudioLabStage5Benchmark` com Java 8 target; executar `com.interbus.ondaplayer.AudioLabStage5Benchmark`. Para os browsers: `ONDA_CHROMIUM=/caminho/chrome-headless-shell node tests/integration/audio-lab-stage5-browser.cjs` (Playwright de desenvolvimento, sem nova dependência de produção).

## Homologação física pendente

Não havia telefone/emulador Android disponível nesta execução. Nenhum teste de Bluetooth, USB, DAC, bateria ou escuta foi presumido. O APK compilado é candidato a teste; a parte automatizável da Etapa 5 não substitui essa homologação.

| No aparelho (Galaxy M34 como alvo inicial) | Critério de aceite |
|---|---|
| Atualizar sobre a b2 com a mesma assinatura | Biblioteca, permissões, presets, A/B e favoritos preservados; versão e assinatura conferidas. |
| MP3 e FLAC 16/24 bits em 44,1/48/96/192 kHz | Tocar, trocar faixa, pausar, buscar e repetir sem travar. Status/taxa/bandas válidas acompanham a saída PCM do pipeline; não prometer saída hi-res porque o Lab usa PCM16. |
| 10/16/31 bandas e PEQ | Cada filtro altera o áudio; A/B/presets/bypass não trocam fila/posição nem causam estalos perceptíveis. Religamento após boost forte não começa abafado. |
| 64 + FX + FFT sob carga | Medir p95/p99, underruns, memória/GC, temperatura e bateria; manter experimental se não houver margem. Repetir FFT desligada para isolar seu custo. |
| FFT no WebView real | Worker carrega dos assets, desenha sinal real; fechar/ocultar/trocar para vídeo encerra análise. Testar o WebView mínimo suportado e o atual. |
| Tela apagada, foco, chamada, fone removido | Reprodução/sessão continuam com a política existente; não fica FFT em segundo plano. |
| Bluetooth e USB | Reconfiguração de rota/taxa sem sessão duplicada, erro de formato ou efeito nativo simultâneo. Conferir latência/volume na escuta. |
| Fade, temporizador, boost e velocidade | Volume de saída respeita os controles existentes; FFT é anterior ao volume/fade e pode não refletir o nível ouvido. |
| Reverb, mono, seek e fim da faixa | Crossfeed bypass em mono; sem cauda antiga depois de seek/reset. Reverberação não acrescenta PCM após EOF; avaliar corte da cauda/continuidade na escuta e no gapless. |
| Interface b2 e persistência | Claro/escuro/Glass, 31/64 bandas com gesto, voltar Android, reabrir Labs e reiniciar app sem perda de ajustes ou tremor. |

## Entrega e revisão

Arquivos de produção alterados: `BiquadCascade.java`, `AudioLabBackend.java`, `OndaDspAudioProcessor.java`, `SamplePeakLimiter.java`, `android-labs-audio.js` e `android-labs-fade.js`. Nenhuma alteração visual geral ou dependência nova. Tests/docs adicionais ficam no mesmo repositório.

PR em rascunho sobre `claude/onda-polish`, sem merge automático. Validar o APK da execução final antes de promover a versão ou declarar a homologação em aparelho concluída. As restrições da Etapa 4 continuam: proteção de pico de amostra (não true-peak), crossfeed (não HRTF) e PCM16.
