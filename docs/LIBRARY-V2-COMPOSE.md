# Biblioteca V2 em Compose — operação experimental

## Auditoria anterior à implementação

Base: `labs/smooth-polish`, `c4f189e348ba857c94d5621382c3186b8d771f0e`, a branch mais recente em 28/10/2026. O job Android da execução 40669189074 compilou, testou, executou lint e publicou APK com sucesso. O job browser falhou no teste preexistente explorer2-browser.cjs ao procurar “Fixar no Início”. Isso não é evidência de funcionamento físico. Main está em uma versão antiga, sem a Home definitiva. Não houve merge nem sobrescrita de branches.

Referência recebida: captura vertical 590 × 1280. Fundo preto, margem lateral de aproximadamente 30 px (20 dp na largura equivalente de 390 dp), título Inter Tight extra bold, resumo cinza e busca circular; seis categorias em duas colunas com 80 px de altura (~52 dp), raio ~24 px (~16 dp), espaçamento horizontal ~12 px. Ordem: Músicas/Álbuns, Artistas/Playlists, Favoritas/Vídeos. “Criar” verde na categoria Playlists. Prateleiras com títulos pequenos maiúsculos e espaçados; links verdes à direita. Estado vazio das pastas ocupa uma linha discreta. Playlist Favoritas horizontal, mosaico 2 × 2 de capas reais, estrela verde, duração secundária e play circular. Separador antes dos quatro fixados em duas colunas, com borda tracejada quando vazios. Mini Compose acima da hotbar, sem segundo player.

Comparação: index.html + android-library-v2.css já têm essa hierarquia e medidas CSS equivalentes. android-library-v2.js fornece mosaicos, estrela de playlist e identidade da origem em reprodução. A captura tem pastas vazias e apenas Favoritas; a aplicação também suporta quatro pastas, quatro playlists favoritas e fixados preenchidos. Essas possibilidades serão preservadas. Contagens, capas, título da faixa e duração na captura são dados de usuário, nunca fixtures de produção. A Home definitiva não faz parte desta migração.

## Autoridades preservadas

- LibraryEngine.java, LibraryIoWorker, LibrarySyncCoordinator e LibraryCatalogRepository: fontes SAF/MediaStore, permissões, catálogo, journal e sincronização. Sem alterações nesta operação.
- app.js: seleção de categoria/álbum/artista/pasta, ordenação, busca, favoritos e fila. As projeções Kotlin reutilizam essas decisões.
- PlayerLibraryStore + android-player-library.js: playlists nativas existentes e catálogo do player. Nenhuma nova migração ou mudança de schema.
- android-library-v2.js: estrelas de playlist e origem em reprodução; android-library-pins.js: fixados. Preferências existentes permanecem nos mesmos formatos.
- NativePlayerSession/PlaybackService/Media3 e NativeMiniHost: reprodução e mini definitivos. Nenhum novo serviço, motor ou observador de posição.

## Contrato de apresentação

Um ComposeView para a Biblioteca, com ViewModel/StateFlow e páginas de até 80 itens. Metadados são projetados pelo controlador atual; não há segundo catálogo. Chaves de domínio e geração da rota protegem contra ações e páginas atrasadas. Capas carregam somente para itens compostos e usam cache limitado; mosaicos reutilizam a arte original. Diálogos de gerenciamento e Explorer continuam nos controladores existentes. A superfície nativa cede espaço antes de abrir uma rota ou diálogo web.

A interface HTML permanece no repositório e pode ser recuperada pela opção experimental em Configurações. Falha ou ausência de confirmação devolve a apresentação HTML. A Home e o miniplayer existentes são preservados.

## Validação

Resultados da operação serão registrados após execução; os resultados anteriores acima não são testes desta migração. Sem alegações de testes físicos ou ganho de FPS.

## Próxima operação: Player Smooth (separada)

Reproduzir e medir, em outra branch: arrastar/soltar na fila; piscada de capa ao mudar por gesto; marquee do player/mini; atraso de letras; X de retorno à capa; formato/frequência/bits reais. Parte desses temas já tem mudanças na base, que exigem nova verificação antes de correção. Nenhuma dessas correções é adicionada nesta migração.

## Implementação entregue

`LibraryPresentation.kt` contém os modelos imutáveis e o ViewModel/StateFlow. O cache de metadados nativos mantém a primeira página e até cinco páginas próximas do viewport (máximo de 480 itens); a seleção completa continua no controlador atual. Páginas carregadas fora de ordem não expulsam o viewport atual. Geração e sessão da WebView impedem reaproveitar comandos, páginas ou confirmações de uma apresentação anterior.

`ComposeLibraryHost.kt` posiciona uma única superfície nativa acima da WebView e abaixo do NativeMiniHost existente. Reutiliza o recorte da hotbar e os mesmos insets de sistema. Cache de imagens de 6 MiB, quatro decodificações simultâneas, coalescência e cancelamento quando não há mais consumidores. Arte musical nativa usa AudioArt e respeita as miniaturas de 192/384 px solicitadas pelo controlador. Capas personalizadas, templates e imagens blob usam rasterização sob demanda da imagem original na WebView, limitada a 192 px; a resolução dessas capas nos cartões grandes ainda pode ser refinada em outra etapa.

`LibraryScreen.kt` migra cabeçalho, seis categorias, prateleiras, cartões de pasta com aba, playlists com mosaicos, fixados, listas de faixas, grade de álbuns, artistas, playlists, vídeos e busca. Usa as fontes Inter/Inter Tight existentes com pesos variáveis explícitos. Listas têm chaves de domínio; listas grandes recebem páginas de 80 registros. Não há animações contínuas novas. O sinal verde vem da identidade de reprodução existente, não da categoria que está aberta.

