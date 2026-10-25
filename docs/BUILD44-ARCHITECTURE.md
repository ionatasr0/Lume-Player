# Build 44 — contratos para 1.0.4

## Limites atuais

| Área | Responsabilidade na build 44 |
| --- | --- |
| Home | `home44.js` / `home44.css`: apresentação, saudação, histórico real e fixados. Recebe referências de reprodução e atalhos do Explorer. Não lê MediaStore nem inicia varreduras. |
| Reprodução | `android-media.js`, `OndaAudioController.kt`, `PlaybackService.java` e Media3 continuam com o transporte e a sessão existentes. Player expandido, fila e miniplayer usam o mesmo elemento e serviço. |
| Explorador | `android-explorer.js`, `NativeExplorer.java`, `explorer-queue.js` e `FolderShortcuts.kt`: navegação, autorização, atalhos e fila temporária existentes. Agora possui host separado (`explorer-host`). |
| Referências preservadas | Abertura do IndexedDB e restauração em `app.js`; mesclagem de metadados em `preserved-media.js`; vínculos nativos em `NativeMusicFiles.java`. São necessários para playback, playlists do player, arquivos e Explorer. Não constituem um novo catálogo. |
| Biblioteca futura | A rota `files-screen` contém apenas o aviso de reconstrução. O antigo motor, coordenador, observadores, worker e interface não são instanciados nem enviados ao APK. |

A Activity principal desta base ainda é uma Activity de plataforma com WebView. A Home foi feita no shell existente: não se transportou a migração de Activity/Compose da build 43. As telas Kotlin/Compose da build 42 permanecem intactas. Uma Home Compose poderá consumir os mesmos contratos sem mover o serviço de áudio.

## Dados que ficam preservados

- IndexedDB `onda-music`, versão 2: stores `tracks` e `playlists`, incluindo IDs desconhecidos, capas, ordem e dados de faixas indisponíveis.
- `onda:settings`: favoritos, bookmark de reprodução, fila durável, temas, preferências e propriedades desconhecidas. A fila temporária do Explorer continua sem substituir o bookmark durável.
- `onda:profile`, `onda:listening`, `onda:library-pins`, preferências/ordem de pastas e tombstones de remoção.
- SQLite `onda-library-index.db`, versão e journal legados: o motor foi retirado, mas nenhum banco é apagado, aberto ou migrado pela remoção.
- SharedPreferences `onda_library_engine`, `onda_music_references`, `onda_music_folders`, sessão nativa, atalhos e grants SAF.
- Músicas originais, cópias privadas existentes e Vault. Não há limpeza automática de playlists/favoritos ou exclusão de áudio por esta operação.

Os novos fixados de faixas da Home usam **outra chave**, `onda:home44-pins`. Não reinterpretam nem regravam os fixados legados. Pastas fixadas continuam pertencendo ao Explorer; desfazê-las usa as opções existentes do Explorer. Nenhum nome de pasta ou contagem da referência visual é embutido no produto.

## Contratos documentados para a biblioteca futura

1. **Identidade:** entregar IDs estáveis e referências URI; preservar ligações de playlists e favoritos. Nunca deduplicar apenas por nome. Resolver aliases apenas com prova fornecida pelo provider.
2. **Disponibilidade:** distinguir disponível, ausente, permissão revogada e armazenamento desmontado. Ausência temporária não autoriza remover registros ou favoritos.
3. **Snapshot/deltas:** publicar metadados fora da thread principal, em lotes limitados, com revisão explícita. A Home deve receber apenas um estado derivado; não deve disparar descoberta por navegação.
4. **Playback:** entregar IDs/referências ao transporte existente. Não criar outro ExoPlayer, resetar a fila ao atualizar catálogo ou substituir uma fila temporária do Explorer por resultados de indexação.
5. **Explorador:** manter navegar, tocar e fixar independentes de cadastrar na futura biblioteca. As chamadas explícitas de inclusão existentes preservam o adapter de referências; o novo catálogo deverá definir seu próprio contrato de inclusão.
6. **Migração:** inventariar IndexedDB, SQLite, prefs e grants antes de propor qualquer alteração. Documentar conversão, rollback, IDs órfãos, capas e edição pessoal. A build 44 não executa essa migração.
7. **Home:** fornecer contagem apenas quando houver fonte válida e itens reais disponíveis. Se ainda não existe snapshot válido, manter texto de estado vazio e os atalhos válidos do Explorer.

## Próxima versão

1.0.4 deverá decidir o modelo do novo catálogo, migração dos registros preservados e comportamento das playlists/favoritos antigos. Reconstrução da biblioteca, novo explorador e novo player **não foram iniciados** nesta operação.
