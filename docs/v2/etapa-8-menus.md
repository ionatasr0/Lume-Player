# Onda V2 — Etapa 8: menus de toque longo

Base preservada: `v2/etapa-7-biblioteca`, commit `e1ffc9bf90056de89e13d704913e0fc5a281bfb9`.
Branch local: `v2/etapa-8-menus`.

## Resultado

Menus de músicas e pastas implementados na WebView, usando os HTMLs MenuMusica.dc.html e MenuPasta.dc.html e os três prints enviados. Mesma largura responsiva, escala tipográfica e espaçamento; altura varia com o conteúdo. Layout cabe em 320 px e na horizontal com rolagem interna quando necessária. O tema Escuro, AMOLED e Branco usa os tokens existentes. A capa real fornece a cor do cabeçalho da música; dados técnicos não são inventados.

Música: tocar a seguir, fim da fila, favoritar/desfavoritar, escolher ou criar playlist, ver álbum, ver artista, abrir pasta de origem, detalhes do arquivo, tirar da biblioteca e excluir do aparelho. Edição de informações, remoção de uma playlist e o acesso existente ao Vault permanecem em Mais opções.

Pasta: prévia das primeiras três músicas reais, contagem e duração; tocar, aleatório, tocar a seguir, adicionar ao fim da fila, favoritar/desfavoritar sem apagar faixas, fixar/desafixar no Início e detalhes. Acesso por toque longo nos cartões do Início, nas linhas do Explorer e nas Pastas favoritadas. Os botões ⋯ correspondentes abrem o mesmo menu.

A preferência de fixação usa o armazenamento local já existente. Fixações explícitas precedem os favoritos na grade de quatro cartões; isso evita que uma pasta fixada continue escondida após a quarta posição. Preferências nativas anteriores são migradas uma vez, preservando a escolha posterior de desafixar.

## Exclusão autorizada

Exceção nativa autorizada pelo usuário nesta conversa: expor a rotina existente de exclusão ao menu WebView, sem migrar telas para Compose.

`MainActivity.deleteMusicFile` abre o modo de ação de `OndaMusicFileActivity`. Esse modo não monta a tela Compose do gerenciador. Reutiliza MusicFileAccess, autorização do Android e a rotina existente de exclusão/lixeira. A WebView mostra primeiro a confirmação com o fundo desfocado; Cancelar e Voltar mantêm os dados. A Biblioteca e a fila só são atualizadas ao receber `__ondaFileManager` com `deleted: true`. Negar a autorização ou falhar não simula sucesso. Reprodução suspensa para uma exclusão cancelada é retomada.

O Android pode usar a lixeira em vez de exclusão imediata; o texto da confirmação explica essa diferença. As demonstrações e arquivos temporários sem acesso à rotina de arquivo não oferecem uma exclusão física falsa.

## Preservação

Sem alterações no motor de áudio/DSP, Library Engine, persistência de músicas, queue.js, core.js, nativo de reprodução, OndaPlayerActivity, build.py, sync_web.py, sw.js, workflows ou SHA256SUMS.txt. Apenas a ponte e o fluxo de exclusão existente receberam a exceção autorizada. Biblioteca da etapa 7 permanece aplicada.

## Validações

- `npm test`: 322 testes aprovados.
- `npm run test:integration`: aprovado.
- `tests/integration/v2-menus-browser.cjs`: aprovado; ações de música/pasta, ordem da fila, playlists, navegação de metadados, favoritos, fixação após reiniciar, cancelar/aguardar/confirmar exclusão e dimensões iguais em nove combinações de tema e viewport.
- `tests/integration/v2-library-browser.cjs`: aprovado; regressão das categorias, mosaicos, bordas de reprodução, playlists e 12 combinações de tema e viewport.
- Build Android: `assembleDebug`, `testDebugUnitTest` (238 testes, zero falhas) e `lintDebug` aprovados.
- APK assinado com a chave de teste existente; assinatura e alinhamento verificados. Os assets dentro do APK foram comparados byte a byte com os arquivos atuais.
- Inspeção visual dos menus e da confirmação por capturas do navegador.
- Testes novos de gesto: o toque de liberação não toca a pasta; deslizar cancela o toque longo; leituras atrasadas não sobrescrevem um menu novo.
- Teste anterior de prioridade dos cartões atualizado deliberadamente: fixados vêm antes das demais favoritas.
- Fixture de integração da Biblioteca atualizada para o novo menu e para responder à leitura real das pastas.

O navegador utiliza uma ponte Android simulada. Não representa teste em aparelho físico; autorização/lixeira e instalação devem ser conferidas no celular.

## Publicação

O envio inicial foi bloqueado pela revisão automática por exigir autorização explícita. O usuário autorizou a publicação em `ionatasr0/Onda-Player`, na branch `v2/etapa-8-menus`, em 27/10/2026. A branch preserva a etapa 7 como base; nenhuma alteração é aplicada automaticamente à main.
