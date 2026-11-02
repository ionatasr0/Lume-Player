# 6CC — estabilização e recuperação (APK 57)

## Base e arquitetura preservada

Base auditada antes de alterar o código: `labs/aaudio-6cc` / `77351b06eb7b945cd4a0b6a6ea9e6466deb40ed3`. Auditoria registrada no commit `2fe26ce`, em [6CC-STABILIZATION-AUDIT.md](6CC-STABILIZATION-AUDIT.md). O desenvolvimento permanece nessa branch experimental; não há merge para novo-onda/main.

A base já usava Media3/ExoPlayer para coordenação de timeline, fila, extração e MediaSession. Isso foi identificado explicitamente, sem presumir que Media3 servia apenas à sessão. Esta operação não cria nem reinstala outro player: preserva o coordenador existente, libFLAC/JNI, o único AAudioSink e a guarda nativa que recusa uma segunda saída. DefaultAudioSink/AudioTrack continuam fora da fábrica ativa. DSP permanece desativado.

## Notificação: Aleatório e Favoritos

`NotificationActions` centraliza comandos, ícones, estados, slots e execução, usados pelo serviço e pela interface. Os comandos são concedidos a todos os controladores aceitos, incluindo o controlador da notificação. São disponibilizados em mediaButtonPreferences e customLayout compatível; slots secundários recebem fallback OVERFLOW. Extras reservam os slots anterior/próxima, preservando os comandos de transporte.

Aleatório altera o estado real do mesmo Player, sem setMediaItems/reconstrução da coleção. A ordem de shuffle existente permanece disponível ao alternar. Favoritos usa exclusivamente UserStore, já observado pelo player expandido, biblioteca e demais telas. A mutação atualiza a preferência persistente, o ícone e os layouts da sessão.

O provider real de notificação foi testado nas APIs 28 e 33, incluindo ambas as ações e os controles de transporte. Android/OEM decide quantos controles cabem na versão compacta: Android antigo pode mostrar somente três controles compactos e os demais ao expandir; Android 13+ também usa o estado da MediaSession para compor a central. Disponibilidade dos comandos é garantida pelo contrato; a apresentação exata de um fabricante ainda exige aparelho.

## Fila: identidade e transação

Cada ocorrência tem um UUID em MediaMetadata.extras, separado do mediaId da música. Repetir uma música mantém o mesmo ID de biblioteca, mas recebe outra ocorrência. IDs existentes únicos são preservados; inserir uma cópia de MediaItem que já está na fila renova sua ocorrência. Substituição integral e adição são normalizadas separadamente, preservando identidades válidas na restauração. Metadados, URI e capas são mantidos.

LazyColumn usa a identidade da ocorrência. O drag mantém uma ordem visual temporária e confirma somente ao soltar. O cliente envia índices e uma revisão SHA-256 da ordem das ocorrências, em vez de mandar milhares de chaves por Binder. O serviço verifica novamente a revisão na fila real antes de mover: um snapshot obsoleto é recusado sem uma segunda mutação.

Em modo normal usa moveMediaItem apenas sobre itens futuros. Em shuffle altera apenas a permutação futura, conservando o prefixo anterior e a atual. Não remove/reinsere toda a playlist. ResumeStore passou a guardar as chaves e a ordem de shuffle; a ocorrência atual é restaurada pelo índice sobrevivente correto, inclusive em preferências antigas com músicas repetidas. A persistência não trunca mais a fila em 2.000 músicas.

## Drag-and-drop e auto-scroll

O reconhecimento do gesto fica na área estável da lista e só começa na alça. O toque longo de Tocar a seguir pertence ao corpo da música, não ao pai que envolve a alça. A linha arrastada é desenhada em uma camada visual independente; seu slot original conserva a altura. Mesmo que o slot saia da viewport, o gesto não é descartado.

O deslocamento visual acompanha o dedo em coordenadas da viewport. O destino inclui o deslocamento real do scroll, com linhas de 68 dp. As vizinhas animam apenas o deslocamento temporário; ao terminar o gesto, offsets temporários não ficam presos sobre a lista final.

Auto-scroll ocorre somente nos últimos 64 dp das bordas (zona adaptada em viewports pequenas), proporcional à proximidade, limitado a 480 dp/s. O delta de tempo por frame é limitado a 32 ms para não saltar após frames atrasados. A rolagem normal é suspensa somente durante o drag. Chaves e coleções estruturais são memorizadas; a cada movimento não há rebuild da fila real nem serialização da playlist.

Cancelamento Android e release consumido não confirmam movimentos. Alterações externas na coleção invalidam o gesto. Há testes reais Compose para cima/baixo, posição intermediária, cancelamento, retorno ao início, dois movimentos seguidos, mudança externa, fechar/reabrir a tela e auto-scroll em ambos os sentidos com 2.000 ocorrências.

## Recuperação AAudio após mudança de rota

`WiredRouteMonitor` observa adição/remoção de P2/saída analógica e USB e ACTION_AUDIO_BECOMING_NOISY. A enumeração inicial de dispositivos não provoca reprodução. Callbacks são desregistrados e invalidados no encerramento.

`RouteRecovery` é um coordenador de controle Main-thread, sem saída de áudio própria. Registra chave da ocorrência atual, posição e intenção de reprodução; pausa/para o coordenador existente, de modo que o stream antigo seja fechado na mesma thread de playback antes de seek/prepare. Após estabilização de 250 ms, procura novamente a ocorrência e prepara AAudio para a rota atual. A libFLAC, o sink e o ring não são substituídos por outro backend.

