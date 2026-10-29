# Onda FLAC Engine — serviço 1: identificação e pré-validação

Branch: `labs/audiotrack-engine`.

Estado atual: [etapa 3 — AudioTrack Renderer integrado à Labs](ONDA-AUDIOTRACK-RENDERER.md). Este arquivo registra o escopo histórico da sua etapa.

Este documento registra o escopo da etapa 1. A implementação atual já inclui a [etapa 2 — libFLAC/JNI e saída PCM](ONDA-FLAC-JNI.md); as afirmações abaixo sobre decoder indisponível descrevem a entrega anterior.

Esta entrega identifica FLAC nativo pelo conteúdo, lê STREAMINFO e confere a estrutura externa dos metadados e o marcador inicial de frame. **Não decodifica amostras, não gera PCM, não carrega JNI/libFLAC e não abre AudioTrack.** Um resultado `Identified` não significa que todo o áudio está íntegro ou que já pode ser reproduzido por este motor.

## Isolamento da Standard

Os três componentes ficam exclusivamente em `app/src/labs/java/com/interbus/ondaplayer/`. O source set `standard` não os inclui. Não há alteração no PlaybackService, no Media3, nas configurações, no catálogo ou no roteamento de reprodução. O ID da Labs continua `com.interbus.ondaplayer.labs`, separado do `com.interbus.ondaplayer` da Standard.

A branch já possuía `LabsDirectAudioTrack`, um protótipo independente baseado em MediaCodec. Ele permanece sem alterações e **não é chamado pelo OndaFlacEngine**. Não constitui a implementação futura libFLAC → PCM → AudioTrack. Esta entrega não adiciona controle de reprodução ou seletor de decodificador à interface.

## Componentes

- `OndaFlacStreamInfo`: parser Kotlin sem dependências Android. Recebe um InputStream do chamador, confere todos os envelopes dos blocos até o último e o deixa no primeiro frame. Não fecha esse stream.
- `OndaFlacEngine.inspect`: entrada para a futura integração JNI. Recebe uma função que abre um stream novo, fecha-o em todos os resultados e retorna `Identified(info)` ou `Rejected(code, message)`. Depois dos metadados, confere dois bytes do marcador inicial de frame.
- `OndaFlacSource.inspect`: adaptador para ContentResolver e URI local `content://` ou `file://`, incluindo arquivos SAF e MediaStore já autorizados. Não pede nem persiste permissões. Executar em worker de IO, nunca na thread de interface.

Exemplo de integração Kotlin dentro da variante Labs:

```kotlin
// Dentro de um worker de IO; não inicia nem altera a reprodução atual.
val result = OndaFlacSource.inspect(context.contentResolver, selectedUri)
when (result) {
    is OndaFlacEngine.Result.Identified -> {
        val metadata = result.info
        // Taxa, canais, profundidade, duração conhecida e offset para o próximo serviço.
        // targetsPlannedBitDepth apenas indica 16/24 bits; não promete suporte atual.
    }
    is OndaFlacEngine.Result.Rejected -> {
        // Exibir/traduzir result.code conforme a interface que vier a integrar o motor.
    }
}
```

`DECODER_AVAILABLE` e `AUDIO_OUTPUT_AVAILABLE` são ambos `false`. Não existe método de play/decode nesta entrega.

## O que é conferido

Regras baseadas na [RFC 9639, seções 8 e 9](https://www.rfc-editor.org/rfc/rfc9639.html):

- Assinatura nativa `fLaC`; extensão e MIME não decidem o resultado. Ogg FLAC e wrappers ID3 não são aceitos nesta etapa.
- STREAMINFO obrigatório primeiro, único e com exatamente 34 bytes.
- Taxa de áudio entre 1 e 1.048.575 Hz, 1–8 canais, 4–32 bits, blocos entre 16 e 65.535 amostras com mínimo ≤ máximo. Taxa zero é recusada porque o motor é para áudio.
- Tamanhos mínimo/máximo de frame coerentes quando ambos são conhecidos.
- Cabeçalhos e payloads completos até o bloco marcado como último; tipo 127 proibido. Tipos reservados são ignorados pelo comprimento, sem interpretação.
- Marcador inicial de frame `FF F8` ou `FF F9`; ausência de áudio após os metadados é reportada separadamente.

A leitura usa buffer de 4 KiB para pular metadados, sem alocar capas pelo tamanho declarado. Limites próprios desta etapa: 64 MiB de metadados incluindo cabeçalhos e até 4.096 blocos. Excedê-los retorna `METADATA_LIMIT_EXCEEDED`; isso não equivale a afirmar que o arquivo viola o formato FLAC.

São extraídos taxa, canais, bits, total de amostras, limites de blocos/frames, MD5 declarado, quantidade de blocos e offset do primeiro frame. Total de amostras zero significa **duração desconhecida**, exposta em `hasKnownDuration`; `durationMs` mantém zero por compatibilidade. MD5 é apenas lido.

## Limites da validação

Não há interpretação interna de Vorbis comments, imagens, seek tables ou cuesheets. Não há verificação de CRC de frames, MD5 do PCM, frames seguintes, quantidade real de amostras nem integridade completa. Um arquivo com prefixo correto e áudio corrompido adiante pode passar nesta etapa. Um arquivo identificado com 32 bits continua identificado, mas `targetsPlannedBitDepth` será falso: o próximo serviço foi planejado para 16/24 bits.

A inspeção não modifica arquivos nem copia o conteúdo para armazenamento do app. Erros de permissão e IO têm códigos próprios. Interrupção/InterruptedIOException é propagada para o chamador e os recursos são fechados. Leitura bloqueada por um provedor SAF ainda depende de esse provedor responder; o chamador deve gerenciar o cancelamento da tarefa.

## Verificação

Testes em `app/src/testLabs/java/com/interbus/ondaplayer/`:

- STREAMINFO 16/44,1 e 24/96, limites do formato, duração desconhecida e precisão em milissegundos.
- Todos os truncamentos do STREAMINFO, posição/duplicação, campos inválidos, tipo proibido, truncamento após STREAMINFO, metadados grandes e excesso de blocos.
- Leitura parcial/retorno zero, interrupção, fechamento de streams, IO/permissão, marcador de frame ausente/inválido e capacidades desabilitadas.
- Arquivos FLAC reais do repositório em 16/44,1, 24/48 e 24/96; rejeição de MP3 e AAC pelo conteúdo.

Executar no projeto completo:

```sh
./gradlew :app:testLabsDebugUnitTest --tests '*OndaFlac*'
./gradlew :app:assembleLabsDebug :app:assembleStandardDebug
```

Verificação desta entrega: compilação Kotlin 2.2.21/JVM 8 dos três componentes, incluindo o adaptador contra a API Android; 26 testes JUnit aprovados, incluindo as cinco fixtures reais. Essa verificação não substitui a compilação completa Gradle ou testes em aparelho.

## Próximos serviços

1. Integrar a libFLAC por JNI/C++, com callbacks de leitura e erros, propriedade de descritores, cancelamento e saída PCM inteira de 16/24 bits. Reabrir a fonte a partir do início para o decoder; o stream de inspeção já estará fechado. O offset é informativo e não um descritor ainda válido. Verificar amostras e CRC/MD5 nesta etapa, sem confiar apenas no STREAMINFO.
2. Conectar os buffers PCM ao AudioTrack com formato e profundidade explícitos, gestão de estado, seek, pausa e liberação. Depois integrar com o serviço/fila, garantindo um único motor ativo.

