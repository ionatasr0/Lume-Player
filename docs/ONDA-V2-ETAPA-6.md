# Onda V2 — Etapa 6: Fila (entrega parcial)

Branch `v2/etapa-6-fila`, cumulativa sobre a Etapa 5 `32f8d41d28133104a035596ee54b43529e74fd81`. A referência `V2 · Fila-html (1).zip` foi consultada antes da implementação. A interface continua WebView. Player, gestos, fundo e alinhamento corrigidos na Etapa 5 são preservados.

## Aplicado

- Cabeçalho Fila com Voltar e Limpar.
- Cartão Tocando agora, com capa, título, artista e estado real de reprodução/pausa.
- Lista A seguir. O contexto mostra uma pasta somente quando todas as próximas faixas possuem a mesma origem de armazenamento conhecida; fontes ausentes ou misturadas não recebem uma pasta inventada.
- Remover, arrastar e ordenar com teclado continuam utilizando os comandos existentes. As próximas faixas são exibidas na ordem real de reprodução, sem reordenar apenas visualmente.
- Limpar mantém a música atual e elimina as outras entradas da fila, sem excluir arquivos, pausar, avançar ou buscar a faixa atual.
- Ver fila completa permite acessar faixas anteriores. A visualização padrão mostra as próximas; o acesso às anteriores não foi removido.
- Temas e tamanhos horizontais/verticais preservados, com rolagem apenas na lista.

## Arquivos

- `queue-ui.js`: apresentação V2, cartão atual, contexto, visualização completa e ligação de Limpar, preservando o controlador de arraste e o caminho de atualização leve existente.
- `android-queue-pages.js`: função pura `queuePresentation` para separar atual, anteriores e próximas e validar a pasta comum. Não escreve na fila.
- `player-pages.css`: layout, superfícies e controles com os tokens oficiais, sem novas cores fixas.
- `index.html`: cabeçalho e marcação da fila V2.
- `app.js`: uma ligação de interface `onClear` chama `commitQueue` já existente, preservando o ID atual. Não há novo algoritmo de transporte.
- `tests/integration/interface-fluidity-browser.cjs`: valida a lista de próximas sem contar novamente a faixa do cartão, a preservação dos nós sobreviventes e o foco em fila longa.
- `tests/queue.test.js`: apresentação sem alteração da ordem e recusa de origem inventada.
- `tests/integration/beta10-player-browser.cjs`: testes da fila em 12 combinações, remoção, teclado, arraste e Limpar com comparação de comandos e preservação da música atual.
- `tests/integration/library-engine-browser.cjs`: atualização do cabeçalho com Limpar e acesso às faixas anteriores por Ver fila completa.

Não foram modificados `queue.js`, núcleo de áudio/DSP, Media3/ExoPlayer, fontes nativas, banco, permissões, build ou workflows. Nenhuma tela foi migrada para Compose.

## Pendente: Adicionadas por você

A implementação atual guarda IDs e ordem. `baseQueue` também é reescrita quando há operações manuais e não prova quais IDs foram adicionados pelo usuário. Não é possível distinguir corretamente uma adição manual de uma fila iniciada por pasta/playlist olhando apenas a posição ou a diferença entre essas listas.

O mapa V2 exige consulta antes da mudança de lógica necessária à marcação da origem. Por isso esta entrega NÃO cria rótulos fictícios nem declara concluída a seção Adicionadas por você.

Proposta para aprovação: registrar IDs de adições manuais como metadados de interface em `app.js`/configurações web, diretamente nos pontos explícitos de adicionar faixa/pasta; limpar essa marcação ao iniciar uma nova sequência; preservá-la ao reordenar e removê-la ao excluir/limpar entradas. Na restauração, usar apenas marcações ainda compatíveis com a fila correspondente. A seção poderá então mostrar somente adições comprovadas. `queue.js`, IDs de músicas, arquivos do usuário e motor permanecem intactos. Qualquer prioridade especial precisa corresponder à ordem real enviada ao motor, não apenas à posição visual.

## Validação local

- 309 testes JavaScript aprovados, zero falhas.
- Integração JSDOM aprovada.
- Player e fila em Chromium: 12 combinações de três temas e quatro tamanhos, incluindo horizontal. Sem overflow da página; a lista possui rolagem própria.
- Teste de remover, mover com teclado e arrastar: ordem do DOM acompanha a fila real.
- Limpar mantém o ID atual na fila e o mesmo cartão, desabilita o botão quando não há outras faixas e não acrescenta play/pause/seek/stop aos comandos.
- Regressão do player da Etapa 5: menu, letras, EQ, origem, rotação, gesto de recolher e ausência de rolagem preservados.
- Integração da biblioteca/gerenciamento e da fila completa: aprovada.
- Sintaxe e `git diff --check`: aprovados.

A ponte de áudio dos testes de navegador é simulada. Não houve teste físico no M34, reprodução real MP3/FLAC, notificações ou medição de FPS/PSS nesta sessão.

## Ajuste encontrado na regressão remota

A primeira execução de navegador falhou porque o teste de fluidez ainda contava a faixa atual dentro da lista de próximas (1.000 em vez de 999). A separação da lista também tornou importante preservar os nós sobreviventes quando uma faixa passa para o histórico. O renderer V2 foi ajustado para reconciliar por ID, manter as imagens/controles existentes e evitar medições de todas as linhas ao avançar a faixa. O teste atualizado confirma preservação de foco e identidade, não apenas a nova contagem. A execução inicial não é contabilizada como aprovação final.

## Resultado final confirmado

Commit compilado: `8a909184d0f4b8c6aec6e37c5b8ccc7b9ea0fea6`.
Árvore fonte local/remota idêntica: `a76bd4ed00d53e4ddb291e83fae10c77e6ba49c1`.
CI final aprovada: https://github.com/ionatasr0/Onda-Player/actions/runs/40481080249.

- 309 testes JavaScript e integração aprovados.
- 236 testes nativos aprovados, zero falhas e ignorados.
- Job de navegador com dez scripts aprovado, incluindo fluidez, fila, biblioteca e player.
- Debug/release e lint aprovados. Lint: zero erros, 84 avisos e 2 hints.
- BUILD SUCCESSFUL in 2m 56s.
- CI verificou assinatura APK v2, um signatário. A verificação local de assinatura não foi executada: a ferramenta Android usada nas etapas anteriores já não estava disponível no workspace. Os logs da CI foram consultados diretamente.
- Digests dos ZIPs de APK/relatórios conferidos localmente contra o GitHub antes da extração.

APK: `Onda-Player-V2-Etapa6-Preview.apk`, 14647458 bytes.
SHA-256: `671916a363d4e75fe67ce29e625fb5149bff53d086977cd57db5039096cca6e6`.
Artefato: https://github.com/ionatasr0/Onda-Player/actions/runs/40481080249/artifacts/12723062570.

Versão, applicationId e chave de teste da base preservados. Esta entrega é parcial por causa da pendência de origem manual descrita acima; não se declara a Etapa 6 integralmente concluída. A atualização deste relatório não altera o código compilado.
