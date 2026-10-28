# Player Smooth V2 — oito correções

Base funcional: `labs/library-v2-compose`, commit `09c5e5069ab35ec4d4242f8940e9f4432b12ec6f`, com os dois jobs da CI aprovados. Trabalho separado em `labs/player-smooth-v2`. Sem merge na main.

## Diagnóstico e mudanças

| Pedido | Causa identificada / correção |
| --- | --- |
| 1. Arrastar músicas na fila | O handle aguardava toque longo e apenas trocava índices; não havia translação da linha nem rolagem nas bordas. Agora o handle captura o arrasto vertical, mantém o centro da linha na posição do dedo, eleva a linha acima das vizinhas e anima o deslocamento delas. Há rolagem automática nas bordas. A ordem visual é local durante o gesto; uma única atualização da fila real sai ao soltar. Cancelar restaura a ordem sem comando. Seleção atual e histórico anterior da fila não podem ser arrastados. Mudança externa de faixa ou membros da fila cancela o gesto. A projeção otimista aguarda a confirmação do serviço, com timeout de recuperação. A busca de alvos usa só os itens visíveis e um conjunto de IDs. |
| 2. Piscada em gestos | O deck promovia a nova faixa antes de terminar o deslocamento e dependia de vizinhas que já podiam ter mudado com a confirmação do serviço. Agora mantém slots de saída/entrada estáveis e promove a nova tupla apenas no fim do movimento. Capas vizinhas distinguem carregamento pendente de ausência confirmada. Falha ao buscar uma resolução maior preserva a miniatura conhecida da mesma versão do arquivo, sem reutilizar a capa de outra faixa. Um alvo ainda carregando mantém a capa atual até a tupla real estar pronta; não entra uma capa vazia provisória. Título e capa usam os mesmos slots. A paleta continua no coordenador visual existente, sem reset intermediário para a cor-base. |
| 3. Títulos rolantes | Substituída a configuração lenta (26 dp/s, espera inicial de 1,4 s e pausa de repetição) por translação contínua em camada gráfica, 42 dp/s, leitura inicial de 650 ms e repetição contínua com intervalo espacial. O relógio de quadros não depende dos snapshots de progresso e não refaz o layout a cada quadro. Títulos curtos ficam estáticos; sem movimento, há reticências. O miniplayer suspende o movimento quando sua apresentação está oculta; o player expandido respeita foreground/fila. |
| 4. Atrasos nas letras | O relógio começava no recebimento da posição, ignorando o tempo gasto entre amostra do serviço e apresentação. O snapshot agora inclui `sampledAtMs` monotônico. A UI calcula a posição visual a partir desse instante e da velocidade real, sem buscar nem alterar áudio. Pausa e buffering interrompem a extrapolação; seek/recomeço usam a nova amostra. Amostra sem atualização congela após 1,5 s. Permanecem offsets LRC e ajuste manual existentes. |
| 5. X nas letras | Botão X com descrição acessível “Voltar à capa”, nas disposições normal e compacta. Fecha somente as letras; não pausa, busca ou fecha o player. O botão Letras anterior continua funcionando. |
| 6. Qualidade real | Removido o texto fixo `FLAC · LOSSLESS`, inclusive das prévias das faixas vizinhas. O badge usa formato, sampleRate e bitDepth do catálogo/arquivo, por exemplo `FLAC • 44.1 kHz • 16 bits`. Valores ausentes não são inventados; MP3 sem profundidade informada não recebe “16 bits” por suposição. A informação é do arquivo, não da frequência de saída do dispositivo. |
| 7. Biblioteca estreita | Medido no shell real a 390 px lógicos: viewport nativo começava em x=20 com largura 350 e acrescentava mais 20 dp internos, reduzindo o conteúdo a 310. Agora o viewport inclui a margem externa e o Compose aplica o inset uma única vez: conteúdo começa em x=20 com largura 350. A correção vale para o painel e todas as categorias, com inset responsivo de 15/20 px e compensação da navegação lateral em paisagem. Fontes e cartões aprovados foram preservados. |
| 8. Abas sem animação | A navegação animava apenas os painéis HTML, enquanto Home/Biblioteca nativas ficavam imóveis. Um descritor explícito de transição comunica direção e duração aos dois hosts. A animação atua no filho de conteúdo, sem mover o viewport nem o recorte da hotbar. A entrada de categorias da Biblioteca também recebe slide/fade leve. Preferência de movimento, escala de animação do Android e movimento reduzido são respeitados. |

