# Onda Explorer 3.0 — Etapa 1/5
Auditoria, arquitetura proposta e preparação · 25/10/2026

**Estado:** auditoria estática e verificações locais concluídas. Arquitetura proposta para aprovação. Medição de latência no Android pendente por falta de aparelho/emulador disponível. Nenhum código de produção modificado; nenhuma funcionalidade nova declarada pronta.

## 1. Base exata e procedência

- Repositório: https://github.com/ionatasr0/Onda-Player
- Branch de origem mais recente observada: `labs/onda-objetivo3`.
- Commit auditado: `c793f756adeb518397865903b3e39fd2b2bf19ea`.
- Versão Android: **1.0.3 (versionCode 39)**, conferida no Gradle e manifesto.
- Branch experimental criada no GitHub: `feat/onda-explorer-3`, inicialmente apontando exatamente para esse commit.
- CI da base: https://github.com/ionatasr0/Onda-Player/actions/runs/40141661308 — jobs APK e browser concluídos com sucesso, incluindo etapas de testes JS, integração, Gradle e regressão visual.
- PR mais recente: https://github.com/ionatasr0/Onda-Player/pull/30 — aberto, sem merge. Portanto “CI aprovada” não significa aprovação funcional do usuário no aparelho.
- A `main` está em `9b65864ed63f568cdf1febe790fa7ab963c329af`, versão histórica 0.14.2.3; não foi usada como base.
- Ancestralidade conferida via Git: a base contém tanto `1a543ee0662eb175132a128ab7b466ad56c631ed` (Pastas 1.0.3, PR 27 integrado na linha Kotlin) quanto `78254b72702a95cfa2221de7c7763624cd24f0ad` (FLAC independente e fluidez). Também inclui interface/movimento e o editor Compose mais recente.
- Não foi encontrado AGENTS.md versionado no checkout.
- Antes da Etapa 2, conferir se a origem avançou. Integrar alterações posteriores de forma explícita; nunca resetar a branch e perder trabalho concorrente.

## 2. Arquivos e componentes examinados

Caminhos relativos à raiz do repositório; evidências pertencem ao commit acima.

| Área | Arquivos / pontos principais |
|---|---|
| Navegação e listagem | `app/src/main/java/com/interbus/ondaplayer/NativeExplorer.java`: preview 107, listagem 118, MediaStore 153, resolução 190, adição rápida 247 |
| Persistência do Explorer | `ExplorerRepository.java`: SQLite de listagens e pastas salvas, observer e validade |
| Permissões e referências | `NativeMusicFiles.java`: grants, validação de árvores, registro 122, resolução 154; `MainActivity.java`: retorno SAF, bridge 547–580, intents |
| Descoberta/biblioteca | `AndroidMusicDiscovery.java`, `LibraryEngine.java`, `NativeFolders.java`, `MusicStorage.java`; integração entre referências e biblioteca |
| Reprodução temporária | `ExternalOpen.java`: Entry, registro 61; `NativeSessionStore.java`; `PlaybackService.java`: fila 229 e load 294 |
| Media3 | `app/src/main/kotlin/com/interbus/ondaplayer/OndaAudioController.kt`: synchronize, select, NativeSources e sourceUri |
| Metadados/capas | `QuickImport.kt`, `AudioArt.kt`, leitura diferida de detalhes em NativeExplorer |
| Letras | `NativeLyrics.java`, `LyricsMetadata.java`, `app/src/main/assets/www/android-lyrics.js` |
| Operações existentes | `MusicFileAccess.kt`, `AudioTags.kt`, `OndaMusicFileActivity.kt`, `MusicFileScreen.kt` |
| Interface/bridge | `app/src/main/assets/www/android-explorer.js`, `explorer-queue.js`, `app.js`; rotas nativas de capas no MainActivity |
| Normalização e preservação | `VolumeNormalizer.kt`, integração do Audio Lab no controlador e no serviço |
| Configuração/testes | Gradle, manifesto, package.json, workflow build-apk, docs/ONDA-OBJETIVO3.md; testes Explorer, fila, sessão e letras |

Os nomes Java sem prefixo na tabela pertencem a `app/src/main/java/com/interbus/ondaplayer/`; os Kotlin a `app/src/main/kotlin/com/interbus/ondaplayer/`.

## 3. Arquitetura atual

