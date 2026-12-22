# Motor sem helper: guia da operação

Guia de trabalho para deixar o motor do Onda (Lume) sem nenhuma ajuda externa.
Escrito antes de começar a mexer, para qualquer pessoa (ou Claude) retomar do ponto certo.

## 1. O pedido

Pedido do Jonatas, nas palavras dele:

> o motor tem que ser o mais recente sem FFmpeg, e sem um "helper". Eu sei que é perigoso, mas a gente tem que deixar o motor sem ajuda nenhuma, assim dá pra entender bem como está funcionando e a segurança do motor.

Decisões confirmadas:

- **"Helper" = MediaCodec e Media3.** Os dois saem. O Lume decodifica e toca tudo sozinho.
- **Base = branch mais nova do motor**, `codex/onda-rotas-exclusivas` (já sem FFmpeg).
- O risco foi explicado e aceito: ao tirar as redes de segurança, qualquer falha do Lume vira falha do app, sem plano B.

## 2. Regras de trabalho

- Nunca trabalhar na `main`. Tudo em branches separadas.
- Uma etapa por branch, cada uma com build e APK para testar na Galaxy A14 (4 GB de RAM, barra de 3 botões).
- Sem compilador local (não há Android SDK/NDK no ambiente do Claude): a verificação é o build do GitHub Actions. Passar no build não prova que toca; quem prova é o teste no aparelho.
- Não desligar verificação TLS; no GitHub usar a API REST (`gh api`), não GraphQL.
- O app precisa continuar fluido em aparelho fraco. Nada de thread extra de reprodução sem motivo.

## 3. Estado atual

Branch `claude/alisa-pelo-motor` (commit `db6adaf`), build verde (APK, teste do motor, verificação).

Contém:

- Motor do commit `7247291` (Lume + MediaCodec isolados, **FFmpeg removido**).
- Operação Alisa Pelo: R8 ligado, cache de capas em disco, capa da pasta decodificada uma vez, threads de capa em prioridade baixa.
- Títulos de página num tamanho só (`OndaType.PageTitle`) e Início com logo + "Faixas".
- Mini player que não cobre o fim das páginas nem o botão de confirmar da playlist (`LocalDockSpace`, `LocalBottomSpace`).
- Player expandido e fila seguram os toques (`consumeTouches`).
- Workflow `build-alisa-pelo.yml`, que confere no APK que não há `libavcodec`, `libavutil`, `libavformat`, `libswresample` nem `libondawma`.

Ainda **usa** MediaCodec e Media3. Nada disso foi testado no aparelho.

## 4. Mapa do que depende de helper

### Media3 (12 arquivos)

| Arquivo | Papel |
|---|---|
| `playback/PlaybackService.kt` (584 linhas) | Cria o `ExoPlayer`, a `MediaSession`, foco de áudio, "pausar ao desconectar", botões, retomada, efeitos, volume, normalização |
| `playback/Playback.kt` (384) | Fachada da UI. Fala com o serviço por `MediaController`; fila, shuffle, `NowPlaying`, reordenar, remover |
| `playback/LumeSource.kt` (175) | Fonte de dados que abre o descritor local para o Lume |
| `playback/ReplayGain.kt`, `ResumeStore.kt`, `QueueIdentity.kt`, `OndaBitmapLoader.kt` | Ganho, retomada, identidade dos itens da fila, capa da notificação |
| `engine/OndaEngine.kt` (95), `engine/OndaFx.kt` (218) | `OndaRenderersFactory`, `OndaFxSink` em volta do `DefaultAudioSink` |
| `widget/OndaWidget.kt` (725), `ui/PlayerScreen.kt` (806), `ui/QueueScreen.kt` (223) | Leem estado e comandam o player |

Dependências no Gradle: `media3-exoplayer`, `media3-inspector`, `media3-session`, `media3-common`, `media3-extractor` (versão 1.11.1).

### MediaCodec

Só em `engine/OndaEngine.kt` (caminho "motor desligado" e `MediaCodecAudioRenderer` com `decoderFallback`) e em `data/Waveforms.kt`.

## 5. O que o Lume já tem

Decodificadores nativos (C++): AAC, ALAC, APE, ASF/WMA (inclui WMA Lossless), FLAC, MP3, Ogg (Vorbis e Opus), demuxer MP4 e WAV.

