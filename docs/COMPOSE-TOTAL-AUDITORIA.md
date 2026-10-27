# Compose Total — auditoria e checkpoint de integração

Data: 27/10/2026. Este documento não declara as cinco etapas concluídas.

## Git e proveniência

- Checkout anterior: `labs/compose-player-stage1`, HEAD `22bc9ccdfb243120c2fafd548c001c2d468cb683`, sem alterações pendentes.
- O `origin` daquele checkout apontava para outro checkout local. Por isso a conferência remota foi feita diretamente em `https://github.com/ionatasr0/Onda-Player.git`, e as branches foram obtidas em `refs/remotes/github/*`.
- Branch remota com commits mais recentes: `labs/player-1.0`, HEAD `9ea070f190d5da143033e4c92c47d0a6473562e6`. Ela não contém a Home V2 nem a integração Compose recente. `v2/etapa-8-menus` continua em `6d392086d07bff8faeed40632c492ff92a945b26`.
- Criado worktree separado `Onda-Compose-Total`, branch `labs/compose-total`, a partir de `9ea070f`. Merge da branch Compose anterior sem conflitos: `22304c11aae535a3f933d5c8e1fc3f3b6e768685`. Os históricos foram preservados; nenhuma branch anterior ou principal foi reescrita.
- A versão Android continua 1.0.3/build 42. O número da versão não identifica sozinho a implementação mais recente.

Os oito commits novos sobre `d341360` são `85d714f`, `1f549ba`, `de8f48f`, `279314c`, `05de2bc`, `207da53`, `e489c69` e `9ea070f`. Convertem `NativeMediaRange`, `MusicStorage`, `AudioFileProbe` e `FloatPcmCheck` para Kotlin e removem os respectivos arquivos Java. Foram incorporados integralmente. Todos registram Jonatas R. como autor; não há trailer, mensagem ou identidade que permita atribuí-los ao Grok. A busca textual por Grok no histórico obtido não encontrou identificação. Isso não prova qual ferramenta foi usada.

PRs relacionados examinados: #33 (biblioteca Compose/refinamento do player, branch divergente e experimental), #32 (catálogo incremental) e #31 (Explorer/letras). O conteúdo dessas propostas não foi aplicado indiscriminadamente sobre a Home/Pastas V2 atual. Os commits recentes K1 estão na branch acima, sem PR correspondente identificado entre os resultados recentes consultados.

## Arquitetura encontrada

| Área | Implementação e dependências atuais |
| --- | --- |
| Áudio | `PlaybackService.java` possui a única sessão; `OndaAudioController.kt` possui o ExoPlayer. Comandos internos usam `PlaybackIntents`. Não foram modificados. |
| Estado | `PlaybackService.snapshot` e `queueSnapshot` são projeções reais do serviço; posição e duração em segundos. `NativeSessionStore` mantém o bookmark pausado, com tempos em milissegundos. |
| Player Compose | `OndaPlayerActivity.kt`, `ExpandedPlayerScreen.kt`, `PlayerArtworkPalette.kt`. Página principal sem rolagem. Ativo automaticamente na build Android de desenvolvimento, sem seletor de ativação. |
| Player antigo | DOM de `index.html`, `setExpanded` em `app.js`, `player-beta`, `player-pages`, `player-motion`, estilos Android. O fallback musical e o desvio do vinil foram retirados neste checkpoint. Rotas auxiliares de fila/ferramentas ainda dependem da web. O player web continua no projeto para o shell dessas rotas e para o navegador sem capacidade Android; não é fallback de áudio desta build. |
| Letras | `NativeLyrics`/`LyricsRepository` e `PlayerLyrics` fornecem leitura e parsing reais. O Compose anterior abre uma cobertura da tela inteira; não corresponde à nova exigência de letras no espaço da capa. A precedência de texto salvo, sincronizado e estático também precisa de revisão funcional. |
| Menu | Diálogo Compose anterior simplificado, sem todos os ícones/subtítulos/ferramentas do menu web. Várias ações encerram a Activity e retornam a `__ondaNativePlayerAction` em JavaScript. |
| Fila | Fila real do serviço, com apresentação V2 web aprovada. O controlador Media3 restringe alterações arbitrárias de itens por controladores externos; comandos de aplicação precisam reutilizar o protocolo interno, sem criar outra fila. |
| Miniplayer | `miniplayer.js/.css`, `app.js`, `android-media.js`. O estado nativo já retorna à web. Ainda não existe o miniplayer Compose integrado à shell desta base. |
| Capas | `AudioArt`/registro de arquivos nativos, cache e decodificação I/O. A implementação anterior procurava capa pelo ID do snapshot, mesmo quando ele estava vazio e havia apenas um bookmark. |
| Ferramentas | `NativeTrimmer`, APIs de compartilhamento e equalizador já oferecem partes nativas. Seleção, apresentação e coordenação de várias ações ainda estão em `android-player-tools.js`, `app.js` e outros módulos. |
| Playlists | `app.js` abre IndexedDB `onda-music` versão 2, stores `tracks` e `playlists`; criação e adição usam transações web. Não há repositório Kotlin equivalente de playlists nesta base. |

