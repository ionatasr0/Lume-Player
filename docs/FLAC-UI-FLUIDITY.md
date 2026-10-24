# FLAC independente da normalização e fluidez da interface

Base aprovada: `labs/kotlin-interface-motion`, `bc05c2035ec9e7cc27fb319cdf8ca54cb831e90f`.
Branch experimental: `labs/flac-independent-playback`. Aplicativo mantido em **1.0.3 / 39**.
Data: 24/10/2026.

## Resultado e limites

Esta entrega reduz trabalho da interface nos gestos, na navegação e nas mudanças de reprodução.
Mantém o visual aprovado: cartões com líquido, temas, disco sem sombra pesada e Glass removido.
Mantém AndroidX Media3/ExoPlayer 1.11.1, MediaSession, WebView e compatibilidade Java/Kotlin.
Não adiciona dependências nem muda a versão.

Para o Galaxy M34, a configuração do decodificador FLAC pede PCM16 explicitamente antes da abertura.
A preferência de normalização não é ligada nem sobrescrita. É uma **medida de compatibilidade**, que
precisa ser confirmada ouvindo no aparelho; não é uma solução de FLAC 24 bits em alta resolução.
No M34, um FLAC 24 bits fica com saída de 16 bits nesta entrega. O original permanece intacto.
Outros formatos e outras famílias de aparelhos conservam a negociação anterior.

## Fluidez: problemas identificados e alterações

| Caminho | Trabalho anterior | Alteração |
| --- | --- | --- |
| Puxar o player | Duas leituras do retângulo transformado por movimento; escritas em cada evento | Altura sem transformação lida no início; somente a última posição é desenhada por quadro; cancelamento elimina escritas atrasadas |
| Pausar/retomar/trocar faixa com fila aberta | Montagem de HTML e substituição dos elementos de toda a fila; medição de todas as linhas | Comparação dos metadados; atualização da linha atual e intervalo que muda de estado; preservação dos elementos, foco e rolagem |
| Abrir Biblioteca | Algumas transições executavam `renderLibrary()` duas vezes | Uma renderização por mudança de aba |
| Biblioteca e busca | Reagrupamento repetido dos mesmos álbuns/artistas no mesmo ciclo; busca de álbuns fora dessa tela | Um snapshot por renderização; agrupamento reaproveitado por contadores/listas; filtro de álbuns só na visão de álbuns |
| Início escondido | Atualização do Início provocada pela biblioteca/busca | Marcado para atualizar ao voltar ao Início |
| DSP sem efeitos/ganho | Medição RMS e loop de amostras mesmo para PCM transparente | Dispensa RMS quando não é usado e faz cópia em bloco; conserva rampas, transições e espectro do Lab |

Os metadados da Biblioteca não ficam em cache entre renderizações: edições e remoções continuam
visíveis sem invalidação adicional. A fila é reconstruída quando mudam ordem, membros ou metadados;
as mudanças só de reprodução preservam o DOM. O caminho de copiar PCM só entra com ganho exatamente
unitário, sem transição pendente e sem Lab efetivo; as demais operações conservam a matemática anterior.

### Medição local antes/depois

Chromium **141.0.7390.37**, viewport 390×844, 2.000 músicas vinculadas, fila com 1.000 faixas,
mesma máquina, assets da base extraídos do Git, ponte nativa explicitamente simulada.
`tests/integration/interface-fluidity-browser.cjs` mede o tempo síncrono dos handlers; não mede codec,
DAC, bateria, GPU do M34 nem tempo de primeiro frame no Android.

| Mediana / contagem | Base bc05c20 | Alteração |
| --- | ---: | ---: |
| Abrir Biblioteca (7 repetições) | 32,6 ms | 11,3 ms |
| Abrir Pesquisar (7 repetições) | 20,0 ms | 14,2 ms |
| Aplicar consulta (7 repetições) | 19,8 ms | 13,5 ms |
| Alternar reprodução com fila aberta (8 repetições) | 294,8 ms | 1,1 ms |
| Leituras de retângulo durante 60 movimentos / 12 quadros | 120 | 0 |
| Leituras da altura estável por gesto | 0 | 1 |
| Mutações de estilo do painel nesses movimentos | 120 | 24 |
| Identidade das linhas / foco preservados | Não | Sim |

Os quadros desse arraste ficaram próximos de 16,7 ms em ambas as versões; portanto não se afirma
que o teste aumentou FPS. Ele demonstra menos trabalho por gesto e elimina a reconstrução custosa da
fila. Os tempos variam com aparelho e carga. Teste também no M34 com a sua biblioteca real.

Microbenchmark separado de DSP: JVM local, PCM16 estéreo 48 kHz, buffers diretos de 1.024 quadros,
normalização e Lab desligados, 1.000 blocos de aquecimento e mediana de 9 rodadas de 2.000 blocos,
ordem alternada. Java congelado da base corrigida: **14,668 ms**; Kotlin otimizado: **0,322 ms**.
Isso mede somente o processamento de buffers nesse cenário, não o desempenho total ou consumo do app.

## FLAC: evidência e tratamento

O usuário confirmou **ruído ou áudio acelerado** quando desliga a normalização. A arquitetura já
lia FLAC original sem conversão para MP3/AAC. Desligar a normalização pode liberar a saída float
quando alta resolução está ligada. A proteção `FloatPcmCheck` existia na base aprovada.

