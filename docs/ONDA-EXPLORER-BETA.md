# Onda Explorer Beta — 0.200.22.10b2

Base auditada: `feat/onda-design` em `816e9eb8b9669b47028b085bd9b0a3a66a9e46d1` (22/10/2026), descendente de `feat/audio-lab-stage4` em `bbb1a1e`. A main permanece em 0.14.2.3 e não contém a hotbar e o Audio Lab atuais; por isso não foi usada como base. Nenhuma branch do Claude foi sobrescrita.

## Auditoria anterior às alterações

- Aplicativo híbrido: Activity/WebView com assets locais; Media3 1.11.1 no PlaybackService. Não há troca de motor, dependências nem alteração no Fade, Audio Lab/Pro, DSP, letras ou Vault.
- IndexedDB `onda-music` guarda registros e playlists na interface. NativeMusicFiles guarda referências verificadas em SharedPreferences; IDs ligam a reprodução, filas, favoritos e playlists. Arquivos novos usam `content://`, não cópias de áudio em Blob.
- AndroidMusicDiscovery lê MediaStore e documentos selecionados, identifica formato por assinatura e enriquece metadados. LibraryEngine mantém índice incremental SQLite de árvores SAF, membros e estado de disponibilidade.
- Reconhecimento automático existente: Music/Download ou aparelho, conforme preferência; pastas autorizadas têm atualização por LibraryEngine, com política de intervalo e recursão próprias. Explorer não altera esse escopo nem ativa sincronização silenciosamente quando uma nova pasta é autorizada.
- A exclusão existente remove o registro e as associações da biblioteca, grava tombstone por ID/hash/URI e remove apenas cache privado. **Não apaga o original**. Essa semântica foi mantida.
- A hotbar já tem cinco abas. Pastas antes mostrava somente a árvore inferida de músicas importadas; agora abre o Explorer. As visualizações antigas de músicas de uma pasta continuam disponíveis pelos atalhos da biblioteca/Início.
- Histórico de versão: branch diária tem `0.200.22.10b1`/29; base mais nova usa `0.14.15.2`/31. Esta entrega retoma a convenção pedida com `0.200.22.10b2`/32. Base web/cache 1.9.2. Chave de assinatura existente preservada.

## Arquitetura e APIs

`NativeExplorer.java` executa consultas e importação fora da thread de interface. A bridge envia eventos identificados (`progress`, `batch`, `done`, `error`); JS espera a persistência de cada lote antes de confirmar conclusão. Entradas selecionadas são resolvidas novamente no Android; nomes, tamanhos e URIs enviados pelo JS não são aceitos como autoridade de acesso.

Fontes:

1. **MediaStore.Audio**: volumes montados (`getExternalVolumeNames`, via MusicStorage), caminhos `RELATIVE_PATH` no Android 10+ e `DATA` nas versões antigas, tamanho e data. A hierarquia é um índice de áudio, não uma autorização para todos os arquivos. Android 8–9 separa raízes de armazenamento retornadas pelo sistema.
2. **Storage Access Framework**: `ACTION_OPEN_DOCUMENT_TREE`, `DocumentsContract` e consultas de filhos; exibe diretórios reais, inclusive vazios e arquivos não musicais. Valida árvore lembrada, permissão persistente e pertencimento de cada documento à árvore.
3. **Arquivos individuais/múltiplos**: reutiliza `ACTION_OPEN_DOCUMENT` e a revisão de importação existente. Solicita conteúdo local e preserva a permissão de leitura quando o provedor permite.
4. **Permissão de áudio**: `READ_MEDIA_AUDIO` no Android 13+; `READ_EXTERNAL_STORAGE` até API 32. Sem `MANAGE_EXTERNAL_STORAGE`, caminhos privados ou contorno de scoped storage. O Explorer não solicita escrita.

Metadados: reutiliza `readLibraryMetadata`, AudioFileProbe, MediaExtractor e MediaMetadataRetriever. Só importa áudio com decodificador disponível no aparelho; extensão não é garantia de reprodução. MP3/FLAC/WAV/M4A/AAC/OGG/OPUS seguem o suporte real existente.

