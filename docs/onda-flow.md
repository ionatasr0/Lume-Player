# Onda Flow — fila inteligente híbrida

## Arquitetura encontrada (auditoria, nov/2026)

- **Fila real:** a timeline do Media3 dentro de `PlaybackService`. Um único `ExoPlayer` toca
  `content://` (motor local, FLAC do Onda via `OndaRenderersFactory`) e `onda-online://`
  (stream resolvido na hora por `OnlineDataSources`). Não há segunda fila em lugar nenhum.
- **Identidade:** `QueueIdentity` dá a cada ocorrência uma chave própria (`onda.queueOccurrence`);
  `mediaId` é número (MediaStore) ou `yt:<videoId>` (online). Compose usa a chave, nunca o índice.
- **Aleatório:** `FreshShuffleController` reembaralha só o que ainda não tocou; a ordem manual
  fica na timeline. `QueueOrder` calcula a ordem pedida depois de inserções e arrastes.
- **Estado para a interface:** `Playback.now` (`NowPlaying` com `queue`, `upcoming`, `playOrder`)
  é derivado do `MediaController` a cada evento.
- **Persistência:** `ResumeStore` (fila, índice, posição, aleatório, origem), `UserStore`
  (favoritas, recentes, playlists locais), `OnlineStore` (favoritas, histórico e "continuar"
  online), `OnlineHomeFeed` (cache da Home). `FlowStore` entra agora para o Flow.
- **Testes:** JUnit + Robolectric com `ExoPlayer` real (`FreshShufflePlayerTest`), Compose
  (`CatalogScreenTest`), e testes ao vivo opcionais (`ONDA_CATALOG_LIVE=1`).

## Como o Flow se encaixa

O Flow **não cria outra fila**: marca itens da própria timeline com `onda.flow.auto`
(`FlowQueueTag`). Tudo sem a marca é **fila manual** e tem prioridade absoluta.

| Peça | Responsabilidade |
|---|---|
| `FlowModels` | `FlowTrack` (local ou online), `FlowCandidate`, `FlowWeights`, `FlowSettings`, `FlowQueueTag`, normalização de texto |
| `FlowStore` | Configurações (ligado, janela 5–10, locais, pesos) e **perfil local** (afinidade por artista/faixa, puladas, recentes). Eventos: iniciou, concluiu, pulou, favoritou, desfavoritou, adicionou à mão, repetiu. Buffering e erro de rede não geram evento |
| `FlowCandidateProvider` | Candidatos de fontes confiáveis: relacionadas do catálogo (`RelatedSongs`, endpoint `next`), músicas do artista, biblioteca local (mesmo artista/álbum/pasta), favoritas, histórico, cache da Home. Fonte que falha é ignorada |
| `FlowRecommendationEngine` | Dedupe (id, gravação equivalente, já na fila), pontuação com pesos redistribuídos quando um sinal não existe, normalização, penalidades (tocada há pouco, pulada, artista repetido) e escolha gulosa com diversidade. Determinístico por semente |
| `FlowQueueCoordinator` | Vive no serviço. "Tocar a seguir" → logo após a atual; "adicionar à fila" → depois da última manual, antes das recomendações. Janela pequena preparada quando a fila manual está acabando; repetição explícita desliga a continuidade; voltar usa a timeline. Desligar remove só as recomendações pendentes |
| `OndaFlow` | Ponto de acesso da interface: estado observável, ligar/desligar, atualizar, remover/manter sugestão |

Sinais usados: só os que existem — ordem das relacionadas, mesmo artista/álbum, favoritas,
afinidade do perfil, recência, puladas. Nada de BPM, tom ou gênero inferidos.

## Persistência

`ResumeStore` guarda, além dos ids, as posições dos itens automáticos (`auto`), então a fila
volta com manual e automático separados ao reabrir. URLs de stream nunca são guardadas.

## Verificação

```sh
./gradlew --no-daemon :app:testDebugUnitTest --tests 'com.interbus.ondaplayer.flow.*' --tests '*RelatedParserTest'
```

Os testes do coordenador rodam sobre um `ExoPlayer` real (Robolectric) com fontes controladas:
prioridade manual, continuidade, liga/desliga, repetição, voltar, falha de rede, sem candidatos,
dedupe, semente local, aleatório, remover/manter sugestão, aprendizado e persistência.
Reprodução audível continua exigindo aparelho.
