# Onda Player 0.14.2.3 — relatório de validação (revisão do Claude)

PR #6, branch `feature/media3-0.14.2.3`, a partir do commit do ChatGPT `648c0f5`. Versão mantida: **0.14.2.3**, versionCode **24**, `com.interbus.ondaplayer`, mesma chave de teste. **Sem merge.**

## 1. Revisão do código

| Ponto | Resultado |
|---|---|
| Uma única instância de ExoPlayer | **OK.** Criada uma vez em `PlaybackService.onCreate` (`OndaAudioController`), limpa com `clear()` em falhas/vídeo e liberada só em `onDestroy`. Nenhum outro `MediaPlayer`/`ExoPlayer` no app. |
| Equalizador | **Corrigido.** O EQ só ligava em `onAudioSessionIdChanged`, mas o ExoPlayer já nasce com um id e só avisa quando ele muda: o EQ podia ficar em "aguardando" e não soar. Agora liga também no id inicial (`attach` ignora repetição). Offload desligado para manter os efeitos: OK. |
| Fila | **OK, com melhoria.** Timeline atualizada por diferenças sem reiniciar o áudio. O app reenvia a fila a cada redesenho; agora o serviço só refaz a timeline quando fila, repetição, aleatório ou faixa atual mudam (evita resolver centenas de faixas no thread principal à toa). |
| Retomada | **OK.** Bookmark (`NativeSessionStore`) + `onPlaybackResumption` do Media3 (retomar pelo Bluetooth/sistema com o app fechado). |
| Foco de áudio / fones | **OK.** `setAudioAttributes(..., true)` e `setHandleAudioBecomingNoisy(true)`: chamadas, outros apps e fone desconectado ficam com o Media3 (ducking incluso). |
| Liberação de recursos | **OK.** `onDestroy` remove listener, callbacks, EQ, sessão e player; dono estático limpo. 3 ciclos por API nos testes Robolectric. |
| **Player no painel/notificação (bug grave)** | **Corrigido após teste no aparelho.** O painel mostrava "Reproduzir música" como se nada tocasse. Causa: o `onConnect` montava a conexão a partir do resultado padrão do Media3 1.11, cujos campos de comandos vêm **vazios**; todo controlador (a notificação do próprio Media3, Bluetooth, sistema) ficava sem play/pausa/próxima e o Media3 não publicava a notificação. Agora usa `DEFAULT_PLAYER_COMMANDS`/`DEFAULT_SESSION_COMMANDS` explícitos (ainda sem trocar a biblioteca por URIs externas). Novo teste `Media3NotificationTest` (APIs 28 e 35, partida a frio e serviço aberto) confere a notificação MediaStyle com o título e os comandos de um controlador externo. |
| Notificação | **Corrigido.** (a) Os botões Aleatório/Favoritar eram reenviados ao Media3 a cada evento do player; agora só quando mudam. (b) Se a faixa falhasse ao abrir, a notificação provisória "Preparando seu som…" podia ficar presa na barra (`DETACH`); agora é removida. (c) Tocar com o serviço já aberto não passa mais pela notificação provisória (sem piscar). |
| Segundo plano / bateria | **Melhorado.** (a) `onEvents` emitia estado, gravava sessão e atualizava widgets em qualquer evento, inclusive cada parte de carregamento do arquivo; agora só em mudanças que importam (estado, play/pausa, faixa, seek, erro). (b) A posição a cada 0,5 s só é enviada ao WebView com o app na tela; ao voltar, o estado é publicado de novo. |
| Controladores externos | **Ajustado.** O serviço precisa ser exportado (padrão Media3 para Bluetooth e sistema). Transporte continua aberto a eles; Aleatório/Favoritar ficam para a notificação/tela bloqueada, carro e controladores confiáveis. Comandos JSON internos continuam protegidos pelo token de `PlaybackIntents`. |
| SAF em Android 8–9 | **Melhorado.** A migração passou a recusar, abaixo do Android 10, pastas de provedores que não sejam o armazenamento padrão (a checagem `isChildDocument` não é pública antes da API 29). Agora usa `findDocumentPath` (API 26) nesses aparelhos; se o provedor não suportar, recusa com segurança como antes. Cartão SD/Music/Download (provedor padrão) não mudaram. |
| Letras, Vinyl, timer, notificação da 0.14.2.x | **OK.** Ponte JSON igual; temporizador por fim de item via `pauseAtEndOfMediaItems`; fade aplicado no volume uma vez. |

