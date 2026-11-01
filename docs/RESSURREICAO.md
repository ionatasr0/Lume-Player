# Ressurreição do Novo Onda — entrega experimental

Evolução posterior de interfaces e efeitos: [LABS-INTERFACES.md](LABS-INTERFACES.md).

Base exclusiva: `novo-onda`, commit `b462ff231567011fe0401000b5e3102f77e3b7c2`.
Branch de trabalho: `codex/ressurreicao-novo-onda`. PR: https://github.com/ionatasr0/Onda-Player/pull/34
Nenhum arquivo da branch `labs/audiotrack-engine` foi recuperado.

## Arquitetura auditada

- Android nativo, Kotlin 2.2.21 / Compose / AGP 8.13.0 / SDK 36, mínimo Android 8 (26).
- ExoPlayer e MediaSessionService do Media3 1.11.1; MediaController na interface.
- OndaFlacRenderer e FlacFrameDecoder em Kotlin dentro do pipeline Media3; FLAC até 24 bits, saída PCM16 ou float32; fallback do sistema em caso de erro do decodificador próprio.
- Sem JNI, libFLAC ou WebView. AudioTrack é administrado pelo DefaultAudioSink do Media3.
- A base tinha fila, retomada via MediaStore, favoritos/playlists, Labs de 10 bandas mapeadas ao equalizador Android, graves, fade, corte de silêncios e animações Compose. Não tinha modos reais de 15/31 bandas, velocidade nem exportação OndaMix.

## Alterações

| OS | Implementação |
|---|---|
| 01 | Identidade por ocorrência do timeline, chave de lista compatível com Compose, animações preservadas e rejeição de arrasto iniciado sobre outra fila. Não remove/reinsere faixas para reordenar. Aleatório preserva a ordem do Media3. |
| 02 | Comandos Aleatório e Favoritar já existentes passam a oferecer SLOT_OVERFLOW como alternativa aos slots secundários. Isso permite a conversão de layout para notificações e controladores anteriores. Estados dos ícones e favoritos continuam sincronizados pela sessão. |
| 03 | Filtros peaking RBJ reais de 10/15/31 bandas antes da saída PCM16/float, sem depender da quantidade de bandas do aparelho. Headroom baseado na resposta combinada; ganho limitado a ±12 dB. Ajustes bloqueados por padrão, arrasto após toque longo, desfazer/refazer por gesto (inclui graves), zerar, salvar/renomear/excluir presets persistentes. |
| 04 | Velocidade e tom juntos, 0,50–2,00×, via PlaybackParameters do Media3/AudioTrack. Alteração em tempo real, retorno a 1,00× e preferência persistente. |
| 05 | Menu da faixa → Criar versão no OndaMix. Edição independente de velocidade/EQ; prévia de até 20 segundos; exportação integral WAV PCM16 por SAF para novo documento. Processamento em IO, memória limitada, progresso, cancelamento e limpeza. Original aberto somente para leitura. FLAC usa o decodificador Kotlin da base; demais formatos usam MediaCodec. |

## Reprodução bit-perfect

O novo seletor suspende DSP, graves, alteração de velocidade/tom, fade e corte de silêncios, e bloqueia criação/prévia OndaMix. Preferências ficam guardadas para quando o modo for desligado. O bypass PCM tem teste de igualdade byte a byte, inclusive com escritas parciais.

Esse seletor não promete saída exclusiva nem taxa de amostragem nativa no DAC: o mixer, volume e rota do Android continuam dependentes do aparelho. A base não implementa USB exclusivo.

## Verificação automática

Workflow `Compilar APK`: `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`.
O lint bloqueia erros (`abortOnError=true`); consulte o relatório publicado. Foram corrigidos o código de erro da sessão e avisos obrigatórios de opt-in/BOM existentes na base.

Testes cobrem permutação de ocorrências duplicadas, arrastos obsoletos, slots/estado dos comandos, DSP em várias taxas e bandas, canais independentes, curva plana e atenuação, edição por gesto, cancelamento, undo/redo, persistência/renomeação/exclusão de presets, buffers somente de leitura e escritas parciais, bypass bit-perfect, limites de velocidade, duração e cabeçalho WAV e decodificação FLAC estéreo 16/24-bit. Testes com Android usam Robolectric API 28.

Os artefatos `Onda-APK` e `Onda-verificacao` ficam na execução do GitHub Actions associada ao PR. APK experimental usa a assinatura de testes já existente na base.

## Validação em aparelho ainda necessária

1. Fila: arrastar em ambas as direções, com aleatório ligado/desligado, faixas duplicadas, pausa e avanço de faixa durante o gesto. Conferir quantidade, ordem, animações e retomada.
2. Notificação: Android 8–12 e Android 13+, expandida e tela bloqueada. Confirmar anterior/play/próxima e ambos os comandos, inclusive sem música anterior/próxima. O espaço compacto depende do sistema/OEM.
3. Labs: comparar modos 10/15/31 com FLAC16, FLAC24, MP3/AAC; confirmar bloqueio, toque longo, undo/redo, zerar e presets após encerrar o processo.
4. Velocidade: alternar 0,50/0,75/1,00/1,25/2,00× durante a reprodução, seek e troca de faixa; conferir áudio contínuo e retorno a 1,00×. Confirmar suspensão e restauração das preferências no modo bit-perfect.
5. OndaMix: prévia, exportação completa, cancelamento, falta de espaço/permissão revogada e reabertura do WAV salvo. Comparar hash do original antes/depois. Selecionar diretório de música no SAF para indexação pelo sistema.

A aprovação funcional final depende desses testes. Compilação e testes de lógica não substituem a audição nem a verificação dos layouts de notificação no aparelho.

## Limites da exportação

WAV PCM16 (mesma taxa e canais da origem), até o limite RIFF de 4 GB, sem copiar capa/tags. A mudança de velocidade usa interpolação linear e altera o tom; não há promessa de time-stretch com tom preservado. OndaMix aplica EQ/graves e velocidade; fade e corte de silêncios dos Labs não entram no arquivo. A prévia toca o WAV já processado, sem reaplicar os efeitos da reprodução. Sair da tela cancela a operação; exportação não continua em segundo plano. Renomear um preset para um nome próprio já existente o substitui.
