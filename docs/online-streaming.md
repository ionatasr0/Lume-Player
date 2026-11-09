# Integração de streaming nativo

O catálogo, as identidades `yt:<videoId>` / `onda-online://` e a fila continuam independentes das URLs temporárias. A integração usa a dependência já fixada, InnerTubeX **v0.11.6**, sem alterações no motor local ou na interface.

## Fontes verificadas

- InnerTubeX v0.11.6, commit `64c7df4d88d27e6964157b3b341f7ec70f88ea6e`.
- Metrolist, commit `e6fea3b36c68841bad21daa6252e1d69ecd3afbe`, especialmente `InnerTubeXPlayer.kt` e `StreamUrlCache.kt`.

A implementação anterior fazia POST manual ao endpoint player com ANDROID_VR/IOS e guardava a primeira URL com áudio. Não entregava ao ExoPlayer o contrato de intervalos desses clientes. A versão examinada da biblioteca marca ambos com `requireBoundedRange` e define blocos de 512 KiB para ANDROID_VR. Essa incompatibilidade está confirmada no código; a atribuição do HTTP 403 observado no aparelho a essa causa exige comparação de rede no mesmo contexto. Um 403 do proxy do ambiente antes do túnel HTTPS não é um 403 do servidor de áudio.

## Extração e transporte

`InnerTubeExtractor` recebe `ContentHints(wantVideo=false)` e capacidades explícitas: áudio direto, intervalos limitados; HLS e SABR desabilitados antes da seleção. Essa é também a estratégia usada pelo adaptador examinado do Metrolist. Não há implementação SABR ou HLS no Onda: uma faixa que só ofereça esses transportes permanece indisponível. Não se entrega manifesto ou bootstrap SABR a uma fonte HTTP progressiva.

O extrator mantém a seleção e a saúde de clientes da própria biblioteca (`ContentAwareFallbackStrategy` / `ClientHealthMonitor` padrão), o processamento de assinatura e `n`, os requisitos de token e a seleção de formatos. O host não cria provedores de autenticação, tokens ou WebView. Sem autorização suficiente, a extração falha.

O adaptador conserva URL, cabeçalhos, MIME, codecs, itag, bitrate, duração, comprimento, cliente/perfil e prazo de validade. Verifica identidade, HTTPS, destino e caminho de mídia, validade e consistência dos intervalos. Sem prazo conhecido, a URL não é reutilizada pelo cache. O cache tem limite de 128 faixas e margem de expiração de 90 segundos. Consultas simultâneas compartilham o resultado; cancelamento e invalidação durante a consulta impedem inserir uma resposta obsoleta.

`OnlineStreamDataSource` resolve antes de abrir. Usa o `DefaultHttpDataSource` do Media3 para enviar os cabeçalhos e o Range finito. Verifica HTTP 206 e Content-Range para clientes que exigem blocos. Reabre o próximo bloco internamente; EOF de um bloco não termina a música. Preserva leituras finitas, seeks e EOF real, e detecta resposta truncada. Renovação com representação diferente exige reiniciar a fonte na mesma posição de reprodução, evitando concatenar bytes de formatos diferentes. URIs locais seguem pelo `DefaultDataSource` original.

## Recuperação e privacidade

O serviço faz no máximo duas recuperações por item. HTTP 403 invalida a URL e exclui temporariamente o cliente recusado; 410 renova sem excluir o cliente; 429 respeita Retry-After ou espera 30 segundos; 5xx e falhas de rede têm espera limitada. Retry-After acima de dois minutos encerra a recuperação automática. Erros de decodificação, formatos inválidos e restrições de conteúdo não geram repetição de rede. O Retry-After disponível em respostas de mídia é preservado; a API de exceção de extração do InnerTubeX não expõe esse cabeçalho, portanto a limitação de extração usa 30 segundos.

A recuperação usa `seekTo` / `prepare` e preserva o estado play/pause. Uma operação pendente é descartada se o usuário mudar item, posição ou estado. Não chama `setMediaItems`, `clearMediaItems` ou reconstrução de fila. O carregador online não adiciona uma segunda camada de retentativas; a política local permanece a original.

Diagnósticos registram ID, cliente, transporte, MIME, HTTP, categoria, tentativas e tempo. A biblioteca usa seu logger silencioso padrão. Exceções de mídia expostas ao player usam a URI estável e removem causas, corpo e cabeçalhos sensíveis; o Retry-After é conservado. A interface recebe mensagens fixas, sem renderizar mensagens remotas.