Segundo `app/src/main/cpp/lume/ORIGIN.md`:

- `LumeSource` abre o descritor local; `OndaBridge` chama o modo síncrono de `pm::Engine`.
- Cada fonte tem decodificador, ring buffer e posição próprios; a taxa de saída segue a fonte.
- Sem segunda thread de reprodução, sem fades, sem AAudio/OpenSL ES.
- O Onda controla efeitos e volume na saída.
- O cabeçalho WAV existe só na memória.
- **Bit-perfect não está provado.**
- Limites conhecidos: duração de WMA pode diferir por ms; seek em WMA Lossless pode varrer desde o começo.

## 6. Plano em três etapas

Cada etapa em sua própria branch, com build e APK. Se uma etapa quebrar, volta-se uma etapa.

### Etapa 1: MediaCodec fora (`claude/motor-sem-helper-1`) — FEITA e testada na A14 (todos os formatos tocam, WMA incluso, sem chiado nem som acelerado)

- Remover o caminho "motor desligado", o renderer com fallback e o `decoderFallback`.
- O Lume vira o único decodificador. Sem plano B se ele falhar; o erro tem que aparecer claro ao usuário.
- Ajustar o botão do Labs, que deixa de ter "ligar/desligar motor" com o sentido antigo.
- Trocar o uso de MediaCodec em `Waveforms.kt` (decodificar pelo Lume ou ler picos de outra forma).
- Atualizar `ORIGIN.md`: rotas e propriedades de segurança.

### Etapa 2: saída de áudio própria (`claude/motor-sem-helper-2`)

- O Lume escreve direto num `AudioTrack`, com o `OndaFxSink` e o volume do Onda no meio.
- O relógio de posição passa a ser do motor.
- Manter a taxa de saída seguindo a fonte e a troca de dispositivo de saída.

### Resultado da etapa 2 (`claude/motor-sem-helper-2`) — feita, aguardando teste na A14

- Novo `engine/LumeOutput.kt`: `LumeAudioOutputProvider` e `LumeAudioOutput`, que criam e escrevem no `AudioTrack` do Onda. Só PCM 16 bits ou float, mono ou estéreo; sem passthrough, offload, túnel ou decodificador do sistema.
- A posição vem do carimbo de tempo do AudioTrack (com a cabeça de reprodução como reserva), com piso monótono e teto no que foi escrito. Velocidade (slowed/nightcore) continua pelo `PlaybackParams` do AudioTrack.
- Buffer de ~400 ms (folga para aparelho fraco). Liberação do AudioTrack em segundo plano após 20 ms, como no Media3.
- `OndaRenderersFactory` monta o `DefaultAudioSink` com `setAudioOutputProvider(LumeAudioOutputProvider)`. O `DefaultAudioSink` ainda organiza buffers, silêncio e velocidade até a etapa 3.
- O que testar: posição/barra de progresso, seek, pausar e retomar, trocar de faixa sem estalo, slowed e nightcore, pular silêncios, fone com e sem fio, rolar a biblioteca durante a música (picotar?).
- Risco: `isStalled` só dispara se nenhum quadro sair em 3 s depois do play. Se uma faixa tocar e parar de repente, é aqui.

### Etapa 3: Media3 fora (`claude/motor-sem-helper-3`) — feita, aguardando teste na A14

O app não depende mais de nenhuma biblioteca `androidx.media3`. O build compilou de primeira (artefato `Onda-APK-7c5b76d...`).

Como ficou:

