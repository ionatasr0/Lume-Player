# De onde vem o motor

Copiado do Lume em Kotlin, commit `d3ccef9` de `ionatasr0/Lume-Player`, hoje na branch `arquivo/lume-kotlin`.

A saída de áudio (AAudio) veio depois, da branch `claude/cool-goldberg-0tfygc` do Lume, commit `7d6cf6f`, que não entrou na `main` em Kotlin: veja [SAIDA-AAUDIO.md](SAIDA-AAUDIO.md).

| Aqui (`android_overlay/`) | No Lume (`app/src/main/`) |
|---|---|
| `cpp/lume/` | igual, sem mudanças |
| `kotlin/com/interbus/ondaplayer/engine/` | igual à branch do AAudio, mais a contagem de falhas de som |
| `kotlin/com/interbus/ondaplayer/playback/` | veja abaixo |
| `kotlin/com/interbus/ondaplayer/data/` | igual, só os arquivos que o motor e a biblioteca usam |
| `kotlin/com/interbus/ondaplayer/lyrics/` | igual, sem mudanças |
| `assets/fones.bin` | igual: medições de fones do projeto AutoEq (licença MIT, no texto ao lado) |
| `res/drawable/ntf_*.xml` | igual |

O pacote `com.interbus.ondaplayer.engine` não pode mudar de nome: o C++ procura os métodos por ele.

## O que mudou na cópia

- `engine/PcmOut.kt`, `AAudioSink.kt`, `TrackSink.kt` e `cpp/lume/output/`: `underruns()`, a contagem de falhas de som, e `api`, a saída que abriu, para o Diagnóstico.
- `playback/OndaPlayer.kt`
  - `lastError`, `underruns` e `waitingFocus`, só para leitura.
  - Pausar durante uma ligação desiste de voltar sozinho e solta o foco de áudio.
- `playback/PlaybackService.kt`
  - A capa vem de `ArtSource` (a mesma busca do `ArtCache`, sem Compose).
  - Sem widgets e sem estatísticas de escuta.
  - Durante uma ligação o serviço continua em primeiro plano, para o Android 12+ não barrar a volta da música.
  - Ícone da notificação do Lume Mini.
- `playback/Playback.kt`: sem os três imports do Compose. `playback/Estado.kt` (novo) guarda os valores no lugar dele.

Para conferir: `diff -r` entre as pastas acima e as do Lume no commit indicado.

Álbuns, artistas e pastas também são agrupados pelo `data/Library.kt` do Lume; `Shelves.kt` só entrega o resultado para a tela.