## Funcionalidades

- Aba Pastas e cartão Beta do Labs abrem o mesmo navegador, sem sexta aba e sem alterar a navegação do Audio Lab.
- Fontes: armazenamento interno, SD acessível, pastas autorizadas, favoritos persistentes. Permissão perdida e pasta movida têm mensagens e caminho para autorizar novamente.
- Abrir, voltar, caminho clicável, busca por nome **na pasta atual**, ordenação por nome/data/tamanho, extensão, tamanho/data indisponíveis indicados, vazio/sem resultados/erro diferenciados.
- Todos os arquivos acessíveis / áudio / FLAC. Pastas continuam visíveis nos filtros. O filtro visual FLAC usa nome/MIME como indicação; a importação confere o formato real, inclusive arquivos com extensão enganosa.
- Adição individual, múltipla, pasta com recursão desligada inicialmente ou subpastas mediante escolha explícita. Lotes com confirmação, progresso indeterminado e cancelamento cooperativo. A UI pagina a exibição a cada 100 itens; seleção pode abranger os áudios filtrados.
- SHA-256 e identidade do documento/URI evitam duplicatas entre fontes. Recuperação mantém ID canônico e metadados editados, portanto preserva os vínculos das playlists. O arquivo original não é escrito, renomeado, copiado ou removido.
- O estado nativo de ocupado é liberado antes de emitir a conclusão, permitindo iniciar imediatamente outra importação sem uma corrida no encerramento. Cancelar conserva lotes já persistidos. O lote ainda não publicado é descartado. As gravações de importação manual, Explorer e atualização automática compartilham uma fila para evitar duplicações por corrida. Referências nativas preparadas podem permanecer, mas não criam uma faixa visível por si só. Importações explícitas só removem tombstones **depois** de persistência bem-sucedida; varreduras automáticas continuam respeitando as remoções.
- Verificação de disponibilidade ao abrir/retornar e em Atualizar (lotes de 200 IDs; limite mínimo de 30 s). Links indisponíveis saem das listas visíveis, mantendo metadados e IDs para recuperação. Cópias do Vault e fallback legado continuam válidos. Retirar a permissão não apaga playlists nem favoritos.
- Orientação “Não encontrou suas músicas?” com botão Explorar e dispensa persistente.

## Limites explícitos

- No MediaStore só aparecem pastas com áudio indexado acessível; não aparecem pastas vazias, arquivos de outros tipos ou diretórios privados. Para enumeração real, autorize uma pasta. Provedores podem restringir mais o acesso.
- Android 11+ não permite autorizar a raiz do armazenamento interno, certas raízes de SD, Download inteiro, Android/data ou Android/obb. Use subpastas permitidas ou seleção de arquivos. Não há garantia de acesso após mover/excluir arquivo, remover o SD ou revogar autorização.
- Busca é local à pasta aberta. Hash lê o conteúdo inteiro; em FLACs grandes a operação pode demorar. Cancelamento é cooperativo entre consultas/blocos de leitura, sujeito à resposta do provedor.
- Bibliotecas imensas ainda exigem teste no aparelho: consulta de um volume é linear, validação percorre os vínculos e a fila de importação mantém entradas na memória. Não se afirma suporte ilimitado.
- “Remover do Onda” continua sendo desvincular. **Excluir fisicamente do dispositivo não foi acrescentado a este navegador de leitura/importação**. Se vier depois, deve ser uma ação separada e confirmada, usando `MediaStore.createDeleteRequest`/consentimento recuperável ou `DocumentsContract.deleteDocument` com permissão de escrita; não reutilizar o botão de remoção atual.
- Um processo encerrado pelo Android conserva os registros já persistidos. É possível continuar escolhendo a pasta novamente; não há promessa de serviço de importação em background após encerrar o processo.

## Arquivos alterados

