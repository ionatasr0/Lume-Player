# Onda V2 — Etapa 6: Fila

Branch `v2/etapa-6-fila`. Continuação da prévia aprovada, com autorização do usuário para registrar a origem das adições manuais. Esta versão conclui a pendência funcional da seção Adicionadas por você; a aceitação física no aparelho permanece pendente.

## Comportamento entregue

- Cartão Tocando agora com capa, título, artista e estado de reprodução/pausa.
- Adicionadas por você identifica somente faixas incluídas por uma ação explícita de adicionar faixa/pasta ou reproduzir a seguir.
- A seguir mostra o contexto de pasta apenas quando as faixas da sequência restante compartilham uma origem de armazenamento conhecida. O contexto continua visível após uma seção manual.
- Os grupos seguem a ordem real da fila, inclusive após mover e embaralhar. Adicionar à fila continua inserindo no fim; Reproduzir a seguir mantém a inserção existente após a atual. Não há uma ordenação apenas visual ou uma nova prioridade oculta.
- Remover, teclado, arraste, Limpar e Ver fila completa permanecem disponíveis. Limpar conserva a faixa atual e remove as marcações.
- Iniciar uma nova sequência de pasta, artista ou playlist limpa as marcações anteriores. Reordenar e embaralhar preservam a origem dos IDs ainda presentes. Excluir um arquivo/remove-lo da fila também remove sua marcação.
- Player fixo, gesto de recolher, menu, letras, temas e layouts horizontais da Etapa 5 preservados.

## Marcação e restauração

A marcação é um sidecar versionado nas configurações web: `queueProvenance={version:1,queue:[IDs],manual:[IDs]}`. Apenas ações explícitas acrescentam IDs manuais; a propriedade interna `manual` que já era usada para reordenação não é tratada como prova de adição.

A restauração exige versão e estrutura válidas e o mesmo conjunto de IDs da fila correspondente. Isso permite restaurar uma fila embaralhada sem inferir adições pela ordem. IDs ausentes são descartados; dados antigos, inválidos ou pertencentes a outra fila não são convertidos em marcações.

Filas antigas sem essa informação não são classificadas retroativamente. As novas adições passam a ser identificadas e podem ser restauradas. Filas temporárias de Pastas/Abrir com Onda seguem a política existente: não sobrescrevem o bookmark e as marcações da fila durável anterior.

Nenhuma marcação é inserida nos objetos das músicas, tags, arquivos, banco ou comandos enviados ao motor. `queue.js`, Media3/ExoPlayer, DSP, notificações, fontes nativas, build e workflows permanecem intactos. Não houve migração para Compose.

## Arquivos desta conclusão

- `android-queue-pages.js`: snapshot/validação da proveniência e apresentação de grupos sem reordenar IDs.
- `app.js`: captura das ações explícitas, restauração e persistência local, limpeza em novas sequências e preservação em reordenações.
- `queue-ui.js`: títulos de grupos, contexto da sequência e atualização das marcações sem recriar linhas/capas.
- `player-pages.css`: títulos e contexto das seções, usando os tokens oficiais.
- `tests/queue.test.js`: snapshot, restauração compatível, dados antigos/ inválidos, limpeza e origem de pasta sem influência de adições manuais.
- `tests/interface-fluidity.test.js`: títulos de grupos seguem a fila real e preservam os nós quando as marcações mudam.
- `tests/integration/beta10-player-browser.cjs`: adição real pelo menu da biblioteca, restauração após reload com bookmark nativo correspondente, shuffle, remoção, Limpar e reinício de sequência. A ponte simulada passou a guardar a fila/corrente dos comandos, em vez de sempre devolver o bookmark inicial.

## Validação local

- 314 testes JavaScript aprovados, zero falhas.
- Integração JSDOM aprovada.
- Player/fila em 12 combinações de tema/tamanho aprovados, incluindo horizontal.
- Adição manual não interrompe a faixa atual; a marcação e a seção correspondente sobrevivem ao reload com fila compatível.
- Shuffle preserva a origem, remover/Limpar a eliminam e uma nova sequência limpa as marcações anteriores.
- Fila de 1.000 músicas: preservação das linhas sobreviventes, imagens e foco durante pausa e avanço confirmada no teste de fluidez em Chromium.
- Teste unitário de grupos intercalados: a ordem da fila não muda e as imagens existentes são preservadas.
- Sintaxe JavaScript e `git diff --check`: aprovados.

Os testes de navegador usam uma ponte de áudio simulada. Não houve teste físico no M34, reprodução real de MP3/FLAC, notificações ou medição de FPS/PSS do Android nesta sessão. A versão mantém o motor anterior, mas esses cenários devem ser confirmados no aparelho.

## Compilação e artefato final

Commit compilado: `fe3f106966d6c8209d90e33276f40c5bee5739bf`.
Árvore fonte local/remota: `d40505a29e4d5252dcda70992a9855a3f0692646`.
CI aprovada: https://github.com/ionatasr0/Onda-Player/actions/runs/40488104754.

- 314 testes JavaScript e integração aprovados.
- 236 testes nativos aprovados, zero falhas e ignorados.
- Dez scripts de navegador aprovados, incluindo a marcação/restauração manual e a regressão de fluidez.
- Debug/release e lint aprovados: zero erros, 84 avisos e 2 hints.
- BUILD SUCCESSFUL in 2m 47s.
- Assinatura APK v2 verificada na CI, um signatário. Digests dos ZIPs de APK/relatórios conferidos localmente antes da extração.

APK: `Onda-Player-V2-Etapa6.apk`, 14648730 bytes.
SHA-256: `fc4d1890b5dee3ea141ca73736bdf276fb8125f604c213ad777e94c608879f1d`.
Artefato: https://github.com/ionatasr0/Onda-Player/actions/runs/40488104754/artifacts/12725614742.

Versão, applicationId e chave de teste da base preservados. A atualização final deste relatório não altera o código compilado. A pendência de autorização/marcação da prévia foi resolvida nesta implementação; a validação física no M34 continua pendente.
