# Audio Lab Pro — Etapa 3

Base remota: `feat/audio-lab-stage2` em `c62e02c5e47600769740730451f942b6b228612f`. Inclui as duas melhorias posteriores do Claude: headroom pela curva combinada e painel neutro. Não alterar a versão do app nem as dependências. Media3 1.11.1 e o único ExoPlayer continuam responsáveis pela reprodução.

## Capacidades entregues

- EQ gráfico Pro: 10, 16 e 31 bandas; 64 somente com consentimento experimental explícito na configuração.
- 16/64 usam distribuição logarítmica de 20 Hz a 20 kHz; 31 usa centros de terço de oitava. O modo de dez bandas preserva os centros/Q antigos. O Q gráfico acompanha o espaçamento; não há interpolação de poucos filtros para simular mais controles.
- PEQ: até 31 filtros independentes; 32–64 com opt-in experimental. Cada filtro tem tipo (pico, prateleira grave/aguda), frequência 20–20.000 Hz, ganho ±24 dB, Q 0,2–10 e chave própria. Gráfico continua com ganho ±12 dB.
- Pré-amplificador entre −24 e +12 dB, além do shelf de graves de 0–6 dB. O ganho positivo é real e pode acionar a proteção final; não é cancelado automaticamente pelo headroom.
- Limite de frequência de 0,45 × taxa: filtros acima disso não são processados; bandas gráficas inválidas ficam desabilitadas e filtros PEQ exibem o estado. Exemplo: 31/64 centros até 20 kHz não cabem todos em 44,1 kHz. A contagem aplicada é informada pelo áudio.
- Memórias A e B persistentes: filtros, resolução, modo, graves, pré-amplificador e opt-in. Selecionar A/B mantém a chave global Ligado no estado atual e troca a configuração com a transição do processador, sem criar player. Copiar atual para A/B não seleciona a memória de destino.
- A curva do Audio Lab básico fica guardada separadamente quando se entra no Pro, inclusive pela seleção A/B. Voltar ao básico restaura seus ganhos e o deixa desligado para ativação consciente. Suas memórias Pro permanecem guardadas.
- Controles funcionais básicos no cartão Audio Lab Pro. O editor gráfico avançado, FFT, gerenciador de presets do usuário, reverb e espacialização continuam para a Etapa 4.

## DSP e proteção

`DspConfig` v2 é imutável e reutiliza a mesma cascata do básico. `Band` contém parâmetros de cada seção. `BiquadDesigner` ganhou shelves com convenção de Q explícita: alpha = sin(w)/(2Q); o shelf de graves básico conserva a convenção S=0,7 anterior. Converter gráfico → PEQ mantém centros, ganhos e Q. Voltar ao gráfico/trocar resolução cria curva neutra e é informado no painel; use A/B antes de substituir uma curva.

A estimativa de headroom preserva a abordagem introduzida pelo Claude e amplia sua cobertura: grade logarítmica de 1.536 frequências, DC, Nyquist e centros dos filtros. Soma-se a resposta em dB para evitar produtos extremos; margem de 0,5 dB para picos positivos. Ruído numérico em torno de 0 dB não deve disparar uma atenuação de 0,5 dB. É uma estimativa da resposta estacionária, não um limite de todos os transientes.

`SamplePeakLimiter` no Pro aplica ganho comum a L/R, ataque imediato e recuperação de 80 ms, teto de −0,5 dBFS por amostra. Não tem look-ahead nem latência de buffer adicional. Protege as amostras, inclusive ao usar boost e pré-amplificação; não mede/protege true peak após reconstrução, resampling ou Bluetooth. Pode alterar transientes quando acionado.

Ao sair do Pro, a transição mistura a saída Pro protegida com o caminho legado/bypass, evitando um salto causado pela liberação tardia do ganho do limitador. Ao terminar, bypass com todos os ganhos neutros volta a ser byte a byte. O básico conserva sua proteção softLimit anterior.

Não há alocações por amostra, parsing JSON no processamento, thread de captura, AudioTrack extra ou NDK. Bancos/coeficientes são preparados nas atualizações de configuração; a renderização lê snapshots. Transições usam temporariamente duas cascatas. Fazer mudanças de formato ainda exige preparação de banco durante a reconfiguração do Media3; medir esse custo no aparelho.

