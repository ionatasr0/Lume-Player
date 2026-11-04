# Audio Lab & Playlists V2 — auditoria e entrega experimental

## Auditoria antes das alterações

Base: `recovery/audiotrack-stable`, `6967bdbe473df9f24739d65cf4934b0ec833d005`.
Branch de desenvolvimento: `development/audio-lab-playlists-v2`.

- Um ExoPlayer no `PlaybackService`, MediaSession/MediaController, saída explícita
  `AudioTrackAudioOutputProvider`. FLAC Kotlin, sem AAudio/JNI/libFLAC nesta base.
- `EffectsAudioSink`: EQ/pré-amplificação → crossfeed → reverb, cópia processada
  uma vez para escritas parciais. Ao desligar ambos, descartava `spatial`
  imediatamente, interrompendo a suavização e a cauda. Ativações/zeros também
  limpavam os delays. A constante de suavização por amostra não considerava a taxa.
- Histórico Kotlin: `8062d9e`, `SpatialEffectsDsp.kt`, idêntico byte a byte à base.
  Histórico anterior: `169e53b`, `RoomEffects.java`, referência de comportamento,
  com suavização de 20 ms, reverb Schroeder e crossfeed passa-baixas. Não importar
  Java, WebView ou player antigo. O comb Java não normalizava a injeção pelo
  feedback; não copiar esse ganho acumulativo para a recuperação.
- Playlists: `UserStore` salva `id`, `name`, `tracks` em `onda_user`. Ordem é
  uma lista persistida, mas não há transação de reordenação nem editor de rascunho.
  `PlaylistDetail` usa `CollectionScreen`; criação/adição usam diálogos existentes.
- Aleatório: UI e notificação apenas alternam `shuffleModeEnabled`. O Media3
  conserva a mesma permutação. A ordem sequencial física da timeline já é separada.
- Fila: `QueueScreen` mostra somente `upcoming` e usa `animateItem()` para toda
  mudança. Trocar a atual remove linhas e dispara animação vertical de placement.
  O arrasto usa traduções próprias; animar também o placement pode duplicar movimento.

## Referência visual

O arquivo documentado no projeto é `IoJies8sQkTJMFqeyWURHY` (Page 1, `0:1`).
A entrega anterior excluiu quatro frames de playlist. Nesta operação, a primeira
consulta listou a página; a consulta seguinte foi bloqueada pelo limite do plano
Starter do Figma MCP. Referência dos frames e acesso solicitados ao proprietário.
Não apresentar uma UI inventada como implementação aprovada do Figma.
A funcionalidade de artistas do novo design está expressamente excluída.

## Preservação

Não alterar o decodificador FLAC, assinatura, applicationId, dados existentes ou
motor AudioTrack. Não reconstruir a fila ao salvar uma playlist. Não mover refs
de outras branches. Testes PCM usam captura em memória, sem exposição física.

## Implementação

### Áudio

Mantida a topologia Kotlin (quatro combs e dois all-pass por canal, crossfeed
passa-baixas atrasado). Recuperada a suavização de 20 ms da referência histórica,
calculada por taxa. Intensidade, corte, delay, pré-delay, amortecimento e feedback
mudam gradualmente; buffers de atraso têm capacidade fixa e leitura interpolada.
Desligar um efeito reduz seu alvo a zero e termina a transição antes de limpar
os estados e retornar ao bypass exato. Seek/flush, configuração e troca de fluxo
continuam limpando os estados imediatamente para impedir cauda de outra faixa.

Os combs mantêm injeção normalizada `1-feedback`. Cada all-pass com g=0,5 tem
norma L1 da resposta impulsiva igual a 2; dois em cascata têm limite 4.
O reverb usa `1/(1+3*wet)` como margem de ganho da mistura, preservando a razão
wet/dry e garantindo limite para entrada normalizada sem depender do clamp do
sink. Isso pode reduzir o volume percebido com o reverb ligado; não é promessa
de equivalência de loudness com a versão histórica. Não foi acrescentado limitador.
O EQ e sua pré-amplificação não mudaram; sua rampa é aplicada antes dos efeitos.

