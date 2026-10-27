# Operação Compose Home — Etapa 1/3

Continuação posterior: ver [implementação experimental](COMPOSE-HOME-IMPLEMENTACAO.md). O diagnóstico abaixo registra o estado anterior à autorização de continuar.

Data: 27/10/2026. Resultado: auditoria concluída; migração isolada interrompida pelo critério de segurança da operação. Nenhum componente de produção foi migrado. Esta etapa não autoriza iniciar a Home completa.

## Base e histórico verificados antes de editar código

- O diretório desta execução estava vazio. Foi encontrado um checkout limpo da sequência V2 em `v2/etapa-8-menus`, HEAD `6d392086d07bff8faeed40632c492ff92a945b26`.
- A referência remota dessa branch foi conferida via Git; coincide com o checkout. `main` aponta para `9b65864ed63f568cdf1febe790fa7ab963c329af` (21/10, versão histórica 0.14.2.3), portanto não é a base desta operação.
- `labs/player-1.0` remoto aponta para `d341360632ac91067db579498d8d21db24760e1c`; é ancestral da base escolhida. Existem 22 commits posteriores até a etapa 8.
- A primeira mudança de versionCode 41 para 42 no histórico de `app/build.gradle` é `1b9e036` (25/10). Tanto `d341360` quanto a V2 atual ainda declaram versionName 1.0.3 / versionCode 42. Esse rótulo não identifica sozinho o código mais recente.
- A Home V2 foi implementada em `ac2889b` e documentada em `5d00628`. A sequência posterior contém player, fila, Biblioteca e menus/exclusão nativa; essas melhorias foram preservadas.
- Branch experimental local criada da etapa 8: `labs/compose-home-stage1`. Nenhum arquivo de aplicativo foi alterado. A única alteração versionada desta operação é este diagnóstico.

## Arquitetura e mapa de responsabilidades

| Arquivo ou grupo | Responsabilidade e dependências |
| --- | --- |
| `app/src/main/java/com/interbus/ondaplayer/MainActivity.java` | Cria um `FrameLayout`, hospeda a WebView em tela inteira, instala `OndaAndroid`, serve os assets e publica eventos por `evaluateJavascript`. Também contém as ações de Voltar, retomada e integração com serviços existentes. |
| `app/src/main/kotlin/com/interbus/ondaplayer/WebViewPresentation.kt` | Apresentação, tema e insets nativos da WebView. Não oferece encaixe de views nativas em elementos HTML. |
| `app/src/main/assets/www/index.html` | Estrutura da Home (`#home-screen.home-v2`), grade de pastas, `#home-cards/#home-labs`, conteúdo legado oculto, miniplayer e hotbar. |
| `app.js` | Estado de navegação e reprodução, `renderHome`, `renderHomeFolders`, ligação do catálogo, playlists, preferências, botões, miniplayer, Labs e Sua Onda. |
| `android-shell.js` | Seleciona até quatro pastas conhecidas, prioriza fixadas/favoritas, evita reconstrução sem mudança de assinatura e abre as rotas existentes. O renderizador de seções antigas retorna cedo quando detecta Home V2. Não faz uma segunda varredura de arquivos. |
| `main-screens.css` | Regras finais da Home V2 e cartão compacto. `style.css`, tokens de tema, `navigation.css`, `android-player-tools.css`, `android-card-art.css` e `android-neutral.css` fornecem regras anteriores/complementares; a ordem da cascata importa. |
| `android-labs.js` | Registro de experimentos, chips do cartão, abertura e fechamento do diálogo `#onda-labs` e palco interno de experimentos. O botão atual chama `open()`; a API existente é `window.OndaLabs.open()`. |
| `android-card-art.js` | `compactLabsArt()` desenha o frasco V2 estático; `labsArt()` é a ilustração antiga animada. `android-cascade.js` controla entrada dos blocos quando habilitada. |
| `android-sua-onda.js` / `.css` | Consulta `OndaAndroid.listeningStats(period)`, sanitiza/apresenta relatório, capas e rankings e abre a página existente. Usa os dados nativos, sem substituir sua coleta. |
| `navigation.js` / `navigation-beta.css` | Troca de telas no DOM, foco, aba ativa, memória de rolagem, arraste horizontal, transformações de entrada e barra horizontal/vertical conforme a dimensão. |
| `miniplayer.js`, `miniplayer.css`, `app.js` | Controles, capa, progresso, ocultar/restaurar e abertura do player. Há estado compartilhado, não um player de áudio próprio da Home. |
| `android-media.js` | Adaptador do transporte nativo; recebe `__ondaNativeState`, atualiza a mídia já existente e emite eventos para a interface. |
| `DeviceInfoScreen.kt`, `OndaDeviceInfoActivity.kt`, `OndaComposeExperiment.kt` | Precedentes de Compose em superfícies nativas separadas. Não constituem uma Home Compose nem um componente embutido no DOM. |
| `app/build.gradle`, `build.gradle` | Kotlin 2.2.21, plugin Compose, Compose BOM 2025.10.01, UI/Foundation/runtime já configurados; compile/target SDK 36 e minSdk 26. Não precisam ser modificados para explicar o limite arquitetural. |

