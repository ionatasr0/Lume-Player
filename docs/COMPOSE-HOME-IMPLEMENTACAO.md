# Compose Home — continuação experimental

Base preservada: `6d392086d07bff8faeed40632c492ff92a945b26` (`v2/etapa-8-menus`), Android 1.0.3/build 42. Branch local: `labs/compose-home-stage1`. A continuação solicitada pelo usuário autorizou implementar a estrutura da Home proposta no diagnóstico anterior; este documento substitui o resultado de interrupção apenas quanto à implementação agora realizada.

## O que foi migrado

Conteúdo visível da Home V2: título/contagem de pastas, grade das quatro pastas conhecidas/favoritas/fixadas e atalhos No aparelho/Todas as pastas, cartão Onda Labs com chips dinâmicos e frasco desenhado em Canvas Compose. Clique e toque longo das pastas usam os callbacks atuais; Labs abre o diálogo e experimentos atuais. Sua Onda continua na hotbar: não havia cartão Sua Onda na Home V2 para migrar.

O logotipo/cabeçalho externo, pesquisa, miniplayer e hotbar continuam no DOM original. Não foram recriados em Compose. As antigas seções de playlists e Mais tocadas continuam ocultas como na base V2. Não há novo player, catálogo, sessão, coleta de estatísticas ou armazenamento de músicas.

## Integração

Um único `ComposeView` cobre a região de conteúdo da Home, não cartões individuais do DOM. A rolagem dessa região pertence ao Compose. A WebView permanece viva, com as rotas existentes, diálogos, player e controles. Um snapshot de apresentação contém no máximo quatro pastas, quatro chips, tokens de cor, opções de movimento/gesto e o retângulo da região. Não transporta a biblioteca inteira nem comandos de áudio. Mudanças de apresentação são observadas e publicadas com deduplicação; ticks idênticos não provocam novos snapshots.

O retângulo único é calculado em relação ao viewport atual, considerando a largura do conteúdo, rotação, hotbar e miniplayer visível. O host limita as dimensões ao tamanho da WebView. A região web é escondida e fica inert apenas após confirmação nativa da revisão atual; confirmações antigas são ignoradas. Abrir diálogos, outras abas, fila ou player oculta o host nativo. A ação nativa também o oculta antes de entregar o comando ao JavaScript. Falha, incompatibilidade ou ausência de confirmação em 1,5 s restaura a apresentação HTML. Não se recarrega a WebView.

Os modelos Compose são projeções dos cartões web atuais; as ações localizam novamente a pasta pela chave atual, não pela posição na grade. Assim, importação, fixação, favoritos e navegação continuam pertencendo ao sistema existente. O toque longo reaproveita `resolveFolder`/`folderMenu.open`. Swipe da superfície nativa para a esquerda seleciona Biblioteca pelo botão original, respeitando Navegação por gestos. A rolagem nativa é mantida enquanto se navega e volta à Home, com ID estável e lifecycle do host.

`MainActivity` passou de `Activity` para `ComponentActivity` para fornecer os owners de lifecycle/saved state exigidos pelo Compose. O fluxo de Voltar foi registrado no `OnBackPressedDispatcher`, preservando a função anterior de fechar fullscreen, menus, diálogos, fila e player antes de voltar ou minimizar. Nenhuma dependência Gradle foi adicionada. A composição é descartada no encerramento.

## Arquivos

- `ComposeHomeHost.kt`: host, validação do contrato, layout Compose e encaminhamento das ações.
- `MainActivity.java`: ComponentActivity, dispatcher de Voltar, criação do host somente em APK debuggable, dois métodos da ponte e descarte.
- `android-compose-home.js`: snapshot, ativação, confirmação, fallback e ações de apresentação.
- `app.js`: inicialização do adaptador e acesso ao callback já existente do menu de pasta.
- `main-screens.css`: bloqueio de rolagem web somente durante a Home nativa ativa.
- `res/values/compose_home.xml`: ID estável.
- `res/font/inter.ttf` e `inter_tight.ttf`: as fontes já incluídas no Onda, convertidas de WOFF2 para TTF para o Android; sem download de novas fontes.
- `ComposeHomeTest.kt`: composição real, interação e renderização Robolectric.
- `tests/integration/compose-home-browser.cjs`: protocolo de integração sobre o shell real com host Android simulado.

Motor, DSP, Fade, Audio Lab/Pro, Library Engine, playlists, banco de dados, arquivos, serviço e player expandido não foram modificados. O frasco é estático como na V2 e a pressão do cartão usa uma escala leve quando o movimento está habilitado. Não há nova animação contínua.

## Como experimentar

