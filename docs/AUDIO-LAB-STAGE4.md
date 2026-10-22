# Audio Lab — Etapa 4

Data: 22/10/2026. Base: `feat/audio-lab-stage3`, commit `981689d07ec19d95e7b0a69eed9c1bd06d7fb026`.

## Entrega e continuidade

Preserva a revisão de interface do Claude (`cb0ce4e` e `981689d`): tema neutro, dimensões fixas, colunas de 36 px, números tabulares, curva RBJ real e confirmação nativa. A branch independente `claude/css-prune` não foi incorporada: sua limpeza geral de CSS tem outro escopo e diverge desta base.

Não troca o Media3/ExoPlayer, não cria outro player e não altera versão, dependências, assinatura ou SDK. O núcleo permanece Java, sem C++/NDK ou motor externo copiado. As fórmulas clássicas de filtros/FFT/reverberação foram implementadas neste projeto; não foi incorporado código GPL dos projetos pesquisados.

## Interface e curva

- Pontos editam as bandas/filtros reais. No gráfico, arrastar altera ganho; no paramétrico, também frequência. Setas cima/baixo alteram ganho em 0,5 dB; esquerda/direita alteram frequência no paramétrico. Cartões numéricos continuam sendo alternativa acessível para frequência, ganho e Q.
- A resposta desenhada continua sendo `proResponse`, calculada pelas mesmas seções do DSP, não uma interpolação entre sliders. Exibe somente EQ/bass, antes de pré-amplificador, margem automática e efeitos. Faixa visual ±12 dB; os campos PEQ permitem ±24 dB. O gesto vertical é limitado à faixa visível.
- 10/16/31/64 controles mantêm correspondência com filtros reais. 64 continua experimental. Os pontos/bandas fora de 0,45 × taxa são indisponíveis; a resolução não muda automaticamente.
- Status/metadados/analisador têm altura fixa. Durante edição de um estado já confirmado ACTIVE, PENDING mantém o texto confirmado e pulsa o ponto; o atributo de estado continua PENDING até a confirmação nativa. Nenhum primeiro ACTIVE é inventado pelo frontend.

## Presets e A/B

`DspPresetStore`: até 24 presets pessoais, nome de 1–40 caracteres, UUID, configuração sanitizada e persistência nativa separada do estado atual e das memórias A/B. Salvar/importar não aplica áudio; presets são armazenados desativados. Aplicar preserva o estado ligado/desligado atual. Excluir remove somente o preset selecionado.

Importação/exportação por JSON explícito no painel, sem rede, arquivos temporários ou permissões adicionais. Envelope `{format:"onda-audio-lab-preset", version:1, name, settings}`; limite de 20.000 caracteres; versões futuras recusadas. A validação nativa precede qualquer escrita; erros mantêm a configuração atual. Nomes são inseridos como texto, nunca HTML. A exportação coloca o JSON na caixa para copiar; não cria um arquivo automaticamente.

Contrato DSP v3 acrescenta `effects: {reverb:0..0.5, crossfeed:0..0.6}`. Configurações v1/v2 continuam legíveis com efeitos zerados. Basic não recebe efeitos. A/B, persistência, cópia de enabled e presets preservam os efeitos completos.

## Efeitos reais

Fluxo: normalização/boost → cascata EQ com margem/pré → reverb → crossfeed → limitador estéreo de picos de amostra → PCM16 → Media3/volume/fade existentes.

`RoomEffects` usa quatro combs paralelos com damping e dois allpass por canal, atrasos distintos entre canais, feedback finito derivado de RT60 nominal de 0,8 s. A resposta real depende da frequência pelo damping; não promete RT60 uniforme ou simulação acústica de uma sala física. Mistura wet limitada a 50%, parâmetros suavizados em aproximadamente 20 ms. O estado é compartilhado através de edições do EQ, evitando reiniciar a cauda em cada arraste.

Crossfeed é alimentação passa-baixas (700 Hz) do canal oposto, normalizada por `1 + amount`, limitada a 60%. Em mono é bypass. É uma opção espacial para fones; **não é virtualizador HRTF, Dolby ou surround multicanal**. A cauda é zerada em flush/reset/seek e ao concluir o desligamento do Pro. O bypass após a transição continua byte a byte quando normalização/boost são unitários.

**Decisão explícita de duração:** os efeitos não fabricam PCM depois do fim do fluxo. A cauda existe enquanto chega PCM, inclusive silêncio na faixa; pode ser cortada no fim/flush. Não estende músicas nem altera a semântica de posição/duração/gapless do Media3. Se a escuta exigir cauda após EOF, isso precisa de desenho específico de drenagem e testes de fila na Etapa 5.

## Analisador FFT

`SpectrumTap` copia o PCM **pós-DSP/pós-limitador**, antes de volume, mute, fade e possíveis processadores posteriores (incluindo velocidade). Portanto mostra dBFS desse ponto do pipeline, não SPL/DAC, sinal final de hardware ou o volume ouvido. Não usa microfone, Android Visualizer, captura de outro app ou permissão de gravação.

