# Onda API 0.1.0-alpha — investigação anterior à implementação

Data: 20/10/2026. Laboratório privado, não comercial. Nenhum código do SimpMusic/core será incorporado.

## Bases verificadas

- Onda: `feature/media3-0.14.2.3`, commit `aa9b67b8525dd95f4f91c58082570cc385caf0aa`. A `main` continua em `996a146`, versão 0.11.1, sem a migração. Usar a main como base reintroduziria o motor antigo.
- SimpMusic: `dev`, `0bc02c66db8482822800ecc7cf56413625048702`.
- core: submódulo fixado pelo SimpMusic em `adac4c90d118cc836d9a3dad77b15a17646ee613`; o HEAD de `multiplatform` também aponta para esse mesmo commit.
- Sem `AGENTS.md` no Onda. A cópia local foi obtida por blobs com verificação SHA-1 Git. Seu commit inicial é um snapshot local, não o histórico remoto; publicar somente árvores sobre o pai remoto correto.

## Onda: componentes e contratos

| Responsabilidade | Arquivos | Observação |
| --- | --- | --- |
| Interface | `app/src/main/assets/www/index.html`, `app.js`, `navigation.js` | HTML/CSS/ES modules dentro de WebView; estado, biblioteca, IDs e fila na camada web. |
| Ponte | `MainActivity.java`, `android-media.js` | `OndaAndroid.command` recebe JSON; `__ondaNativeState` atualiza a UI. Navegação externa e requisições externas da WebView são bloqueadas; CSP restrita. |
| Motor | `OndaAudioController.java` | Uma instância ExoPlayer. Timeline atualizada por diferenças; `onda-track:///id` resolvido no loader para assets, MediaStore, SAF, legado ou Vault. |
| Segundo plano | `PlaybackService.java`, `SessionTransport.java`, `PlaybackIntents.java` | MediaSessionService, sessão, foco, notificação, transporte e timer existentes. Não substituir. |
| Persistência | `NativeSessionStore.java`, IndexedDB em `app.js`, `queue.js` | Sessão nativa e metadados locais persistidos separadamente. Retomar catálogo exige restaurar IDs e fontes autorizadas sem depender de busca na rede. |
| Equalizador | `NativeEqualizer.java`, `EqualizerCurve.java`, `android-equalizer.js` | Efeito no audioSessionId do ExoPlayer; offload desativado. Normalização em `OndaLoudness.java`/`LoudnessAudioProcessor.java`. |
| Biblioteca | `NativeMusicFiles.java`, `LibraryEngine.java`, `MusicStorage.java`, `android-library-engine.js` | Originais MediaStore/SAF, FLAC e revisão de importação já implementados. |
| Playlists e temas | `playlists.js`, `playlist-ui.js`, `android-glass.*`, `android-player-modes.js`, `android-vinyl.*`, `android-lyrics.*` | Preservar contratos de faixa, favoritos, player compacto/expandido e animações. |
| Widgets e compartilhamento | `OndaWidgets.java`, providers, `NativeShare.java`, `OndaShareFileProvider.java`, manifest | Authority do provider é fixa e precisa ser isolada por applicationId. Classes continuam no namespace Java original; ações internas usam pacote do contexto. |
| Compilação | `app/build.gradle`, `build.gradle`, `gradle/wrapper`, `build.py`, workflow | SDK 36, mínimo 26, Media3 1.11.1, Java 17 no CI; Robolectric 4.17. `build.py` gera APK assinado e checksum. |

## SimpMusic/core: mapa funcional

Os caminhos abaixo são relativos ao repositório indicado, não arquivos a copiar.

| Camada | Arquivos inspecionados | Organização |
| --- | --- | --- |
| UI | SimpMusic `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/viewModel/SearchViewModel.kt` | ViewModel coordena filtros, histórico e resultados por tipo. Interface Compose/KMP, não HTML. |
| Pesquisa | core `data/src/commonMain/kotlin/com/maxrave/data/repository/SearchRepositoryImpl.kt` | Métodos de músicas, vídeos, artistas, álbuns e playlists; `Flow<Resource<...>>`, parsers e continuações paginadas; chama `YouTube.search`. |
| Entidades | core `service/kotlinYtmusicScraper/src/commonMain/kotlin/com/maxrave/kotlinytmusicscraper/models/YTItem.kt`, `pages/SearchPage.kt` | IDs, títulos, artistas, álbum, duração, thumbnails, tipos e endpoints separados do URL de áudio. |
| Artista/álbum | core `data/.../repository/ArtistRepositoryImpl.kt.kt`, `AlbumRepositoryImpl.kt` | Dados remotos, entidades locais, favoritos/seguimento e navegação por browse ID. |
| Playlists | core `data/.../repository/PlaylistRepositoryImpl.kt`, `SongRepositoryImpl.kt` | Entidades locais e remotas, biblioteca, sincronização e metadados. Não equivale ao JSON/IndexedDB do Onda. |
| Fontes | core `data/.../repository/StreamRepositoryImpl.kt`, `service/.../YouTube.kt`, `extractor/Extractor.jvm.kt` | Consulta player, escolhe formato/itag e resolve streams; extratores PipePipe/NewPipe e decodificação com alternativas remotas. URL acessível não comprova autorização de uso. |
| Reprodução | core `media/media3/src/main/java/com/maxrave/media3/service/SimpleMediaService.kt`, `media/media3/build.gradle.kts` | Serviço Media3 com dependências de common/domain e DI Koin, caches e demais recursos próprios. Não é um plugin que se encaixa diretamente no Onda. |