## 2. Lint — 47 avisos (0 erros)

Lidos pelo novo passo "Resumo do lint" do pipeline (anotações).

| Aviso | Qtde | Decisão |
|---|---|---|
| HardcodedText (widgets) | 16 | Aceito por ora: textos em português nos widgets. Entra no item futuro "Idioma preferido". |
| ApplySharedPref (`commit`) | 7 | Aceito: gravações que precisam estar no disco antes de seguir (Vault, biblioteca, sessão). |
| UnusedAttribute | 7 | Aceito: atributos de APIs novas, ignorados com segurança no Android 8. |
| UsableSpace (Vault) | 3 | Aceito: o Vault já reserva 200 MB livres. |
| OldTargetApi / GradleOverrides | 2 + 2 | Aceito: `uses-sdk` no manifesto mantido para o teste de consistência de versão. |
| SmallSp (widgets 9sp) | 2 | Aceito: escolha de layout dos widgets compactos. |
| UseRequiresApi | 1 | **Corrigido** (`@RequiresApi(28)`). |
| ExportedService | 1 | Aceito: exigido pelo Media3; ver "Controladores externos" acima. |
| SetJavaScriptEnabled | 1 | Aceito: o app é um WebView offline com arquivos locais. |
| DiscouragedApi (orientação), AndroidGradlePluginVersion, RtlSymmetry, IconLocation, DataExtractionRules | 5 | Aceitos: sem efeito no uso atual. |

## 3. Testes automáticos

- JavaScript: 187/188 aqui (o teste `music-discovery` File/Blob depende do Node 24 do pipeline) e **188/188 no pipeline**.
- Robolectric 28/28 (19 + 4 do teste de notificação + 5 de normalização), assembleDebug, lintDebug e assinatura no pipeline após as correções.
- Testes no navegador (letras, timer, notificação simulada, layout, movimento) passando.

## 4. Pendente no aparelho (não dá para fazer daqui)

Áudio audível, Bluetooth, chamadas, bateria e memória exigem o celular. Roteiro:

1. **Atualização:** instalar por cima da 0.14.2.2. Biblioteca, playlists, favoritas, letras guardadas, Sua Onda e configurações continuam.
2. **Formatos:** MP3 e FLAC tocando do começo ao fim, com seek, e passagem automática para a próxima.
3. **EQ:** ligar o equalizador com um perfil forte (ex.: só graves) e ouvir a diferença. Trocar de música e conferir que continua.
4. **SD/SAF:** música do cartão e de pasta escolhida. Reiniciar o celular e tocar de novo. Tirar o acesso da pasta e ver a mensagem de "sem acesso", sem travar.
5. **Bluetooth:** play/pausa/próxima no fone, desconectar o fone (deve pausar).
6. **Chamadas:** receber uma ligação tocando (pausa) e desligar (volta).
7. **Segundo plano:** tela apagada por 30 min tocando; notificação e tela bloqueada com Aleatório/Favoritar; widgets.
8. **Letras e temporizador:** letra acompanhando, seek pela letra, timer de 15 min com fade e "Fim desta música".
9. **Bateria/memória:** 1 h tocando com a tela apagada. Em Configurações > Bateria, o uso do Onda deve ser parecido com o da 0.14.2.2. (Para heap, Android Studio > Profiler, se quiser ir além.)

## 5. Rodada 2 (pedidos do aparelho)

Curtir/Aleatório de volta no painel, gestos de faixa na capa e no mini player, informações ao tocar na capa, normalização de volume e volume do app aposentado. Detalhes em `docs/RELEASE-0.14.2.3.md`. Testes: `Media3NotificationTest`, `LoudnessTest` e `tests/integration/onda01423-browser.cjs` (`npm run test:gestures`).

Conferir no aparelho: os dois botões no painel e na tela bloqueada; deslizar a capa e o mini player; tocar na capa; alternar entre uma música muito alta e uma muito baixa com a normalização ligada e desligada.