### Estado visual que deve ser preservado

O cartão atual é compacto, com texto à esquerda e frasco de 76 × 84 CSS px à direita; título de 24 px, peso 800, altura de linha 29 px e espaçamento -0,8 px; padding 18 × 20 px, intervalo de 12 px, borda de 1 px e raio de 24 px. Cor e chips usam tokens do tema. A altura cresce com o conteúdo; não é uma altura fixa a copiar para dp. Os chips vêm dos experimentos `fade` e `audio-lab` e refletem seu status. O próprio cartão é o botão de acesso; não existe um botão interno adicional nessa V2. O frasco compacto não tem animação contínua. A resposta de pressão e as animações de entrada existentes devem ser respeitadas, incluindo a preferência de movimento.

`#home-sua-onda` não existe no HTML atual. A função de renderizar o cartão trata essa ausência e retorna. Sua Onda continua disponível por `#nav-sua-onda` na hotbar; a página, estatísticas e personalização existentes não foram removidas. Não reintroduzir o cartão antigo silenciosamente para satisfazer uma descrição histórica.

Também não reativar automaticamente as playlists favoritas e Mais tocadas: seus nós estão em `#home-legacy[hidden][inert]`. A Home V2 visível prioriza Pastas e Labs. A definição de futuras seções deve partir do design atual.

### Dados e comunicação

O catálogo compartilhado e as pastas salvas chegam pelos mecanismos existentes de Library Engine/Explorer e atualizam `state.tracks`, pastas conhecidas e preferências de fixação. `renderHomeFolders()` usa esses dados e os atalhos já existentes. Playlists permanecem sob seu sistema atual; não se cria armazenamento Compose paralelo.

JavaScript chama métodos anotados com `@JavascriptInterface` em `OndaAndroid`. No sentido nativo → web, a Activity publica eventos na thread principal. A reprodução percorre o serviço/snapshot existente → `MainActivity.publishState` → `__ondaNativeState` → adaptador `android-media.js` → eventos de mídia → atualização de controles. As estatísticas usam `listeningStats` e `listeningHistory`; o relatório é apresentação, não uma autorização para mudar SQLite ou a política de escuta.

## Decisão de integração: acionar o item 10

Compose não pode ocupar um nó DOM. O host atual contém a WebView em tela inteira; não há slot nativo para esse cartão.

Uma sobreposição `ComposeView` com um placeholder HTML exigiria, para preservar o comportamento atual:

1. Sincronizar posição, altura variável, escala CSS/dp, zoom, insets, clipping e rolagem da página com a camada nativa.
2. Reproduzir o arraste de seção e as transformações/opacity das animações DOM no cartão nativo, sem atraso entre camadas.
3. Arbitrar toques, cancelamento, rolagem vertical, swipe horizontal e acessibilidade entre duas árvores; um gesto iniciado no cartão nativo deixa de percorrer os listeners de `#navigation-swipe`.
4. Ocultar/reposicionar a camada ao abrir Labs, Sua Onda, fila, player expandido, menus, diálogos e vídeo em tela cheia. Um `<dialog>` no top layer HTML não ganha prioridade sobre uma view Android irmã.
5. Sincronizar mudanças de tema, preferência de animação, status dos experimentos, rotação, retomada e descarte da composição sem duplicar o botão HTML.

Essas exigências atravessam o host, a ponte, a navegação e vários caminhos de apresentação para migrar um único cartão. Elas são inferências da estrutura encontrada, não falhas medidas de um protótipo implementado. Não foi construída uma sobreposição apenas para testar se os riscos se manifestam. A alternativa de recortar a WebView em vários painéis também alteraria seu fluxo, diálogos e gestos.

Pelo critério explícito da operação, a implementação isolada foi interrompida antes de mudar o aplicativo. Não há cartão Compose integrado, Sua Onda migrada, mudança de hotbar ou alegação de ganho de desempenho.

## Proposta para a próxima etapa — não implementada

Migrar a área de conteúdo inteira da Home para uma superfície Compose, mantendo uma única WebView viva para Biblioteca, Labs, Sua Onda, configurações, fila e player. Manter miniplayer e hotbar existentes nesta fase, com regiões de apresentação e prioridade de toque definidas explicitamente pelo host. Não alinhar views nativas a retângulos individuais do DOM.

Antes de implementar, definir o contrato mínimo de estado e ações de apresentação: pastas identificadas/favoritas/fixadas, tema/movimento, títulos/status de Labs, rota ativa e ações de abrir pasta/Labs. A origem continua sendo o estado atual; não se cria outro catálogo nem outro dono de reprodução. Publicar snapshots apenas quando os dados de apresentação mudarem, sem enviar a biblioteca inteira a cada tick de áudio. Validar tamanho de mensagens, ciclo de vida e versão do contrato.

