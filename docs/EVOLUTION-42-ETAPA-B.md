# Onda Player — Evolution 42 — Etapa B

Otimizações estruturais e diagnóstico local · 26/10/2026

Esta etapa foi autorizada após a entrega da auditoria. O trabalho permanece em `labs/evolution-42`, descendendo da build 42 (`a7431834efef5b35ee346b30f9780be94f14b690`; código original compilado em `67ea9d656501a308f79cee9204f965b65a78eb0b`). Não houve reconstrução da Biblioteca ou de Pastas.

## Alterações implementadas

### Diagnóstico local, limitado e sem caminhos privados

`LibraryDiagnostics.kt` registra operação, resultado e duração monotônica. Mantém até **48 eventos recentes**, contadores com chaves de enumeração e nenhuma persistência ou comunicação remota. Os dados podem ser consultados em `status.diagnostics` na resposta já existente de `libraryStatus`.

Foram instrumentados sincronização, leitura MediaStore, enumeração SAF, metadados, miniatura do Android, leitura de imagem incorporada, gravação de capa e falhas do worker/importação. Os registros não recebem nome de música, ID de faixa, URI, caminho ou mensagem de exceção.

Ausência normal de imagem e cancelamento não geram aviso de falha. Falhas reais e operações concluídas que duram pelo menos **500 ms** podem gerar log local; o aviso é limitado a um por par operação/resultado a cada **10 segundos**, preservando os contadores. A enumeração SAF mede o processamento do diretório, incluindo os registros associados, e não somente o tempo do provider.

`NativeExplorer` passou a devolver mensagens fixas por categoria no campo `lastError`, eliminando as quatro concatenações de `Exception.getMessage()` que podiam expor caminhos privados. As mensagens normais para o usuário continuam indicando permissão, armazenamento ou interrupção.

Em `AudioArt`, esta etapa acrescentou **observação**, sem alterar resolução, preferência de fonte ou regras de cache. A correção das capas permanece na Etapa E.

### Aplicação dos lotes do catálogo

O planejamento anterior procurava ID e hash na coleção para cada entrada do lote. `planLibraryBatch` agora percorre a coleção uma vez, indexando **somente as chaves solicitadas pelo lote**. O espaço temporário acompanha o lote, sem criar um índice persistente nem dois mapas de toda a coleção. Lotes vazios, inclusive os que ficaram vazios após aplicar os registros de remoção, retornam sem enumerar as músicas.

A aplicação também encontra as posições em uma única passagem, depois da transação assíncrona. O mapa de posições contém apenas os objetos atualizados. Dois aliases que atualizam o mesmo registro no mesmo lote deixam a memória e o IndexedDB com a mesma revisão, sem escrever numa posição `-1` do array.

Foram preservados precedência de ID, primeiro vínculo por hash, ordem dos registros, deduplicação de entradas repetidas, IDs pessoais, metadados editados, capas escolhidas, proteção das cópias legadas, transação e confirmação do journal. O catálogo não comanda play/pause/seek.

### Recuperação da regressão legada

O script `library-engine-browser.cjs` voltou a executar até o fim. Ele agora abre e fecha o menu de filtro e usa seu rótulo clicável, acompanha a política já existente de ocultar arquivos indisponíveis da lista reproduzível e verifica que a referência/fila permanecem salvas. Também testa o reaparecimento antes de reproduzir a faixa recuperada. A expectativa da altura do progresso foi alinhada aos **4 px** definidos pelo tema da build 42, mantendo a verificação de alinhamento com o controle de seek.

Nenhuma dessas correções exigiu mudar a interface do aplicativo. Continuam as verificações de duas pastas, sobreposição/idempotência, tags pessoais, persistência, ausência/reaparecimento, filtro FLAC, remoção da pasta sem apagar registros, fila, próxima faixa/fim da fila, seek e redução de movimento. O script foi incluído na seleção obrigatória da CI.

## Comparação de desempenho

Ensaio pareado em Node **24.22.1**, com 50 entradas por lote, 25 amostras por implementação e seis aquecimentos. A ordem antes/depois é alternada. O roteiro carrega diretamente do Git o laço de planejamento da build 42 e compara seu resultado ao helper atual antes de medir.

