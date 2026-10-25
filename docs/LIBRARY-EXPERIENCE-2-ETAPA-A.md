# Library Experience 2.0 — Etapa A
Auditoria e integração com Onda Explorer 3.0 · 25/10/2026

## Estado e entrega

**Etapa A concluída.** Apenas documentação e evidência de medição foram acrescentadas. As funções das Etapas B–E ainda não foram implementadas. Não foi gerado um APK novo nesta auditoria.

| Item | Referência exata |
|---|---|
| Repositório | https://github.com/ionatasr0/Onda-Player |
| Branch de origem | `feat/onda-explorer-3` |
| Base auditada | `16bdcd9aa1af1feaed1d470293be0b54a65de7d5` |
| Código funcional validado da base | `1a37d3447586c6606673e2eec9242affb22a3836` |
| Versão | Android 1.0.3, versionCode 41; shell 1.9.5 |
| Branch experimental criada | `feat/library-experience-2`, partindo exatamente da base auditada |
| CI da Etapa 3 | https://github.com/ionatasr0/Onda-Player/actions/runs/40206957984 — APK e navegador aprovados |
| Validação física | Launcher, providers reais e latência acústica no M34 continuam pendentes |

A diferença entre a base auditada e o código da CI é apenas o relatório da Etapa 3. Foram conferidas as branches remotas e as últimas execuções; não apareceu código funcional posterior. A main permanece na versão histórica 0.14.2.3 e não foi usada. Nenhum AGENTS.md versionado foi encontrado.

A conclusão automatizada da Etapa 3 permite esta auditoria sem alterar produção. Não equivale a afirmar que o usuário aprovou todos os cenários no aparelho.

## 1. Componentes auditados

Caminhos relativos à raiz. Arquivos Java abaixo ficam em `app/src/main/java/com/interbus/ondaplayer/`; Kotlin, em `app/src/main/kotlin/com/interbus/ondaplayer/`; módulos web, em `app/src/main/assets/www/`.

| Área | Componentes e pontos de evidência |
|---|---|
| Índice persistente SAF | `LibraryEngine.java`: SQLite, sync 80, scanFolder 105, hash 160, publicação 163 |
| Descoberta MediaStore e seletor | `AndroidMusicDiscovery.java`: ScanWork.accept 57, scanVolume 126, resolve 184 |
| Políticas e metadados | `MusicScanPolicy.java`, `LibraryScanPolicy.kt`, `MusicDiscoveryPlan.kt`, `QuickImport.kt`, `AudioArt.kt` |
| Permissões e referências | `NativeMusicFiles.java`, `MusicStorage.java`, bridge e onResume em `MainActivity.java` |
| Explorer e pastas salvas | `NativeExplorer.java`, `ExplorerRepository.java`, `android-explorer.js`, `android-folders.js`, `starred-folders.js` |
| Sincronização na UI | `android-library-engine.js`, `music-discovery-ui.js`, `android-welcome.js`; commitLibraryBatch e fila de mutações em `app.js` |
| Visão principal | `index.html`, `app.js`: renderCollection 390, renderTrackRows 468, renderLibrary 488, renderSavedExplorerFolders 1646 |
| Playlists | `playlists.js`, `playlist-ui.js`, stores tracks/playlists no IndexedDB onda-music v2 |
| Navegação e vídeos | `navigation.js`, `main-screens.js/css`, `videos-beta.js`, filtros e entradas de coleção em app.js/index.html |
| Proteções do Explorer 3 | `LyricsRepository.kt`, `NativeLyrics.java`, `ExternalOpen.java`, `FolderShortcuts.kt`, fila temporária e diagnósticos |
| Testes | Suíte JS, testes de biblioteca/playlist/Explorer/letras, integração JSDOM e scripts de navegador existentes |

Nesta etapa, os únicos arquivos adicionados são este relatório e `docs/performance/library-experience-2-audit-browser.json`. Nenhum código em app/, testes, configuração de build ou versão foi modificado.

## 2. Arquitetura atual e causas verificadas

Existem três caminhos de leitura que precisam de coordenação:

