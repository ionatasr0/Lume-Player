> Histórico do APK 61. Para a build 62, consulte [o transplante da build 42](DSP-TRANSPLANT-BUILD42.md); a margem de ganho abaixo foi removida.

# Reverb e crossfeed históricos em Kotlin — build experimental 61

Recuperação focada do reverb e crossfeed antigos, independente das pendências de
playlists/fila do Resgate V2. Base da branch `recovery/historical-reverb-kotlin`:
`b5bd38e754412cc886b1a7b28d825f284c7b7194`. Trabalho de playlists preservado em
outra árvore de trabalho; esta entrega não o apresenta como concluído.

## O que foi recuperado

Referência: `169e53b:app/src/main/java/com/interbus/ondaplayer/RoomEffects.java`.
SHA-256 do fonte: `e4b3bf966607bba27341543922781c6bd8c21e8add24a1bd079282421485e292`.

`HistoricalRoomKernel`, em Kotlin, porta a parte de sala desse arquivo:

- quatro combs por canal, atrasos 29,7 / 37,1 / 41,1 / 43,7 ms;
- acréscimo de 1,3 ms por canal, como no original estéreo;
- injeção original `input + feedback * low`, sem o fator `1-feedback` da entrega anterior;
- dois difusores all-pass g=0,5, incluindo truncamento e offsets de canais do Java;
- preset Sala: feedback para cauda nominal 0,8 s, amortecimento 35%, pré-delay zero;
- intensidade com suavização de 20 ms, preservando a proporção original dry/wet.

As extensões existentes de decay, amortecimento e pré-delay continuam disponíveis.
Configurações persistidas não são apagadas. Selecionar o preset **Sala** aplica os
parâmetros históricos; um ajuste antigo salvo como Sala pode conservar outros valores
até essa seleção explícita. O reverb começa desligado em instalações novas.

## Ligação ao motor atual

`PlaybackService` → `OndaRenderersFactory` → `EffectsAudioSink` → EQ/pré-amplificação
existentes → **ReverbDsp/HistoricalRoomKernel** → **CrossfeedDsp histórico** → margem de ganho →
`DefaultAudioSink/AudioTrackAudioOutputProvider`.

Uma instância por fluxo, reutilizada na thread de reprodução. Escritas parciais
não reaplicam o DSP. O mesmo estágio é usado no OndaMix. Não há player adicional,
AAudio, JNI, Java no aplicativo nem alteração do decodificador FLAC.
O crossfeed Natural usa o passa-baixas histórico de 700 Hz, sem atraso adicional,
mistura normalizada `(canal + intensidade * opostoFiltrado)/(1+intensidade)` e
suavização de 20 ms. Mono e surround não são misturados. Ajustes e outros presets
existentes mantêm corte/atraso configuráveis; selecionar Natural aplica a referência.
O controle de atraso agora admite zero, sem apagar valores já salvos.

## Ganho e segurança

O motor antigo usava `SamplePeakLimiter` depois da sala. Esse limitador não foi
copiado. O núcleo recuperado mantém a resposta linear histórica; a mistura recebe
uma atenuação explícita e comum aos caminhos seco/molhado:

`headroom = 1 / ((1-wet) + wet * roomPeakBound)`.

Para cada comb, o limite é `1/(1-feedback)`; os quatro pesos 0,25 e dois all-pass
de norma L1=2 fornecem o limite da sala. Durante alterações de decay, usa-se o maior
feedback já observado até a limpeza do estado, evitando subestimar a energia antiga.
Por isso a margem pode permanecer conservadora após reduzir um decay alto; desligar
o efeito até concluir o fade, seek ou novo fluxo reinicializam essa margem.

A atenuação comum é aplicada depois do crossfeed. Seu passa-baixas e delay também
propagam o limite teórico da sala, separadamente das amostras musicais, para proteger
a memória do filtro enquanto a cauda muda ou é desligada. Não é um detector de picos
nem um limitador. A ordem reverb → crossfeed corresponde ao RoomEffects histórico.

A proporção da mistura e o caráter dos filtros são preservados; o volume absoluto
pode ser menor que no motor antigo, que dependia do limitador. Não há promessa de
mesmo loudness ou equivalência auditiva física. Isso é diferente de limitar/clipping
as amostras para esconder erro de escala: PCM e limites são testados separadamente.

Desligamento mantém o fade e a cauda antes do bypass exato. Flush/seek/configuração
e novo offset de faixa limpam os estados. Não se prolonga a timeline com uma cauda
extra depois do fim do arquivo. Bypass bit-perfect continua imediato.

## Evidência reproduzível

`tools/generate-historical-reverb-reference.py` compila o fonte Java original apenas
num diretório temporário fora do aplicativo. Gera oráculos numéricos em
`app/src/test/resources/reverb/` para 44,1/48 kHz, com impulsos, silêncio, sinais
variáveis e DC em ambos os canais. `manifest.json` registra o commit e os hashes.

`HistoricalReverbTest` e `HistoricalCrossfeedTest` comparam a saída Kotlin, descontando somente a margem
declarada, com esses oráculos antes do limitador antigo, tolerância absoluta 1e-7.
Os oráculos incluem reverb isolado, crossfeed isolado e os dois simultâneos,
além das primeiras reflexões estéreo e da existência de cauda real.

`EffectsAudioSinkTest` verifica que FLAC16/24 decodificados mudam efetivamente
com reverb isolado, crossfeed isolado e ambos ligados, chegam ao sink com escrita parcial e retornam ao
bypass byte a byte após desligar/flush. A suíte também cobre EQ + efeitos,
FLAC16/44,1 e FLAC24/48 via serviço/AudioTrack simulado, amplitude antes do clamp,
valores inválidos, mudanças de parâmetros, troca de faixa e segundo plano simulado.

Gates locais aprovados em 2026-11-04, JDK 17 / SDK 36 / Gradle 8.13:
`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`.
Build 61: **125 testes aprovados, zero falhas, erros ou ignorados**. Lint sem
erros/fatais (37 avisos e 1 hint); APK compilado. O teste de interface verifica
que Sala e Natural ativam os parâmetros históricos sem apagar o EQ e respeitam
o bypass bit-perfect. Resultados locais de 2026-11-04, JDK 17 / SDK 36 / Gradle 8.13.

## Como usar a build

Labs → sair de bit-perfect se estiver ligado → Reverb → **Sala** → ajustar
**Mistura** (por exemplo, 50%, como na captura). Não é necessário trocar o motor.
Para o crossfeed: selecionar **Natural**, ligar e ajustar **Intensidade**.
Manter volume do sistema baixo inicialmente, sem fones, e validar com sinal/música
de baixo nível antes de aumentar. Nenhum teste automático reproduz som físico.

Não há Android físico anexado: escuta, DAC, estalos audíveis, latência, rotas e
comportamento real com tela apagada continuam pendentes de validação em aparelho.