Fluxo de navegação:
1. WebView chama a bridge `explorerList`.
2. NativeExplorer consulta MediaStore ou DocumentsContract fora da thread principal.
3. Lotes de até 100 itens, limitados também por tamanho JSON, retornam por evaluateJavascript na main thread.
4. Há acknowledgment com semáforo, cancelamento por requestId e CancellationSignal.
5. A interface ordena/filtra e recria as linhas visíveis; inicialmente mostra até 100, com “Mostrar mais”.

MediaStore representa o índice de áudio. Usa RELATIVE_PATH no Android 10+ e DATA no caminho legado. Para reconstruir subpastas, consulta itens sob o prefixo e agrupa em memória. Pastas vazias e arquivos fora do índice exigem SAF.

SAF representa a árvore autorizada real. Os seletores atuais pedem leitura persistente. Há verificação de pertencimento ao grant; não se deve substituir isso por caminhos arbitrários.

Fluxo de reprodução:
1. createExplorerQueue resolve primeiro a faixa escolhida.
2. NativeExplorer.preview revalida a localização, consulta o registro mínimo e registra URI em ExternalOpen.
3. ExternalOpen guarda IDs `ext-...` em memória. O hash identifica a URI, sem ler o áudio inteiro.
4. app.js cria uma faixa de sessão e chama o caminho normal de reprodução.
5. PlaybackService usa OndaAudioController/ExoPlayer. A fonte `onda-track:///` é resolvida para o content URI quando o DataSource abre.
6. O restante da fila é resolvido em lotes de 40; IDs já presentes na biblioteca são reutilizados.
7. A fila temporária não substitui o bookmark durável da biblioteca; navegar não exige interromper a música.

Já há separação entre ouvir e adicionar. Não é necessário introduzir cópia ou importação para reproduzir.

Cache:
- ExplorerRepository: SQLite, até 8 snapshots, no máximo 5.000 itens / 2 MB por pasta; validade em memória de 15 s; um novo processo revalida o provedor.
- ContentObserver de MediaStore invalida a validade das listagens. SAF depende da reconsulta/expiração; mudanças externas podem aparecer após atualizar.
- AudioArt: cache LRU de bytes de 8 MiB, cache negativo de 2.048 chaves e thumbnails Android; fallback para capa embutida. A chave contém URI e tamanho da imagem, sem versão do arquivo.
- Letras: cache JS de 20 resultados, com identidade/tamanho/data/URI da música; não há versão do sidecar na chave.
- QuickImport evita hash integral no caminho rápido e agenda enriquecimento posterior.

## 4. Reprodução rápida: evidências, hipóteses e medição

### Fatos observados no código

- preview, consultas de navegação e detalhes têm executores separados. A prévia não chama o leitor completo de metadados/capas antes de tocar.
- As capas de listagem usam imagens lazy/async e uma rota própria; não há await da capa no caminho de preview.
- A faixa escolhida é publicada antes de resolver toda a pasta no caso normal.
- Quando “Aleatório” precisa completar uma listagem parcial, o código aguarda o conjunto completo para não enviesar o sorteio.
- `file()` faz uma consulta adicional de validação por arquivo.
- Cada lote adicional publica novamente a fila acumulada. app.js percorre a lista e procura faixas; o controlador reconcilia MediaItems na thread do player, incluindo busca aninhada em determinadas alterações.
- `renderEntries()` filtra/ordena o conjunto e executa replaceChildren, inclusive durante a chegada de lotes. Ao ampliar “Mostrar mais”, aumenta o número de nós reconstruídos.
- MediaStore consulta todos os descendentes sob um prefixo para derivar os diretórios imediatos.
- Capas e scanner de loudness podem disputar I/O/CPU com playback, mesmo fora da main thread.

### Hipóteses a confirmar

| Possível custo | Como verificar antes de mudar |
|---|---|
| Revalidação de URI / consultas de provedor | Duração e quantidade de queries por toque; separar MediaStore de SAF |
| Reenvio e reconciliação de fila | Tempo/bytes por lote e tempo da sincronização no player; 100, 1.000 e 5.000 faixas |
| Recriação de DOM e ordenação | Trace WebView, long tasks, frames e tempo por render durante listagem |
| Leitura de descendentes | Linhas consultadas versus linhas exibidas por nível |
| Thumbnail e loudness concorrentes | Comparar mesmas condições com caches frios/quentes e normalização/Lab ligados/desligados |
| Inicialização do serviço/decoder | Medir processo frio, serviço já iniciado e primeira amostra entregue |

Não foi inspecionado código privado do Musicolet. Não existe evidência suficiente para afirmar por que ele é mais rápido. Sua experiência é referência; a comparação exige o mesmo aparelho e arquivos.