1. **Busca do aparelho:** AndroidMusicDiscovery enumera MediaStore por volume e também árvores autorizadas. O caminho de aceitação faz probe e SHA-256 integral do áudio antes de publicar candidatos; resolve lê metadados e registra a referência. Não é um índice incremental persistente do MediaStore.
2. **Sincronização da biblioteca:** LibraryEngine mantém `onda-library-index.db` com folders, documents e membership, voltado a SAF. Reaproveita documentos com tamanho/data/versão iguais, mas ainda enumera a árvore e calcula hash integral nos novos/alterados. O parâmetro launch faz a política considerar uma conferência em cada inicialização; isso é diferente de fazer uma varredura a cada simples visita à tela.
3. **Explorer:** NativeExplorer lista MediaStore/SAF diretamente e cria uma fila temporária por ExternalOpen. QuickImport registra referências leves quando o usuário adiciona; detalhes chegam depois. Essa via já evita importação/cópia para ouvir.

O **único ContentObserver de armazenamento encontrado** está em ExplorerRepository. Ele invalida a validade de snapshots de listagens; não dispara atualização do catálogo da biblioteca. Não foram encontradas consultas incrementais por GENERATION_ADDED/GENERATION_MODIFIED.

Outros fatos relevantes:

- `autoAddDevice` começa false quando não há preferência salva. A busca silenciosa depende de escopo device, opção ativa, permissão e intervalo de cinco minutos; ocorre ao abrir/retornar, não imediatamente a cada mudança.
- O escopo padrão nativo é folders. A busca MediaStore restringe Music/Download nesse modo e aplica exclusões de mensagens, gravações, temporários e outros diretórios. “Todo o aparelho” também mantém exclusões.
- O scanner SAF antigo de AndroidMusicDiscovery exige IDs/caminhos compatíveis com Music/Download. LibraryEngine e Explorer têm fronteiras distintas, incluindo suporte mais genérico a grants. Uma pasta explicitamente autorizada pode, portanto, receber tratamentos diferentes.
- MP3, FLAC, M4A, OGG/Vorbis, Opus e outros já são candidatos pelas políticas atuais. Uma extensão reconhecida não garante suporte a todo codec possível daquele contêiner.
- A busca silenciosa de music-discovery-ui só acrescenta faixas novas. Não é, sozinha, uma reconciliação de removidos/movidos.
- Não há cópia obrigatória de áudio nas referências modernas. Esse comportamento deve ser preservado.
- A fila serial de mutações web já coordena gravações de diferentes produtores no IndexedDB. Ela reduz corridas na UI, mas não impede consultas e hashing redundantes no nativo.
- Há mistura de identidades: IDs derivados da URI, documentos SAF, hashes SHA-256 e fingerprints quick. Sem aliases compartilhados, o mesmo original acessível por MediaStore e SAF pode não ser reconciliado por todos os caminhos.
- A coleção atual apresenta categorias; pastas salvas e playlists não formam as duas primeiras seções obrigatórias da nova visão.

Esses fatos ajudam a explicar a descoberta menos imediata. Não há medição física que permita atribuir um percentual de lentidão a cada componente.

## 3. Arquitetura compartilhada proposta

**Evoluir o índice persistente existente e pôr um coordenador Kotlin na frente das leituras automáticas.** Não criar outro banco que escaneie o mesmo armazenamento de modo independente.

Componentes propostos, ainda não implementados:

| Componente | Função |
|---|---|
| LibrarySyncCoordinator | Um agendador com debounce, cancelamento, fusão de pedidos e prioridades por origem |
| LibraryCatalogRepository | Evolução versionada do SQLite existente; catálogo, estados e aliases |
| MediaStoreCatalogSource | Consultas leves e incrementais por volume; reconciliação de exclusões |
| SafCatalogSource | Árvore autorizada, índice de diretório e reaproveitamento de metadados |
| MetadataEnricher | Tags, formato técnico e capas em fila de baixa prioridade |
| LibraryChangeJournal | Deltas persistidos e reapresentáveis à UI após interrupções |
| LibraryOverview | Apresentação das três seções, usando dados e operações já existentes |

Regras de autoridade:

- Catálogo nativo: fontes, disponibilidade, metadados originais e checkpoints.
- IndexedDB: preferências/edições do usuário, playlists e dados de apresentação, preservando os IDs existentes.
- NativeMusicFiles: projeção de referências compatível com a reprodução atual, atualizada em lote fora da main thread. Não é um segundo scanner.
- ExplorerRepository: cache descartável de listagem e registro de pastas salvas, sem assumir a identidade do catálogo.
- ExternalOpen: fontes temporárias do Explorer, sem obrigá-las a entrar na biblioteca.