- Conectar: retoma somente se já estava tocando, há saída de fone presente e a preferência permite.
- Retirar P2: pausa obrigatória, mesmo se a enumeração de dispositivos estiver atrasada. Não há retomada automática no alto-falante.
- Aplicativo já pausado: continua pausado.
- Preferência nova em Labs: **Continuar ao conectar fone**, persistente; não liga efeitos.
- Eventos próximos são agrupados. Uma adição atrasada pode recuperar a intenção por até dois segundos, desde que não haja remoção ou comando explícito do usuário.
- Play/pause, seek, próxima/anterior, troca da coleção e perda de foco vencem/cancelam a recuperação pendente. Trocar para outra ocorrência impede restaurar o snapshot anterior.
- Erros nativos genéricos têm duas tentativas automáticas por sequência; abrir AAudio sem sucesso termina com erro claro. Nenhum caminho tenta AudioTrack.

Para -899 esperado, o sink conserva o buffer ainda não aceito e aguarda o coordenador; não tenta abrir outra saída dentro de handleBuffer/callback. A posição fica na última leitura válida. O serviço também trata a corrida em que a falha chega como erro de renderer, e faz polling do erro nativo mesmo enquanto pausado.

**Origem de “AudioTrack write failed: -899”:** era o texto de `AudioSink.WriteException` do Media3, emitido pelo próprio sink AAudio adaptado à interface. Não era evidência de um AudioTrack funcional. O caminho esperado de -899 agora é tratado como mudança de rota, sem propagar essa exceção; erros expostos ao usuário identificam AAudio. A verificação de fábrica e a guarda nativa de saída única permanecem.

## Testes e limites

A suíte Kotlin/Compose cobre:

- Notificação e ícones em API 28/33, execução de Aleatório/Favoritos, persistência no UserStore, preservação de posição/coleção e comandos de transporte.
- Controlador de timeline real com renderer sem saída nos testes: movimentos normal/shuffle, metadados/histórico/faixa atual e rejeição de snapshot antigo.
- Integridade e destino em filas de até 10.000 ocorrências; repetidas e restauração persistente, inclusive preferências legadas.
- Geometria, cancelamento e gestos reais Compose; filas de 2.000 itens com scroll nas bordas e rolagem normal.
- Política de recuperação: conexão, remoção, pausa prévia, preferência, eventos agrupados/tardios, expiração, cancelamento por intenção do usuário, mudança de ocorrência e tentativas limitadas.
- Sink esperando reconstrução por -899 sem consumir buffer, fechamento antes da próxima abertura, ausência de fallback e DSP desativado.

O APK instrumentado existente foi ampliado para exercitar os comandos personalizados e movimentação de uma ocorrência repetida durante a reprodução real controlada, além dos testes JNI/PCM/AAudio. Sem aparelho/emulador utilizável neste ambiente, ele é **compilado, não executado**. Não declarar P2 físico, central do fabricante, Bluetooth, foco real, tela apagada, latência ou estabilidade prolongada como aprovados.

O workflow mantém CTest com libFLAC real, SPSC e AAudio simulado, ASan/UBSan/LSan, testes Kotlin, lint estrito e compilação dos dois APKs. Publicação do APK ocorre somente após sucesso. A execução local de ASan/UBSan usa detect_leaks=0 pela limitação do executor; o runner GitHub habilita LeakSanitizer.

## Avaliação física pendente

Em dispositivo dedicado e volume baixo/controlado: iniciar FLAC, conectar P2 enquanto toca, conferir mesma ocorrência/posição, retirar P2 e confirmar silêncio no alto-falante. Repetir pausado e com a preferência desligada. Durante os 250 ms de recuperação, pedir pausa, seek ou próxima e confirmar que o comando prevalece. Conferir nos Labs/logcat os parâmetros reais e máximo de um proprietário nativo.

Na central: testar Aleatório e Favoritar com a atividade fechada, comparar com player/biblioteca e conferir layouts compacto/expandido em Android antigo e 13+. Reabrir a fila após movimentos e conferir repetidas, fila pequena/grande, shuffle e faixa atual.

## Arquivos principais

- playback/NotificationActions, PlaybackService e Playback: comandos, layouts e sincronização.
- playback/QueueIdentity, QueueOrder, QueueCommands, QueueShuffle e ResumeStore: ocorrências, revisão, movimento e persistência.
- ui/QueueScreen e QueueDragGeometry: gesto e auto-scroll; visual do Novo Onda preservado.
- playback/RouteRecovery, WiredRouteMonitor, engine/sixcc/AAudioSink: recuperação do mesmo caminho nativo.
- data/Settings e ui/LabsScreen: preferência persistente de retomada.
- src/test e src/androidTest: regressões e testes disponíveis.

Commit, resultado final do workflow, contagem de testes e links do APK aprovado são registrados na descrição do PR experimental. Este relatório complementa a auditoria e o relatório da implantação inicial do 6CC.

Validação local final: 52 testes sem falhas, lint sem erros (25 avisos e 1 hint), APK 57 e APK instrumentado compilados, assinatura verificada. O CTest nativo com ASan/UBSan passou. Ensaios físicos não executados.