A navegação deve continuar por um único coordenador: trocar de aba pela hotbar ou por swipe precisa ocultar a Home nativa e atualizar a rota web; abrir Labs deve colocar a WebView existente à frente e chamar `OndaLabs.open()` apenas após ela estar pronta. Ao fechar a página, restaurar Home, foco e rolagem. O host precisa definir as faixas reservadas para miniplayer/hotbar e tratar suas alterações, sem sobreposição de conteúdo ou duplicação desses controles. Esse desenho requer uma etapa própria, não é tratado como integração trivial.

Usar chave experimental desligada por padrão e manter Home HTML como fallback. Em erro de contrato ou de prontidão, voltar à Home original sem recarregar a WebView ou recriar a sessão. A composição deve acompanhar o lifecycle do host e restaurar seu estado visual após navegação/rotação. Renderizar a mesma fonte Inter/Inter Tight e reproduzir os tokens atuais antes de refinar estética.

O primeiro conteúdo Compose dessa Home seria o cartão Labs, seguido da grade de pastas que o antecede no desenho atual, dentro da superfície nativa definida. Sua Onda permanece no acesso atual até decisão explícita sobre seu cartão. Não migrar o restante do aplicativo nem a hotbar automaticamente.

### Aceitação necessária para essa próxima implementação

Comparar capturas da Home original e experimental em Escuro/Clássico/Branco, retrato/horizontal e larguras pequenas; validar pressão, swipe e rolagem iniciados no cartão. Validar Labs e todos os retornos (Voltar do Android, botão e diálogos), abas, menus, fila, player expandido, vídeo e acessibilidade. Verificar o mesmo serviço, estado, faixa e identidade do miniplayer antes/depois de navegar, retomar e girar. Medir frames/travamentos/memória em condições equivalentes antes de alegar melhoria. Exigir teste Android real do host híbrido: Chromium com ponte simulada não basta.

## Validação desta auditoria

Os testes exercitam a base preservada; não validam uma migração Compose inexistente.

- `npm test`: **322 testes aprovados**, zero falhas. A primeira tentativa encontrou dependências JS ausentes; a execução final usou as dependências já instaladas do checkout da mesma base, sem alterar `package.json`.
- `npm run test:integration`: aprovado, com ponte nativa simulada.
- `tests/integration/beta10-navigation-browser.cjs`: aprovado em **12 combinações** (quatro dimensões × três temas), com preservação de rolagem, duas rotações com safe area simulada, zero comandos novos de transporte ao navegar e zero exceções JS.
- Verificação temporária adicional do HTML/CSS/JS real da Home: **nove combinações** (320 × 740, 390 × 844 e 844 × 390; Escuro/Clássico/Branco). Confirmou uma única instância do botão Labs, ausência do cartão antigo Sua Onda, raio 24 px e título 24 px. Em cada combinação, abriu o Labs pelo cartão, abriu e voltou de Fade, Audio Lab e Audio Lab Pro e fechou a página. Zero exceções JS. Não ajustou os controles dos experimentos nem verificou saída sonora.
- `tests/integration/audio-lab-stage4-browser.cjs`: aprovado; worker FFT real, controles de Pro, encerramento de captura, dois temas e ausência de deslocamento de layout no cenário do teste. PCM e ponte Android simulados.
- Navegador das verificações acima: Chromium headless **153.0.8010.0**. Não equivalem a testes de WebView Android, instalação, som ou alternância entre apps no aparelho.

A compilação usa o wrapper Gradle 8.13 com SDK 36 e JDK 17 já disponíveis. A primeira tentativa não tinha SDK configurado; a segunda encontrou apenas JRE no caminho padrão. As configurações foram corrigidas por variáveis de ambiente, sem alterar o projeto. Execução final: `./gradlew --offline :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` — **BUILD SUCCESSFUL**, 1 min 29 s. **238 testes Android aprovados**, zero falhas/erros/ignorados. Lint concluído sem erros, com 78 warnings e um hint da base não modificada. Há avisos de compilação existentes; não foram tratados fora do escopo.

O Gradle gerou `app/build/outputs/apk/debug/app-debug.apk` da base preservada. Esse arquivo não contém a migração solicitada e não é entregue como APK experimental Compose.

Nenhum benchmark comparativo foi executado: não há implementação Compose integrada para comparar. Nenhum teste físico foi realizado. As funcionalidades de áudio, DSP, Labs, biblioteca, playlists, arquivos, dados, player expandido, miniplayer e hotbar permanecem com o código original desta base.

## Entrega e limite

Arquivo alterado: somente `docs/COMPOSE-HOME-ETAPA-1.md`. A branch é experimental e a Home HTML continua sendo a implementação do aplicativo.

Não entregar um APK da base com o rótulo de migração: a condição de implementação experimental concluída não foi atingida. Uma compilação bem-sucedida da base, por si só, não demonstra um cartão Compose. A próxima etapa recomendada é aprovar o desenho do host para a Home completa e então implementar sua chave de fallback e contrato mínimo de apresentação. Não foi iniciada migração completa da Home ou do aplicativo.