## Persistência e API

O armazenamento `onda_audio_lab` mantém `config` (atual), `proA`, `proB`, `activeSlot` e `lab` (básico preservado). Configurações v1 são lidas como dez bandas básicas. Os valores v2 incluem:

- `version:2`, `pro:true`, `mode:"graphic"|"parametric"`, `enabled`;
- `bandCount:10|16|31|64` e `gains` para gráfico;
- `filters:[{type:"peak"|"lowShelf"|"highShelf",frequency,gain,q,enabled}]` para PEQ;
- `bassDb`, `preampDb`, `experimental64`.

Somente um modo de EQ é processado. Graves são um shelf adicional, fora da contagem das bandas. `bands` é a quantidade de seções configuráveis válidas na taxa; `activeFilters` conta as seções efetivamente executadas com ganho não nulo, incluindo o shelf. Um PEQ vazio permite somente preamp/graves.

`media.setAudioLab(configCompleta)` aplica uma configuração. `media.audioLabAB("copy","A"|"B")` copia; `media.audioLabAB("select","A"|"B")` seleciona; `media.audioLabAB("basic")` volta ao básico. São comandos `{action:"audioLab",operation,slot,settings}` na ponte existente. O limite de 16 KiB vale só para esse comando; filas grandes não são afetadas. A configuração máxima gerada pelo nativo é testada contra esse limite.

Pedidos inválidos de resolução, mais de 64 filtros, 64 sem opt-in, tipo não suportado, slot inválido ou versão futura não substituem preferências nem interrompem a música. A resposta mantém o estado atual e acrescenta `requestError`. Valores numéricos são limitados antes do projeto dos filtros. O painel aguarda confirmação `audiolabchange`, sem anunciar ACTIVE só porque um controle mudou.

O snapshot inclui os parâmetros atuais, ambas as memórias, activeSlot, status aplicado e os diagnósticos anteriores. PENDING pode persistir enquanto pausado; não há processamento até o áudio retomar. Fechar a tela remove listeners/timers, mas mantém o DSP no serviço.

## Alta resolução: decisão desta etapa

O contrato de saída permanece **PCM16 mono/estéreo**, com cálculo interno double. Não afirmar saída de 24 bits, bit-perfect ou processamento float ponta a ponta. O DefaultAudioSink 1.11.1 não acrescenta a cadeia de `setAudioProcessors` ao seu ramo float. Portanto, ligar float output eliminaria a garantia de passagem pelo DSP. Um sink delegador ou uma integração anterior à conversão exigem validação separada de velocidade, formatos, duração e drenagem. Não foram introduzidos nesta etapa, priorizando manter a reprodução estável.

## Testes e medições

- `tests/java/AudioLabProCoreTest.java`: **441 respostas gráficas medidas** (16/31/64 em 44,1/48/96/192 kHz, excluindo centros fora da taxa), resposta PEQ em vários Q, largura do filtro, endpoints de shelves, ganho do preamp, imutabilidade, stress real de 64 seções e teto do limitador. Os 40 testes de resposta das dez bandas existentes continuam.
- `tests/audio-lab-pro.test.js`: conversão gráfico→PEQ e controles Pro reais em JSDOM, frequência/Q/preamp, A/B, gate experimental, bandas inválidas e descarte de listeners.
- `AudioLabProTest` (Robolectric/Media3 real): PCM alterado, A/B persistente e aplicado na mesma instância de processador, migração v1 e retorno ao básico, rejeição atômica de comandos, execução das 64 seções, teto/ligação estéreo, bypass e desativação suave após limitação.
- Rodar as regressões Node, integração JSDOM e o workflow Gradle de compilação, testes e lint antes de integrar.

### Benchmark do host, não de celular

JVM Java 17 do ambiente de desenvolvimento, estéreo 48 kHz, blocos de 1.024 frames, 300 blocos de aquecimento + 300 medidos, todas as seções não neutras. O tempo inclui geração de seno/checksum e cascata; exclui decodificação Media3, ponte, UI, limitador e crossfade. Bloco de áudio: 21.333 µs.