- **`engine/PcmOut.kt`** (depois trocado por AAudio, veja [SAIDA-AAUDIO.md](SAIDA-AAUDIO.md)): o único AudioTrack. Escrita sem bloqueio, buffer de ~400 ms, posição pelo carimbo de tempo do sistema (com a cabeça de reprodução como reserva) e nunca para trás.
- **`engine/FxProcessor.kt`**: os efeitos do Labs agora rodam direto sobre o bloco de PCM do Lume (antes ficavam num sink do Media3). Sem efeito ligado, o áudio passa sem cópia.
- **`playback/OndaPlayer.kt`**: fila, aleatório, repetição, foco de áudio, "fone desconectado" e wake lock. Uma thread de áudio lê o Lume e escreve na saída. Cada bloco escrito deixa uma *marca* (faixa, quadro, posição da saída); posição, faixa atual e duração saem dessas marcas olhando quantos quadros já tocaram, então a faixa só muda na tela quando a nova começa a soar. A troca entre faixas continua na mesma saída (sem pausa) se a taxa e o formato forem iguais; se mudarem, a saída é refeita depois de a anterior terminar.
- **`playback/PlaybackService.kt`**: serviço comum em primeiro plano com `MediaSession` da plataforma, notificação MediaStyle (favoritar, anterior, tocar/pausar, próxima, aleatório), EQ/graves do sistema, normalização, fades, timer de dormir e posição salva.
- **`playback/Playback.kt`**: sem `MediaController`, fala direto com o `OndaPlayer`. Saiu a lógica de "fila esperada", que só existia por causa da latência do controlador.
- **`playback/ReplayGain.kt`**: lê as tags nos bytes do arquivo (começo e fim), sem biblioteca.
- **Removidos**: `LumeSource`, `QueueIdentity`, `OndaBitmapLoader`, `OndaFx` (sink), `LumeOutput`, `OndaRenderersFactory`, as cinco dependências `media3-*` e `kotlinx-coroutines-guava`.

O que mudou de comportamento de propósito: o slowed/nightcore agora muda a velocidade do próprio AudioTrack e não obriga mais a baixar o áudio de alta resolução para 16 bits.

### Resultado da etapa 1

- `OndaEngine.enabled` e o campo `engine` das configurações foram removidos; sumiram os interruptores do Labs, do painel do player e de Qualidade de áudio.
- `LumeSource` não tem mais o caminho do Android (`DefaultDataSource`).
- O serviço usa só o `WavExtractor` e o novo `LumePcmRenderer`, que repassa o PCM do Lume ao `OndaFxSink`. O `MediaCodecAudioRenderer` e o `SystemAudioRenderer` foram apagados.
- `Waveforms.kt` lê as ondinhas pelo Lume (cache invalidado: VERSION 2).
- Ficam por enquanto: `MediaExtractor` só para ler metadados (`TrackInfoSheet`, `TrackFiles`); o Media3 ainda tem classes de vídeo e texto na biblioteca, mas nenhum extrator as aciona. Saem na etapa 3.
- Risco novo desta etapa: `LumePcmRenderer` foi escrito sem compilar localmente e sem testar áudio; o build só prova que compila.

## 7. Checklist de validação na A14

Do `ORIGIN.md`:

- [ ] WMA Lossless estéreo 16-bit
- [ ] Álbum FLAC contínuo
- [ ] Voltar e avançar faixa com letra aberta
- [ ] Fila (adicionar, tocar a seguir, remover, reordenar)
- [ ] Controles da tela de bloqueio
- [ ] Troca de saída (fone com e sem fio, alto-falante)
- [ ] Ajustes do Labs

Adicionais desta operação:

- [ ] Todos os formatos: MP3, AAC/M4A, FLAC, Ogg Vorbis, Opus, WAV, ALAC, APE, WMA
- [ ] Gapless entre faixas do mesmo álbum
- [ ] Foco de áudio: chamada, outro app, notificação
- [ ] Desconectar o fone pausa
- [ ] Matar o app e reabrir retoma de onde parou
- [ ] Shuffle e repetir
- [ ] Widget
- [ ] Rolagem da biblioteca continua fluida durante a reprodução
- [ ] Uso de RAM e bateria aceitáveis em 4 GB

## 8. Riscos

- Gapless e transições: o ExoPlayer faz isso hoje; reescrever é onde mais se erra.
- Sem o fallback do MediaCodec, um arquivo que o Lume não abrir simplesmente não toca.
- Sessão e notificação: erro aqui some o controle da tela de bloqueio e pode derrubar o serviço em primeiro plano.
- R8: classe ou método chamado por JNI que seja renomeado quebra o motor só no release.
- Nenhuma etapa é verificada localmente; build verde não é prova de áudio funcionando.

## 9. Referências

- Engine: `app/src/main/cpp/lume/ORIGIN.md`
- Commits do motor: `ba77246`, `7247291` (branch `codex/onda-rotas-exclusivas`)
- Release anterior: `codex/release-onda-548`
- Workflow de build desta operação: `.github/workflows/build-alisa-pelo.yml`
