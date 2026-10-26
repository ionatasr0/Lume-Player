# Onda Player — Evolution 42 — Etapa A

Auditoria de arquitetura, fluidez, estabilidade e capas · 26/10/2026

**Etapa A concluída. Nenhuma correção, migração ou interface nova foi implementada. Nenhum APK novo foi gerado. Etapa B depende de autorização da InterBus.**

## 1. Base exata e preservação

| Item | Resultado verificado |
|---|---|
| Repositório | [ionatasr0/Onda-Player](https://github.com/ionatasr0/Onda-Player) |
| Commit do código compilado da build 42 | [`67ea9d656501a308f79cee9204f965b65a78eb0b`](https://github.com/ionatasr0/Onda-Player/commit/67ea9d656501a308f79cee9204f965b65a78eb0b) |
| Base documental completa | [`a7431834efef5b35ee346b30f9780be94f14b690`](https://github.com/ionatasr0/Onda-Player/commit/a7431834efef5b35ee346b30f9780be94f14b690) |
| Diferença entre os dois commits | Somente `docs/LIBRARY-EXPERIENCE-2-ETAPA-B.md`; aplicativo, testes e configuração de build iguais |
| Versão Android | `versionName 1.0.3`, `versionCode 42` |
| Versão do shell web | `1.9.6` |
| Branch experimental criada | `labs/evolution-42`, partindo de `a7431834efef5b35ee346b30f9780be94f14b690` |
| CI do código da build 42 | [40213180502 — aprovada](https://github.com/ionatasr0/Onda-Player/actions/runs/40213180502), SHA `67ea9d6` |

O histórico confirma que a implementação da build 44 (`03c359f`) descende de `a743183`; ela não foi incorporada. O refinamento posterior da Biblioteca/build 43 também não entrou. A referência estável solicitada foi identificada pelos números de versão, ancestralidade, relatório versionado e CI; isso não substitui uma nova validação física no aparelho.

Foi criada uma cópia isolada do repositório. As duas cópias anteriores inspecionadas estavam sem modificações pendentes e permaneceram intocadas. Não houve reset, merge, cherry-pick, alteração da main nem da branch original da build 42. Nenhum `AGENTS.md` foi encontrado no repositório auditado. Os únicos arquivos versionados desta operação são documentação e evidência de auditoria.

## 2. Arquitetura atual

O aplicativo é **híbrido**. A maior parte da interface, incluindo Biblioteca, Pastas, player e miniplayer, é HTML/CSS/JavaScript dentro de uma WebView. Kotlin e Compose já existem, mas a Biblioteca da build 42 não é uma tela Compose.

| Camada | Componentes e responsabilidade |
|---|---|
| Host Android | `MainActivity.java`, `WebViewPresentation.kt`, bridge `OndaAndroid` e interceptação das rotas locais |
| Reprodução protegida | `PlaybackService.java`, `OndaAudioController.kt`, Media3/ExoPlayer, sessão/notificação, normalização e Audio Lab |
| Biblioteca nativa | `LibraryEngine.java`; `LibraryCatalogRepository.kt`, `MediaStoreCatalogSource.kt`, `LibrarySyncCoordinator.kt`, `LibraryIoWorker.kt` |
| Persistência nativa | `onda-library-index.db` v3: pastas, documentos, associação, catálogo, aliases, checkpoints e journal |
| Referências para acesso/reprodução | `NativeMusicFiles.java`, com registros em SharedPreferences; não é outro scanner |
| Interface e dados pessoais | `app.js`, `android-library-engine.js`, `playlist-ui.js`, IndexedDB `onda-music` v2 e preferências locais |
| Navegação de arquivos | `NativeExplorer.java`, `ExplorerRepository.java`, `android-explorer.js`, `explorer-queue.js` e `FolderShortcuts.kt` |
| Persistência das Pastas | `onda-explorer.db`: snapshots descartáveis e pastas salvas; grants persistidos pelo Android |
| Interfaces Compose em produção | Informações do dispositivo, diagnóstico de reprodução e gerenciamento do arquivo musical |

Ferramentas fixadas na base: AGP **8.13.0**, Gradle **8.13**, Kotlin **2.2.21**, Compose BOM **2025.10.01**, Media3 **1.11.1**, corrotinas **1.10.2**, compile/target SDK **36**, min SDK **26**. Nenhuma dependência foi atualizada nesta etapa.

## 3. Diagnóstico da Biblioteca e de Pastas

### O que já funciona e deve ser preservado

- Catálogo compartilhado para MediaStore e SAF, sem cópia obrigatória do áudio.
- MediaStore com paginação de 256 registros, versões/gerações quando disponíveis e reconciliação separada de exclusões. A retomada sem mudanças pode evitar nova enumeração de mídia.
- Observer com debounce de 650 ms, consumidor serial em `Dispatchers.IO`, cancelamento e fechamento vinculados à Activity.
- Journal persistente: a interface confirma o intervalo de cada lote somente depois da transação IndexedDB. Playlists e edições pessoais têm regras de preservação.
- Pastas navega por arquivos sem exigir inclusão na Biblioteca; sua fila temporária continua independente.
- O Explorer já reutiliza linhas nas atualizações em lotes. Seu cache tem validade de 15 segundos, até oito snapshots, limite de 5.000 itens/2 MB por snapshot e invalidação por observer.

### Gargalos identificados

1. **Reconstrução das linhas da Biblioteca.** `app.js:468–486` usa `innerHTML` no prefixo inicial a cada renderização. Há carregamento progressivo — normalmente 80 linhas iniciais e lotes de 120 —, mas não há reutilização equivalente à do Explorer/fila. Favoritar uma faixa substituiu **80 de 80 nós** nas três execuções controladas.
2. **Trabalho derivado repetido.** `renderLibraryNow` recria agrupamentos por renderização e chama apresentações de álbuns, pastas, grupos, playlists e contagens. `renderLibrary` também invalida o cache de pastas. Parte dos resultados é compartilhada dentro de uma renderização, mas não entre revisões equivalentes da coleção.
3. **Aplicação de deltas com buscas lineares.** `commitLibraryBatch`, em `app.js:1578–1599`, procura registros com `find` por ID/hash para cada entrada e usa `indexOf` na substituição. É um candidato a indexação temporária por lote; seu impacto físico ainda não foi medido.
4. **Custos nativos residuais.** O catálogo lê registros completos em algumas verificações; `publish()` percorre o catálogo e compara publicações; `status()` consulta contagens por pasta e desserializa registros. Rodam fora da main thread, mas podem custar I/O/CPU em coleções grandes. Não há trace Android que quantifique esse custo.
5. **Fila de trabalho sem limite.** `LibraryIoWorker` usa `Channel.UNLIMITED`; o agendador já agrega vários pedidos, mas não existe medição de profundidade/idade da fila para demonstrar comportamento sob tempestade de eventos.

Não se recomenda reconstruir a Biblioteca, criar outro banco ou alterar a importação. O primeiro ganho justificável está na atualização do DOM e na invalidação dos modelos existentes.

## 4. Animações e Onda Smooth

Já existem mecanismos úteis: animações de transform/opacity, cancelamento de transições antigas, agrupamento de escritas com `latestFrame`, manutenção do nó de mídia e tratamento próprio para streams de toque no player.

Na base auditada, as abas Biblioteca/Pastas/Pesquisar compartilham uma superfície, mas mantêm filtros e navegação próprios. A troca de aba envolve renderização da coleção; uma animação leve não elimina o custo desse trabalho síncrono.

Resultados observados:

| Verificação | Resultado |
|---|---|
| Gesto do player com 60 movimentos | 0 leituras de retângulo, 1 leitura de altura, 24 mutações de estilo |
| Fila de 1.000 itens após pausa e mudança de faixa | Nós e foco preservados |
| Preferência web `prefers-reduced-motion: reduce` | 0 animações na superfície da Biblioteca durante a troca testada |
| Mesma troca sem redução de movimento | 1 animação |
| Teste existente de interface | Arrasto/líquido, temas, disco, orientação e redução de movimento aprovados |

O teste de redução de movimento usa a emulação da media query no Chromium. A correspondência das configurações reais de acessibilidade/escala de animação do Android com a WebView instalada no M34 precisa ser verificada fisicamente.

O blur ambiente já é rasterizado em canvas de 128×128 por revisão de capa, com cache limitado a 12 entradas, e não recalculado por amostra de reprodução. Não há justificativa nesta auditoria para substituir esse mecanismo por blur contínuo ou adicionar efeitos decorativos.

## 5. Medições reproduzíveis e limites

Foram executados o teste existente `interface-fluidity-browser.cjs` e uma instrumentação temporária sobre esse mesmo teste, sem editar o aplicativo. Ambiente: Node **24.22.1**, Chromium headless **153.0.8010.0**, viewport **390×844**, **2.000 faixas sintéticas** e fila de **1.000 itens**, mídia/armazenamento nativos simulados, GPU desativada.

A amostra principal reúne **três processos executados sequencialmente**, sete ciclos cada, sem outros testes de navegador simultâneos. São 21 amostras por operação. Ensaios iniciais e a execução com profiler foram excluídos desse conjunto. Percentis usam nearest-rank; a amostra é exploratória, especialmente para p99.

| Operação síncrona JavaScript | Mediana | p95 | p99 |
|---|---:|---:|---:|
| Abrir Biblioteca | 13,5 ms | 32,6 ms | 41,2 ms |
| Abrir Pesquisar | 16,6 ms | 28,4 ms | 29,9 ms |
| Aplicar consulta de pesquisa | 16,8 ms | 25,9 ms | 29,8 ms |

Favoritar uma faixa levou **13,3 / 14,9 / 30,3 ms** nos três ensaios e preservou **0/80 linhas**. A mediana da atualização da fila ficou entre **0,4 e 0,6 ms** por processo.

O profiler de CPU separado coletou **664 amostras**; **240 (36,1%)** foram autoamostras de `renderTrackRows`, somadas suas ocorrências em diferentes pilhas. Isso aponta uma prioridade para investigação; não é o percentual de CPU do aplicativo Android nem uma estimativa universal de economia.

Após coleta de lixo via CDP, o heap JavaScript usado ficou entre **5.341.148 e 5.350.244 bytes** (~5,1 MiB). A página possuía 4.247 elementos no ponto da observação do DOM; o contador CDP de nós, que tem outro escopo, marcou 5.351. Esses números não incluem a memória total da WebView, bitmaps nativos, serviço ou RAM/PSS do Android. Não demonstram ausência de vazamentos.

O observador registrou 7–8 long tasks por processo, entre 50 e 116 ms. O roteiro agrupa várias interações síncronas no mesmo `evaluate`/frame; essas tarefas não equivalem ao tempo de um toque isolado. As durações da tabela medem execução do handler, sem o paint posterior.

**Não foram medidos** cold start Android, PSS/RSS, decodificação de capas reais, consultas reais de MediaStore, recomposições no dispositivo, consumo de bateria ou frames apresentados no M34. Não há alegação de 60 FPS nem de ganho antes/depois: nesta etapa só foi registrada a base.

Evidências e amostras: [`performance/evolution-42-etapa-a.json`](performance/evolution-42-etapa-a.json). Para reproduzir a parte original: `npm test`, `npm run test:integration` e `node tests/integration/interface-fluidity-browser.cjs`, com Playwright/Chromium disponíveis. A instrumentação adicional observa identidade dos nós após favoritar, media query, heap via CDP e CPU Profiler; seu procedimento e fonte estão na evidência JSON. Executar comparações futuras no mesmo ambiente e sem testes concorrentes.

## 6. Estado Kotlin/Compose

Foram contados **46 arquivos Kotlin e 44 Java** em `app/src/main`; isso não é uma porcentagem de migração por linhas ou funcionalidade. Biblioteca e Pastas usam controladores Java, componentes Kotlin e apresentação web. O serviço de reprodução conserva Java com controlador/DSP/políticas Kotlin.

As telas Compose existentes são isoladas por `ComponentActivity`. `MainActivity` ainda é `android.app.Activity`; não basta anexar nela um `ComposeView` sem owners de lifecycle/saved state. O próprio `OndaComposeExperiment` documenta essa fronteira.

Na tela Compose de diagnóstico, a atualização usa `LaunchedEffect` com loop de dois segundos. Não há pausa explícita por estado STARTED nesse loop; deve-se medir e verificar seu ciclo de vida ao cobrir a Activity. Não foi demonstrado vazamento ou custo elevado nessa tela.

Para a Etapa D, o candidato inicial é uma política isolada, como `MusicScanPolicy.java`, somente se a revisão confirmar benefício de manutenção e compatibilidade com o harness de testes Java. Exigir paridade com o código original e ABI Java antes da conversão. Uma eventual interface Compose deve ter escopo pequeno e benefício verificado; esta auditoria não autoriza trocar a Biblioteca por uma tela experimental nem promete fluidez por simples conversão de linguagem.

## 7. Investigação preliminar das capas

### Lacuna demonstrável no catálogo automático

`MediaStoreCatalogSource.kt:73–79` publica identidade, tags leves e referências, mas não preenche `nativeArtwork` nem uma URL de miniatura. `LibraryEngine.enrichPending`, em `LibraryEngine.java:192–207`, trata documentos SAF e chama `readCatalogMetadata`; esse método chama `enrich(..., false)` em `AndroidMusicDiscovery.java:248`, sem carregar imagem.

Na apresentação, `materialize`, em `app.js:196–202`, só escolhe `native-art/<id>.jpg` para referências nativas quando `nativeArtwork` é verdadeiro. Os demais registros recebem a arte local padrão. O ensaio com registros nesse formato exibiu `assets/local-orbita.svg` nas primeiras linhas.

**Conclusão limitada:** um novo registro descoberto por esse caminho pode ficar sem solicitar sua capa, mesmo que o arquivo a tenha. Um registro antigo já marcado com arte pode preservá-la pelo merge. O ensaio web confirma a decisão da apresentação; não testa a imagem incorporada de um FLAC real no Android.

### Caminhos com critérios diferentes

| Origem/rota | Comportamento atual | Implicação |
|---|---|---|
| Pastas / `AudioArt.listThumb` | Miniatura de 192 px; `loadThumbnail` primeiro, imagem incorporada como fallback | Uma miniatura existente de qualidade baixa pode impedir a tentativa da imagem incorporada |
| Adição rápida / `native-art` | `nativeArtwork=true` antes da geração; geração sob demanda em 512 px enquanto `quickImport=true` | A flag não comprova que já há um arquivo de capa válido |
| Enriquecimento completo | `MediaMetadataRetriever`, JPEG 86, limite final de 512 px | Player e miniaturas compartilham um arquivo que pode ter resolução insuficiente para o tamanho físico de exibição |
| Abrir de outro app | `ExternalOpen.writeArt`, amostragem com limite nominal de 1.024 px, JPEG 88 | Outra política de resolução para o mesmo áudio |

Em `AndroidMusicDiscovery.java:297`, a amostragem por potências de dois até ficar abaixo de 768 pode reduzir algumas imagens para menos de 512 px antes do redimensionamento final. Por exemplo, uma capa de 1.536 px resulta em 384 px. É um efeito verificável do algoritmo, sem concluir que todo arquivo usa esse caminho.

### Cache, concorrência e diagnóstico

- `AudioArt` tem LRU de **8 MiB de bytes JPEG codificados**, não de memória total de bitmaps, e cache negativo de até 2.048 chaves.
- A chave é `tamanho|URI`, sem revisão/tamanho/data do arquivo. O cache negativo não tem TTL; persiste até expulsão ou reinício do processo. Exceções de provider, permissão e leitura viram `null`, assim como ausência normal de capa.
- A rota de miniatura anuncia cache de 24 horas sem revisão na URL. O arquivo persistido `art/<id>.jpg` também não carrega uma chave explícita de revisão.
- Não há coordenação por chave envolvendo toda a geração; requisições concorrentes podem repetir decodificação/gravação. Não houve medição física do pico de memória nem demonstração de corrupção.
- `native-art` só gera a imagem ausente automaticamente quando a referência está marcada como adição rápida. Os outros caminhos dependem de já existir o arquivo.
- Media3 continua responsável pela reprodução. Nesta base não foi identificado um fallback do carregador visual usando seus metadados de imagem. Isso não é evidência de defeito do decodificador FLAC/MP3.

A correção deve evoluir o sistema existente: solicitar a capa nos caminhos que hoje não a pedem, separar ausência de falha temporária, invalidar por revisão, escolher tamanho por contexto/densidade e limitar decodificação concorrente. Só acrescentar um fallback para um formato de imagem/tag após reproduzir uma falha concreta. Não ler capas de toda a coleção no caminho crítico da descoberta.

## 8. Erros, estabilidade e regressões

Existe diagnóstico de reprodução e latência do Explorer, com até 30 amostras em memória, sem nomes/caminhos no snapshot. `LibraryIoWorker` registra a classe da exceção, mas muitos pontos de metadados/capas capturam falhas silenciosamente. Falta distinguir imagem ausente, acesso negado, provider temporariamente indisponível, imagem inválida e falha de escrita.

`NativeExplorer.java:219,237,258,282` compõe `lastError` com classe e `e.getMessage()` e devolve esse texto à interface. A mensagem do provider pode conter caminho privado. Isso é um risco de diagnóstico local a corrigir com códigos e campos permitidos; não foi encontrado envio remoto nessa implementação.

| Validação | Resultado e origem |
|---|---|
| Testes JS executados nesta auditoria | **297 aprovados**, 0 falhas |
| Integração JSDOM executada | Aprovada; persistência, vínculos, filas, playlists e referências |
| Fluidez/gestos no navegador | Teste original e instrumentação aprovados |
| Catálogo no navegador | Deltas espontâneos, commit/ack, replay, edições e indisponibilidade aprovados com providers simulados |
| Pastas 1.0.3 no navegador | Aprovado |
| Explorer 2 no navegador | Aprovado; fila de 1.105 itens, navegação concorrente e reinício |
| Movimento/interface no navegador | Aprovado |
| Teste standalone `library-engine-browser.cjs` | **Falhou**: timeout de 30 s em `#library-engine-flac` oculto; mesma incompatibilidade já registrada no relatório da build 42 |
| Compilação Android | CI histórica da base confirmada como aprovada; não recompilada nesta etapa |
| Testes nativos/lint da base | Relatório histórico: **224 aprovados**, 0 falhas/ignorados; lint **0 erros, 81 avisos e 1 hint** |

Os resultados nativos não são execuções novas desta auditoria. A falha do script legado não prova falha do fluxo no aparelho; também não pode ser contabilizada como aprovação. Deve-se recuperar sua cobertura real, incluindo as expectativas posteriores ao seletor, sem apenas pular a ação que falha.

Não foram encontrados registros de issues pela consulta realizada ao repositório. Os problemas recentes considerados vêm do relato da InterBus, do histórico e dos relatórios versionados: capas ausentes/baixa qualidade, versões posteriores consideradas instáveis e o teste legado incompatível. Não há Logcat de crash/ANR atual que permita declarar uma causa física específica.

## 9. Plano priorizado — sujeito à aprovação por etapa

| Etapa/prioridade | Ação proposta | Evidência/critério de aceite |
|---|---|---|
| B / alta | Diagnóstico local com códigos, origem, duração e resultado; sanitizar `lastError`; distinguir cancelamento/ausência de falha | Testes sem URI/caminho privado, sem telemetria remota; contadores limitados e sem spam de logs |
| B / alta | Medir e reduzir buscas repetidas na aplicação de lotes; reutilizar mapas por operação quando útil | Mesma persistência/ack/IDs, comparação por tamanho de coleção, sem trabalho novo na main thread |
| B / alta | Recuperar o teste legado e manter cobertura completa de biblioteca/playlists | Cenários funcionais aprovados; sem simplesmente remover expectativas |
| B / condicionada | Medir SQL, desserialização, fila e inicialização Android antes de alterar armazenamento/agendamento | Perfetto e contagem de queries/bytes; manter cancelamento, migrações e journal |
| C / máxima | Atualizar linhas da Biblioteca por ID, manter foco e âncora; evitar substituir todo o prefixo ao favoritar | Reutilização demonstrada dos nós não alterados; menor custo no mesmo roteiro e ausência de regressão visual |
| C / alta | Invalidar agrupamentos por revisão e renderizar somente partes afetadas | Tags, artistas, álbuns, playlists e favoritos corretos após mudança; sem cache obsoleto |
| C / alta | Refinar transições existentes depois de reduzir trabalho síncrono | Mesmo comportamento de gestos/temas, redução de movimento física, sem comando de áudio extra |
| D / seletiva | Migrar política/componente isolado com benefício explícito; revisar lifecycle das telas Compose existentes | Compilar/testar após cada mudança, paridade e commit reversível; sem reescrever a Biblioteca |
| E / máxima | Corrigir a lacuna da solicitação de capa do catálogo e o tratamento de flags/arquivo ausente | Capa no mesmo arquivo em Biblioteca, Pastas, miniplayer e player; sem leitura integral antecipada da coleção |
| E / alta | Cache por revisão, retentativa de falhas temporárias, dimensões por contexto e geração coordenada | Fixture de erro transitório, alteração da capa na mesma URI, imagens grandes e controle de memória |
| E / obrigatória | Regressão integrada, compilação/testes/lint e validação física | FLAC/MP3, background, Audio Lab, Labs, temas, filas, playlists, grants e pastas favoritas preservados |

Sugestão de divisão de commits: diagnóstico/sanitização; recuperação da cobertura legada; otimização medida de lote; reutilização de linhas; invalidação de agrupamentos; migração isolada; solicitação de capas; revisão/cache de imagens. Cada implementação só entra na etapa autorizada. A ordem B–E não foi antecipada nesta auditoria.

## 10. Riscos e validação física necessária

Não tocar no motor Media3/ExoPlayer, DSP/Audio Lab, serviço/notificação, reprodução em segundo plano ou compatibilidade FLAC/MP3 para resolver um problema da apresentação. Preservar IDs, aliases, tombstones, journal/acks, banco existente, IndexedDB, playlists, favoritos, grants e pastas salvas. Uma otimização que descarta indisponíveis como excluídos é inaceitável.

Reutilização de DOM precisa preservar ordem, foco, acessibilidade, menus abertos, rolagem e eventos. Cache por revisão precisa cobrir edições/movimentos e não usar nome como identidade. Aumentar toda capa para alta resolução de forma indiscriminada pode aumentar memória e I/O; a resolução deve acompanhar o uso.

O protocolo físico proposto é usar a mesma coleção e aparelho/versão da WebView em base e candidata; repetir cold/warm start, abrir Biblioteca/Pastas, rolar enquanto chegam deltas, favoritar, alternar faixas e abrir/recolher o player. Capturar Perfetto/FrameTimeline, p95/p99 de frames, tempo até primeiro conteúdo, consultas e memória após aquecimento/GC e após ciclos de navegação. Tratar 60 Hz e a frequência configurada do aparelho explicitamente.

Validar MP3 com ID3/APIC e FLAC com imagem incorporada real, diferentes tamanhos e formatos, ausência legítima de capa, imagem inválida, alteração na mesma URI, SD removido/reconectado, grant revogado/reconcedido e Android API 26–29/30+. Testar temas existentes, rotação, acessibilidade, notificação/tela bloqueada e reprodução com o app fechado. Nenhum desses cenários físicos foi marcado como aprovado nesta etapa.

**Entrega encerrada na Etapa A. Aguardar autorização da InterBus antes de qualquer alteração de implementação.**
