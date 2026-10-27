# Operação Compose Player — primeira integração experimental

27/10/2026. Base: `26de1a0`, branch anterior `labs/compose-home-stage1`, limpa antes da auditoria. Branch isolada desta operação: `labs/compose-player-stage1`, em worktree próprio. A base já contém a V2 etapa 8 e as correções da Home Compose; não foi restaurada a build 42 antiga. A identificação Android continua 1.0.3/build 42. As referências remotas V2 foram conferidas: etapa 8 aponta para `6d39208`. Trabalhos paralelos não publicados de Pastas V2 não foram mesclados ou sobrescritos.

## Diagnóstico antes das mudanças

O player ativo estava no DOM da WebView: `index.html`, `app.js`, `player-beta.js/.css`, `player-pages.js/.css`, `player-motion.js`, `android-player-layout.js/.css`, `android-player-modes.js`, `android-media.js` e `android-ambient.js`. O miniplayer abre `setExpanded`, com estado e controles compartilhados. A referência visual usada foi a implementação V2 aprovada e seus tokens atuais: título/mais/favorito, artista e formato, capa quadrada de até 300 dp, controles, próxima faixa e layout horizontal. Não foi usado o desenho do player nativo antigo como novo padrão.

Já existia `OndaPlayerActivity.kt`, documentado em `PLAYER-1.0-EXPERIMENTAL.md`. Ele usava Compose e o transporte correto, mas tinha `verticalScroll` na página principal, layout anterior e uma fila nativa simplificada. Os chamadores atuais não o ativavam: `nativePlayer` tinha valor padrão false. Foi reaproveitada sua integração; não se criou outro player Activity, serviço, ExoPlayer ou MediaSession.

O serviço `PlaybackService.java` e `OndaAudioController.kt` continuam os únicos donos de reprodução. O serviço publica `snapshot` (posição/duração em segundos, playing/buffering, modos, favorito) e `queueSnapshot` (ordem nativa). O ticker existente atualiza o snapshot a cada 500 ms enquanto toca, mesmo sem Home visível. A Activity envia comandos privados existentes por `PlaybackIntents.command`; seek recebe milissegundos. O retorno a MainActivity já publicava o snapshot para a WebView e encaminhava ações a fila, playlist, Audio Lab, arquivo e navegação.

Capas já eram servidas por `AudioArt`: leitura limitada, cache/revisão, capa incorporada em resolução maior quando adequada. Esse caminho foi preservado. O algoritmo web de cor média ponderada por alpha e saturação estava em `android-ambient.js`; foi portado para um helper de apresentação Kotlin, sem alterar o extrator de arquivos ou o motor.

## Componentes e comportamento

`ExpandedPlayerScreen.kt` separa estado de apresentação, capa, cabeçalho, informações, progresso/tempos, controles e indicador da próxima faixa. Os callbacks não possuem um motor próprio. O corpo principal usa um viewport fixo e layout responsivo; não contém Column/LazyColumn rolável. Letras e menu continuam sendo superfícies separadas, que podem rolar quando necessário.

O gesto vertical acompanha o dedo, resiste à subida e exige distância ou velocidade mínima para concluir o fechamento. Arrasto curto retorna à posição original; cancelamento não fecha. A região do progresso não inicia fechamento. O progresso recebe toques e arrasto horizontal, mostra a posição de edição localmente e envia uma busca limitada ao intervalo real ao terminar. A semântica de acessibilidade permite alterar o progresso. Não foi inventado um gesto horizontal de trocar faixa na capa.

A tela usa os mesmos comandos play/pause, next/previous, favorite_toggle, shuffle_toggle e alteração de repeat no comando queue existente (sem substituir a lista). Playing e buffering são apresentados como reprodução em andamento. O cartão PRÓXIMA FAIXA abre a fila V2 atual pela rota existente; a fila nativa simplificada antiga foi removida dessa apresentação. Menus, letras, timer e encaminhamentos existentes continuam disponíveis.