A migração do SQLite deve preservar folders/documents/membership e acrescentar estado de sincronização por origem, aliases e journal de alterações. Não apagar/recriar o banco. Manter as preferências e todas as playlists anteriores.

### Contrato de atualização

Cada delta tem sequência, ID canônico, origem/identidade, revisão, disponibilidade e campos modificados. O nativo persiste catálogo e journal na mesma transação antes de avançar o checkpoint. A UI confirma a sequência somente após o commit no IndexedDB. Eventos pendentes são reaplicáveis após erro ou reinício; as operações precisam ser idempotentes.

O cursor do scanner pode avançar após persistência nativa e do journal, sem depender de a WebView estar aberta. O journal impede que uma falha de gravação web perca mudanças.

O primeiro carregamento mostra imediatamente o último snapshot válido. “Atualizando” não limpa músicas, playlists nem a fila enquanto a indexação corre.

## 4. Descoberta incremental — Etapa B

1. Depois da autorização de áudio, fazer uma indexação inicial leve, por lotes, das origens permitidas. O usuário não confirma uma importação por faixa.
2. Reaproveitar o catálogo em aberturas seguintes. Não iniciar uma busca completa só porque a tela Biblioteca foi aberta.
3. Registrar ContentObserver nos áudios/volumes relevantes. Seu callback apenas marca a origem como alterada; queries, SQL e metadados ficam em Dispatchers.IO.
4. Agrupar eventos próximos e permitir apenas uma sincronização coordenada. Se o processo estava fechado, conferir versões/gerações ao retornar, sem manter um serviço permanente de varredura.
5. Android 11/API 30+: verificar getVersion por volume antes de comparar getGeneration. Consultar GENERATION_MODIFIED/ADDED dentro de uma janela com limite superior capturado e paginação estável; persistir a revisão ao concluir. Mudança de versão exige reconstrução controlada daquela origem.
6. Gerações de linhas presentes **não bastam para descobrir exclusões**. Notificações com URI específica permitem revalidar o item; eventos genéricos exigem reconciliação leve dos IDs conhecidos. Só marcar ausente após enumeração completa e autorizada. SD desmontado, acesso revogado ou erro de query não provam exclusão.
7. Android 8–10: não presumir suporte a gerações. Usar observer, revalidação direcionada e consultas leves de IDs/tamanho/data com margem temporal; reenumeração de metadados quando necessária, sem abrir todos os áudios nem executar isso a cada visita à tela.
8. SAF: consultar somente árvores concedidas. Usar tamanho/data/identidade e cache; timestamps desconhecidos exigem revalidação. Nem todo provider envia notificações confiáveis: manter atualização explícita e reconsulta periódica das origens relevantes.
9. Não calcular SHA-256 integral no caminho de descoberta/primeiro Play. Reutilizar metadados fornecidos pelo Android e fazer enriquecimento posterior. Hash integral permanece disponível para operações que realmente exigem comprovação de identidade/integridade.
10. Usar um ID canônico para aliases MediaStore e SAF do mesmo original quando houver correspondência comprovada. Nome igual sozinho não é evidência. Não confundir fingerprint quick com hash de conteúdo.
11. Respeitar registros de “removidas da biblioteca” para não fazê-las reaparecer automaticamente. Distinguir ocultação da biblioteca de exclusão física.
12. Migração de preferências: descoberta automática deve dispensar importação, mas não inverter silenciosamente uma escolha explícita do usuário de desativar atualização ou limitar o escopo a certas pastas. O default histórico false não registra sozinho se houve escolha explícita; tratar essa ambiguidade com uma migração explicada e reversível.
13. Preservar autorização de pastas e a busca manual existente como recurso de recuperação. Não solicitar MANAGE_EXTERNAL_STORAGE.

Não aplicar IS_MUSIC=1 como filtro exclusivo sem testar arquivos legítimos mal classificados pelo Android. Rever exclusões amplas que possam ocultar músicas desejadas; uma pasta explicitamente autorizada deve ter política coerente e visível. Arquivos ainda em download (IS_PENDING) ou na lixeira não entram como disponíveis.

## 5. Nova visão da biblioteca — Etapa C

Ordem obrigatória:

