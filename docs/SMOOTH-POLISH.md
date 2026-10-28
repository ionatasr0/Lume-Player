# Ajustes de fila, títulos, capas, gestos e letras

## Base e preservação

Auditoria inicial: `labs/smooth-refinements` em `ec1521e`. A branch `labs/grok-k2`, HEAD `f32b06a526356e0e876bdf330ebf9ea9d0da62af`, é descendente desse resultado e acrescenta a conversão de HiResPolicy para Kotlin. Ela foi usada como base de `labs/smooth-polish`. Os commits registram Jonatas R. como autor; o nome da branch não comprova qual ferramenta produziu o código. Nenhuma branch de trabalho foi sobrescrita e não houve merge na principal.

A suíte detectou uma regressão nessa conversão: comparações `>`/`>=` não preservavam a rejeição de NaN feita pelos guardas negativos da implementação Java. Foram restaurados exatamente os dois guardas anteriores, mantendo a classe Kotlin e sua API. A correção está num commit separado e os testes HiResPolicyTest voltaram a passar. Sem alterações em PlaybackService, ExoPlayer, MediaSession, DSP, Audio Lab, Fade, banco, arquivos, playlists ou regras da fila.

## Ajustes

- **Fila ao abrir/fechar:** preservada como camada acima do mesmo player; entrada de 340 ms com desaceleração e saída de 280 ms com fade. A duração usa a preferência de movimento e a escala do Android, sem ficar em zero por causa do primeiro estado CREATED da Activity. A UI abaixo permanece bloqueada até terminar a saída, inclusive ao cancelar uma abertura.
- **Itens da fila:** `animateItem` com chaves estáveis anima inserção, remoção e deslocamento na reordenação. O cartão Tocando agora usa transição por ID. O cartão que está saindo não recebe cliques de reprodução. Ordem, seleção, remoção e comandos continuam na fila real existente.
- **Títulos:** marquee automático no miniplayer, no player expandido e no cabeçalho das letras. Só roda quando o texto excede o espaço; pausa inicial de leitura, velocidade de 26 dp/s e repetição. Sem movimento, mantém reticências. O texto completo permanece disponível à acessibilidade.
- **Capas e fundo:** `PlayerVisual` prepara título/artista, imagem e paleta como uma tupla. Durante uma carga, a tupla anterior permanece até a nova imagem ser resolvida; se não houver capa, o resultado vazio é confirmado, sem usar a imagem de outra faixa. Cargas canceladas/atrasadas não substituem a seleção atual. Capas adjacentes são preparadas em 768 px dentro do cache compartilhado de 12 MiB; o fundo não volta à cor-base durante uma carga e a paleta não oscila numa troca de resolução da mesma capa.
- **Sem animações duplicadas:** removido o segundo crossfade de bitmap dentro da capa, pois o deck já faz a troca de faixas. Seleções sem direção têm transição neutra preservando a imagem anterior abaixo da nova. O estado dos controles continua sendo o estado real do serviço.
- **Pausa transitória:** seleção na fila, no artista e no swipe anterior usa um único comando nativo e aguarda o snapshot real; não publica uma pausa artificial entre seleção e play.
- **Gestos:** geometria do mini é preparada na entrada nativa comum, incluindo aberturas fora do próprio mini. Arrastos interrompem o retorno imediatamente e podem reverter o deslocamento; um fling para cima cancela o fechamento. Limiares de velocidade acompanham a densidade. Áreas de capa, mini e botões do player não recebem a indicação escura padrão de seleção.
- **Home e mini:** a transparência do mini passa a envolver fundo, borda e controles, não apenas o conteúdo interno. Isso remove a camada escura que permanecia quando o mini era ocultado na transição. Contêineres nativos e o dock-placeholder são explicitamente transparentes; a Home continua até o final do viewport e a hotbar mantém seu recorte e passagem de toque. Não foi alterado o tema OLED nem substituída a estrutura híbrida de navegação.
- **Letras:** abertura já posicionada no verso atual, sem percorrer todos os versos passados. A entrada tem fade curto e a rolagem entre versos próximos usa 320 ms com desaceleração. A âncora de leitura, a busca por verso, o destaque de cor e a pausa/retomada após rolagem manual foram preservados. A extrapolação visual é limitada a 750 ms. O observador verifica mudanças em intervalos de 80 ms, mas deduplica snapshots/fila/seleção/revisão antes de interpretar JSON; não faz novas consultas de catálogo quando os dados são iguais. Ele permanece suspenso sem observadores ativos. Nenhuma posição de áudio é alterada pelo relógio visual.

## Verificação

- 329 testes JavaScript aprovados; integração JSDOM geral e entrada Compose aprovadas.
- 277 testes Android aprovados, zero falhas/erros. Incluem os sete casos novos: chegada tardia/cancelada de imagens, capa ausente, transparência do fundo do mini, reversão do gesto, reordenação/remoção/seleção reais da fila, movimento por pixels de um título longo com título curto parado e ausência de pausa sintética antes da confirmação do serviço.
- Gradle `assembleDebug`, `testDebugUnitTest` e `lintDebug`: sucesso. Lint sem erros, com 92 avisos.
- APK experimental assinado com a chave de teste existente, para atualizar a build experimental anterior. Assinatura, alinhamento, assets e classes nativas conferidos no empacotamento final.

Não houve teste físico no M34, Bluetooth, tela bloqueada nem medição de FPS/latência. Testes de pixels usam Robolectric e não comprovam fluidez em hardware. Os testes Chromium não foram executados localmente; o resultado da CI remota é separado dos resultados acima.

## Arquivos

`ExpandedPlayerScreen.kt`, `NativeMiniHost.kt`, `NativePlayerSession.kt`, `NativePlayerTools.kt`, `NativeQueueScreen.kt`, `OndaPlayerActivity.kt`, `OndaSmooth.kt`, `PlayerLyricsPanel.kt`, `ComposeHomeHost.kt`, `MainActivity.java`, `miniplayer.css`, a correção de paridade em `HiResPolicy.kt` e os testes `PlayerPolishTest.kt`.

APK: `Onda-Player-Smooth-Polish.apk`, 16609194 bytes. SHA-256: `7fda68b3bbeee20d7f7145b4fee8af1f9848adb6f71deef2f30ffa3d708efecc`.
