# Library Experience 2.0 — Etapa C integrada com Player Refinement

## Base e estado

- Repositório: ionatasr0/Onda-Player.
- Base aprovada conferida por fetch: `feat/library-experience-2`, `a7431834efef5b35ee346b30f9780be94f14b690` (código validado da build 42: `67ea9d656501a308f79cee9204f965b65a78eb0b`). Nenhuma branch funcional mais recente foi encontrada na preparação.
- Branch experimental: `feat/library-player-refinement`. PR: https://github.com/ionatasr0/Onda-Player/pull/33.
- Versão: Android **1.0.3, build 43**; shell **1.9.7**.
- Código validado: `07d6f21d5517fdb71ca7d9d4795eba48c374378c`. CI final aprovada: https://github.com/ionatasr0/Onda-Player/actions/runs/40226603819.
- A versão estável não foi modificada nem houve merge automático.

## Auditoria e decisões

Foram auditados MainActivity, LibraryEngine, NativeExplorer, ExplorerRepository, NativeMusicFiles e o catálogo Kotlin da Etapa B; OndaComposeExperiment/OndaPalette; app.js, android-explorer.js, android-welcome.js, android-ambient.js, android-track-gestures.js, miniplayer.js, player-motion.js, playlists e o editor nativo de arquivos.

A causa verificada do conflito do miniplayer era a coexistência de bindTrackSwipe (anterior ao arrastar para a direita) com bindMiniplayerDrag (guardar o cartão no mesmo sentido). A operação passou a ter um único dono dos eventos do miniplayer. A decisão no APK é Kotlin; a captura de eventos da WebView apenas encaminha o gesto concluído.

O fundo anterior já utilizava um raster e duas camadas. A solução aproveita a composição existente, prepara a imagem em Kotlin e reduz o apagamento causado pelos scrims, sem recalcular blur a cada frame.

## Funcionalidades implementadas

### Biblioteca e inclusão

- Nova visão **Compose**: pastas favoritas em cartões → playlists do usuário → Artistas, Álbuns, Favoritos e Todas as músicas.
- LazyColumn/LazyRow com chaves estáveis e os tokens dos temas oficiais. O catálogo e os dados pessoais continuam nas autoridades anteriores; não há outro banco de playlists nem indexador concorrente.
- O host nativo ocupa somente o retângulo da coleção da biblioteca. Ele é ocultado ao navegar, abrir o player ou abrir diálogos web. Seus limites respeitam o miniplayer e a navegação principal, inclusive sem miniplayer visível.
- MainActivity utiliza ComponentActivity para fornecer lifecycle/saved-state owners a Compose. O botão Voltar usa o dispatcher AndroidX e mantém o fluxo web existente.
- Escolha do modo em Compose na configuração inicial e posteriormente na biblioteca/configurações. Confirmar persiste a escolha; fechar sem confirmar mantém a anterior.
- **Todos os áudios:** MediaStore acessível no aparelho/cartão, incluindo gravações e áudios de mensagens quando indexados; a interface explica esse alcance. Pending, trash, vídeos e conteúdo inacessível não entram como áudio disponível.
- **À sua escolha:** inclusão explícita de arquivos/pastas, reprodução direta sem inclusão e acompanhamento das pastas selecionadas. Uma atualização de disponibilidade não autoriza a inclusão de conteúdo fora desse escopo.
- Trocar modo ou retirar uma pasta da seleção não apaga músicas existentes, playlists, favoritos, grants ou arquivos. Tombstones continuam impedindo reaparecimento automático de músicas removidas.
- Checkpoints incluem modo, política e revisão da seleção. Assim, selecionar uma pasta também confere arquivos que já existiam no Android antes dessa escolha, em vez de depender apenas de uma nova geração.
- Seleções SAF podem apontar para uma subpasta exata dentro do grant; não se amplia a seleção para toda a árvore autorizada.
- Reprodução segue usando os originais. Metadados e capas são preparados fora da main thread; capas podem ser carregadas sob demanda e seu cache considera a revisão do original.

### Explorer, favoritos e compartilhamento

