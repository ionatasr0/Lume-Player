# Fila — arrasto sem salto para o topo (APK 55)

Base: `codex/fix-ondamix-flac`, commit `4ad242b94f970312cf2dd82f303df14ed6a3cec5`.

A linha inteira possuía `combinedClickable(onLongClick = Tocar a seguir)`, envolvendo também a alça com `detectDragGesturesAfterLongPress`. Segurar a alça disparava os dois reconhecedores: primeiro a música era enviada ao topo, depois o arrasto tentava aplicar outro destino. Nos testes, arrastar da posição 4 para 3 produziu comandos `(4, 0)` e `(4, 3)` para o mesmo gesto. Três de quatro testes iniciais falharam antes da correção.

O clique e o toque longo agora pertencem apenas ao corpo da música (capa/título/artista). A alça mantém somente o reconhecimento de arrasto. O botão de remoção também fica fora do gesto do corpo. O atalho de tocar a seguir permanece disponível ao segurar o corpo da música.

A ordem continua estável durante o gesto e só é enviada ao Playback ao soltar. Foram preservadas a animação da linha, as animações das vizinhas, a verificação das chaves das ocorrências e a lógica de fila normal/aleatória. O componente da lista foi extraído para permitir testar os gestos reais de Compose com callbacks observáveis; não houve alteração no motor de áudio nem na lógica de reprodução.

Oito testes de interface cobrem: segurar a alça sem envio ao topo; deslocamento visual igual ao movimento do dedo em vários eventos; arrasto para baixo; movimento menor que meia linha; retorno ao ponto inicial; cancelamento; dois arrastos consecutivos com músicas repetidas e preservação das ocorrências; manutenção do toque longo no corpo. Todos passaram após a correção. A validação automatizada não substitui o teste em aparelho físico.

Validação local aprovada: 75 testes sem falhas, lint sem erros, APK 55 compilado e assinatura verificada.
