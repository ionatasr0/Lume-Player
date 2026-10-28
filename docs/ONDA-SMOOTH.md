# Onda Smooth — auditoria e implementação

## Base

Branch inicial limpa: `labs/compose-total`, HEAD `353d289018b90647a120d2754785cf18ea46bf5b`. Branch experimental: `labs/onda-smooth`. A referência 1.0.3/build 42 foi mantida; o hash e o APK distinguem esta entrega. Não houve merge na principal.

A consulta às refs do GitHub confirmou Compose Total nesse HEAD e `labs/player-1.0` em `9ea070f190d5da143033e4c92c47d0a6473562e6`. A principal (`9b65864`) é anterior, e `v2/etapa-8-menus` permanecia em `6d39208`. O histórico da entrega anterior contém os trailers Original-Commit/Original-Author de Codex; a conexão GitHub registra Jonatas R. como autor da publicação. Não há evidência suficiente para atribuir commits ao Grok. Os componentes do Prompt 1 e os commits K1 incorporados foram preservados.

## Diagnóstico antes das mudanças

O player, letras, ferramentas, fila e miniplayer já estavam nativos. NativePlayerSession fornecia a mesma projeção do PlaybackService às duas superfícies. Os swipes eram detectores independentes que só disparavam uma ação ao soltar, sem deslocamento ou prévia. A abertura tinha fade/deslocamento de 48 dp; o menu aparecia diretamente. As letras já seguiam versos com LazyColumn e suspendiam o acompanhamento no arrasto manual. Home/Biblioteca tinham DOM persistente e posições de rolagem independentes, mas a entrada usava opacidade baixa e algumas animações de retorno não tinham um dono cancelável.

## Movimento e integração

- `OndaSmooth.kt`: deck lateral reutilizado no mini e na capa. Bloqueio de direção, limiar relativo à largura/densidade e velocidade, resistência nas bordas, cancelamento e retorno. Uma confirmação envia um comando; a seleção real do serviço decide o estado final. Um timeout devolve a superfície se a troca não for confirmada. Mudanças rápidas cancelam o movimento anterior.
- Próxima/anterior usam direção conhecida; avanço natural usa o próximo ID da projeção anterior com a mesma fila. Seleção direta e edição de fila sem direção têm entrada neutra. Capa e metadados são transportados em tuplas próprias. Progresso e botões continuam vinculados ao estado real, sem deslocamento lateral.
- A prévia usa capas adjacentes reais em cache e carga em I/O, com orçamento compartilhado de 12 MiB. O carregamento é chaveado por ID/revisão/tamanho; uma capa antiga não é reaproveitada para outro ID. Uma imagem maior já disponível atende tamanhos menores. A paleta continua calculada durante a carga da imagem, nunca por frame.
- A Activity existente do player recebeu janela transparente, sem animação Android concorrente. Um handoff em memória leva a geometria da superfície e da capa do mini. O fundo cresce dessa região e, com a visualização de capa ativa, uma única capa percorre o trajeto até a posição expandida. Os controles aparecem progressivamente. A superfície mini permanece instalada, visualmente oculta durante a expansão, com suas animações desativadas; não há segundo controlador ou sessão. Sem geometria válida (ou após rotação incompatível), o fundo entra a partir da borda inferior. O handoff é descartado ao fechar.
- O fechamento vertical acompanha o dedo, pode voltar à posição aberta e anima o retorno. A barra de progresso e a área rolável das letras ficam excluídas. O player continua sem rolagem de página.
- A capa principal vai a 100% ao reproduzir e a 94% ao pausar com graphicsLayer, mantendo o espaço de layout, proporção, títulos e controles. Trocas rápidas invertem o alvo da mesma animação. A capa reduzida nas letras não recebe esse efeito.
- Capa/letras usam crossfade na área existente. O verso ativo recebe transição curta de cor; a sincronização e a suspensão do acompanhamento ao rolar manualmente permanecem.
- Mais opções mantém altura de 94,5%, cabeçalho, ações, EQ primeiro e velocidades. Entrada/saída deslocam o painel e animam o scrim. Fechar, tocar fora, voltar ou escolher ação concluem a saída antes do callback. O cabeçalho admite arrasto para fechar/retornar, sem tomar a rolagem da lista.
- Home/Biblioteca continuam na WebView e no mesmo navegador. A transição da página de destino fica opaca desde o início e usa deslocamento menor; há um único dono cancelável para entrada/retorno. Rolagem, DOM, cache e mini nativo são preservados. O JavaScript modifica somente as telas web, sem animar componentes Compose.
- Movimento reduzido respeita a preferência existente e a disponibilidade de animadores do Android. Sem blur pesado ou novos loops decorativos; o vinil mantém a rotação anterior apenas quando elegível.

