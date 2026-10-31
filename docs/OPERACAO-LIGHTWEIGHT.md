# Operação Lightweight — auditoria e validação

## Base e auditoria anterior às edições

- Branch autorizada: `labs/audiotrack-engine`.
- HEAD inicial: `864fbc037237d155101689cd8a70b796394b3ffc`.
- Clone limpo: nenhuma alteração local prévia. Histórico recente inspecionado: letras no verso atual, pictogramas e página Sua Onda, preservação do player na rotação, continuidade da capa e suspensão de observadores ocultos. Essas mudanças foram mantidas.
- Inicialização: `MainActivity.onCreate` cria os hosts, a WebView carrega `index.html`/`app.js`, `restoreLibrary` restaura o banco e a sessão. A Home é alimentada pelo adaptador `android-compose-home.js` e desenhada por `ComposeHomeHost`.
- Antes: `OndaLaunchHost` adicionava uma composição de tela inteira, observador global de animações, timeline de 2060 ms, saída de 340 ms e coroutine de carregamento lento. `android-launch-early.js`, `android-launch.js` e `android-launch.css` implementavam outra introdução no navegador, com temporizadores. Referências no HTML, app, configurações, gerador web e testes foram mapeadas.
- `android-welcome.js/css` têm outras responsabilidades: perfil `onda:profile`, saudação opcional, seleção de escopo e descoberta. Permanecem. A recepção pode ser aberta explicitamente em Configurações; nunca cobre a abertura.
- Dependências: Java hospeda Activity/WebView e bridges; JS mantém os adaptadores e preferências existentes; Kotlin/Compose apresenta as telas e observa a sessão Media3; Labs acrescenta JNI/libFLAC e AudioTrack, Standard continua independente. Nenhuma tela WebView foi acrescentada.
- Testes existentes: Node, JSDOM, Chromium/Playwright, JUnit/Robolectric/Compose, equivalência Java/Kotlin e JNI/PCM. A execução inicial restrita teve 60/65 arquivos aprovados; cinco chamadas de subprocesso foram bloqueadas pelo sandbox. Com JDK 17 e acesso de subprocesso/rede adequado, a suíte executou 368 testes sem falhas. Não se alteraram testes de áudio para contornar essa limitação.

## Riscos e decisões

1. Uma splash que impede o pre-draw não pode aguardar um callback de desenho da Home: isso causaria espera circular. A prontidão agora vem do layout Compose e do callback visual da WebView. `StartupGate` não contém relógio, duração mínima, polling nem controle de áudio.
2. A splash obrigatória usa AndroidX Core Splashscreen 1.0.1, dependência pequena dedicada à compatibilidade do sistema (API mínima do app: 26). Removida somente a introdução do app. A saída da splash não adiciona fade próprio.
3. A biblioteca e a sessão continuam sendo restauradas uma vez pelo caminho existente. IDs, bancos, formatos persistidos, favoritos, playlists e estatísticas não foram migrados nem apagados. A antiga preferência de abertura, se existente, permanece como dado legado sem efeito.
4. Alterar áudio, buffers ou prioridade de threads sem dispositivo criaria risco desnecessário: nenhuma dessas áreas foi modificada.
5. Caches não reciclam bitmaps ainda usados por composições. A redução atua no tamanho solicitado/decodificado, preservando capas e gestos.

## Kotlin, fluidez, energia e memória

