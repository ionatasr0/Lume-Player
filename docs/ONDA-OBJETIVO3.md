# Objetivo 3: normalização sem perda, alta resolução automática e gerenciador de arquivos

Branch: `labs/onda-objetivo3`. Base: `labs/flac-independent-playback` (78254b7, do ChatGPT).

## 1. Normalização de volume que só mexe no volume

**Antes:** a normalização media o RMS ao vivo e multiplicava as amostras no processador do Onda. Isso exigia o caminho PCM 16 bits, então com ela ligada não havia 24 bits.

**Agora:** cada música recebe um ganho fixo, aplicado em `player.setVolume`.

- É o mesmo lugar do botão de volume: o Android aplica o ganho em ponto flutuante e o Onda não recalcula nenhuma amostra.
- **Só reduz** o volume (de 0 a −20 dB), com alvo de **−16 LUFS**. Músicas mais baixas que o alvo ficam como estão, porque aumentar exigiria processar o áudio.
- **De onde vem o ganho:**
  1. `REPLAYGAIN_TRACK_GAIN` do arquivo, se existir (referência de −18 LUFS);
  2. se não existir, a loudness integrada (BS.1770-4 / EBU R128), medida em segundo plano por `LoudnessMeter`.
- **Como a medição funciona:**
  - decodifica com o MediaCodec do aparelho, até 10 minutos de áudio por música;
  - guarda o resultado por arquivo (tamanho e data): se o arquivo mudar, mede de novo;
  - as próximas duas músicas da fila já são medidas antes de tocar.
- **Música ainda não medida:** começa com a mediana dos ganhos já conhecidos da biblioteca e passa ao valor exato numa rampa curta, sem degrau.
- **Ligada ou desligada, a qualidade é a mesma.** Ela não bloqueia mais a alta resolução.
- **Conferência:** o medidor foi comparado ao `ebur128` do ffmpeg. Seno estéreo e mono, ruído rosa, ruído marrom com silêncio, e os FLAC de 24 bits/96 kHz e o MP3 dos fixtures ficaram a no máximo 0,13 LU de diferença.

## 2. Alta resolução sem chave e em qualquer aparelho

- A chave "Saída em alta resolução" saiu. O caminho fiel é o padrão.
- Só usam o caminho processado (PCM 16 bits) as funções que recalculam amostras, e o diagnóstico mostra qual delas está ligada:
  - Audio Lab;
  - Forçar volume acima de 100%;
  - velocidade diferente de 1×.
- **Decodificador:** no FLAC, o Onda tenta primeiro o decodificador do próprio Android (`c2.android.*`, `OMX.google.*`). Os do fabricante ficam como reserva, com fallback ligado.
- **Decodificador que mente:** se um decodificador entregar 16 bits dizendo ser float, o `FloatPcmCheck` percebe pelas amostras antes de escrever o primeiro buffer.
  - O nome dele fica salvo, e nas próximas aberturas ele já recebe pedido de PCM 16 bits.
  - Isso substitui a regra fixa só para o Galaxy M34 e vale para qualquer marca.
  - As próximas músicas continuam no caminho fiel.

## 3. Gerenciador de arquivos (tela Compose)

No menu da faixa, **Editar arquivo** abre a tela nativa "Arquivo da música":

- **Informações:** título, artista, álbum, artista do álbum, faixa, ano e gênero.
  - Em FLAC (Vorbis comment) e MP3 (ID3v2.3/2.4 e ID3v1), são gravadas dentro do arquivo.
  - O áudio não é reescrito, e capa, letra, ReplayGain e outras etiquetas são copiadas byte a byte.
  - Depois de gravar, o Onda lê o arquivo de novo e confere.
  - Em outros formatos, as mudanças ficam só na biblioteca, e a tela diz isso.
- **Nome do arquivo:** renomeia mantendo a extensão.
- **Excluir:**
  - no Android 11 ou mais novo, vai para a lixeira do sistema e dá para recuperar por cerca de 30 dias;
  - sem lixeira, a tela avisa que a exclusão é definitiva;
  - numa cópia guardada pelo Onda, só a cópia sai.
- **Autorização, pelo jeito de cada Android:**
  - pedido do sistema (`createWriteRequest` e `createTrashRequest`) no Android 11 ou mais novo;
  - `RecoverableSecurityException` no Android 10;
  - permissão de armazenamento no Android 8 e 9.
- **Arquivo reescrito** (quando a etiqueta não cabe no espaço reservado):
  - o arquivo novo é montado num temporário e conferido;
  - antes de gravar por cima, o Onda guarda uma cópia de segurança do original;
  - se a gravação falhar, o original é restaurado.
- **Depois de mudar:**
  - tamanho, data, hash e nome são atualizados no registro da biblioteca, para a música continuar acessível;
  - a música que está tocando pausa e reabre no mesmo ponto;
  - a WebView recebe o resultado por `window.__ondaFileManager` e salva no IndexedDB.
- **APK antigo ou navegador:** o mesmo item abre o editor da biblioteca de antes.
- **Permissões:** os seletores de pasta continuam pedindo só leitura. A escrita é pedida ao Android na hora, para aquele arquivo.

## Compose e Kotlin

- **Tela nova em Compose:** `OndaMusicFileActivity` com `MusicFileScreen`. Usa só `foundation` e a `OndaPalette`, no padrão das telas "Seu dispositivo" e "Diagnóstico".
- **Código novo em Kotlin:**
  - `LoudnessMeter` e `NormalizationPolicy`;
  - `VolumeNormalizer` e `LoudnessScanner`;
  - `AudioTags` e `TagEditApplier`;
  - `MusicFileAccess` e `MusicFilePolicy`.

## Verificação

- **JVM local** (kotlinc 2.2.21 e JUnit):
  - `NormalizationTest`, `AudioTagsTest` (fixtures reais) e `MusicFilePolicyTest`;
  - edições conferidas com `ffprobe`: áudio idêntico pelo MD5 do ffmpeg, capa e etiquetas extras mantidas, acentos certos.
- **Gradle na CI:** os testes acima, mais `MusicFileAccessTest` (Robolectric) e os testes de compatibilidade, política e sink atualizados.
- **`npm test`:** as mesmas 11 falhas da base (todas dependem do jsdom, ausente aqui). Teste novo: `music-file.test.js`.
- **Navegador:**
  - `flac-diagnostics-browser`: sem chave; normalização ligada junto com o caminho fiel;
  - `music-file-browser`: menu, resultado, exclusão e APK antigo.

## Testar no aparelho

1. **Galaxy M34, fone com fio, FLAC 24 bits com normalização ligada:**
   - o som está limpo e na velocidade certa;
   - o diagnóstico mostra o caminho fiel e uma linha "Normalização" com o ganho no volume;
   - o decodificador deve ser `c2.android.flac.decoder`.
2. **Normalização ligada e desligada:** nos dois casos, o diagnóstico mostra o mesmo PCM entregue ao Android.
3. **Duas músicas de volumes bem diferentes em sequência:** a mais alta fica mais baixa e a troca não dá degrau.
4. **Audio Lab ligado:** o diagnóstico mostra o caminho processado com o motivo. Ao desligar, ele volta ao fiel.
5. **Editar arquivo num FLAC e num MP3:**
   - salvar e conferir em outro app de música;
   - renomear e conferir no app Arquivos;
   - excluir e conferir a lixeira no Android 11 ou mais novo;
   - repetir com a música tocando.
6. **Música de cartão SD ou de pasta escolhida no seletor:** editar funciona, ou a mensagem explica por que não dá.
