# OndaMix — leitura FLAC e exportação WAV (APK 54)

Base: `codex/fix-equalizer-controls`, commit `788532467a3caf46cf14add55c163f0c51c2f487`.

A exportação anterior entregava cada pacote de `android.media.MediaExtractor` diretamente a `FlacFrameDecoder`, presumindo um frame FLAC completo por pacote. O decoder procura uma palavra de sincronia no pacote e decodifica somente um frame. Pacotes com fronteiras diferentes podem perder frames ou produzir mensagens como “Resíduo reservado”, “Número do frame inválido” e “Canais mudaram no meio do arquivo”. A reprodução normal usa o extrator Media3 e não essa leitura da exportação.

OndaMix agora identifica FLAC pelo conteúdo e usa `Media3 FlacExtractor` para separar metadados e frames antes do mesmo decoder Kotlin. Os bytes acumulados depois de cada frame são preservados para o próximo; a memória permanece limitada. Entradas não FLAC continuam no caminho MediaExtractor/MediaCodec. Não houve alteração no motor de reprodução, no DSP nem no formato de saída WAV 16-bit. A dependência explícita de `media3-extractor` usa a mesma versão já presente no player.

A prévia corta exatamente em 20 segundos de áudio de origem, inclusive dentro do último frame. Exportações com contagem declarada de amostras incompleta falham sem deixar WAV parcial. Cancelamento e erros apagam o arquivo temporário; a origem continua aberta somente para leitura. Bit-perfect continua impedindo a criação de versões.

Testes com áudio sintético FLAC real: 16/24 bits estéreo com compressão LPC/Rice, canais correlacionados, entradas entregues em blocos de 1 a 65536 bytes, metadados com falsa sincronia, tamanho desconhecido, prévia e exportação integral mono. As amostras decodificadas são comparadas à fonte PCM; o WAV exportado é verificado amostra por amostra, incluindo cabeçalho, duração e preservação da origem. Há testes de arquivo truncado, cancelamento e retorno de formatos não FLAC ao caminho existente.

Fixtures podem ser regeneradas com `python3 tools/generate-flac-fixtures.py` (requer ffmpeg). Nenhuma música de terceiros foi incluída. Os testes automatizados não substituem a verificação no aparelho do usuário, especialmente com os arquivos que apresentaram erro.

Validação local aprovada: 67 testes sem falhas, lint sem erros, APK 54 compilado e assinatura verificada.