| Tamanho da coleção | Antes: mediana | Depois: mediana | Antes: p95 | Depois: p95 |
|---|---:|---:|---:|---:|
| 2.000 faixas | 1,389 ms | 0,407 ms | 1,769 ms | 0,931 ms |
| 10.000 faixas | 7,082 ms | 0,741 ms | 11,455 ms | 1,234 ms |
| 50.000 faixas | 55,393 ms | 2,493 ms | 121,266 ms | 5,557 ms |

O planejamento ficou aproximadamente **3,4× / 9,6× / 22,2× mais rápido** nesse conjunto sintético. Esses números se aplicam somente ao planejamento síncrono do lote: não incluem IndexedDB, decodificação de imagens, MediaStore real, frames do Android ou tempo total de abertura. Não há alegação de ganho equivalente no aplicativo inteiro.

A evidência contém todas as amostras: [`performance/evolution-42-etapa-b-batch.json`](performance/evolution-42-etapa-b-batch.json). Reproduzir com `node tests/performance/library-batch.mjs`. O índice é temporário e limitado pelo lote; RAM/PSS e picos de memória no aparelho ainda não foram medidos.

## Commits verificáveis

| Commit | Mudança |
|---|---|
| [`933f6b1`](https://github.com/ionatasr0/Onda-Player/commit/933f6b14719d4c228e06987f9a9360bc505b3d99) | Diagnóstico limitado e sanitização dos erros de provider |
| [`184d9bd`](https://github.com/ionatasr0/Onda-Player/commit/184d9bdc1977079105c184ca10ce4e5741d0e5e6) | Planejamento dos lotes, teste de aliases e comparação reproduzível |
| [`7300819`](https://github.com/ionatasr0/Onda-Player/commit/7300819888e84f5883e7b0fd1445def5bb062367) | Regressão legada completa e inclusão na CI |
| [`d4f9bd5`](https://github.com/ionatasr0/Onda-Player/commit/d4f9bd5142b7f6f8995d3b5dcc6ebf55a7627298) | Proteção para lote vazio/totalmente filtrado e teste de ausência de enumeração |

## Validação

- **300 testes JavaScript aprovados**, sem falhas.
- Integração JSDOM aprovada: persistência, vínculos de originais, proteção de gravação, filas, playlists e favoritos.
- Navegador local: catálogo e cenário novo de dois aliases/canônico aprovados; script legado completo aprovado.
- [Primeira CI aprovada — 40333523475](https://github.com/ionatasr0/Onda-Player/actions/runs/40333523475), no commit `7300819`: debug/release, **228 testes nativos**, 0 falhas/ignorados, dez scripts de navegador e lint **0 erros, 81 avisos, 1 hint**. Os relatórios Gradle foram lidos para confirmar as contagens.
- [CI final aprovada — 40334990904](https://github.com/ionatasr0/Onda-Player/actions/runs/40334990904), no commit `d4f9bd5`: **300 testes JavaScript**, integração JSDOM, **228 testes nativos**, debug/release, os **dez scripts de navegador** e lint **0 erros, 81 avisos, 1 hint**. Os relatórios finais e os logs foram consultados; não há teste nativo ignorado.
- Os testes novos de diagnóstico cobrem limite de eventos, contadores, mensagens sem dados privados, ausência/cancelamento, limitação de logs e durações inválidas.

## Componentes preservados e limites

Não foram alterados o serviço/controlador de reprodução, Media3/ExoPlayer, DSP/Audio Lab, Onda Labs, temas, layouts, miniplayer ou player expandido. Nenhuma migração de banco ou nova política de importação foi introduzida. Os números de versão da base continuam iguais nesta branch experimental; eventuais artefatos da CI são experimentais e devem ser identificados pelo commit, não confundidos com o APK estável original.

Não houve migração de interface para Compose nesta etapa. A reconstrução das linhas da Biblioteca, identificada na auditoria, continua reservada à Etapa C. A ausência de capa no caminho automático, resolução e invalidação de cache continuam reservadas à Etapa E.

Continuam dependentes de dispositivo físico: regressão de FLAC/MP3 e reprodução em segundo plano, grants/SD reais, logs de leitura com providers reais, Perfetto/FrameTimeline, cold start, RAM/PSS e bateria. Os providers e o transporte dos ensaios de navegador são simulados.

**Etapa B concluída. Não iniciar a Etapa C sem autorização da InterBus.**
