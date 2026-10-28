# Refino de letras, gestos, fila e Home

Base limpa: `labs/onda-smooth`, commit `f72e2b687affaf39e060c91b9534a437ec3bef24`. Continuação em `labs/smooth-refinements`, sem merge na principal. O resultado do Compose Total e do Onda Smooth foi preservado.

## Alterações

- Letras: relógio de apresentação interpolado entre os snapshots reais, respeitando reprodução, pausa, buffering, velocidade e duração. O parser, as letras e os ajustes de sincronia existentes não foram alterados. A derivação do verso só muda a UI quando o verso/destaque muda, sem recompor a lista a cada atualização do relógio.
- O verso ativo se mantém numa âncora de leitura a 25% da área das letras. Versos próximos usam deslocamento animado de 360 ms; saltos maiores usam o deslocamento da LazyColumn. O primeiro e o último verso também alcançam essa âncora. Rolagem manual suspende o acompanhamento; ele volta após quatro segundos sem arrasto e após a inércia terminar. O botão Acompanhar permite retomada imediata.
- Gestos: removida a indicação padrão de pressão das superfícies de swipe da capa e do mini, eliminando a camada escura de seleção nessas regiões. Os cliques e rótulos de acessibilidade permanecem. Deslizar para cima na área de capa/metadados do miniplayer abre o player; deslizar para baixo mantém a ação de recolher. Botões de transporte continuam independentes.
- Fila: entrada de 300 ms e saída de 260 ms com deslocamento vertical/fade. O player permanece composto abaixo da fila, sem reinstanciar sua interface ao retornar. A fila é mantida até terminar a saída. Durante toda a transição, inclusive uma entrada cancelada, gestos/ações da interface abaixo ficam bloqueados. A lógica de fila e os comandos reais permanecem os mesmos.

## Home nativa padrão

O seletor experimental foi removido e o host Compose é instalado em todas as builds Android, incluindo produção. Preferências antigas de ativação/desativação são ignoradas. O fluxo web de navegador continua independente.

O recorte anterior terminava antes do miniplayer. A Home agora ocupa o viewport até o final da WebView, desenhando conteúdo por trás do mini, que continua numa camada nativa superior. O espaço necessário para chegar ao último cartão é tratado como padding de rolagem, sem cortar a superfície pintada.

Uma abertura arredondada no contêiner nativo permite que a hotbar web existente permaneça visível. Toques iniciados nela passam para a WebView; um arrasto que começou no conteúdo mantém seu dono. Em paisagem, a navegação lateral não cria um rodapé vazio. A geometria ignora transformações animadas dos placeholders HTML.

A arquitetura continua híbrida: cabeçalho, hotbar, navegação e biblioteca permanecem na shell atual. O DOM fornece os dados e resolve as rotas dos cartões; os diálogos web existentes mantêm seu fundo HTML enquanto a superfície nativa fica suspensa. A Home normal é Compose automaticamente, sem chave de escolha. Falhas do host têm apresentação nativa de erro e nova tentativa, com retentativas limitadas do adaptador.

## Preservação

Sem mudanças em PlaybackService, ExoPlayer/Media3, MediaSession, DSP, Audio Lab, Fade, Library Engine, banco, playlists, arquivos ou implementação de NativeQueueScreen. Nenhum segundo player, sessão ou controlador foi criado. O relógio das letras é apenas visual; ele não corrige timestamps incorretos de um arquivo LRC nem altera a reprodução.

## Verificação

- 329 testes JavaScript aprovados, zero falhas, incluindo Home automática mesmo com a preferência antiga desativada, pintura até o final do viewport, geometria estável e navegação lateral.
- 270 testes Android aprovados, zero falhas/erros: testes anteriores preservados e quatro regressões de âncora das letras/busca/rolagem manual, swipe para cima e transporte, manutenção da fila durante a saída e pintura/transparência/encaminhamento de toque do contêiner Home.
- Integração JSDOM geral e entrada Compose aprovadas; sem fallback musical antigo ou comandos de transporte apenas ao abrir a interface.
- Gradle: assembleDebug, testDebugUnitTest e lintDebug executados. Resultado final e identificação do APK registrados abaixo.
- O teste Chromium de Home foi atualizado para o novo comportamento, mas não foi executado localmente; o resultado remoto da CI é independente destes testes.

Não foram feitos testes físicos no M34, Bluetooth ou tela bloqueada. Não houve medição de FPS/latência. A observação visual das transições no aparelho continua necessária.

## Arquivos

Player: `PlayerLyricsPanel.kt`, `ExpandedPlayerScreen.kt`, `NativeMiniHost.kt`, `OndaPlayerActivity.kt`, `OndaSmooth.kt`.
Home: `ComposeHomeHost.kt`, `MainActivity.java`, `android-compose-home.js`, `main-screens.css`.
Testes: `SmoothRefinementsTest.kt`, `compose-home-native.test.js`, `compose-home-browser.cjs`.

Resultado final: compilação concluída, lint sem erros e com 91 avisos. APK `Onda-Player-Smooth-Refinements.apk`, 16564638 bytes. SHA-256: `3f693d5b51e36da6125c95c18fb4f59220b378ea8f2fe25616143854e0154d4a`. Assinatura v2 e alinhamento de 4 bytes verificados; assets comparados com o código atual e classes nativas conferidas no DEX.
