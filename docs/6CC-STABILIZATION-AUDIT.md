# Auditoria prévia — estabilização 6CC

2026-11-02. Branch local/remota conferida por fetch: `labs/aaudio-6cc`, HEAD `77351b06eb7b945cd4a0b6a6ea9e6466deb40ed3`. Árvore limpa antes da auditoria. Nenhuma branch antiga será usada como base.

## Arquitetura encontrada

A base **não usa Media3 somente para MediaSession**: PlaybackService já contém um ExoPlayer que coordena extração, timeline, fila e foco, com SixCcRenderers e um único AAudioSink. FLAC é decodificado em libFLAC/JNI; AAudio é a única API de saída. Não será introduzido outro player nem será ligado DefaultAudioSink/AudioTrack. A estabilização preserva o coordenador já existente; convertê-lo em um controlador independente seria outra migração, não necessária para corrigir os defeitos.

## Causas encontradas antes da implementação

- Notificação: comandos `onda.SHUFFLE`/`onda.FAVORITE` já são aceitos em onConnect, mas botões usam apenas slots secundários. Não há fallback OVERFLOW, customLayout compatível nem reserva explícita dos slots anterior/próxima. A biblioteca exibe layouts distintos conforme API/controlador. Favoritos já persistem no UserStore observado pelo player; não será criada outra biblioteca.
- Fila: QueueEntry não tem identidade de ocorrência. LazyColumn usa `$idx-${e.id}`, que muda ao mover e não identifica a mesma ocorrência repetida. O gesto guarda índices e coleções sem verificar snapshot, e a animação residual das vizinhas continua mesmo depois do gesto. Não há proteção contra alterações simultâneas.
- Salto ao topo: combinedClickable(onLongClick=Tocar a seguir) envolve a alça de drag. Segurar a alça também pode disparar envio ao topo. Não existe auto-scroll de borda implementado.
- AAudio: Native Engine marca o erro atomicamente, mas PlaybackService sempre pausa/para e exige retry manual; não há AudioDeviceCallback, política persistente de retomada ou reconstrução coordenada da rota. O sink transforma -899 em AudioSink.WriteException, cujo texto Media3 é “AudioTrack write failed”. Trata-se do nome/texto da interface de compatibilidade; a fábrica ativa não instancia AudioTrack.
- Retomada: ResumeStore guarda IDs/índice, mas não identidades de ocorrências nem ordem aleatória. Restaurar duplicatas usa indexOfFirst(mediaId), podendo escolher a ocorrência errada.

## Correções delimitadas

Disponibilizar comandos e layouts compatíveis usando o UserStore existente; manter a mesma fila ao alternar aleatório. Usar chaves de ocorrência estáveis, snapshot validado, deslocamento visual temporário e commit único ao soltar, com auto-scroll proporcional somente nas bordas. Reconstruir o mesmo caminho AAudio após -899, preservando item/posição/intenção e pausando obrigatoriamente ao retirar P2. Nenhuma recuperação dentro do callback de áudio; fechamento anterior deve preceder nova abertura. Introduzir preferência de continuar ao conectar fone, sem ativar DSP.

## Validação disponível

Toolchain Kotlin/NDK/CMake e testes host reais de libFLAC/AAudio simulado já existem. Testes Compose, integridade de fila, comandos e recuperação serão adicionados. Não há dispositivo Android utilizável ou /dev/kvm neste executor; testes físicos P2/central de notificações não poderão ser declarados aprovados. Workflow publicará APK apenas após checks aprovados. Nenhum merge para novo-onda/main.
