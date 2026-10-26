# Evolution 42 — Etapa E

26/10/2026 · `labs/evolution-42` · continuação da build 42, após as Etapas A–D.

## Correções

O catálogo automático não preenchia `nativeArtwork`, e a interface usava essa flag para decidir se tentaria carregar a capa. Agora referências nativas solicitam a imagem por demanda, sem exigir importação rápida ou uma flag antiga. A rota `native-art` resolve a referência autorizada, inclusive fontes temporárias de Pastas, e usa o carregador `AudioArt` existente. Referências antigas sem fonte disponível ainda podem usar sua imagem privada existente.

A resolução passou a acompanhar o contexto: listas, miniplayer, cartões de pasta e capa compacta de letras pedem 192 px; álbuns, 384 px; a capa principal pode pedir até 1024 px. A imagem incorporada tem prioridade para pedidos maiores. O fallback para miniatura do Android continua disponível. A descoberta não passa a extrair todas as imagens antecipadamente.

A leitura completa de metadados também deixou de reduzir uma capa de 1536 px a 384 px por uma amostragem excessiva. O limite desse caminho agora é 1024 px. Os arquivos de áudio não são modificados.

O cache de JPEG continua limitado a 8 MiB. A identidade inclui URI, tamanho pedido e revisão da fonte. URLs recebem revisão derivada dos metadados de alteração e a resposta não conserva a política antiga de cache HTTP por 24 horas. Falhas e ausência de imagem recebem espera curta de cinco segundos, em vez de bloquear novas tentativas durante toda a sessão.

Pedidos da mesma chave são coordenados e as rotas de imagem têm no máximo duas gerações simultâneas. O bitmap decodificado é reduzido ao limite solicitado; bytes incorporados acima de 16 MiB são recusados antes da decodificação. O MediaMetadataRetriever ainda pode alocar esses bytes ao extraí-los: não se declara um limite absoluto da RAM do processo.

## Validação

301 testes JavaScript e integração JSDOM passaram localmente. O navegador de catálogo confirma que músicas sem `nativeArtwork`/`quickImport` solicitam a capa e que a lista pede 192 px. A imagem desse teste é simulada; não demonstra leitura de tags de um arquivo real no aparelho.

Os novos testes nativos cobrem expiração da espera de falha, isolamento entre revisões, expulsão do cache negativo, imagem inválida e decodificação real de um PNG de 1536 px para 1024/192 px. Não são testes de extração de APIC/PICTURE pelo Android em MP3/FLAC reais. Essa validação física permanece necessária.

A primeira publicação divergiu da cópia local e falhou na CI. Foi corrigida sem reset de branches; a árvore remota corrigida foi comparada ao hash exato da árvore local antes de repetir os testes.

CI final aprovada: https://github.com/ionatasr0/Onda-Player/actions/runs/40346839060, no commit `c12f982f204b99f6d6defe993ffce0ddb1179b7b`. Passaram 301 testes JavaScript, integração JSDOM, 233 testes nativos (zero falhas/ignorados), dez scripts de navegador e compilações debug/release. Lint: 0 erros, 82 avisos, 1 hint. O aviso adicional é uma sugestão de uso de Bitmap.scale/KTX. Os relatórios e os digests dos artefatos foram conferidos.

APK: `Onda-Player-Evolution42-EtapaE.apk`, 13968804 bytes. SHA-256: `e0853e7ab49cdd8505a6f43edcb4dc2fd2a6440e4393349f6722335aa7584b54`. Extraído do artefato da CI final; assinatura v2 verificada com apksigner.

Commits de implementação: `72f9202` (publicação inicial com divergência), `fc15a54` (árvore corrigida com hash local/remoto idêntico), `9f994a6` (miniaturas do miniplayer) e `c12f982` (regressão de Pastas com revisão de capa). A publicação inicial não é um artefato de teste aprovado.

## Preservação e limites

Permanecem Media3/ExoPlayer, serviço de áudio, Audio Lab/Labs, temas, banco, playlists, favoritos, permissões e pastas salvas. A interface não foi reconstruída. Não houve migração nova de dados ou alteração do motor FLAC/MP3.

O ganho demonstrado é recuperar a solicitação de capa que faltava e corrigir a amostragem/resolução e invalidação identificadas na auditoria. Não há medição de RAM/PSS, bateria ou FPS no M34, nem garantia de compatibilidade com todo formato de imagem incorporada reconhecido por outros players.

O APK é experimental, assinado pela chave de teste já usada no projeto, com applicationId e versionCode 42 preservados. Não deve ser confundido com o APK estável original: o código é identificado pelo commit de Evolution 42. Uma instalação com versionCode superior pode rejeitar esse APK como downgrade; não é necessário nem recomendado apagar os dados para contornar isso.

Validar no aparelho: MP3/FLAC com capas reais, capa ausente/inválida, edição mantendo a mesma URI, SD/grants, Biblioteca/Pastas/player/miniplayer, tema/rotação e reprodução em segundo plano. Nenhum desses cenários físicos foi marcado como aprovado nesta entrega.
