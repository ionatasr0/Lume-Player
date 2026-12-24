# Saída de áudio por AAudio

O Lume toca por AAudio, em C++ (`android_overlay/cpp/lume/output/`). Os decodificadores não mudaram.

## Caminho do som

Lume decodifica → efeitos do Labs (`FxProcessor.kt`) → `PcmOut.kt` → `AAudioSink.kt` → anel de ~400 ms em C++ (`PlaybackCore.h`) → callback do AAudio.

- **Velocidade** (slowed, nightcore): o AAudio não tem o `PlaybackParams` do AudioTrack. O `PlaybackCore` reamostra o som; velocidade e tom mudam juntos, como antes.
- **Volume** (normalização, fades, timer, abaixar para notificações): o AAudio não tem volume próprio. É aplicado no callback, com rampa. Fica ~0,1 s atrás do comando, porque o que já está no buffer do sistema não muda mais.
- **Equalizador e grave do sistema**: seguem presos à sessão de áudio, com `AAudioStreamBuilder_setSessionId`.
- **Posição** (letras, barra, troca de faixa): vem do carimbo de tempo do AAudio, traduzido para o quadro da música. Vale com velocidade alterada e quando falta áudio no meio.
- **Troca de fone**: o AAudio derruba o fluxo quando a saída muda. O app abre outro e volta ao ponto que estava soando.
- **Seek**: fecha o fluxo e abre outro.

## Bit perfect

Funciona com AAudio, mas só no caminho "legacy". A documentação oficial não fala de AAudio; a conferência foi no código do Android 14 (`android14-release`) e do 16:

- No caminho legacy, o AAudio cria por dentro um AudioTrack com o uso, o formato, a taxa e o app de quem chamou (`AudioStreamTrack.cpp`). São esses os dados que o `AudioPolicyManager.cpp` compara para dar o mixer bit perfect. Ele não olha qual API pediu.
- No caminho MMAP (baixa latência), o fluxo pula o mixer e não entra no bit perfect. O Android 16 chega a recusar o pedido.
- `AudioStreamBuilder.cpp` só tenta MMAP com `LOW_LATENCY` e sem sessão. O Lume usa `POWER_SAVING`, que é o mesmo caminho (deep buffer) do AudioTrack de música. **Não troque por `LOW_LATENCY`.**

Dois cuidados do app:

- O mixer novo só vale com certeza para um fluxo aberto depois do pedido. Por isso a saída reabre a cada pedido aceito.
- O Android recusa um fluxo bit perfect na mesma sessão de um efeito por software. Por isso, nesse modo, a saída abre sem a sessão do equalizador.

O selo continua dizendo que o Android aceitou o pedido. Isso não prova o que chega ao DAC: falta conferir com um DAC USB. O bit perfect também depende do fabricante do celular, que pode não oferecê-lo.

## Versões do Android

| Android | O que acontece |
|---|---|
| Antes do 8.0 | O app não instala (`minSdk = 26`). Já era assim. |
| 8.0 e 8.1 | Continua no AudioTrack (`TrackSink.kt`). O AAudio existe, mas só aceita a sessão de áudio a partir do 9, e sem ela o equalizador e o grave do sistema não funcionariam. |
| 9 em diante | AAudio. |
| 14 em diante | AAudio, com bit perfect se o celular e o DAC USB oferecerem. |

Para ver o que abriu: tela de Diagnóstico ("saída … por AAudio") ou `adb logcat -s LumeOut`.

Origem: branch `claude/cool-goldberg-0tfygc` do Lume-Player, commit `7d6cf6f`. Aqui foi acrescentado o contador de falhas de som, que soma as do anel (faltou dado e o som voltou) e as do AAudio.