Instalar o APK assinado com a chave de teste existente. Em Configurações → Interface, ativar **Home em Compose · experimental** e voltar ao Início. A opção começa desligada; desativá-la restaura a Home original. Só APKs debuggable oferecem o experimento. O número Android 1.0.3/build 42 foi preservado para não alterar o build fora do escopo; identificar este pacote pelo nome Compose-Home-Experimental.

## Validação e limites

Resultados finais:

- `npm test`: 322 aprovados, zero falhas.
- `npm run test:integration`: aprovado.
- `compose-home-browser.cjs`: nove combinações de tema/dimensão; confirmação de handoff, descarte de confirmação antiga, abertura/retorno do Labs, troca de aba, fallback HTML e nenhum novo comando de transporte. Host Android simulado.
- `beta10-navigation-browser.cjs`: 12 combinações, sem exceções JavaScript, com rolagem e rotações/safe areas simuladas preservadas.
- Gradle `assembleDebug`, `testDebugUnitTest`, `lintDebug`: **BUILD SUCCESSFUL**. 239 testes Android, zero falhas/erros/ignorados; lint com zero erros, 79 warnings e um hint.
- `ComposeHomeTest`: composição real, callbacks de abrir pasta, No aparelho, Todas as pastas e Labs; captura rasterizada inspecionada visualmente em Robolectric. Não é screenshot de uma WebView com o host sobreposto.
- Assinatura v2 e zipalign verificados. Assets web alterados dentro do APK comparados byte a byte com as fontes; presença da classe ComposeHomeHost no DEX confirmada.
- SHA-256 do APK: `14e623096968c82b4f4722805131cfdabbca7cf074eb38b5574c95881561d69d`.

Os conflitos iniciais de intermediários Kotlin/DEX foram resolvidos com build limpo e incremental Kotlin desativado, sem mudanças nas versões de dependências. O lint detectou a necessidade do dispatcher de Voltar após ComponentActivity; o código foi corrigido e o lint final passou. A execução final confirmou todas as tarefas atualizadas e compilação bem-sucedida.

 Não houve teste físico no Galaxy M34, instalação, áudio real ou medição comparativa de desempenho. Chromium com ponte simulada valida o contrato, não comprova o alinhamento das duas superfícies em uma WebView real. A renderização Robolectric valida o componente Compose em Android simulado, não equivale a uma sessão híbrida no aparelho.

Antes de tornar o modo padrão, testar no celular: habilitar/desabilitar; rotação com e sem faixa tocando; miniplayer expandido/recolhido; navegação e swipe iniciados no cartão; toque longo; menus e diálogos; Labs/Fade/Audio Lab/Pro; player expandido; retorno de outro aplicativo; TalkBack; escala de fonte; permissões e seleção de pastas. Conferir que não aparece duplicação, corte ou sobreposição no dispositivo. Ajustes de paridade fina e migração de Sua Onda/hotbar/cabeçalho ficam para uma etapa posterior. Não há alegação de ganho de desempenho.

A publicação remota continua pendente: o envio foi bloqueado na etapa anterior e esta continuação não foi tratada como autorização explícita para repetir o push.

## Correção do deslocamento intermitente — 27/10/2026

Os prints do usuário mostraram uma Home sem margem esquerda e mais estreita, enquanto o cabeçalho/miniplayer/hotbar mantinham suas posições. Reproduzido no Chromium: ao aplicar a translação de entrada de -34 CSS px, o contrato antigo mudava x de 20 para zero e largura de 350 para 336. `getBoundingClientRect` da Home incluía a transformação visual temporária e a ponte retinha essa geometria após o fim da animação.

A medição agora usa o stage estacionário com offsets e largura de layout da Home, sem suas transformações de entrada/arraste. Um ResizeObserver atualiza a região quando o stage muda de tamanho. Âncora não suportada mantém o fallback HTML. Não houve alteração de áudio, estilo dos cartões ou implementação Kotlin nesta correção.

O teste novo falhou na versão anterior e passou após a mudança. Cobre três transformações (translação nos dois sentidos e escala/translação vertical), seis retornos reais com animações ligadas em duas orientações, mais as nove combinações de tema/dimensão e os fluxos existentes de Labs/fallback. 322 testes JavaScript e 239 testes Android passaram; assembleDebug/testDebugUnitTest/lintDebug concluíram com BUILD SUCCESSFUL. Assinatura, zipalign e correspondência do asset corrigido dentro do APK verificados. Sem novo teste físico: o teste automatizado reproduz o mecanismo, mas o APK deve ser confirmado no aparelho do usuário.

Pacote: `Onda-Player-Compose-Home-Correcao-Layout.apk`. SHA-256: `1c1b43e0c744b68b9b4b034b77909b1e2dcb2437ed46cdbde2293e95f3136b8d`.