### Registro real de latência desta etapa

| Métrica | Resultado |
|---|---|
| Toque → primeiro áudio Onda no Android | **Não medido** |
| Toque → primeiro áudio Musicolet | **Não medido** |
| Consulta URI / prepare / primeira amostra | **Não medido** |
| Renderização e frames no aparelho | **Não medido** |

Não há ADB/aparelho/emulador disponível neste ambiente. Tempos de testes Node e sucesso da CI não são latência de reprodução. Nenhum ganho numérico é alegado. Este é o bloqueio técnico para escolher e validar otimizações, não um motivo para alterar o código por suposição.

Protocolo obrigatório na abertura da Etapa 2, antes de otimizar:
- Galaxy M34 e ao menos um segundo Android; registrar SO, WebView, saída de áudio, energia/temperatura e build.
- Mesmos arquivos MP3, FLAC 16 bits e 24 bits, com/sem capa; armazenamento interno, SD quando disponível e SAF local; pastas de 100, 1.000 e 5.000 itens.
- Processo frio e quente; cache frio e quente; normalização e Audio Lab como fatores separados; manter volume seguro e saída fixa. Bluetooth deve ser outra série.
- Coletar pelo menos 30 repetições por cenário principal, alternando a ordem entre apps; preservar amostras brutas, mediana, p95 e erros.
- Instrumentação proposta, só após aprovação: correlationId por toque, performance.now na WebView; elapsedRealtimeNanos/Trace no nativo; medir cada duração no próprio relógio, com correlação explícita entre domínios.
- Marcos: evento de toque, entrada na bridge, validação, retorno do preview, envio ao serviço, sincronização de MediaItems, prepare, STATE_READY e AnalyticsListener.onAudioPositionAdvancing.
- STATE_READY não prova som audível. Confirmar latência ponta a ponta com captura/loopback ou vídeo/áudio externo sincronizado, sob o mesmo método para Musicolet.
- Perfetto/StrictMode em build de diagnóstico; comparar desempenho final com builds equivalentes, sem instrumentação pesada.

## 5. Letras: situação atual e proposta

Já existe implementação offline:
- MP3 ID3v2.3/2.4: USLT e SYLT com timestamps em milissegundos.
- FLAC, Vorbis e Opus: campos LYRICS/UNSYNCEDLYRICS.
- Leitor limitado por tamanho; não lê deliberadamente o corpo inteiro do áudio.
- .lrc com mesmo nome-base via árvore SAF, com verificação do grant e busca limitada.
- .txt/.lrc selecionados explicitamente e texto manual são salvos no espaço privado.
- Interface escolhe sidecar, embutida sincronizada, embutida estática e texto do usuário, nessa ordem.
- Parser LRC, offset e ajuste por faixa; atualiza com play/pause/ratechange/timeupdate e reinicia referência em seek/troca de faixa.

**Lacuna confirmada por leitura:** NativeLyrics abre fontes de NativeMusicFiles/Vault/legado; não consulta ExternalOpen. O preview registra apenas URI, mime, nome e tamanho, perdendo contexto de pasta/parent. Portanto a faixa temporária pode tocar e falhar na descoberta de letras embutidas e do sidecar. É necessário teste integrado específico; os testes de parser não cobrem essa ligação.

Outras limitações:
- Sidecar automático é restrito a document-tree. Permissão de áudio MediaStore não garante leitura de .lrc/.txt vizinhos.
- Cache não acompanha versão do .lrc; uma edição externa pode deixar resultado antigo até atualizar.
- Formatos não cobertos, como letras embutidas em MP4/M4A ou ID3v2.2, não devem ser anunciados como compatíveis.

Proposta Kotlin: `LyricsRepository` recebe descritor validado da fonte persistente ou temporária e parent quando conhecido. Consulta letras fora do caminho do Play, deduplica trabalho e guarda resultados positivos e negativos com validade/invalidação. Chave inclui identidade da música e versão do sidecar; consultar diretório uma vez por ciclo, sem varrer a árvore inteira por faixa. Falhas/transientes de permissão não devem virar ausência permanente.

Para MediaStore sem acesso ao sidecar, explicar a necessidade de autorizar a pasta ou selecionar a letra. .txt automático somente após associação explícita de arquivo/pasta e nome-base; nunca tratar todo texto da pasta como letra. Não buscar rede nem gerar letras.

Preservar relógio atual da reprodução como fonte da sincronização. Não criar cronômetro independente. Testar pausa prolongada, seek para trás/frente, velocidade e troca rápida de faixa; respostas antigas não podem substituir a letra atual.