- Ring pré-alocado de 4096 frames estéreo; janela mais recente de 1024 frames, mono duplicado. Writer único de áudio publica sequência; leitor descarta snapshots concorrentes, sem esperar ou bloquear o writer. Sem JSON/FFT/alocação/locks por frame de áudio.
- Cópia/JSON ocorrem na chamada da ponte, fora do callback de áudio. O polling é de no máximo 10 Hz com apenas um trabalho de FFT pendente. Não mantém fila de amostras antigas. O tempo total depende do dispositivo.
- FFT radix-2 em worker dedicado; Hann com correção de ganho coerente, magnitude por média das potências L/R (não soma de amostras). Um seno estéreo de pico 0,5 alinhado a um bin mede aproximadamente −6,02 dBFS; seno só em um canal mede 3,01 dB abaixo da referência estéreo.
- 1024 pontos: resolução 46,875 Hz/bin em 48 kHz, 43,066 Hz/bin em 44,1 kHz. É visualização musical, não instrumento de medição subgrave de alta resolução. Eixo logarítmico com pico por pixel e piso −120 dBFS, janela visível −90..0.
- Opt-in no painel; termina worker/captura ao fechar, ocultar ou ir para vídeo. O nativo cancela a lease em onPause e recusa renovação fora da Activity visível. Lease expira em 1,5 s se o JS desaparecer; snapshots com mais de 250 ms são descartados. Não calcula FFT em segundo plano.
- Worker indisponível/erro: informa indisponibilidade; nunca substitui por animação fictícia. É necessário WebView com suporte a module workers. Compatibilidade física com o carregador de assets ainda exige teste em aparelho.

## Arquivos principais

| Área | Arquivos |
|---|---|
| Efeitos | `RoomEffects.java`, `DspConfig.java`, `DspConfigStore.java`, `OndaDspAudioProcessor.java` |
| Tap/ponte | `SpectrumTap.java`, `AudioLabBackend.java`, `PlaybackService.java`, `MainActivity.java`, `android-media.js` |
| Presets | `DspPresetStore.java`, `audio-lab-presets.js` |
| UI | `android-labs-audio-pro.js`, `audio-lab-pro-config.js`, `audio-lab-curve-editor.js`, `android-player-tools.css` |
| FFT | `audio-lab-analyzer.js`, `audio-lab-spectrum.js`, `audio-lab-spectrum-worker.js` |
| Verificação | `AudioLabStage4Test.java`, `AudioLabStage4CoreTest.java`, `audio-lab-stage4.test.js`, `integration/audio-lab-stage4-browser.cjs` |

## Verificação e limites

Verificado localmente: regressões dos núcleos das Etapas 2/3; room/crossfeed em 8/44,1/48/96/192 kHz, impulso/cauda decrescente, reset, dry e mono; ring circular/cursores; frequência/amplitude Hann, silêncio e oposição de fase; comandos de ganho/frequência/efeitos; presets sem injeção HTML; lifecycle do worker; integração Alpha 9 da biblioteca/reprodução.

A suíte Android/Robolectric acrescenta PCM real através de `OndaDspAudioProcessor`, cauda/flush/EOF, limite de picos com FX, bypass, mono/multicanal, tap pós-limitador, migração v2→v3, efeitos em A/B, presets atômicos/limitados e tamanho máximo do comando de 64 filtros. Resultado final de build/lint/CI deve ser conferido no commit final do PR. No Chromium 151.0.7922.34, o ensaio local passou com zero deslocamentos, sem overflow, ambos os temas e worker real sob CSP. Falha ou timeout do worker desmarca a ativação, encerra a captura e informa o erro.

Teste de Chromium disponível com `ONDA_CHROMIUM=/caminho/chrome-headless-shell node tests/integration/audio-lab-stage4-browser.cjs` (Playwright já disponível no ambiente de desenvolvimento, sem dependência de produção). Usa renderizador real e worker real sob a CSP do app, porém PCM e confirmação nativa são dublês explicitamente identificados. Mede deslocamento >0,5 px durante 25 edições e verifica temas, gesto, ausência de overflow em 390 px e parada do polling. Não representa um aparelho Android.

**Ainda exigem aparelho (Etapa 5):** MP3/FLAC e trocas de taxa, module worker/asset loader em WebViews suportados, gestos/rolagem de 31/64 filtros, interrupções/foco/tela apagada, áudio Bluetooth/USB, fila/gapless/seek/EOF, fade/temporizador/boost/velocidade, qualidade auditiva e ajuste do room/crossfeed, bateria, memória/GC e p95/p99 do pipeline completo sob carga. 64 bandas + FX + FFT não têm promessa de desempenho Android. O custo esperado é linear em filtros e canais; a FFT não compete no callback de áudio, mas bridge/UI ainda consomem CPU.

Etapa 5 não é iniciada automaticamente. Revisar o PR desta etapa e suas limitações antes da validação/otimização final.