A Activity lê o snapshot real somente enquanto STARTED, com cadência de 500 ms. Strings iguais não atualizam o estado; a fila só é reinterpretada quando queueSnapshot muda, sem serializar toda a fila a cada tick. A lista e a seleção dos metadados são memorizadas por fila/identidade. A apresentação não mantém um relógio de áudio independente. Metadados, capa e próxima faixa respondem à identidade/revisão atuais. Decodificação e extração da paleta ocorrem em IO; bitmap/paleta usam cache limitado de 12 MiB. A capa anterior é mantida durante a obtenção da próxima, com transição de cor. O fundo respeita dinâmico/reduzido/desligado e a preferência de movimento. Em temas escuros, sua luminância é limitada para manter os textos legíveis. A base OLED permanece preta no final do gradiente.

## Integração reversível

Configurações → Interface → **Player em Compose · experimental**. Começa desligado e é oferecido apenas no APK debuggable. Ativar muda a apresentação de áudio; desativar restaura o player WebView. Vídeos e o modo vinil continuam na apresentação original, preservando esses recursos ainda não migrados. A opção explica a limitação do vinil.

O miniplayer continua sendo o mesmo DOM, sem recriação ou segundo transporte. A abertura nativa não marca o player web como expandido. A MainActivity evita lançamentos simultâneos da Activity; falha ao abrir devolve a apresentação web. Ao minimizar, o resultado da Activity atualiza a interface original com o snapshot atual. Home Compose e seu fix de geometria permanecem intactos. Pastas/Biblioteca continuam com a tecnologia da base e ações existentes.

## Arquivos alterados

| Arquivo | Mudança |
| --- | --- |
| `OndaPlayerActivity.kt` | Reaproveita Activity existente, conecta a tela modular ao snapshot/comandos, cache de capas e paleta, insets, menus e rotas; remove corpo rolável e fila duplicada. |
| `ExpandedPlayerScreen.kt` | Componentes de interface, adaptação às dimensões, gestos e semântica do progresso. |
| `PlayerArtworkPalette.kt` | Média ponderada equivalente à web, executada na obtenção da imagem. |
| `MainActivity.java` | Disponibilidade experimental, lançamento com preferências, prevenção de abertura duplicada, tratamento de falha e liberação da trava no retorno. |
| `android-compose-player.js` | Preferência explícita de apresentação e opção de configurações. |
| `app.js` | Inicialização da opção; seleção de apresentação em setExpanded; fallback em falha. |
| `ExpandedPlayerTest.kt` | Composição real, controles, progresso, gesto para baixo/cancelamento, limites de seek/paleta e nove layouts/temas. |
| `tests/compose-player.test.js` | Opt-in e indisponibilidade de armazenamento/capacidade nativa. |
| `tests/integration/compose-player-browser.cjs` | Fluxos reais web de abertura, fallback e desativação, com Activity Android simulada. |

Sem alteração no serviço, controlador de áudio, Media3, DSP, Fade, Audio Lab/Pro, Library Engine, banco, playlists, sistema de arquivos, gerenciador de pastas ou AndroidManifest. Fontes Inter/Inter Tight já presentes foram reutilizadas. As mudanças de MainActivity/app.js são exclusivamente de apresentação/encaminhamento.

## Validação

Resultados finais de compilação e integridade são registrados na entrega. As execuções já verificaram:

- 324 testes JavaScript aprovados; integração JSDOM aprovada.
- Integração do seletor de player em Chromium: desligado por padrão, abertura nativa sem player web duplicado, nenhum comando novo de áudio ao abrir, fallback por falha e retorno ao web ao desativar.
- Regressão da Home Compose: nove combinações de tema/dimensão, três transformações e seis retornos animados, sem regressão no contrato.
- 243 testes Android aprovados, incluindo quatro testes novos do player em Robolectric. Controles chamam ações esperadas; busca por semântica e arrasto são limitados; subir e arrasto curto não fecham, arrasto para baixo fecha. Nenhuma semântica de rolagem vertical na página principal.
- Layouts 320×640, 390×844 e 844×390 nos temas Escuro/Clássico/Branco, com controles/fila dentro do viewport. Capturas rasterizadas inspecionadas em retrato, tamanho pequeno e horizontal. Os testes de UI usam metadados e capa ausente como fixture; não equivalem a reprodução física.