## Verificação

```sh
./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
ONDA_CATALOG_LIVE=1 ./gradlew --no-daemon :app:testDebugUnitTest --tests '*CatalogLiveTest' --tests '*CatalogLiveScreenTest' --tests '*StreamLiveTest'
```

Os testes unitários exercitam contrato de formato/cabeçalhos, validade, cache, concorrência, cancelamento, rejeição, intervalos, seeks, EOF, falhas e isolamento local. Um servidor HTTP local verifica os cabeçalhos reais enviados pelo Media3 e a invalidação após 403. Os testes existentes da fila mista e do motor local permanecem na suíte.

O teste real usa a faixa de referência `dQw4w9WgXcQ`, Bon Jovi (`vx2u5uUu3DE`) e pesquisa exatamente “live my life” de IRIAS. Só a ausência dessa última no catálogo público permite uma suposição de indisponibilidade; erro de rede nunca vira skip. Para cada faixa disponível, transfere o arquivo inteiro com limite de 64 MiB, compara três intervalos com os bytes recebidos, extrai amostras reais pelo Media3, realiza dois seeks no extrator e reabre após nova extração. A comparação diagnóstica adicional abre a mesma URL, com os mesmos cabeçalhos, retirando apenas o intervalo limitado, e verifica novamente uma leitura limitada depois. Registra HTTP e bytes sem exigir que a modalidade antiga funcione. Isso comprova transporte e demultiplexação quando aprovado, não reprodução audível ou decodificação no Android. Fechar e reabrir conexões verifica reconexão real; erros transitórios específicos são exercitados separadamente nos testes controlados.

O Actions guarda o APK assinado em uma release privada de diagnóstico, inicialmente em rascunho, após build/test/lint e verificação da assinatura. A quota de artifacts da conta impedia esse armazenamento; são usados os assets de release que já serviam à distribuição do projeto. A publicação de pré-release depende da aprovação dos testes reais de rede e do teste instrumentado no emulador Android 28. Falhas de streaming continuam falhando o job. O APK de diagnóstico não significa streaming aprovado. Um resumo JSON sanitizado das execuções é anexado à release; ela só sai do rascunho depois de todos os testes aprovados.

A conclusão funcional exige validar em dispositivo/emulador: áudio contínuo, play/pause, seeks, troca de faixa, avanço automático, segundo plano, MediaSession, notificações e fila mista. Build verde e demultiplexação de rede não substituem esse teste.

## Teste instrumentado do serviço original

`NativeOnlinePlaybackTest` conecta um MediaController ao PlaybackService real, com a MainActivity original aberta. Exige avanço do relógio de reprodução e mais de 30 buffers de áudio renderizados pelos decodificadores do ExoPlayer; não usa fontes falsas ou URLs de fixture para músicas online. Exercita play/pause, seek nos dois sentidos, próxima e anterior, avanço automático por uma faixa PCM local, reprodução com Activity parada, MediaSession e notificação. Compara toda a sequência de identidades da fila ao final. Usa a referência pública e mantém um cenário separado para Bon Jovi; IRIAS continua no teste real de rede do catálogo.

O job Android usa emulador Android 28 x86_64 com KVM no GitHub Actions. Aceleração ausente, rede recusada, teste não executado, teste ignorado ou falha de reprodução impedem a pré-release. O emulador usa saída de áudio sem dispositivo de som do host; os testes verificam a renderização e o relógio do AudioTrack. Não substitui escuta em aparelho físico nem comprova o caminho JNI FLAC arm64; o item local dessa fila de teste é PCM/WAV. Nenhum código do motor local foi alterado.

```sh
./gradlew --no-daemon :app:assembleDebugAndroidTest
./gradlew --no-daemon :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.interbus.ondaplayer.online.NativeOnlinePlaybackTest
```

Os cenários instrumentados são separados: o teste de controles/fila mista usa a referência pública acessível no runner antes e depois do PCM local (duas entradas de fila distintas); um segundo teste mantém Bon Jovi após a faixa local. A indisponibilidade de Bon Jovi não é convertida em aprovação: esse cenário e os testes de rede continuam falhando quando não conseguem reproduzir. A separação permite medir os controles, o avanço automático e o segundo plano com conteúdo acessível, preservando a evidência da falha específica da outra faixa. Os erros registram classes de causa, códigos e operação de timeout, sem mensagens/URLs de rede.