| Componente auditado | Constatação / ação |
| --- | --- |
| `PlaybackService.kt` | Ticker também mede escuta e estatísticas; histórico, faders e sleep têm responsabilidades distintas. Fechamento remove callbacks e libera sessão/controller. Mantidos PCM, frequência de amostragem da escuta, buffers e prioridades. |
| `ComposeHomeHost.kt` | Relógio da saudação continuava acordando na composição retida. Agora só roda com Home ativa e lifecycle STARTED. Readiness de layout substitui a antiga dependência de desenho. |
| `ComposeLibraryHost.kt` | Cache de 6 MiB e quatro decodes concorrentes já limitavam retenção, mas capas vindas da WebView eram decodificadas na resolução inteira. Reutilizado `AudioArt.decode(...,192)`, com subsampling antes da alocação e proporção preservada, no mesmo dispatcher IO. Scope e requisições continuam cancelados no destroy. |
| `NativeMiniHost.kt` | Capas vizinhas de 768 px excediam a necessidade do miniplayer de 46 dp. Pedidos passam a 256 px, como a capa atual; o player expandido mantém sua resolução. Recolher o mini suspende sua observação. Payload inválido agora desativa a apresentação, evitando observador ativo numa view escondida. |
| `OndaSmooth.kt` | Gestos, slots congelados, cancelamento e continuidade durante trocas rápidas já têm testes. Preservados para não regredir as correções recentes; durações não foram aumentadas. |
| `OndaFlacEngine.kt`, `OndaFlacAudioSink.kt`, decoder e AudioTrack | Preflight fecha streams; sink encaminha flush/reset e mantém alinhamento de frames. Nenhuma mudança no motor, buffer de 160 ms ou thread de áudio. |
| `MediaStoreCatalogSource.kt` | Queries são feitas pelo worker IO, com CancellationSignal, paginação, checkpoints de geração e reconciliação transacional. Cursor nulo/erro não implica exclusão. Mantida essa proteção dos dados. |
| `NativePlayerSession.kt`, `AudioArt.kt` | Sessão já usa sinalização, lifecycle e contagem de observadores; cache de capas do player é limitado a 12 MiB. Decoder compartilhado de capas reutilizado, sem criar outro cache. |
| Pastas, playlists, Sua Onda, hotbar, configurações e letras | Preservadas telas migradas, banco e gestos; regressões cobertas pelas suítes existentes. Removida apenas a opção que ativava a introdução extinta. |
| `android-welcome.js` | Removidos temporizadores que aguardavam a introdução e abriam recepção automaticamente. Relógio web da saudação cancela seu timer com a página oculta ou saudação desativada. Descoberta e perfil permanecem. |

Não há medição de PSS/RSS, tempo de cold start em Android, energia ou frame time em dispositivo nesta operação. Os valores anteriores de 209 + 65 MiB não servem como medição antes/depois. A WebView continua presente e sua memória não foi contabilizada como removida.

## Testes e entrega

Resultados locais confirmados até a revisão inicial:

- Node: 368 aprovados, zero falhas.
- JSDOM: integração da biblioteca/persistência e player Compose aprovadas.
- JNI/libFLAC: 52 testes aprovados; PCM idêntico à referência, mono/estéreo/multicanal, 16/24 bits e seek/reset/fronteiras de pacotes.
- Chromium: abertura sem introdução com preferências de movimento ligadas/desligadas, recarga/retorno, navegação e viewport vertical/horizontal; referências da biblioteca, favoritos e preferências preservadas; nenhum comando de transporte disparado pela abertura.
- Chromium adicional: Home (9 casos), Biblioteca (210 faixas, paginação e playlists), fluidez (2.000 faixas/fila de 1.000), gestos, três temas, Configurações (12 combinações de tema/viewport) e player aprovados. Os tempos isolados de navegador não constituem comparação Android antes/depois.
- Build local: configuração Gradle alcançada, interrompida por NDK 27.2.12479018 ausente/licenças não configuradas no ambiente. O workflow existente prepara NDK/CMake e licenças.
- Testes acrescentados: prontidão de startup nas duas ordens de chegada, entrada externa sem Home, recepção somente explícita, timer web sem wakeups em background e thumbnails grandes/inválidas/pequenas.
- Actions: limites de fase Node/JSDOM e de cada subprocesso Chromium, TERM seguido de KILL se necessário; tarefas de teste Gradle limitadas a oito minutos. Mantido watchdog existente de grupos de processos e limites globais, sem aumentá-los.

Build, testes Gradle/lint e artefato são acompanhados na execução `Compilar APK` do commit publicado. A entrega só pode informar sucesso após confirmar a conclusão e existência do APK.

Limitações: sem aparelho/emulador Android conectado. Abertura fria/quente real, splash em APIs 26/31/36, reprodução AudioTrack na tela desligada, energia, PSS/RSS e ausência de vazamentos ao longo de sessões precisam de validação em dispositivo. Chromium usa bridges de áudio simuladas e os testes JNI não equivalem a saída física AudioTrack. Não há comparação numérica de desempenho.