Não foram executados testes físicos de áudio FLAC/MP3, Bluetooth, controles externos, tela bloqueada, instalação, rotação em hardware ou retomada real entre aplicativos. A suíte nativa exercita o serviço existente em ambiente simulado, não comprova saída sonora do aparelho. Não há medições de FPS, memória, tempo de abertura ou benchmark comparativo que sustentem ganho de desempenho.

## Pendências

Confirmar no celular a abertura pelo miniplayer, gesto acompanhando o dedo, seek versus fechamento, atualização de capa real, desbloqueio/retomada, fila V2, Audio Lab, retorno às telas anteriores, FLAC/MP3 e controles externos. Comparar a fidelidade visual com as referências no aparelho antes de ativar por padrão. Vinil e apresentação de vídeo permanecem deliberadamente no caminho original; uma migração futura deve ser explícita. Não foi iniciada migração de Home/Pastas ou de todo o aplicativo.

A branch é local. Nenhuma nova tentativa de publicação remota foi feita após o bloqueio registrado na operação anterior da Home.

## Pacote validado

Gradle final: **BUILD SUCCESSFUL** em assembleDebug/testDebugUnitTest/lintDebug. 243 testes nativos, 0 falhas, 0 erros e 0 ignorados. Lint: zero erros, 79 avisos e 1 hint(s). Os avisos existentes não foram ocultados.

O teste de gestos inclui explicitamente um arrasto vertical que começa na barra de progresso e sai da barra: ele não pode minimizar a tela. A decisão de propriedade do gesto é feita no contato inicial, antes do touch slop.

Assinatura v2 e zipalign verificados. Assets app.js, android-compose-player.js e android-compose-home.js no APK comparados byte a byte com as fontes. A classe ExpandedPlayerScreen está presente no DEX.

Arquivo: `Onda-Player-Compose-Player-Etapa1.apk`. SHA-256: `61a0cd24f455a014fbf49bc5b3b089955234dc09b87a535f47526a522fdd1364`. Mantidos o applicationId, versionCode e chave de teste da base. A aprovação definitiva continua dependente dos testes no aparelho listados acima.

## Refinamento de movimento e retorno ao Compose — 27/10/2026

Base aprovada em aparelho pelo usuário: c5d75b6. O retorno da fila chamava a página player da WebView; Mais ferramentas também forçava sua expansão. Agora a fila delegada oculta a página musical antiga e seu cabeçalho; botão de retorno e Voltar do Android restauram o Compose. A navegação explícita para outra seção cancela o retorno automático. Ferramentas abrem os diálogos existentes diretamente e restauram Compose quando o último diálogo fecha, sem expandir a página antiga. Ao abrir o nativo, uma expansão web que ainda estivesse ativa é desfeita.

Movimento: entrada com deslocamento/fade de 280 ms, crossfade de capa de 300 ms, título de 180 ms, estado dos ícones de 140 ms e resposta de pressão dos controles. Fechamento continua acompanhando o dedo e concluindo em 220 ms; fundo adaptativo mantém sua transição. Não foram adicionadas animações contínuas. Animações desativadas ou redução de movimento continuam sendo respeitadas.

324 testes JavaScript e 243 Android aprovados; integração JSDOM e regressão da Home aprovadas. O teste de navegador cobre abertura/retorno da fila, página antiga invisível, ferramentas sem expansão, retorno após fechamento de ferramentas, fallback por falha e preferência desligada. O navegador simula o host Android; o componente Compose continua testado em Robolectric. Compilação/lint aprovados, zero erros de lint, 79 avisos e 1 hint(s). Assinatura e zipalign aprovados; assets modificados no APK comparados às fontes. Não houve novo teste físico ou benchmark.

Vinil, vídeos, preferência experimental desligada e falha de lançamento continuam podendo usar o caminho web por projeto; não se declara remoção absoluta do player original. O motor e os dados de reprodução não foram alterados.

APK: Onda-Player-Compose-Player-Animacoes.apk. SHA-256: ce999459f3de325507e92c3020bd507ee8de2cd3bde612b141b34c22cb02c67c.