- O menu de três pontos do cabeçalho de Adicionar músicas foi retirado. Os controles existentes de seleção de arquivos/atualização permanecem acessíveis.
- O botão permanente Autorizar outra pasta saiu; o SAF permanece no fluxo contextual recolhido **Não encontrou uma pasta?**, sem revogar grants.
- Toque prolongado em pastas abre menu Compose; botão de opções oferece alternativa acessível.
- Editar pasta altera o **nome exibido no Onda** e persiste o alias. Não modifica o diretório físico nem implica favoritar/importar.
- Favoritar/remover atualiza os acessos e cartões. Favoritar não inclui músicas implicitamente; a inclusão da pasta tem ação própria.
- O menu preserva abertura, inclusão explícita e atalho Android; os controles de reprodução/aleatório e a fila temporária continuam no Explorer.
- Compartilhamento prepara **os áudios diretamente na pasta, sem subpastas**, em I/O com progresso e cancelamento. Não abre os bytes do áudio para enumerar, nem cria cópias de música.
- URIs opacas do provider privado de compartilhamento encaminham leitura ao original. Grants temporários são somente de leitura, com ClipData e ACTION_SEND/ACTION_SEND_MULTIPLE. O encaminhamento usa a identidade do provider e restaura a do chamador, sem exigir que o destino possua os grants originais do Onda.
- Lotes de até **80 arquivos** evitam payloads muito grandes. O usuário escolhe cada lote; não há corte silencioso nem envio automático a destinatários. Tokens expiram em 24 horas, com limite explícito de 20 mil referências ativas.
- Até 20 mil filhos podem ser preparados por pasta; acima disso o fluxo pede uma subpasta. A preparação informa falhas e não altera o armazenamento.
- Abertura do chooser não é tratada como comprovação de entrega ao aplicativo de destino.

### Playlists e informações

- Cartões de playlists abrem/reproduzem o registro existente e dão acesso ao editor anterior: criar, adicionar/remover faixas, reordenar, renomear e excluir mediante confirmação.
- IDs, capas e referências indisponíveis continuam preservados, inclusive após atualização/reinício.
- Informações da faixa em Compose: título, artista, álbum, duração, formato, sample rate, bits, arquivo e URI quando presentes. Dados técnicos ausentes são indicados como não informados.
- Acesso pelo selo de qualidade/toque na capa/menu do player e pelo menu de edição da faixa. A partir dessa tela, o editor Kotlin/Compose anterior continua atendendo edição de tags/arquivo nos casos suportados.
- Dados demonstrativos e itens temporários do Explorer não recebem ação de edição física por esse novo fluxo.

### Player e gestos

- Um reconhecedor para o miniplayer: esquerda → próxima, direita → anterior, baixo → ocultar, cima → expandir; toque comum continua abrindo o player.
- Decisão Kotlin com predominância de eixo, distância/velocidade e slop. O adaptador trata touch/pointer, cancelamento, multitouch e supressão do clique residual. Um gesto gera no máximo uma ação.
- Restauração do miniplayer preservada. Ocultar/expandir não envia play/pause/seek.
- Letras, Timer, Playlist e Mais ficam **somente por ícones** na fileira inferior, com quatro áreas de toque acessíveis em retrato e paisagem. Estados e contagem do timer continuam em descrições/aria-pressed.
- A hotbar principal mantém seus elementos e destinos. Não foram criadas abas de playlist/informações nela.

### Blur adaptativo

- Processador Kotlin recebe uma amostra limitada da capa escolhida, incluindo capas personalizadas. O adaptador web apenas serializa a imagem e apresenta o resultado.
- Crop ampliado, saturação/luminosidade controladas, acento ponderado por cromaticidade e blur separável em três passes. O raster preserva a distribuição espacial de cores; não é substituído por um gradiente sólido.
- Resultado JPEG de **128×128**, cache nativo limitado a **2 MiB**, chave por bytes/parâmetros. Três níveis internos: Suave, Equilibrado e Intenso; Intenso é o usado inicialmente.
- Duas camadas com crossfade de opacidade; o fundo anterior fica enquanto o novo é preparado. Respostas obsoletas são canceladas/ignoradas. Sem capa, o fallback é estável.
- Processamento fora da main thread, sem efeito de blur animado continuamente. A capa principal permanece nítida.
- Contraste por tema, respeito a fundo reduzido/desativado, redução de movimento e economia de bateria. Trabalhos pendentes são cancelados na pausa e a apresentação retoma ao retornar.
- O cache das capas nativas é invalidado pela revisão do arquivo; uma edição não deve manter indefinidamente o raster da capa anterior.