Não há log/saída PCM do aparelho nesta sessão para comprovar o defeito específico do firmware.
A hipótese de incompatibilidade PCM16/float é coerente com o sintoma e com a proteção existente;
a entrega evita pedir float ao codec FLAC na família de aparelho afetada, em vez de depender da
classificação estatística de amostras para essa reprodução.

`FlacDecoderCompatibility.kt` envolve a fábrica Media3 existente e altera somente `KEY_PCM_ENCODING`
para FLAC com fabricante Samsung e modelo `SM-M346…`. Preserva objeto de configuração, nome do
codec, taxa, canais, CSD, crypto e seleção Media3. MP3/AAC/vídeo e FLAC em outros modelos são delegados
sem alteração. Não há transcodificador ou codec externo novo. A proteção de float anterior permanece
para os caminhos ainda negociados em float.

O diagnóstico web e o Compose existente recebem a mesma linha **Compatibilidade**, explicando PCM16
e normalização opcional. Fonte, profundidade de saída e veredito continuam vindo dos eventos Media3;
o diagnóstico não promete bit-perfect. O texto do ajuste de alta resolução informa a exceção do M34.

Referência auditada: código oficial Media3 na tag 1.11.1,
[MediaCodecAudioRenderer.getMediaFormat](https://github.com/androidx/media/blob/1.11.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/audio/MediaCodecAudioRenderer.java)
e [DefaultRenderersFactory.getCodecAdapterFactory](https://github.com/androidx/media/blob/1.11.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/DefaultRenderersFactory.java).
A implementação usa esse ponto de extensão, mantendo os renderers e a seleção da biblioteca.

## Validação

- **174 testes JVM/Robolectric**, 44 suítes, zero falhas/erros/ignorados.
- **288 testes JavaScript**, zero falhas/ignorados, mais integração JSDOM aprovada.
- Testes de configuração: FLAC 16/44,1 e 24/48/96, normalização on/off × alta resolução on/off;
  identificação do modelo; demais formatos/aparelhos intactos; erro do codec propagado; fábrica real ligada ao renderer.
- Equivalência contra os oráculos Java: ganhos e PCM durante normalização, boost, EQ/Pro, efeitos e flush.
- Cópia PCM: canais 1/2/6, taxas 8/44,1/96 kHz, buffers heap/diretos com posição inicial deslocada,
  consumo, isolamento do buffer, contadores, espectro e fim de fluxo.
- `tests/flac-native/run.py` aprovado com bytecode de produção e ffmpeg: FLAC 16/44,1, 24/48, 24/96,
  MP3 e AAC; PCM original preservado quando sem efeitos; ganho e proteção de float.
- Chromium: teste de fluidez com biblioteca/fila grandes, cancelamento do arraste, toque CDP real
  fechando o player sem comando de áudio, identidade de mídia, linhas e foco.
- Chromium: cartões/líquido, três temas, sombra/círculo do disco, reduced motion e paisagem aprovados.
- Chromium: telas principais em **12 combinações** de tema/viewport; pesquisa, metadados, navegação e
  continuidade do transporte aprovados. Explorer com fila progressiva de 1.105 faixas aprovado.
- Chromium: Configurações em **12 combinações** de tema/viewport aprovadas.
- CI passa a executar também `interface-fluidity-browser.cjs`, sem remover os testes existentes.

Compilação final `python3 build.py`: **BUILD SUCCESSFUL**, debug e release. Lint debug/vital release
aprovado: 0 erros e 54 avisos. Assinatura v2 válida, um signatário, zipalign aprovado; laboratório Compose
debug ausente no release. Todos os JavaScript do APK foram comparados byte a byte com a fonte final;
a classe de compatibilidade está no DEX.

APK: `Onda-Player-1.0.3-Fluidez-FLAC.apk`.
SHA-256: `b3d502c8ba48c959f4b80e1cae20fd94dc0b64c705fa307226a89af1c5fba033`.

Um teste visual antigo (`beta10-player-browser.cjs`, alinhamento artista/badge) já falhava na base
6844f0 e na entrega anterior sob este Chromium, conforme o relatório daquela entrega. Ele permanece intacto no CI;
esta entrega não declara aprovação de toda a suíte visual histórica. Foram executados os testes
listados acima. A primeira execução JVM desta rodada também encontrou um dublê de codec retornando
null; o dublê foi corrigido para retornar um adapter, e as execuções finais passaram.

## Compose e próximo passo

Não foi necessário migrar a tela principal para Compose nesta entrega. Os gargalos medidos estavam
na implementação dos gestos e no trabalho repetido do DOM; uma troca completa de toolkit não seria
prova de melhoria. O diagnóstico Compose existente foi atualizado junto com a versão web.

No aparelho: repetir o mesmo FLAC com normalização desligada/ligada e alta resolução desligada/ligada;
conferir linha Compatibilidade e PCM16 no diagnóstico. Ouvir também MP3, EQ/Audio Lab, velocidade,
segundo plano, Bluetooth/notificação, troca de faixa/fila e abertura por outro aplicativo.
Testar a resposta da busca, abrir/fechar player e navegar pela fila grande. **O áudio e a fluidez no
hardware do M34 não foram validados neste ambiente.**

Depois dessa validação, investigar codec/firmware com o diagnóstico real para recuperar saída de
24 bits sem ruído. Uma migração futura de tela para Compose deve ser isolada e comparada por tempo
de resposta, quadros e memória no mesmo aparelho; não é requisito para reproduzir FLAC sem normalização.
