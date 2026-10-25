# Etapa C integrada — auditoria e implementação

Base conferida: feat/library-experience-2, a7431834efef5b35ee346b30f9780be94f14b690 (código build 42: 67ea9d656501a308f79cee9204f965b65a78eb0b). Branch experimental: feat/library-player-refinement. Nenhuma branch mais recente foi encontrada no fetch inicial.

Auditoria: MainActivity/LibraryEngine/NativeExplorer/ExplorerRepository; catálogo Kotlin da Etapa B; OndaComposeExperiment/OndaPalette; app.js, android-explorer.js, android-welcome.js, android-ambient.js, android-track-gestures.js, miniplayer.js e player-motion.js; playlists/editor de arquivos existentes.

Diagnóstico: bindMiniplayerDrag captura o arrasto à direita para guardar o miniplayer enquanto bindTrackSwipe tenta voltar uma faixa na mesma interação. O blur já tem raster e duas camadas; as sobreposições e o processamento atual reduzem a presença da capa. A coleção ainda exibe categorias antigas e rota Vídeos. Favoritar pasta também importa implicitamente, incompatível com o novo modo manual.

Arquitetura: novas superfícies em Compose hospedadas por ComponentActivity, com limites sincronizados ao espaço da biblioteca na WebView; menus e seleção de modo em Compose; catálogo e playlists existentes permanecem autoridades. Novas políticas, permissões, compartilhamento e processamento de imagem em Kotlin, com corrotinas. Java/JS/CSS apenas integração e correções dos componentes atuais. Não substituir Media3 nem Audio Lab. Compartilhar abre chooser, nunca envia a pessoas.

Este relatório será atualizado com implementação, testes, limitações e build efetivamente verificadas. Não há função declarada pronta nesta auditoria.