### Vídeos

- Entrada de Vídeos removida da biblioteca, descoberta de vídeos dessa tela desativada e pedidos antigos de filtro normalizados.
- Não houve exclusão de arquivos nem nova implementação de vídeo. O fluxo externo anterior não precisou ser desmontado para retirar a seção musical.

## Kotlin/Compose e adaptações legadas

Novas regras/superfícies: LibraryExperienceHost, LibraryModeStore, LibrarySelectionStore, FolderPresentation, FolderAudioShare, OndaAudioShareProvider, AdaptiveBackdrop e MiniGesturePolicy, em Kotlin. A interface nova é Compose com a paleta oficial.

Java/JS/CSS recebem contratos de integração, projeção dos dados existentes, eventos do componente atual, acessibilidade e correções pontuais. O fallback web anterior continua disponível; isso não representa uma migração integral da interface. Nenhuma dependência nova foi introduzida.

Media3/ExoPlayer, MediaSession, DSP, Audio Lab, normalização e o motor de reprodução não foram substituídos ou reescritos. Letras e atalhos da Etapa 3 continuam nas suítes de regressão. Não foi encontrado um modo Órbita aprovado que exigisse alteração; o blur atua no player atual.

## Testes e problemas corrigidos

- **297 testes JS**, integração JSDOM e scripts de navegador passam localmente.
- **CI final: 236 testes nativos**, zero falhas/ignorados; incluindo 7 IntegratedExperienceTest, 4 LibraryOverviewComposeTest e 20 LibraryCatalogTest. Debug e release compilados. Os 297 testes JS, JSDOM e a seleção completa de navegador passaram. Lint: **0 erros, 92 avisos, 1 hint**.
- Compose real/Robolectric: renderização e ações nos três temas, ordem das seções, IDs de playlist, confirmação/cancelamento do modo, nome visual de pasta e informações técnicas.
- Compartilhamento: leitura dos filhos autorizados, filtro de áudios, cancelamento, URIs opacas, abertura de leitura, rejeição de escrita, ClipData, flags e limite de lote. O recebimento por apps reais não é simulado como se estivesse comprovado.
- Blur: fixtures vermelhas, azuis, verdes, multicoloridas e escuras; níveis distintos e preservação da distribuição de cores.
- Navegador: anterior/próxima/ocultar com uma única ação, ausência de comandos de áudio ao ocultar, quatro ícones acessíveis, ponte de fundos, projeção Compose sem cobrir a navegação e retirada de Vídeos.
- Player: **12 combinações de tema/viewport** aprovadas, com retrato/paisagem, fila, letras e origem.
- O teste standalone legado de biblioteca foi recuperado: abre o menu antes de interagir com o filtro, respeita a ocultação de originais indisponíveis e a barra de progresso aprovada de 4px. Passou o fluxo completo de sincronização, metadados, fila, seek, animações e redução de movimento. Foi incluído novamente na seleção da CI.
- Durante o desenvolvimento, corrigidos: AutoCloseable incompatível com SQLiteOpenHelper no Android antigo; integração do Voltar com ComponentActivity; disputa dos gestos; atualização do timer sem span visual; alinhamento de artista/selo em telas estreitas; limites da área Compose; seletores/expectativas antigas dos testes.

O APK final foi extraído do artefato da CI acima, verificando tanto o digest do ZIP quanto SHA256SUMS.txt:

- Arquivo: `Onda-Player-1.0.3-Library-Player-Refinement-build43.apk`.
- Tamanho: **14.038.737 bytes**.
- SHA-256: `a9a538d9c5cf06d578b47345e2c18469a7caac9f6de94c8ff029c93d995c14e7`.
- Resultado: implementação experimental validada automaticamente. A validação física permanece pendente conforme a seção abaixo.

## Desempenho disponível

Chromium headless 153.0.8010.0, 390×844, 2.000 faixas, fila de 1.000:

| Operação | Mediana local |
|---|---:|
| Biblioteca WebView | 12,6 ms |
| Pesquisar | 17,3 ms |
| Atualizar consulta | 16,9 ms |
| Atualizar fila visível | 0,7 ms |