O desaparecimento de título/capa pode ser reproduzido por inspeção do caminho de abertura sem serviço ativo: snapshot `{}`, metadados lidos do bookmark, mas ID continua vazio e duração continua zero. O caminho antigo também podia usar metadados de um bookmark cujo ID não correspondia à faixa ativa ausente da fila. Isso explica casos possíveis, não comprova a causa de todos os relatos físicos.

## Correções independentes deste checkpoint

1. Preservar as quatro migrações K1 e corrigir os testes que ainda buscavam arquivos Java removidos. O teste funcional de `AudioFileProbe`, inclusive fixture FLAC real, foi transferido para JUnit/Gradle; o npm verifica a ligação desse teste. `MusicStorage` passa a ser inspecionado no caminho Kotlin.
2. `PlayerPresentation.kt` resolve identidade, metadados, fila e duração sem alterar o serviço. Um bookmark só produz apresentação pausada quando não existe ID ativo; nunca pode emprestar título a outro ID ativo. Duração de metadados reais supre o zero de preparação quando disponível.
3. `OndaPlayerActivity` lê o bookmark uma vez em `Dispatchers.IO`, em vez de voltar a ler preferências a cada mudança de composição quando a faixa não está na fila. Identidade/fila são resolvidas apenas quando ID, fila ou bookmark mudam; posição continua vindo do snapshot do serviço.
4. Três casos JUnit novos cobrem sessão sem serviço, troca para outro ID sem metadados e duração de preparação, incluindo não mutação dos dados de entrada.

5. O adaptador do player agora usa a capacidade nativa automaticamente, ignorando a preferência antiga e sem criar uma chave de ativação. Abertura rejeitada, exceção de lançamento e callback de falha mostram aviso e não abrem o player musical web. O modo vinil não desvia mais para a interface musical antiga; sua apresentação em Compose ainda está pendente. O miniplayer e as rotas auxiliares não são apresentados como migrados.

Nenhum ajuste visual do player, motor de áudio, DSP, Audio Lab, Fade, banco ou conteúdo de playlists foi alterado neste checkpoint.

## Gates antes da substituição definitiva

**Referências visuais:** o repositório contém HTML/CSS e testes da UI web, mas não foram encontradas as imagens aprovadas de letras e Mais opções. As imagens mais recentes fornecidas pelo usuário mostram defeitos, não o alvo aprovado. É necessário receber as duas referências para verificar altura, organização e proporções exigidas sem inventar layout. Não foi criada uma nova aparência com base nas telas defeituosas.

**Persistência de playlists:** ler/escrever o IndexedDB atual por uma bridge com JavaScript mantém o armazenamento, porém não satisfaz “zero dependência JavaScript”. Transferir a autoridade dos dados para Kotlin exige uma migração de persistência e integração com a biblioteca web, contrariando o banco e o sistema de playlists protegidos se feito sem escopo adicional. Não editar os arquivos internos do Chromium nem criar uma segunda base paralela de playlists. Proposta para revisão: repositório nativo único com importação transacional e idempotente dos registros existentes, preservação de IDs/capas/ordem e adaptador da biblioteca web para a mesma autoridade. Isso requer autorização explícita para ampliar o escopo protegido e roteiro de recuperação; não foi implementado neste checkpoint.