`android-compose-library.js` é o adaptador da apresentação existente, não um Library Engine. Resolve ações por geração e chave atuais, entrega páginas e cede a superfície antes de abrir os diálogos existentes. A busca global também usa a lista Compose e foca o campo nativo. Ao retornar da busca ao painel da Biblioteca, a consulta é limpa: sem isso, o filtro invisível podia impedir o play de Favoritas. Diálogos de edição, fixação, gerenciamento musical, menus de faixa/pasta, seleção de permissões e Explorer continuam nas implementações atuais; não foram reescritos nesta operação. A interface HTML inteira permanece recuperável em Configurações → Interface → Biblioteca Compose · experimental.

Integração Android: somente criação, ponte e descarte do novo host em MainActivity. Não foram alterados ComposeHomeHost, NativeMiniHost, NativePlayerSession, PlaybackService, classes do Library Engine, schemas, applicationId, chave de assinatura ou versão persistida dos dados. A opção experimental começa ligada neste APK e desativá-la devolve a Biblioteca anterior. Falhas de contrato ou timeout de confirmação também restauram HTML.

O teste antigo explorer2-browser.cjs ainda procurava um menu inline removido na V2. Seu seletor foi atualizado para o diálogo compartilhado já existente, mantendo as verificações de fixação, reinício, fila de 1105 faixas e ausência de importação/reinício de áudio. Nenhuma correção do Player Smooth foi acrescentada.

## Evidências e limites

- A captura `app/build/reports/compose-library/overview.png` é da composição Android real sob Robolectric. Foi inspecionada e comparada às proporções da referência: título, grade 2 × 3, fontes, espaços entre prateleiras, linha de Favoritas e fixados. As quatro cores no mosaico dessa captura são fixtures sintéticas de teste, não capas incluídas no produto. Não é uma captura de WebView + Compose + miniplayer em um aparelho.
- O teste de navegador usa o shell real com pontes Android explícitas de teste: seis categorias; nove combinações de tema/tamanho; 210 arquivos FLAC simulados; página final; busca local/global; favoritos; criação, estrela e detalhe de playlist; diálogo de fixados; rasterização; play explícito; origem verde; miniplayer nativo; confirmação/ação obsoletas; recuperação HTML. Provedores de arquivos, imagens e áudio são doubles, não comprovação de decodificação física.
- Os testes Kotlin exercitam composição/interações reais, busca focada, toque longo, pedidos lazy, listas de 10 mil registros, descarte de páginas de outra geração/sessão e limite de metadados durante rolagem longa.
- Testes existentes do catálogo/sincronização e de persistência permanecem responsáveis por idempotência, arquivos indisponíveis, retorno de permissões, favoritos, playlists, reinício e conservação dos IDs. Não foi introduzido formato novo de dados.
- Sem instalação física, Galaxy M34, áudio real/FLAC no dispositivo, reprodução com tela bloqueada/Bluetooth, medição de FPS/latência, teste de TalkBack ou comparação completa de pixels das superfícies sobrepostas. O APK precisa dessa rodada no aparelho antes da aprovação definitiva.

## Resultado final da validação local — 28/10/2026

- `npm test`: **331 aprovados, zero falhas**.
- `npm run test:integration`: aprovado.
- `python3 build.py` com JDK 17: **BUILD SUCCESSFUL**; `assembleDebug`, `assembleRelease`, `testDebugUnitTest` e `lintDebug` concluídos. **285 testes Android**, zero falhas, erros ou ignorados; lint com **zero erros**, 99 avisos e um hint.
- Navegador Chromium: `compose-library-browser.cjs`, `compose-home-browser.cjs`, `compose-player-browser.cjs`, `library-catalog-browser.cjs`, `library-engine-browser.cjs`, `v2-library-browser.cjs`, `v2-menus-browser.cjs` e `explorer2-browser.cjs` aprovados. A Home mantém nove combinações de tema/tamanho, três transformações e seis retornos animados. A Biblioteca nova passou incluindo busca global e play explícito após retornar da busca.
- Assinatura APK v2 e zipalign verificados. Isolamento debug/release conferido pelo build.py. Assets `app.js`, `android-library-v2.css` e `android-compose-library.js` dentro do APK são idênticos aos arquivos entregues; presença das classes novas, ComposeHomeHost e NativeMiniHost no DEX confirmada.
- APK local para instalação: `Onda-Player-Library-V2-Compose.apk`, **16.848.722 bytes**, mesma chave de teste existente. O arquivo `Onda-Player-1.0.3.apk` gerado pelo pipeline é idêntico a ele nesta compilação local.
- SHA-256 local: `e06a52a8568e79fdda97991710fce873f03e011500023496afab229a5bef0f94`.

O workflow remoto continua publicando `Onda-Player-APK` e `Onda-Gradle-Reports`, agora incluindo os testes de integração da Biblioteca e da Home Compose. Uma compilação remota pode produzir hash diferente: seu próprio SHA256SUMS.txt é a referência daquele artefato. Estes resultados são locais; a execução remota deve ser consultada separadamente. Não houve merge na main.

Esta é uma entrega experimental verificável, com a rodada física descrita acima ainda pendente; não constitui aprovação definitiva de desempenho, áudio em segundo plano ou fidelidade das superfícies sobrepostas em hardware.