Foco e nós da fila preservados; gesto com 60 movimentos: 0 leituras de retângulo, 1 de altura, 24 mutações de estilo. Evidência: `docs/performance/library-player-refinement-browser.json`.

Esse script exercita as listas WebView com bridges simuladas, **não mede o frame apresentado do novo host Compose**. A diferença frente à Etapa B é pequena e não sustenta alegação de ganho ou regressão de FPS. As capturas Compose são layouts/rasterização reais sob Robolectric, não Perfetto em aparelho. Não há promessa de 60 FPS constantes.

## Limitações e pendências físicas

- Não há aparelho/emulador Android conectado nesta sessão. Testar no M34 e em versões compatíveis: primeira configuração, downloads reais, SD removido, grants revogados, launcher, MP3/FLAC, Audio Lab e transições durante reprodução.
- Capturar Perfetto/FrameTimeline a 60 Hz, memória e uso de bateria em cenários prolongados; correspondem à validação física e às Etapas D/E.
- Testar recebimento e limites de cada aplicativo de compartilhamento. O chooser pode recusar formatos ou múltiplos anexos.
- Renomeação **física** de pasta não é oferecida neste fluxo; nome visual é identificado explicitamente. A edição de arquivos permanece no editor existente.
- Compartilhar subpastas recursivamente não é uma opção implícita; a tela informa que compartilha os filhos diretos.
- Movimentação de músicas pertence à Etapa 4 do Explorer e não é declarada implementada nesta operação. Referências são preservadas quando há equivalência comprovada; não se religa arquivo apenas pelo nome.
- Compatibilidade de codec continua dependendo do decoder/aparelho. Não se inventam bits/sample rate a partir da extensão.
- O APK continua experimental e o PR em revisão; nenhuma promoção automática à versão estável foi feita.

## Arquivos alterados

- `.github/workflows/build-apk.yml`
- `app/build.gradle`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/assets/www/android-ambient.js`
- `app/src/main/assets/www/android-explorer.js`
- `app/src/main/assets/www/android-player-extras.js`
- `app/src/main/assets/www/android-shell.js`
- `app/src/main/assets/www/android-welcome.js`
- `app/src/main/assets/www/app.js`
- `app/src/main/assets/www/index.html`
- `app/src/main/assets/www/integrated-refinement.css`
- `app/src/main/assets/www/library-compose-adapter.js`
- `app/src/main/assets/www/miniplayer.js`
- `app/src/main/assets/www/player-beta.js`
- `app/src/main/assets/www/sw.js`
- `app/src/main/java/com/interbus/ondaplayer/LibraryEngine.java`
- `app/src/main/java/com/interbus/ondaplayer/MainActivity.java`
- `app/src/main/java/com/interbus/ondaplayer/NativeExplorer.java`
- `app/src/main/java/com/interbus/ondaplayer/NativeMusicFiles.java`
- `app/src/main/kotlin/com/interbus/ondaplayer/AdaptiveBackdrop.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/AudioArt.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/FolderAudioShare.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/FolderPresentation.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/LibraryExperienceHost.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/LibraryModeStore.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/LibrarySelectionStore.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/MediaStoreCatalogSource.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/OndaAudioShareProvider.kt`
- `app/src/main/res/values/library_experience.xml`
- `app/src/test/kotlin/com/interbus/ondaplayer/IntegratedExperienceTest.kt`
- `app/src/test/kotlin/com/interbus/ondaplayer/LibraryCatalogTest.kt`
- `app/src/test/kotlin/com/interbus/ondaplayer/LibraryOverviewComposeTest.kt`
- `docs/LIBRARY-PLAYER-REFINEMENT.md`
- `docs/performance/library-player-refinement-browser.json`
- `package.json`
- `tests/explorer.test.js`
- `tests/integration/beta10-player-browser.cjs`
- `tests/integration/integrated-refinement-browser.cjs`
- `tests/integration/library-engine-browser.cjs`
- `tests/integration/pastas103-browser.cjs`
- `tests/onda-polish.test.js`
- `tests/onda0141.test.js`
- `tests/onda014152.test.js`
- `tests/onda0142.test.js`
