# Library Experience 2.0 — Etapa B

## Base e escopo

Branch experimental: `feat/library-experience-2`, com a Etapa A (`a219aa05554c0710ed28068bc37fac3bf154955d`) sobre o Explorer 3 aprovado (`16bdcd9aa1af1feaed1d470293be0b54a65de7d5`). As branches remotas foram conferidas antes de implementar; não havia código mais recente no Explorer. A main histórica não foi usada.

Android **1.0.3, versionCode 42**; shell **1.9.6**. Código validado: `67ea9d656501a308f79cee9204f965b65a78eb0b`. CI final aprovada: https://github.com/ionatasr0/Onda-Player/actions/runs/40213180502. Esta entrega implementa B; não antecipa a nova organização visual de C nem a movimentação do Explorer 4.

## Implementação

- Catálogo MediaStore e SAF no **mesmo `onda-library-index.db`**, migrado sem apagar folders, documents ou membership. Versão 3 também aceita o esquema experimental 2 e preenche IDs preservando registros e journal.
- `LibrarySyncCoordinator`: ContentObserver do MediaStore e das árvores conhecidas, debounce de 650 ms, uma fila de I/O, conferência periódica de cinco minutos enquanto a Activity está ativa e retomada ao retornar. Observar uma mudança não executa consultas na main thread.
- `LibraryIoWorker`: consumidor serial de corrotinas em Dispatchers.IO. A pausa suspende novos agendamentos e cancela queries ativas; a destruição remove observers e drena o fechamento do banco.
- `MediaStoreCatalogSource`: primeira leitura leve de metadados do Android, sem abrir áudio, calcular hash integral ou copiar arquivos. Não exige seleção/importação por música após a autorização de leitura.
- API 30+: versão e geração por volume, janela de geração com limite superior e paginação por `_id`. Uma retomada com geração inalterada não reenumera o armazenamento. Alterações de versão reiniciam o checkpoint; IDs reciclados não são ligados por nome.
- Exclusões: reconciliação separada e leve dos IDs presentes. Uma linha apagada não aparece na consulta de gerações. Só uma consulta completa e autorizada pode marcar ausências; permissão revogada, cursor nulo e cartão desmontado preservam os registros como indisponíveis.
- API 26–29: consultas leves após notificação ou intervalo, sem depender de gerações nem ler os bytes dos áudios. Não há varredura disparada por simplesmente abrir a aba Biblioteca.
- SAF: preserva grants e documentos anteriores, reutiliza tamanho/data/versão, remove hashing integral da descoberta e publica referências antes do enriquecimento de tags. Tags são lidas posteriormente, sem capas nem cópia de áudio nesse caminho. Providers sem notificações confiáveis têm conferência periódica e atualização manual.
- Catálogo, publicação de deltas e checkpoint são persistidos em transação. O journal sobrevive a reinício e reapresenta lotes não confirmados. A interface confirma **o intervalo exato de cada lote depois do commit no IndexedDB**, sem descartar um lote anterior que falhou.
- Envio limitado aos deltas ainda não enviados naquele ciclo. Enriquecimento não reenvia continuamente todo o catálogo. Atualizar manualmente reconstrói a projeção completa, inclusive para restaurar músicas ocultadas anteriormente ou recuperar o armazenamento web.
- Identidade: preserva IDs registrados; aliases SAF/MediaStore exigem equivalência oficial do provider. Normaliza mapeamentos da tabela Files/volume externo agregado para a tabela Audio e o volume específico. Nome igual não une arquivos; fingerprints quick não são usados como prova de integridade ou de bytes iguais.
- Playlists: restauração e edição mantêm referências ainda não indexadas ou temporariamente indisponíveis, ordem e capas. Edições pessoais continuam usando o merge existente; tombstones de músicas removidas continuam filtrando ID, hash e URI.
- Descoberta automática começa ativa quando não há preferência anterior. Um false já salvo é preservado e recebe explicação reversível nas Configurações. O escopo anterior continua valendo: Music/Download ou todo o aparelho, mais as pastas autorizadas. Não se solicita permissão sozinho nem MANAGE_EXTERNAL_STORAGE.
- As buscas silenciosas antigas deixam de competir com o coordenador quando o APK oferece o novo catálogo. A busca manual antiga continua disponível como recuperação.

Não houve alteração do ExoPlayer/Media3, Audio Lab, renderizador de letras, atalhos de pastas, temas ou identidade visual. O registro temporário e a fila de reprodução direta do Explorer permanecem independentes da inclusão na biblioteca.

## Arquivos alterados

| Área | Arquivos relativos à raiz |
|---|---|
| Kotlin nativo, diretório app/src/main/kotlin/com/interbus/ondaplayer | LibraryCatalogRepository.kt, LibrarySyncCoordinator.kt, LibraryIoWorker.kt, MediaStoreCatalogSource.kt |
| Java nativo, diretório app/src/main/java/com/interbus/ondaplayer | LibraryEngine.java, NativeMusicFiles.java, AndroidMusicDiscovery.java, MainActivity.java |
| Shell, diretório app/src/main/assets/www | android-library-engine.js, android-welcome.js, app.js, playlist-ui.js, index.html, sw.js |
| Versões e CI | app/build.gradle, app/src/main/AndroidManifest.xml, package.json, .github/workflows/build-apk.yml |
| Testes nativos | app/src/test/kotlin/com/interbus/ondaplayer/LibraryCatalogTest.kt |
| Testes web | tests/library-engine.test.js, tests/playlists.test.js, tests/onda-polish.test.js, tests/onda0141.test.js, tests/integration/library-catalog-browser.cjs |
| Evidência e relatório | docs/performance/library-experience-2-stage-b-browser.json e este arquivo |