| Bandas | p50 (µs) | p99 observado (µs) |
|---|---:|---:|
| 10 | 50 | 125 |
| 16 | 74 | 157 |
| 31 | 132 | 298 |
| 64 | 273 | 523 |

Reprodução: compilar os quatro arquivos puros (`DspConfig`, `BiquadDesigner`, `BiquadCascade`, `SamplePeakLimiter`) com `AudioLabProCoreTest` e executar sua main com argumento `benchmark`. São observações de uma execução, não garantias de CPU/bateria/latência Android. O harness pode variar por JIT e carga do host.

**64 permanece experimental e desligado por padrão:** exige testes p99/underruns e consumo em Android real, inclusive a 96/192 kHz e durante transições de duas cascatas. Não há justificativa medida para introduzir NDK agora. Se a matriz física não cumprir o orçamento, limitar a capacidade por formato/aparelho antes de homologar.

## Continuação pelo Claude / próximas etapas

Usar a branch da Etapa 3 e preservar os commits do painel básico/headroom. Conferir o CI do commit final. Não substituir o painel básico do Claude por uma tela simulada. A Etapa 4 poderá reutilizar os contratos v2 para editor/curva interativa, FFT em worker e presets; efeitos de reverb/espacialização exigem algoritmos próprios e testes de cauda.

Pendente de aparelho: codecs MP3/FLAC físicos, tela apagada, Bluetooth/USB, interrupção de foco, fade/temporizador/boost, continuidade A/B e bypass, consumo e p99 com o app sob carga. A suíte JVM/CI não substitui esses testes nem conclui a Etapa 5. O rollback funcional é voltar ao básico/desligar Pro; o EQ nativo anterior continua separado e mutuamente exclusivo.

## Revisão de interface (Claude) — antes da Etapa 4

Commit `cb0ce4e`. Só interface: DSP, contratos, comandos e ganchos `data-*` dos testes não mudaram.

**Tremor ao arrastar (corrigido).** Cada resposta do nativo (cerca de 20 por segundo durante o arraste) trocava o status entre "Aguardando aplicação" (1 linha) e o texto ativo longo (2 linhas), empurrando a página inteira; as colunas das bandas também mudavam de largura com valores e rótulos. Medido no Chromium com um backend que responde como o nativo: um arraste de 40 passos movia 28–43 elementos 6.800–11.600 vezes; agora 0 no básico e no Pro com 10, 16 e 31 bandas.

**Regras para as telas da Etapa 4** (editor de curva, FFT, presets, efeitos):
- Texto que muda durante um gesto fica em linha de altura fixa, `white-space:nowrap` + reticências, algarismos `tabular-nums`.
- Enquanto o Lab está ativo, uma edição não troca o texto de status: o ponto pulsante (`data-status=pending`) indica a confirmação pendente. Só mostrar "Aguardando aplicação" quando nada está confirmado. Continua valendo: nunca anunciar ACTIVE sem `audiolabchange`.
- Colunas, rótulos e valores com largura fixa; rótulos curtos (`shortHz`: 126, 1,3k) que não quebram linha.
- A curva desenhada vem de `proResponse` / `labResponse`, que reproduzem as mesmas seções RBJ do nativo; não desenhar curva interpolada que o áudio não executa.
- A FFT deve desenhar num `<canvas>` de tamanho fixo, sem alterar layout por quadro.
- Cores só por variáveis do tema (`--bg`, `--panel`, `--border`, `--text`, `--muted`, `--accent`): o neutro escuro e o claro funcionam sem regra extra.

**Como medir de novo:** abrir o painel com um `media` falso que responde a `setAudioLab` com PENDING e depois ACTIVE (margem variando), arrastar uma banda e registrar por `requestAnimationFrame` o `getBoundingClientRect` dos controles. Critério: zero deslocamentos acima de 0,5 px.

**Pendente de aparelho:** sensação do arraste vertical no WebView real (as barras usam `writing-mode: vertical-lr`, já usado pelo EQ antigo) e rolagem horizontal das 31/64 bandas com o dedo.