## 6. Atalhos Android e pastas favoritas

Viabilidade: minSdk 26 já permite ShortcutManager/ShortcutInfo/requestPinShortcut, sem nova biblioteca de atalhos. Conferir suporte do launcher antes de mostrar o pedido. Aceitar o request não prova que o usuário confirmou; callback de sucesso é a confirmação disponível.

Proposta:
- “Adicionar à tela inicial” no menu da pasta chama `FolderShortcutManager`.
- Persistir uma entrada `folderId → FolderLocation` antes de solicitar ao launcher.
- Intent explícito para MainActivity com ação própria e ID estável; nome legível e ícone do Onda/pasta.
- Validar ID, tipo, volume, grant e pertencimento antes de consultar. Nunca confiar em URIs arbitrárias recebidas em extras.
- Tratar tanto onCreate quanto onNewIntent (MainActivity é singleTask).
- Guardar navegação pendente até a WebView e o Explorer confirmarem prontidão. onPageFinished sozinho não garante que o módulo JS esteja pronto.
- Abrir a pasta real sem importar nem iniciar reprodução automaticamente.
- Após reinício/reboot, reconstruir pelo registro e grant persistido. Pasta ausente/SD removido: mensagem e opção de reconectar; grant revogado: seletor Android, mantendo o vínculo quando possível.
- Atualizar/desabilitar atalhos inválidos quando houver evidência; nunca redirecionar silenciosamente para Home como se a pasta tivesse aberto.

**Já existe “Fixar no Início” dentro do Onda** (`saved.pinned`), sem ShortcutManager. Manter esse recurso claramente distinto do atalho do launcher.

**Favoritas já existem**, persistidas em SQLite, com migração do localStorage. Porém a estrela atualmente também importa/adiciona referências de todas as músicas recursivamente. Para atender “Fixar pasta no Onda” sem importação desnecessária: acrescentar ação explícita que só salva acesso rápido; preservar a semântica atual da estrela até decisão visual/funcional aprovada. Não apagar faixas ao desafixar.

## 7. Movimentação segura

Há editor individual em Kotlin/Compose para etiquetas, renomear e excluir. MusicFileAccess já diferencia MediaStore, SAF e cópias privadas e integra autorizações. **Não há mover entre pastas nem operações em lote implementados.** O objeto atual depende de ID da biblioteca; será preciso aceitar descritores validados do Explorer sem importar previamente.

### Estratégia por backend

| Origem/destino | Caminho proposto |
|---|---|
| MediaStore, mesmo volume e local permitido | Após consentimento, atualizar RELATIVE_PATH; verificar URI/localização final e identidade; não manipular DATA no Android moderno |
| SAF com suporte do provedor | Usar moveDocument somente quando flags, pais e permissões permitirem; conferir URI retornada e existência do destino |
| Volumes/provedores distintos ou sem move nativo | Cópia por streaming para destino novo, verificação integral, publicação e só então exclusão autorizada da origem |
| Android 8–9 | Respeitar permissão legada e grants SAF; SD pode não permitir escrita; não assumir acesso por caminho |
| Sem autorização suficiente | Pedir concessão apropriada ou informar indisponibilidade, mantendo a origem |

MediaStore Android 11+: createWriteRequest para alterações em arquivos de terceiros; Android 10: RecoverableSecurityException; exclusão da cópia seguida de remoção pode exigir autorização distinta. SAF atual é de leitura: pedir escrita na ação correspondente e persistir somente flags efetivamente concedidas. Não adicionar MANAGE_EXTERNAL_STORAGE nem MANAGE_MEDIA como padrão.

### Transação recuperável proposta