Nenhuma dependência nova foi adicionada; reutiliza as corrotinas já incluídas no Explorer 3.

## Testes e compilação

Resultados locais: **297 testes JavaScript aprovados**, integração JSDOM aprovada e novo teste Chromium `library-catalog-browser.cjs` aprovado. O teste cobre deltas espontâneos do observer com bridge simulada, persistência e confirmação de lotes, reinício/replay, edições pessoais, arquivo ausente/reaparecido, referências de playlist e ausência de comandos de reprodução emitidos pela descoberta.

A suíte nativa acrescenta casos de migração, rollback, durabilidade após reabrir o banco, confirmações fora de ordem, cache, cancelamento, descoberta sem abrir áudio, arquivo removido/reaparecido, permissão revogada, IDs antigos, aliases, gerações, mudança de versão, pending/trash, cartão desmontado, SAF após reinício, debounce/lifecycle, consumidor serial em I/O e restauração explícita da projeção.

**CI final aprovada no commit acima:** debug e release compilados; **224 testes nativos aprovados**, zero falhas/ignorados, incluindo **19 LibraryCatalogTest**. Os 297 testes JS, a integração JSDOM e a seleção de navegador do workflow passaram. Letras, atalhos, Explorer e Audio Lab continuam nas suítes de regressão. Lint: **0 erros, 81 avisos e 1 hint**; não se declara ausência de avisos.

APK experimental: `Onda-Player-1.0.3-Library2-EtapaB-build42.apk`, **13.967.384 bytes**. SHA-256: `9c7b60ac4492ec2ce3854c4ab28d32a072c70873fc30ff8d244a15e77d54c276`. O digest do ZIP do artefato e o SHA do APK foram verificados contra a metadata da CI e SHA256SUMS.txt. Estes resultados são automatizados; a validação física permanece pendente.

### Teste legado com incompatibilidade anterior

O script standalone `tests/integration/library-engine-browser.cjs`, fora da seleção atual de CI, falha ao tentar marcar `#library-engine-flac` com o menu fechado. A falha foi reproduzida também em checkout isolado de `a219aa0`, antes desta implementação. Não foi usada como evidência de sucesso, e o script foi mantido intacto. Tentativas locais de atualizar os seletores ainda encontraram expectativas antigas de faixas ausentes/fila; foram descartadas. A nova integração de catálogo e os testes selecionados da CI cobrem os fluxos desta etapa. Revisar esse script completo na estabilização, sem classificar a falha anterior como regressão nova demonstrada.

## Medição disponível

Teste real do shell em Chromium headless 153.0.8010.0, viewport 390×844, 2.000 faixas e fila de 1.000 itens, com transporte e armazenamento nativos simulados:

| Operação | Mediana local |
|---|---:|
| Navegar para Biblioteca | 12,4 ms |
| Navegar para Pesquisar | 16,0 ms |
| Atualizar consulta | 16,8 ms |
| Atualizar fila visível | 0,5 ms |

Nós da fila e foco foram preservados. Gesto: 60 movimentos, 0 leituras de retângulo, 1 de altura, 24 mutações de estilo. Evidência bruta no JSON versionado. São durações JS de uma execução; a diferença em pesquisa em relação à auditoria (13,7 ms) exige mais repetições para ser interpretada. Não é evidência de uma melhoria de fluidez nem de regressão sustentada, e não mede o custo físico do MediaStore.

**Não há medição no M34, Perfetto/FrameTimeline, latência acústica ou comprovação de 60 FPS.** As verificações de número de queries e de zero aberturas de áudio nos providers simulados demonstram comportamento de descoberta, não tempos reais do aparelho.

## Riscos e próximas etapas

- Permissão de áudio é necessária para descoberta MediaStore; textos/letras continuam exigindo os grants apropriados do Explorer 3.
- Providers SAF opacos que não fornecem equivalência oficial podem manter origens distintas. Não se promete deduplicar cópias físicas diferentes sem ler seus bytes; não se usa nome como aproximação.
- Datas/tamanhos desconhecidos em SAF exigem nova verificação. Eventos genéricos podem exigir enumeração leve de IDs; geração não substitui essa reconciliação.
- Mover externamente preserva playlists quando o Android mantém o ID. Mudança de URI/ID sem equivalência comprovada deixa a referência antiga indisponível. Movimentação rastreada com preservação de identidade pertence ao Explorer 4, ainda não implementado.
- A política histórica de pastas/exclusões foi preservada. O escopo não se amplia silenciosamente; arquivos fora de Music/Download aparecem quando o usuário escolhe todo o aparelho ou autoriza suas pastas.
- Validar em aparelho API 26–29 e 30+, downloads reais, SD, grants, MP3/FLAC e mudanças durante reprodução. Nenhum arquivo original é apagado por esta etapa.
- Etapa C: cartões de pastas favoritas, playlists e navegação musical na ordem solicitada; remoção visual e de rotas da seção Vídeos. **Vídeos ainda não foram removidos nesta Etapa B.**
- Etapas D/E: fluidez e memória com traces Android, validação física e revisão da integração standalone legada.