## Sistemas protegidos

Nenhuma alteração em PlaybackService, Media3/ExoPlayer, MediaSession, DSP, Audio Lab, Fade, banco, playlists, Library Engine, arquivos, Pastas V2 ou implementação da fila. Os pequenos ajustes em NativePlayerSession são de apresentação: direção de transição, limpeza das pistas de navegação e reaproveitamento do cache. Nenhum comando de áudio é emitido pela animação de abrir/fechar ou por play/pause visual; o swipe confirmado usa os comandos existentes.

## Arquivos

Novo: `OndaSmooth.kt`. Atualizados: `ExpandedPlayerScreen.kt`, `NativeMiniHost.kt`, `NativePlayerSession.kt`, `OndaPlayerActivity.kt`, `PlayerLyricsPanel.kt`, `PlayerToolsUi.kt`, `AndroidManifest.xml`, `styles.xml` e `navigation.js`. Testes: `OndaSmoothTest.kt`, `ExpandedPlayerTest.kt` e `navigation.test.js`.

## Validação e limites

- JavaScript: 328 testes aprovados, zero falhas; inclui navegação com trocas rápidas, destino opaco, cancelamento e restauração de rolagem.
- Integração JSDOM geral e entrada Compose: aprovadas. Sem seletor, fallback antigo ou comandos de transporte ao abrir.
- Android: 266 testes aprovados, zero falhas/erros. Os nove testes OndaSmooth cobrem limiares/velocidade, cancelamento, direção, troca rápida, interrupção de uma transição automática, escala visível por pixels, controles ancorados ao alternar letras e saída do menu com callback único. A suíte anterior de controles/seek, gestos verticais e nove combinações de dimensões/temas permaneceu aprovada.
- Gradle: assembleDebug, testDebugUnitTest e lintDebug concluídos; lint sem erros e com 90 avisos. Os dois avisos adicionais são sugestões de extensões KTX para os fundos transparentes, sem mudança funcional.
- APK: assinatura v2, zipalign de 4 bytes, assets web correspondentes às fontes e classes nativas principais presentes no DEX conferidos.

A primeira execução precisou reconstruir SDK/JDK/caches; uma compilação limpa resolveu DEX intermediários de um ambiente anterior. Um teste de captura precisou estabilizar a composição antes de controlar o relógio. As capturas intermediárias do handoff via Robolectric foram inconsistentes e não constituem validação visual dessa transição no aparelho; o teste confirma os controles ao final. A comparação visual da abertura/fechamento, especialmente vinil e rotação, continua pendente em hardware.

O retorno da fila e a recriação por orientação preservam a condição de player já expandido, sem repetir a abertura a partir do mini. Geometria antiga incompatível com a tela é descartada na animação de fechamento.

APK: `Onda-Player-Onda-Smooth-Experimental.apk`. 16,548,318 bytes. SHA-256: `3c947ed99664d629731afb22a18fc03e3ffdde920f2264e73e75319cd69666e0`.
 Não há aparelho conectado ao adb. Portanto não se pode afirmar 60 FPS, latência de abertura no M34, ausência de jank em hardware ou validação física de Bluetooth/tela bloqueada. O perfil de desempenho e a comparação física com o Compose Total permanecem necessários.