A cauda continua durante silêncio contido na fonte e durante o desligamento
suavizado. Não se acrescentam segundos à duração da faixa no EOS; a cauda é
encerrada na fronteira de fluxo. Extensão de cauda/gapless exigiria outra política
de timeline e não é declarada implementada nesta operação.

### Sequência de playlists

Playlist salva → menu ⋮ → Editar sequência. Rascunho com identidade por ocorrência,
arrasto pela alça, destaque da selecionada, Salvar e Cancelar. O rascunho usa estado
salvável do Compose; músicas indisponíveis permanecem como linhas identificadas.
Salvar compara a sequência original com a atual, exige a mesma multiplicidade
de IDs e grava duravelmente em IO. Adição/remoção concorrente é recusada, sem
sobrescrever a playlist. Renomeações e demais dados são preservados. Nenhum comando
de reprodução é enviado ao salvar. IDs de novas playlists são monotônicos para
não colidir quando duas listas são criadas no mesmo milissegundo.
Uma repetição de salvamento já concluído é idempotente; se outra edição mudar
a sequência depois disso, o rascunho antigo continua sendo recusado.

O editor compõe os tokens e componentes atuais do Novo Onda. Não é apresentado
como reprodução dos frames de Playlists V2, cuja leitura está bloqueada. As telas
atuais de listagem, criação, adição e detalhe foram preservadas. Nenhuma nova
funcionalidade de artistas foi implementada.

### Aleatório e fila

O serviço observa ativação do aleatório por qualquer controlador, incluindo
notificação. Uma nova permutação preserva a atual e o prefixo de navegação;
ocorrências ainda não ouvidas vêm antes das já ouvidas fora desse prefixo.
Se há pelo menos duas não ouvidas, a sequência não repete a anterior, mesmo
quando o sorteio produz o mesmo resultado. Com zero/uma restante não é possível
garantir uma ordem diferente preservando o histórico e a atual.

Somente a ordem de shuffle do Media3 é alterada: não há setMediaItems, seek ou
prepare na reativação. Desligar restaura a sequência física da timeline. O
histórico auxiliar é de navegação da sessão, não um segundo player ou outra fila.
Não é prometida a restauração dessa permutação após encerrar o processo.

Itens recebem chaves UUID por ocorrência, inclusive músicas repetidas. A fila
mostra a ordem inteira com destaque da atual; avançar/tocar uma linha não remove
as linhas anteriores da interface. Não há auto-scroll por troca de música.
Placement automático foi removido; o movimento manual usa coordenadas absolutas
para que a confirmação não aplique a translação duas vezes. A posição de rolagem
fica no OndaApp e sobrevive ao fechamento da fila. O arrasto só permite alterar
as próximas músicas; a lista preserva a identificação de cada ocorrência.

## Testes e pendências

Gates locais aprovados em 2026-11-04, JDK 17 / SDK 36 / Gradle 8.13:
`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`.
**117 testes, 0 falhas, 0 erros e 0 ignorados**; lint sem erros/fatais.
Build 59 / `2.0.7-audio-lab-playlists-experimental`.

Cobertura inclui PCM FLAC16/
44,1 e FLAC24/48, efeitos isolados/combinados, limites antes do clamp, precisão
da intensidade, transições, cauda e bypass, seek/troca de fluxo, serviço sem
Activity, persistência e cancelamento, listas legadas e conflitos, alternâncias
de shuffle, highlight sem translação e gestos reais de Compose.
Inclui 30 reativações no ExoPlayer, 100 permutações da política de histórico,
scroll/reabertura da fila, encaixe do arrasto sem movimento duplo, callbacks
atualizados e arrasto na borda de uma lista longa com a ocorrência mantida ativa.

Sem Android físico disponível. Não certificar ausência audível de estalos,
latência, comportamento OEM em segundo plano ou equivalência sonora sem escuta
e captura física. Começar os testes em aparelho com volume reduzido, sem fones,
um sinal conhecido de baixo nível e sem exposição a picos.

**Bloqueio externo:** integração visual Playlists V2 depende dos frames aprovados
e do acesso Figma. O MCP informou: “You've reached the Figma MCP tool call limit
on the Starter plan.” Não há afirmação de conformidade visual com esses frames.