O seletor e o fallback musical do player expandido foram removidos. A entrega definitiva ainda exige a substituição real de letras, ferramentas, fila e miniplayer, todos ativos automaticamente. Este checkpoint não é anunciado como Compose Total pronto e não torna o código antigo uma alternativa aprovada para a entrega final. Não foram iniciados Onda Smooth nem migrações adicionais da Home/Pastas.

## Validação

- `npm test`: 324 aprovados, zero falhas. Na primeira execução após o merge, havia duas falhas por referências aos arquivos Java removidos; corrigidas sem reverter K1.
- `npm run test:integration`: integração JSDOM do aplicativo real aprovada, com bridge simulada.
- `node tests/integration/alpha9.mjs --native --compose-player`: abertura automática, ausência de seletor, nenhuma alteração de transporte ao abrir e nenhum fallback musical em callback de falha, retorno false ou exceção de lançamento; aprovado em JSDOM.
- Gradle `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug`: sucesso. 247 testes nativos, zero falhas; inclui os três casos novos de apresentação e o teste de fixture FLAC transferido do javac.
- Lint: zero erros, 79 avisos e 1 hint. Não foi feita limpeza de avisos fora do escopo.
- A preparação inicial precisou restaurar Gradle/dependências e acesso de rede dos testes Robolectric. Um teste novo inicialmente herdou SDK 36, que exige Java 21 no Robolectric; fixado em SDK 28 como os demais testes de modelos, mantendo Java 17 do projeto. A execução seguinte passou.
- `tests/flac-native/run.py`: todas as verificações de amostras FLAC/MP3 e caminhos de processamento passaram usando as classes reais compiladas. Não equivale a reprodução física.
- Chromium local não executado: download do navegador recusado por política de domínio da rede. O teste `compose-player-browser.cjs` foi atualizado e adicionado à CI; não é contado como aprovado localmente.
- APK de checkpoint: assinatura v2 e alinhamento de 4 bytes verificados. O empacotamento foi repetido após retirar o seletor/fallback para incluir os assets atuais; não é um APK das cinco etapas concluídas.

Sem teste físico, sem benchmark de abertura/FPS e sem alegação de ganho de desempenho. Letras, Mais opções, ferramentas sem JS, fila Compose, miniplayer Compose, vinil nativo e fidelidade visual integral continuam pendentes. Onda Smooth não iniciado.


## Arquivos e artefato deste checkpoint

- `app/src/main/kotlin/com/interbus/ondaplayer/OndaPlayerActivity.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/PlayerPresentation.kt`
- `app/src/test/kotlin/com/interbus/ondaplayer/PlayerPresentationTest.kt`
- `app/src/test/java/com/interbus/ondaplayer/AudioFileProbeTest.java` (movido de `tests/java/AudioFileProbeTest.java`)
- `app/src/main/assets/www/android-compose-player.js`
- `app/src/main/assets/www/app.js`
- `tests/alpha10.test.js`, `tests/music-discovery-native.test.js`, `tests/compose-player.test.js`
- `tests/integration/alpha9.mjs`, `tests/integration/compose-player-browser.cjs`
- `.github/workflows/build-apk.yml`
- Este relatório.

APK: `Onda-Player-Compose-Integracao-Checkpoint.apk`.
SHA-256: `3d6548dec272c35ed1e51badd70b480a1999061164a8a764c5ae63b988202f21`.

Commits próprios: integração `22304c1`, compatibilidade dos testes K1 `64b36b7`, identidade da sessão `a68d146`, entrada automática e retirada de fallback `dcb965e`. O commit do relatório é posterior a eles. A branch é publicada como checkpoint, sem merge na principal. A execução remota de CI deve ser conferida separadamente; os resultados acima são locais.