1. Selecionar uma ou várias músicas; resolver fontes no nativo, destino e capacidades; verificar arquivo já no destino e auto-movimentação.
2. Mostrar origem, destino, contagem, conflitos e confirmação. Não sobrescrever: opções iniciais “Pular”, “Manter ambos” ou “Cancelar”; sem substituição na primeira implementação.
3. Registrar job persistente por arquivo com estado, URI de origem, fingerprint, destino pretendido e consentimentos necessários.
4. Para cópia: criar documento novo/entrada IS_PENDING quando aplicável; usar buffer limitado; acompanhar bytes e cancelamento.
5. Fechar/sincronizar quando suportado; reabrir e comparar contagem de bytes **e SHA-256 integral** da cópia com os bytes copiados da origem; revalidar tamanho/data/identidade da origem. Hash rápido de QuickImport não serve como verificação de integridade.
6. Só após verificação e consentimento válidos publicar destino e remover origem. Quando o provedor não permitir comprovar integridade ou exclusão, manter original e informar “copiado; origem mantida”.
7. Atualizar localização mantendo ID canônico da biblioteca, playlists, favoritos, estatísticas e letras do usuário quando tecnicamente possível. IDs temporários baseados em URI exigem mapa old→new e atualização da fila; não inferir identidade apenas pelo nome.
8. Invalidar listagens, capa e letras; informar resultado por arquivo. Se o destino já estiver válido e a atualização interna falhar, recuperar pelo journal.
9. Cancelamento/falha antes da remoção mantém original; limpar apenas destino incompleto que o job criou e cuja identidade é conhecida. Não apagar arquivo de terceiro em recuperação.
10. Após morte do processo: reconciliar estado consultando os dois lados. Não repetir exclusão cegamente, não presumir transação atômica entre providers e IndexedDB.

Não prometer rollback de moveDocument ou update de MediaStore como se houvesse cópia de segurança; testar falhas/reconciliação por provedor. Corridas de conflito devem ser reavaliadas imediatamente antes da criação/publicação, e nomes finais conferidos.

Metadados embutidos são preservados copiando bytes sem transcodificar. Datas e atributos externos dependem do provedor. .lrc/.txt/capas externas não se movem automaticamente: oferecer inclusão explícita dos associados, com conflitos e integridade próprios.

Arquivo tocando: não mover enquanto houver risco de quebrar o descritor ativo. Coordenar com o serviço: adiar, ou pausar/reabrir no mesmo ponto após confirmação. Não liberar outras faixas nem reconfigurar DSP desnecessariamente.

## 8. Componentes Kotlin recomendados

| Componente proposto | Responsabilidade |
|---|---|
| FolderLocation / ExplorerFileRef | Modelo tipado de volume/pasta/documento; serialização compatível com dados atuais |
| ExplorerFileRepository | Adaptadores MediaStore/SAF, listagem e resolução; preserva validações existentes |
| ExplorerPermissionCoordinator | Pedidos do Android e retorno de grants, independente do motor de áudio |
| ExplorerPlaybackSession | Contexto temporário validado, inclusive parent para letras; mantém ExoPlayer atual |
| LyricsRepository | Leitura offline, associação e cache |
| FolderShortcutManager | Registro persistente e integração oficial do launcher |
| FileMoveCoordinator / MoveJournal | Planejar, confirmar, executar, verificar e reconciliar operações |
| MetadataIndex | Enriquecimento em segundo plano e invalidação por versão |

Migração progressiva por fronteiras, com wrappers Java quando úteis. Corrotinas: Dispatchers.IO para consultas e streams, escopos canceláveis e limitados; ciclo da tela para listagens e escopo apropriado ao job para movimentos. CancellationSignal para queries, cancelamento cooperativo nos loops e fechamento de streams.

O projeto usa executores e não declara diretamente uma dependência de corrotinas Android no app/build.gradle. Conferir árvore resolvida antes de escolher; se necessário, declarar apenas kotlinx-coroutines-android de versão compatível, sem depender acidentalmente de transitivas. Não introduzir Room/Hilt/Coil/novo player só por conveniência. SQLite existente é suficiente para proposta inicial.

Compose já existe no editor nativo e diagnóstico. Reutilizar o editor para progresso/confirmação quando fizer sentido; manter o Explorer WebView e a identidade atual na Etapa 2. Conversão completa de UI não é pré-requisito de desempenho nem de funcionalidade.

## 9. Riscos e compatibilidade

- Base mais recente tem PR aberto: precisa de validação em aparelho; CI não prova áudio limpo em todo decoder.
- Escrita SAF não está concedida pelas escolhas atuais; API não amplia permissão automaticamente.
- Permissão READ_MEDIA_AUDIO não autoriza todos os sidecars.
- Grants e URIs podem mudar após mover, reiniciar, remover SD ou reconstruir MediaStore.
- Launchers podem negar/ignorar pin; não anunciar atalho criado antes de confirmar.
- SAF Android 11+ restringe raízes, Download e Android/data/obb. Não prometer navegação irrestrita.
- Provedores podem ter IDs opacos, capacidades distintas e I/O lento; nenhum parsing de caminho genérico.
- Journaling entre armazenamento, SharedPreferences e IndexedDB exige reconciliação; não há commit distribuído.
- Cache de capa sem versão e letra sem versão do sidecar pode ficar desatualizado.
- Normalização/Lab consomem recursos em paralelo; não otimizar retirando recursos nem trocar ExoPlayer.
- Operações longas: planejar ciclo de vida e eventual foreground service específico conforme duração/target SDK, sem reutilizar indevidamente o serviço de mídia para mascarar trabalho.
- UTF-16 de sidecars e formatos não suportados exigem testes e política explícita de decoding.
- Confirmar lote, conflitos, disco cheio, origem alterada durante cópia, provider removido e morte do processo antes de liberar movimentação.