1. **Pastas favoritas:** cartões com nome/ícone no estilo dos cartões de pastas do Início, temas OLED/Clássico/Claro e ações de favoritar/remover. Reutilizar os registros salvos pelo Explorer 3, sem duplicar grants ou exigir importação para abrir. Os cartões devem chamar a mesma abertura de pasta usada nos atalhos, inclusive para IDs SAF opacos; não depender de converter todo documento em caminho textual.
2. **Playlists do usuário:** cartões abaixo das pastas e ação Criar playlist. Reutilizar o store playlists, cleanPlaylist, persistência, editor, capas, reprodução e reordenação existentes.
3. **Navegação musical:** apenas Artistas, Álbuns, Favoritos e Todas as músicas, abrindo as visualizações atuais.

Separar a apresentação dos cartões de playlists do editor/controlador existente para permitir o novo resumo sem duplicar IDs DOM ou criar dois sistemas de CRUD. Não transformar “Sua Onda” nem a fila temporária em playlists automáticas substitutas.

O código atual já permite criar/renomear, adicionar/remover e mover faixas para cima/baixo, reproduzir e excluir playlist mediante diálogo. A tarefa é integrar essa funcionalidade à nova hierarquia.

A restauração atual chama cleanPlaylist com IDs dos registros carregados. Nas novas migrações, referências temporariamente indisponíveis ou órfãs não devem ser descartadas como se o usuário tivesse editado a playlist. Preservar ordem, capas, IDs, favoritos e edições de tags.

### Retirada de Vídeos

Remover a entrada de coleção e desativar rotas/botões antigos da biblioteca que ativam filter=videos ou carregam o navegador de vídeos. Normalizar pedidos antigos para a visão musical adequada; testar favoritos, pesquisa e playlists para impedir mistura de kind=video.

Não apagar registros/arquivos de vídeo, não excluir mídias do MediaStore e não iniciar um player novo. Não é necessário desmontar a reprodução externa “Abrir com” para retirar uma entrada visual da biblioteca. Auditar separadamente qualquer ponto ainda alcançável pela biblioteca, sem quebrar áudio ou notificação.

## 6. Onda Smooth — Etapa D

Já existe renderização progressiva de músicas: 80 linhas iniciais ou o necessário para cobrir tela/rolagem, lotes de 120 e IntersectionObserver. Porém a chamada de renderTrackRows ainda troca o HTML do prefixo, e várias grades/listas usam innerHTML. As pastas e a fila receberam reutilização de nós nas etapas anteriores; não partir de uma hipótese de que tudo ainda é renderizado de uma vez.

Prioridades condicionadas a traces:

- Invalidar modelos por revisão de catálogo, tags e preferências; evitar agrupamentos e contagens redundantes.
- Atualizar nós pelo ID estável, preservar foco e a âncora de rolagem (ID + deslocamento), inclusive quando chegam músicas antes do item visível.
- Não reconstruir os cartões de pastas/playlists a cada amostra de posição do player.
- Carregar capas assincronamente, com placeholders estáveis e cache vinculado à versão da fonte. O cache atual de AudioArt usa URI/tamanho da imagem; planejar invalidação após edição/movimentação.
- Fazer coalescência visual e limitar trabalho por frame. Crescimento por rolagem não é virtualização completa; medir memória/DOM antes de adotar janela virtual.
- Animar transform/opacity e respeitar redução de movimento. Não levar o líquido animado dos cartões Labs para dezenas de cartões de biblioteca.
- Manter miniplayer e gestos independentes da indexação.

### Medição disponível nesta auditoria

Execução do script existente `tests/integration/interface-fluidity-browser.cjs`, no SHA auditado, Chromium 153.0.8010.0, viewport 390×844, 2.000 faixas e fila de 1.000 itens:

| Operação | Resultado local |
|---|---:|
| Navegar para Biblioteca (mediana de 7 ciclos) | 12,4 ms |
| Navegar para Pesquisar (mediana de 7 ciclos) | 13,7 ms |
| Atualizar consulta de pesquisa (mediana de 7 ciclos) | 13,7 ms |
| Atualização de estado com fila visível | 0,8 ms de mediana |
| Nós da fila e foco após pausa/troca | Preservados |
| Gesto de 60 movimentos em 12 frames | 0 leituras de retângulo; 1 leitura de altura; 24 mutações de estilo |

São durações de execução no Chromium headless com mídia/armazenamento simulados. Não incluem tempo de descoberta real, latência física ou garantia de frame apresentado. A sequência curta de frames do gesto não é uma medição de toda a biblioteca. O campo baseline=false do script significa que ele verifica as otimizações anteriores; não significa que Library Experience 2.0 foi implementado.