| Arquivos | Responsabilidade |
|---|---|
| `app/src/main/java/com/interbus/ondaplayer/NativeExplorer.java` | Navegação, validação de origem, importação, hash, cancelamento e disponibilidade |
| `app/src/main/java/com/interbus/ondaplayer/MainActivity.java` | Bridge, seletor, permissão, versão e encerramento do worker |
| `app/src/main/assets/www/android-explorer.js`, `android-explorer.css` | Interface, filtros, favoritos, seleção, progresso e confirmação |
| `app/src/main/assets/www/app.js` | Hotbar/Labs, persistência, recuperação de IDs, disponibilidade e correção da limpeza antecipada de tombstones |
| `app/src/main/assets/www/android-library-engine.js` | Ocultar referências indisponíveis sem excluir registros |
| `app/src/main/assets/www/index.html`, `sw.js` | Estilos, metadados e cache |
| `app/build.gradle`, `app/src/main/AndroidManifest.xml`, `package.json`, `build.py` | Versões sincronizadas e nome do APK |
| `tests/explorer.test.js`, `app/src/test/java/com/interbus/ondaplayer/NativeExplorerTest.java` | Testes de UI/bridge/commit e ContentResolver/provedores |
| `tests/onda0141.test.js`, `tests/onda20022.test.js` | Metadados da release e a exceção de verde suave exigida para o Explorer |
| `docs/ONDA-EXPLORER-BETA.md` | Auditoria, arquitetura, limites e validação |

## Validação

- Local: **241 testes Node passaram**. Incluem 7 testes do Explorer (filtros/busca/ordem, favoritos, recuperação, persistência falha, bridge ordenada e UI funcional com importação/recursão/cancelamento duas vezes/permissão revogada e serialização das gravações concorrentes). Integração JSDOM `npm run test:integration` passou, cobrindo importação nativa, falha de gravação, playlists/favoritos/IDs, reprodução simulada e reinício.
- Compilação Java isolada de NativeExplorer contra SDK 36 passou, com colaboradores substituídos somente para conferir tipos/API. **Não equivale à compilação do aplicativo.**
- Gradle local: solicitado assembleDebug + testDebugUnitTest + lintDebug; bloqueado antes da configuração pelo download de Gradle (rede indisponível). Chromium não está instalado neste ambiente; o teste visual real não foi executado.
- GitHub Actions da branch executa a suíte Node, integração, build.py (assembleDebug, testes Robolectric, lint), assinatura e alinhamento. O resultado e o APK devem ser consultados na execução vinculada ao commit da entrega. O teste NativeExplorerTest usa ContentResolver, cursores e arquivos locais reais em Robolectric; a extração de metadados é injetada. Não constitui validação física de MP3/FLAC.

- Runner nativo opcional (`tests/run-native-library.py`, dependências cacheadas): falhou na asserção `persisted metadata reused across engine restart; corrupt file retried`. `LibraryEngine.java`, `LibraryScanPolicy.java` e o teste são idênticos à base auditada; não foi uma regressão em arquivos modificados. Na repetição integral, o runner passou, incluindo 3.000 arquivos sem releitura. A primeira falha foi intermitente; permanece registrada e a asserção não foi removida.

### Checklist em dispositivo físico — ainda pendente

Armazenamento interno; cartão SD real; seleção e persistência SAF após reinício; MP3 e FLAC reais; pasta sem/com subpastas; duplicatas entre MediaStore/SAF; favoritos; busca/filtros; arquivos movidos/excluídos; revogação; reprodução e playlists antigas; Fade e Audio Lab/Pro ativos durante a navegação/importação; desempenho de bibliotecas grandes. Nenhum destes testes físicos foi declarado concluído.

## Referências oficiais consultadas

- https://developer.android.com/training/data-storage/shared/documents-files — seleção, persistência, restrições e propriedades dos documentos.
- https://developer.android.com/training/data-storage/shared/media — volumes, permissões de áudio, scoped storage e exclusão com consentimento.
