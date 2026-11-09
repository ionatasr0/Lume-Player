# Onda Player · Auditoria da Operação Metrolist

**Data** 9 de novembro de 2026

**Base inspecionada** [`novo-onda` em `b462ff2`](https://github.com/ionatasr0/Onda-Player/commit/b462ff231567011fe0401000b5e3102f77e3b7c2)

**Referência** [Metrolist `v13.7.0`](https://github.com/MetrolistGroup/Metrolist/releases/tag/v13.7.0), cruzado com o ZIP descompilado fornecido.

## Resultado

A integração com o YouTube Music ficou bloqueada por dois requisitos da operação. A documentação pública do Google oferece busca de vídeos, canais e playlists, além de OAuth para recursos da YouTube Data API. O catálogo musical nativo e os URLs de áudio autorizados para um player próprio não aparecem nessa superfície. As políticas dos serviços de API também vedam separar o áudio, reproduzir em um player oculto e guardar cópias do conteúdo audiovisual sem a aprovação aplicável. O IFrame oficial é um player de vídeo e não atende ao requisito de usar o player Compose original para áudio em segundo plano. [Referência REST](https://developers.google.com/youtube/data/reference/rest) · [Busca](https://developers.google.com/youtube/data/reference/rest/v3/search/list) · [Playlists](https://developers.google.com/youtube/data/reference/rest/v3/playlists/list) · [Políticas](https://developers.google.com/youtube/terms/developer-policies) · [IFrame](https://developers.google.com/youtube/iframe_api_reference)

A branch Compose `novo-onda` e o APK Build42 usam o decodificador FLAC Kotlin no Media3. A implementação histórica de libFLAC/JNI existe em outra branch e a saída direta do protótipo histórico aceita apenas PCM16. As bases inspecionadas não demonstram o caminho JNI com saída direta de 16 e 24 bits pedido como ponto de partida. Esta entrega é documental.

## Onda Player

Os caminhos Kotlin abaixo são relativos a `app/src/main/kotlin/com/interbus/ondaplayer/`.

| Área | Arquivos e comportamento observado |
| --- | --- |
| Interface | `ui/OndaApp.kt` organiza as rotas Compose. `ui/TabScreens.kt` contém Home e abas da biblioteca. `ui/SettingsAndSearch.kt` filtra faixas, artistas e álbuns locais. `ui/PlayerScreen.kt` e `ui/Chrome.kt` implementam o player e o miniplayer. |
| FLAC e saída | `engine/OndaEngine.kt` registra o renderizador do Onda no Media3 e usa `engine/FlacFrameDecoder.kt`. O formato de saída declarado é PCM16 para fontes de até 16 bits e PCM float para fontes acima de 16 bits. O PCM float observado no código não comprova a saída física bit-perfect. |
| Serviço e sessão | `playback/PlaybackService.kt` cria o ExoPlayer com `OndaRenderersFactory`, configura foco de áudio e wake mode e entrega o player à MediaSession. O serviço registra transições no histórico e fornece ações de favorito e aleatório. |
| Fila e retomada | `playback/Playback.kt` e `ui/QueueScreen.kt` usam o controller da sessão. `playback/ResumeStore.kt` grava IDs numéricos, índice, posição, aleatório e origem da fila, e reconstrói os itens pelo MediaStore. Um identificador remoto textual seria descartado pela persistência atual. |
| Biblioteca e dados do usuário | `data/Library.kt` indexa o MediaStore. `data/UserStore.kt` persiste favoritos, contagem, recentes e playlists via SharedPreferences, com IDs locais numéricos. A persistência atual dessas funções não usa Room. |
| Capas e letras | `ui/Art.kt` usa cache em memória para capas locais. `lyrics/LyricsRepository.kt` prioriza a letra escolhida, arquivos LRC ao lado da faixa e letras embutidas. `ui/LyricsPanel.kt` controla a apresentação. |

[Pasta Kotlin da base auditada](https://github.com/ionatasr0/Onda-Player/tree/b462ff231567011fe0401000b5e3102f77e3b7c2/app/src/main/kotlin/com/interbus/ondaplayer)

### Comparação das bases de áudio

| Referência | Evidência |
| --- | --- |
| [`novo-onda` · `b462ff2`](https://github.com/ionatasr0/Onda-Player/blob/b462ff231567011fe0401000b5e3102f77e3b7c2/app/src/main/kotlin/com/interbus/ondaplayer/engine/OndaEngine.kt) | Projeto Gradle com um módulo `:app`, renderizador FLAC Kotlin e `DefaultAudioSink` do Media3. |
| [`recovery/dsp-transplant-build42` · `258d189`](https://github.com/ionatasr0/Onda-Player/blob/258d189b03b7c5c9fb930bcfdd7b91edd2e90505/app/src/main/kotlin/com/interbus/ondaplayer/engine/OndaEngine.kt) | O código usa `FlacFrameDecoder` e configura o provedor AudioTrack no sink do Media3. O APK fornecido declara versão `2.0.10-build42-dsp-transplant-experimental`, código 62, pacote `com.interbus.ondaplayer`, SDK mínimo 26 e alvo 36. Foram encontrados dez DEX, as classes próprias do decodificador Kotlin e somente `libandroidx.graphics.path.so` nas quatro ABIs. O manifesto do APK não declara INTERNET. |
| [`labs/audiotrack-engine` · `800648e`](https://github.com/ionatasr0/Onda-Player/tree/800648e1296e39bd467931f47f0cd7cf1262d8cc) | `onda-flac-native/src/main/cpp/` integra libFLAC 1.5.0 e JNI. `OndaFlacDecoder.kt` carrega `onda_flac_jni`. `LabsDirectAudioTrack.kt` é um protótipo independente da MediaSession e exige PCM16. |

## Metrolist 13.7.0

| Área | Evidência no código-fonte e no material inspecionado |
| --- | --- |
| Pesquisa e HTTP | [`OnlineSearchViewModel.kt`](https://github.com/MetrolistGroup/Metrolist/blob/v13.7.0/app/src/main/kotlin/com/metrolist/music/viewmodels/OnlineSearchViewModel.kt) aplica filtros e pagina via continuação. [`YouTube.kt`](https://github.com/MetrolistGroup/Metrolist/blob/v13.7.0/innertube/src/main/kotlin/com/metrolist/innertube/YouTube.kt) interpreta os itens. [`InnerTube.kt`](https://github.com/MetrolistGroup/Metrolist/blob/v13.7.0/innertube/src/main/kotlin/com/metrolist/innertube/InnerTube.kt) configura Ktor com engine OkHttp e delega `search`, `browse`, `next` e `player` ao InnerTubeX. A dependência da tag é InnerTubeX `v0.5.2`. |
| Login | [`LoginScreen.kt`](https://github.com/MetrolistGroup/Metrolist/blob/v13.7.0/app/src/main/kotlin/com/metrolist/music/ui/screens/LoginScreen.kt) abre o login do Google em WebView, lê cookies por `CookieManager`, consulta dados da página via ponte JavaScript e persiste a sessão que alimenta o InnerTube. O Smali de login confirma a WebView e a interface JavaScript. Esse fluxo difere da autorização OAuth para apps Android e é incompatível com a restrição de login desta operação. [OAuth para apps instalados](https://developers.google.com/identity/protocols/oauth2/native-app) |
| Resolução de áudio | [`InnerTubeXPlayer.kt`](https://github.com/MetrolistGroup/Metrolist/blob/v13.7.0/app/src/main/kotlin/com/metrolist/music/utils/InnerTubeXPlayer.kt) seleciona streams pelo identificador de vídeo e usa extração com lógica de assinatura, cliente alternativo e integração com provas de origem. [`MusicService.kt`](https://github.com/MetrolistGroup/Metrolist/blob/v13.7.0/app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt) usa `ResolvingDataSource`, caches separados e ExoPlayer numa MediaLibrarySession. O Smali confirma os componentes de extração e cache. |
| Biblioteca, letras e downloads | [`SyncUtils.kt`](https://github.com/MetrolistGroup/Metrolist/blob/v13.7.0/app/src/main/kotlin/com/metrolist/music/utils/SyncUtils.kt) sincroniza conteúdos com a [base Room](https://github.com/MetrolistGroup/Metrolist/blob/v13.7.0/app/src/main/kotlin/com/metrolist/music/db/MusicDatabase.kt). [`LyricsProviderRegistry.kt`](https://github.com/MetrolistGroup/Metrolist/blob/v13.7.0/app/src/main/kotlin/com/metrolist/music/lyrics/LyricsProviderRegistry.kt) reúne provedores de letras. [`DownloadUtil.kt`](https://github.com/MetrolistGroup/Metrolist/blob/v13.7.0/app/src/main/kotlin/com/metrolist/music/playback/DownloadUtil.kt) usa a mesma cadeia de mídia e cache. O manifesto extraído declara INTERNET, serviço de mídia e serviço de download. |

O Java extraído contém classes geradas e reconstruções com falhas. Para os caminhos críticos, a análise usou o Kotlin da tag e o Smali como confirmação independente. A análise estática não identifica a causa do HTTP 403 das builds anteriores do Onda. Para diagnosticar uma ocorrência concreta, faltam a etapa exata da requisição, a origem do erro e o status retornado em uma execução real, com credenciais e URLs assinados omitidos.

O Metrolist e o InnerTubeX publicam licença GPL-3.0 nas versões auditadas. A compatibilidade de distribuição de código incorporado ao Onda não foi estabelecida. A auditoria não incorporou código, dependências, cookies ou chaves dos projetos de referência. [Licença do Metrolist](https://github.com/MetrolistGroup/Metrolist/blob/v13.7.0/LICENSE) · [Licença do InnerTubeX](https://github.com/MetrolistGroup/InnerTubeX/blob/v0.5.2/LICENSE)

## Condições para retomar a implementação

1. Obter acesso documentado a um fornecedor autorizado que ofereça ao Onda o catálogo e a entrega de áudio para player Android próprio, com permissão expressa para o uso em segundo plano. Confirmar separadamente o acesso à biblioteca da conta, as condições para cache e downloads e a disponibilidade de letras. OAuth da YouTube Data API autoriza operações dentro dos escopos dessa API. [Autorização](https://developers.google.com/youtube/data/guides/authentication)
2. Fixar a revisão Compose que será a referência do motor local. Se a meta for manter JNI/libFLAC com AudioTrack direto em 16 e 24 bits, primeiro integrar e validar esse caminho na base Compose. Usar a branch Labs como evidência histórica e separar essa recuperação da integração online.
3. Quando os dois requisitos estiverem resolvidos, usar uma única MediaSession com coordenação no serviço. Introduzir uma chave de faixa com origem e ID estável, preservar as referências numéricas existentes e persistir a posição pelo item da fila, inclusive em filas mistas e com repetição de uma mesma faixa. Resolver a mídia sob demanda antes de inicializar o motor online e preservar o renderer local. As superfícies Compose existentes podem receber os estados da sessão sem um segundo player visual.
4. Fazer primeiro a prova de busca → faixa autorizada → reprodução real. Cobrir pausa, seek, fila mista, troca de motor, retomada e preservação das playlists. Verificar em Android a reprodução com tela apagada, notificação e Bluetooth. No cliente autorizado, limitar as tentativas transitórias e distinguir sessão expirada (401), recusa (403), item ausente (404), limite (429) e falhas de servidor (5xx). Testar login e 2FA com uma conta de teste se o fornecedor oferecer biblioteca autorizada.

## Verificações executadas

| Verificação | Resultado |
| --- | --- |
| Integridade dos dois arquivos anexados | ZIP e APK passaram na verificação CRC de todas as entradas. |
| Inspeção estática do APK do Onda | Manifesto binário lido, DEX próprios identificados e bibliotecas nativas inventariadas. |
| Inspeção da referência Metrolist | Manifesto e metadados Apktool lidos. Kotlin da tag cruzado com classes de busca, login e resolução presentes no arquivo descompilado. |
| Compilação e testes Android | Não executados. Não há código online nesta entrega. O executor tem Java 17 e não expôs SDK Android, ADB ou emulador durante a inspeção. |
| Pesquisa, reprodução, login, 2FA, rede, segundo plano, Bluetooth e migração | Não executados. Nenhuma dessas funcionalidades foi marcada como aprovada. |

**SHA-256 dos arquivos recebidos**

- `Onda-DSP-Transplante-Build42-258d189 (1).apk` — `47c83b2bc20021e15e14d2b156a66238b0cc2f8236f45739097e9cf4da438d74`
- `Metrolist-13.7.0-descompilado(1).zip` — `8c623d193330c19220c00340b418ecbdc50f4d3f5fea198e5368e5b0fe480126`