## 10. Plano detalhado da Etapa 2

**Entrada:** arquitetura aprovada; repetir checagem da base. Nenhuma alteração de produção nesta Etapa 1.

1. Criar instrumentação de diagnóstico isolada e fixtures/listagens de desempenho. Registrar baseline real conforme seção 4 antes de selecionar otimizações.
2. Publicar tabela de mediana/p95 por backend e cenário, com trace do caminho crítico. Comparar Musicolet somente com medições equivalentes.
3. Escolher mudanças pequenas em função do trace: investigar consultas repetidas, atualização incremental de filas, ordenação/renderização por lote, concorrência de I/O e enriquecimento diferido. São candidatos de investigação, não gargalos medidos nem mudanças já aprovadas.
4. Preservar validação de URI. Se houver cache de descritor, revalidar validade/grant e abrir no provedor; não confiar em payload JS para evitar query.
5. Validar primeiro Play sem metadados/capa, depois fila completa; alterar apenas a camada necessária. Manter temporária, ordem, aleatório, cancelamento e troca de pasta.
6. Testes específicos: Play enquanto lista, toques rápidos A→B, navegar durante Play, troca manual da fila, 1.000+ faixas, falha de uma URI, revogação, SD retirado, cache invalidado; comprovar ausência de cópia/importação.
7. Regressão: FLAC 16/24 bits no M34, normalização on/off, Audio Lab on/off, velocidade, seek, notificação, background e controles.
8. Repetir medições do baseline com as mesmas condições. Aceite: evidência de melhoria no gargalo escolhido, sem piora relevante do p95/frames nas outras séries; fixar orçamento numérico só após baseline.
9. Executar testes JS, nativos/Gradle, lint e navegador aplicáveis. Entregar APK de teste, SHA do commit, resultados brutos e limitações.
10. Não iniciar letras/atalhos/movimentos da etapa seguinte sem encerrar e revisar esta etapa.

## 11. Verificações realizadas nesta auditoria

- Checkout limpo no SHA exato antes de criar o documento; nenhuma alteração em app/, testes, dependências declaradas ou versão.
- Comparação das branches e últimos commits/PRs; ancestralidade das correções.
- Consulta dos jobs de CI da base: APK e browser **success**.
- Verificação local com as dependências de desenvolvimento já declaradas instaladas:  
  `node --test tests/explorer.test.js tests/explorer-queue.test.js tests/onda0141.test.js tests/onda01422.test.js`  
  **25 testes passaram; 0 falhas.**
- A tentativa inicial sem jsdom passou em 6 testes de fila, mas não carregou a suíte de UI. Após instalar a dependência declarada, a execução completa acima passou.
- Cobertura local: filtro/favoritas/bridge, fila progressiva, resposta obsoleta, cancelamento, relógio de letras, offsets e regras de compartilhamento. Não comprova acesso real a arquivos, som nem suporte do launcher.
- Nenhum teste Android/Gradle executado localmente nesta etapa; a evidência Android automatizada é da CI da base, não de nova implementação.
- Sem medição física de latência, sem comparação cronometrada com Musicolet, sem alterações funcionais.

## 12. Referências oficiais consultadas

- ShortcutManager / requestPinShortcut: https://developer.android.com/reference/android/content/pm/ShortcutManager
- MediaStore e consentimento para alterações: https://developer.android.com/training/data-storage/shared/media
- SAF, grants persistentes e restrições: https://developer.android.com/training/data-storage/shared/documents-files
- DocumentsContract.moveDocument e FLAG_SUPPORTS_MOVE: https://developer.android.com/reference/android/provider/DocumentsContract

**Decisão proposta:** aprovar as fronteiras incrementais e iniciar a Etapa 2 pela instrumentação/baseline no Android. Manter ExoPlayer, Audio Lab, temas e desenho aprovados. A ausência de medição real está explícita e deve ser resolvida antes de alegar ou escolher otimizações de desempenho.