A evidência JSON está em `docs/performance/library-experience-2-audit-browser.json`. A Etapa D deve usar mais repetições, p95/p99, long tasks, memória e cenários de scroll/atualização simultânea. Perfetto/FrameTimeline no M34 a 60 Hz ainda não foi capturado; 16,67 ms é o intervalo de frame, não orçamento garantido para todo o código JS.

## 7. Explorer 3.0 e movimentação futura

Preservar o registro temporário ExternalOpen, a fila de pasta e as letras da Etapa 3. O catálogo não deve converter um Play temporário em importação explícita nem interromper o áudio para indexar.

Manter FolderShortcuts, grants persistentes e IDs de pastas salvas. Falhas de acesso continuam oferecendo reconexão; não substituir silenciosamente a pasta do usuário por Home.

A movimentação entre pastas **ainda não foi implementada**; pertence à Etapa 4 do Explorer. Definir em comum um contrato FileMutationEvent com operationId, ID canônico, origem/destino verificados e revisão. Após confirmação segura da operação, o coordenador atualiza fonte, aliases, pastas, cache e disponibilidade e publica o delta. O ID canônico deve continuar nas playlists/favoritos.

Se o sistema alterar a URI/ID ao mover, preservar identidade por operação rastreada ou correspondência comprovada, sem relink por nome. Remoção da origem só após as verificações de integridade exigidas na Etapa 4. Um observer pode ecoar a mesma operação: operationId e revisão precisam impedir duplicação.

Como as branches vão evoluir separadamente, antes de cada implementação integrar os commits mais recentes do Explorer em vez de voltar à base desta auditoria.

## 8. Roteiro e critérios de aceite

| Etapa | Escopo e validação exigida |
|---|---|
| A — esta entrega | Mapear código/base, criar branch e definir coordenação; sem produção alterada |
| B | Migração do índice e coordenador; testes de adição/download, alteração, exclusão, SD, grants, duplicatas MediaStore/SAF, interrupção e replay do journal |
| C | Três seções na ordem; CRUD de playlists preservado; quatro destinos musicais; retirada visual e funcional das rotas de vídeos |
| D | Comparação na mesma build/ambiente antes/depois; scroll/âncora, capas, atualizações, miniplayer, DOM e memória; traces no Android quando disponível |
| E | Compilar debug/release, testes JS/nativos, lint e navegador; MP3/FLAC, letras, atalhos, filas, playlists, temas e compatibilidade com as operações de arquivo implementadas até lá |

Testar Android 8–10 no fallback sem gerações e 11+ com gerações. Permissão negada ou storage indisponível não deve limpar a biblioteca. Adicionar/renomear/excluir playlists não altera arquivos musicais.

## 9. Resultado de validação e pendências

- **294 testes JS passaram nesta auditoria**, zero falhas, usando o código inalterado da build 41.
- O teste real de navegador de fluidez/gestos passou e gerou as medidas acima.
- A compilação e os **205 testes nativos** são evidência da CI já concluída da Etapa 3; não foram executados novamente localmente nesta auditoria.
- Nenhuma compilação nova foi necessária para uma mudança só de documentação. Não há APK novo nem recursos B–E declarados prontos.
- Nenhuma regressão adicional foi demonstrada pelos testes executados. Os riscos de identidade, preferências, restauração e reconstrução visual descritos são pontos de integração identificados por inspeção, não alegações de perda de dados já observada.
- Próxima etapa: implementar B com migração reversível, índice compartilhado, observer e journal, mantendo a interface atual até a Etapa C.
- Validação física no M34 permanece pendente para launcher, armazenamento, codecs e desempenho em 60 Hz.

## Referências oficiais

- MediaStore, versões e gerações: https://developer.android.com/reference/android/provider/MediaStore
- GENERATION_ADDED / GENERATION_MODIFIED: https://developer.android.com/reference/android/provider/MediaStore.MediaColumns
- Armazenamento compartilhado de mídia: https://developer.android.com/training/data-storage/shared/media
- SAF e concessões de acesso: https://developer.android.com/training/data-storage/shared/documents-files

As gerações estão disponíveis desde API 30; não presumir suporte equivalente em versões anteriores. Mudança da versão do MediaStore invalida comparações anteriores de geração. Exclusões exigem estratégia própria além da consulta dos itens adicionados/modificados.