## Preservação

Mesmo PlaybackService/Media3, Library Engine, bancos, formatos persistidos, chaves de assinatura, applicationId e controles existentes. A única mudança no serviço de áudio é o timestamp da projeção de posição; não há alteração de decoder, DSP, fila persistida, ganho ou taxa do áudio. A Home mantém layout e ações, recebendo apenas a transição nativa. A opção de recuperar a Biblioteca HTML permanece disponível.

## Evidências automatizadas e limites

Os testes novos usam interações Compose reais em Robolectric: movimento da linha antes de cruzar outra, comando único ao soltar, cancelamento, rolagem de borda, quadros de transição com confirmação e vizinhas substituídas, marquee sob recomposições de progresso, botão X, movimento dos hosts/categorias e relógio de letras. Qualidade é conferida com os arquivos FLAC reais das fixtures 16/44.1 e 24/96. O navegador usa o shell real e pontes Android simuladas para conferir margem única em nove combinações de tema/tamanho e descritores de transição Home/Biblioteca.

Sem evidência de instalação/execução física no M34, Bluetooth, tela bloqueada, medição de FPS ou latência acústica das letras. Os testes de imagem usam cores controladas e não equivalem a medir capas e fluidez em hardware. Há uma janela de extrapolação visual limitada; engasgos do dispositivo/provedor precisam de validação no aparelho. Resultados efetivamente executados e hash do APK serão registrados abaixo.

## Resultado executado — 28/10/2026

- `npm test`: **331 testes aprovados**, zero falhas.
- `npm run test:integration`: aprovado.
- Chromium: `compose-library-browser.cjs`, `compose-home-browser.cjs` e `compose-player-browser.cjs` aprovados. A Biblioteca verifica largura/margem única nas nove combinações de tema/tamanho e descritores de movimento Home/Biblioteca; a Home conserva três transformações e seis retornos animados sem alterar sua geometria.
- `python3 build.py`, com JDK 17: **BUILD SUCCESSFUL**; debug, release, testes Android e lint concluídos. **295 testes Android**, zero falhas/erros/ignorados. Lint: zero erros, 99 avisos e um hint.
- Os dez casos novos de PlayerSmoothV2Test passaram, incluindo pixels do deck sem quadro vazio após confirmação com vizinhas substituídas, continuidade dos títulos sob recomposição, cancelamento/commit único/rolagem de borda da fila e pixels da entrada da categoria com a margem final em 20 dp. O teste de transição espera a composição da nova tela antes de capturar os quadros; não compara o painel antigo com o novo.
- Assinatura APK v2, zipalign e isolamento debug/release verificados. Assets da navegação e adaptadores nativos conferidos byte a byte no APK. Classes novas e hosts da Home/Biblioteca/miniplayer presentes no DEX. LibraryEngine, PlayerLibraryStore e LibraryCatalogRepository idênticos à base.
- APK local: **Onda-Player-Smooth-V2.apk**, **16.880.883 bytes**, chave de teste existente preservada.
- SHA-256 local: `194a8a6f73d728db4bdee6e97448904e50e44dbd682d3bb18cc695d06514291e`.

O pipeline publica o mesmo aplicativo como `Onda-Player-1.0.3.apk`, no artefato Onda-Player-APK. Para uma compilação remota, usar o SHA256SUMS.txt incluído no próprio artefato, que pode diferir do hash local. Resultados remotos devem ser consultados separadamente. Não houve merge na branch principal.

As oito correções estão implementadas e verificadas por automação. Confirmação perceptiva de fluidez, reprodução real/FLAC e sincronia acústica permanece pendente no aparelho; não há alegação de FPS medido ou de teste físico.