## Licenças, dependências e incompatibilidades

Ambos os repositórios de referência declaram GPLv3 (`LICENSE`, mesmo blob `f288702`). Sua licença de código não concede direitos sobre catálogo/áudio do YouTube. Não copiar, portar trechos nem adicionar esses módulos como dependência ao APK privado. Uma integração derivada distribuída exigiria avaliar e cumprir a GPL e as licenças transitivas. O Onda não declara licença pública no repositório consultado.

O core atual requer Kotlin Multiplatform, corrotinas/Flow, serialização/Ktor, Koin e seus modelos/banco locais; módulo Media3 usa Java 21 e compileSdk 37. O Onda é Java + JS, SDK 36 e Media3 1.11.1. Importar seu serviço duplicaria propriedade do player e criaria riscos para foco, EQ, fila e notificações. Não haverá nova dependência Android.

As [políticas do YouTube](https://developers.google.com/youtube/terms/developer-policies) e seu [guia](https://developers.google.com/youtube/terms/developer-policies-guide) vedam, entre outros casos, isolar áudio e usar player em segundo plano. Não foi identificada autorização específica para reproduzir o YouTube Music no motor nativo do Onda. Portanto, scraping, extração de assinatura, cookies Google, proxies e URLs desses extratores ficam fora desta Alpha. Não apresentar este laboratório como fusão completa do backend SimpMusic.

## Plano implementável com fontes permitidas

1. Branch `feature/onda-api-0.1.0-alpha` criada a partir da base Media3; PR de revisão contra `lab/onda-api`, outra branch criada no mesmo commit Media3, sem merge automático. Assim, até um eventual merge desse PR fica isolado das branches oficiais. Nenhuma alteração direta em branches oficiais.
2. Aplicativo `com.interbus.ondaapi`, nome Onda API, versão 0.1.0-alpha, ícone identificado com API; namespace Java mantido. Dados internos/WebView/IndexedDB separados pelo sandbox Android; authority de compartilhamento por `${applicationId}`. Sem migração, acesso ou limpeza dos dados do Onda oficial.
3. Catálogo por adaptador MusicBrainz com músicas (`recording`), artistas (`artist`) e álbuns (`release-group`), detalhe e paginação. Apenas metadados básicos; [CC0 nos dados centrais](https://musicbrainz.org/doc/About/Data_License). Serviço não comercial gratuito, User-Agent identificável, no máximo uma chamada/segundo, timeout, limites e cache de memória. Uso comercial requer plano próprio.
4. Gravações auditadas da Sonata ao Luar, Paul Pitman/Musopen, no Wikimedia Commons: [Adagio](https://commons.wikimedia.org/wiki/File:Ludwig_van_Beethoven_-_sonata_no._14_in_c_sharp_minor_'moonlight',_op._27_no._2_-_i._adagio_sostenuto.ogg) e [Presto](https://commons.wikimedia.org/wiki/File:Moonlight_Sonata_Presto.ogg). Páginas declaram composição e gravação em domínio público, com confirmação VRT. Atribuição exibida; URLs fixos autorizados, sem aceitar streams arbitrários da UI. Capas ilustrativas próprias identificadas como tal, pois metadados MusicBrainz não concedem direitos às capas comerciais.
5. Reusar fila e serviço existentes, adicionando somente resolução das duas fontes verificadas. Resultado MusicBrainz não deve criar botão de play ou suposta correspondência com essas gravações. Falhas de rede não podem alterar a biblioteca local.

## Validação prevista

Testes JS existentes, regras Java, regressão nativa, testes específicos de domínio/URL/IDs, restauração de fila mista, pesquisa/paginação/erros, integração visual em navegador e Gradle assemble/test/lint pelo pipeline. Validar manifesto e APK para identidade/authority distintas. Sem aparelho físico, instalação simultânea, saída audível FLAC/EQ, Bluetooth, tela bloqueada, rede móvel/bateria e retorno após morte do processo devem permanecer explicitamente pendentes.
