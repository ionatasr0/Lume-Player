# Onda Player 0.14.1 — controlador, ambiente e letras locais

## Versão e base

- `versionName`: **0.14.1**, sem sufixo alpha.
- `versionCode`: **20**. A base 0.14 usa 18; a variante paralela `onda-0.14.1` já publicou 19.
- Branch de entrega: `onda-0.14.1-letras-share`, baseada na última versão com Letras, `onda-0.14` em `b7e05a0ad2a03584ef2671f3cd9fac4a82855b5c`.
- A branch paralela `onda-0.14.1` remove Letras e arquivos de letras guardados. Esta entrega segue o pedido que mantém Letras e acrescenta Share; não altera aquela branch nem `main`. O PR mira `onda-0.14` para permitir revisar essa diferença de escopo antes de escolher a integração.
- Mesma chave `signing/onda-test.keystore`. Instalação sobre versões anteriores e preservação dos dados ainda precisam ser verificadas em aparelho.

## Comportamento implementado

Os cinco comandos existentes aparecem sem fundo, borda, sombra ou pseudo-elementos decorativos, inclusive play/pausa e estados ativos. As áreas de toque foram mantidas (mínimo 44 px; play maior). Volume sai da interface expandida; a lógica de volume, o vínculo com `STREAM_MUSIC` e os controles do Android permanecem. Um único botão **EQ** no cabeçalho abre o equalizador existente. Letras, queixo, progresso e tempos continuam na mesma tela e sessão de áudio.

O fundo usa a capa real, mantém a capa principal nítida e gera uma imagem ambiente de **128 × 128** com blur e saturação moderada apenas ao mudar a capa/revisão. Duas camadas fazem a transição gradual; imagem e gradientes são compostos em um quarto da resolução e ampliados. Uma camada própria evita repintar o ambiente durante o arraste. O cache guarda até 12 imagens, sem temporizador de reprodução ou consultas periódicas. Capa ausente, inválida ou genérica produz fundo neutro. Temas claro, escuro e AMOLED têm gradientes próprios. Configurações > Aparência > **Fundo do player** oferece Dinâmico, Reduzido e Desligado; o valor booleano `false` da variante paralela também migra para Desligado. Movimento reduzido desativa a transição.

Onda Letras reutiliza a implementação da 0.14: LRC local, tags ID3 USLT/SYLT, FLAC/Vorbis/Opus, texto manual e cache de 20 faixas na sessão; letras adicionadas ficam persistidas no armazenamento privado nativo ou IndexedDB na alternativa web. A prioridade continua LRC vizinho autorizado > tag sincronizada > tag simples > letra adicionada. A posição vem dos eventos do motor nativo, com interpolação limitada a 650 ms, que adormece até o próximo evento real quando a amostra fica antiga; não há relógio independente. Pausa, seek e troca de faixa usam os mesmos eventos e comandos do player. A melhoria acrescenta **Acompanhar** ao rolar manualmente e aumenta a legibilidade dos versos adjacentes. A retomada automática existente após a leitura manual foi mantida.

Onda Share permite selecionar **1 a 4 linhas consecutivas** de uma letra local, inclusive texto sem tempos. Cria uma imagem **PNG 1080 × 1080** no estilo Clássico, com trecho, música, artista, capa e `onda.`. O usuário revisa a imagem antes de tocar em Compartilhar. A seleção mantém os dados da faixa original mesmo se a música mudar durante a revisão. Textos longos demais pedem um trecho menor. Sem letra, o botão permanece desativado. Nenhum áudio é exportado.

No Android, `NativeShare` valida tamanho/tipo/dimensões, recodifica o PNG em uma tarefa assíncrona e usa `ACTION_SEND`, `EXTRA_STREAM`, `ClipData` e `FLAG_GRANT_READ_URI_PERMISSION`. `OndaShareFileProvider` é uma implementação própria e restrita de FileProvider sobre `ContentProvider`, sem dependência AndroidX: não exportado, acesso somente de leitura, apenas nomes aleatórios `.png` no cache de compartilhamento, sem mapeamento geral de diretórios. Acesso por caminho relativo, arquivo de áudio e symlink para fora do diretório são recusados. Até 24 imagens recentes são mantidas; imagens antigas e suas permissões são limpas na próxima geração. O seletor do Android é aberto; o app não escolhe destinatários nem afirma que a imagem foi enviada. No navegador, usa compartilhamento de arquivos quando disponível ou download do PNG.

O Share aceita somente as fontes locais atuais. Uma futura fonte online precisa declarar suas regras de exportação antes de ser habilitada para Share. A interface lembra o usuário de compartilhar trechos que tenha autorização para usar.

## Arquitetura preservada

`PlaybackService` continua usando **android.media.MediaPlayer**. Não há novo player, serviço de áudio, dependência de reprodução, ExoPlayer ou Media3. `android-vinyl.js` e `android-vinyl.css` permanecem byte a byte iguais à base 0.14; apenas os controles e o ambiente compartilhados mudam. Fila, Library Engine, descoberta, metadados, playlists, favoritos, histórico, estatísticas, Vault, widgets, efeitos nativos e controles do Android não receberam alterações de lógica.

Textos de letras já guardados não são apagados. O módulo de Share grava somente imagens no cache privado. A raiz do APK e suas músicas originais não são alteradas por ele.

## Referências técnicas e licenças

Foi estudado o código real de [Tamed em 34ba7f1](https://github.com/calmerism/Tamed/tree/34ba7f171d37ecf75d1827ab8de6c60a3c370386), especialmente:

- [LICENSE](https://github.com/calmerism/Tamed/blob/34ba7f171d37ecf75d1827ab8de6c60a3c370386/LICENSE): GPL-3.0.
- `lyrics/LyricsHelper.kt`: provedores ordenados, caches limitados e cancelamento de tarefas.
- `lyrics/LrcLibLyricsProvider.kt`: opção de provedor e consulta por título, artista e duração.
- `ui/component/Lyrics.kt`: índice da linha derivado da posição real do player, seek e acompanhamento da lista.
- `ui/component/LyricsShareDialog.kt`: seleção de trecho e revisão visual antes de compartilhar.

A implementação desta entrega é independente; nenhum trecho, recurso gráfico ou componente GPL do Tamed foi incorporado. A tecnologia dele (Kotlin/Compose e seus provedores) não foi trazida para a arquitetura Java/WebView do Onda.

[LRCLIB](https://lrclib.net/docs) foi investigado: API pública, acesso anônimo sem chave, respostas de letras simples/sincronizadas e consulta que considera duração. É tecnicamente viável como provedor opcional, com requisição explícita, timeout, cache positivo/negativo e funcionamento local prioritário. **Não foi integrado nesta entrega**: ainda é necessário definir os termos aplicáveis aos textos e sua exportação, conferir o comportamento no Android e os critérios de correspondência. API pública não estabelece por si só permissão de republicar cada letra. Nenhuma credencial, permissão de internet nova ou consulta online foi adicionada. Outros provedores do Tamed também ficaram fora do APK.

O compartilhamento segue o modelo de [URIs de conteúdo e permissões temporárias do Android](https://developer.android.com/training/secure-file-sharing/share-file). O provedor próprio mantém o projeto sem novas dependências Android.

## Testes e limites

Validação local com Node 24.19.0, Java 17 e Chromium headless 151.0.7922.34:

| Categoria | Resultado |
| --- | --- |
| `npm test` | 167/167; parsers com fixtures reais MP3/FLAC/Vorbis/Opus, regras de biblioteca/volume/EQ/widgets e seleção/limites do Share |
| `run-native-library.py` | Scanner de produção com SQLite real: novas/modificadas/ausentes, pastas sobrepostas, perda de permissão, cancelamento e 3000 arquivos inalterados sem reler áudio |
| `onda0141-browser.cjs` | 54 combinações; cinco botões sem fundo, EQ, ausência do Volume, leitura manual/Acompanhar, PNG 1080, faixa congelada na revisão, retorno/erro da ponte e download web |
| `onda013-browser.cjs` | 75 combinações; seek/sincronização, letras locais e persistência, alternância sem comandos extras, Vinyl pausa/retoma/visibilidade/movimento reduzido |
| `player-layout-browser.cjs` | 203 faixas, acesso ao final da fila, rotação e nove tamanhos, sem rolagem/cortes no player, EQ e preservação dos dados |
| `onda014-browser.cjs` | Recepção, nome/saudação, escolha de biblioteca, migração Capa/Vinil e letras acompanhando o verso |
| `onda012-browser.cjs` | Glass, Vault, Sua Onda e preferências |
| `library-engine-browser.cjs`, `launch-browser.cjs` | Sincronização sem transporte extra, fila/queixo, busca e animação de abertura |
| Memória JavaScript | Após GC e 45 trocas de apresentação: 2.527.436 → 2.672.424 bytes (+144.988), uma instância do ambiente e duas camadas. Não mede memória Android/GPU. |
| Compilação | `python3 build.py`, aapt2, javac, D8, zipalign e verificação de assinatura; manifesto do APK confirma 0.14.1/code 20 |

A ponte Android nos testes de navegador é um dublê; compilar e testar Java no computador não equivale a instalar o APK em um aparelho.

O harness JSDOM legado `npm run test:integration` falha em `MutationObserver is not defined` no Vault, também reproduzido na base 0.14 intacta. Não é contado como teste aprovado. O CI passa a usar Node 24 e torna `npm test` obrigatório; mantém somente aquele harness antigo como exceção explícita.

O teste de arraste por software registra 72 intervalos por modo/estilo, em três rodadas com ordem alternada, através do manipulador real de gestos. Seu limite relativo (p90 até 25% + 3 ms acima de Clássico) foi mantido. A rodada final passou: mediana e p90 de **16,7 ms** em Clássico, Letras e Vinyl, tanto Original como Glass. Tempos desse ambiente oscilam entre rodadas; não devem ser apresentados como FPS ou consumo de bateria de um celular. A composição do ambiente foi ajustada durante a validação e o relatório é escrito mesmo em caso de falha, para não esconder medições.

### Dependem de aparelho Android real

- Instalar sobre 0.14/variante 0.14.1 e conferir os dados já salvos.
- Acionar Share e abrir a imagem nos apps de destino, inclusive após sair do Onda.
- Botões físicos de volume, foco de áudio, Bluetooth, notificações, widgets e reprodução em segundo plano.
- FLAC/MP3 e tags de editores diferentes com o MediaPlayer do aparelho.
- SD, permissões SAF após reinício/revogação e arquivo removido durante a leitura.
- Fluidez, memória nativa/GPU, temperatura e bateria em aparelho intermediário.

As limitações anteriores do leitor de tags permanecem: ID3v2.2, frames comprimidos/criptografados, SYLT em quadros MPEG e letras embutidas MP4/M4A/WAV não estão implementados. LRC e adição manual continuam disponíveis.

### Arquivos da entrega

O conjunto exato pode ser revisado no diff do PR. Os grupos são:

| Área | Arquivos |
| --- | --- |
| Interface e integração | `index.html`, `app.js`, `android-player-modes.js`, `android-player-polish.css`, `android-lyrics.js` |
| Ambiente | `android-ambient.js` (novo) |
| Share web | `android-share.js`, `android-share.css` (novos) |
| Share Android | `NativeShare.java`, `OndaShareFileProvider.java`, `ShareImagePolicy.java` (novos), integração em `MainActivity.java` e `AndroidManifest.xml` |
| Versão/build | `app/build.gradle`, `build.py`, `package.json`, `sync_web.py`, `SHA256SUMS.txt`, workflow `build-apk.yml` |
| Testes | `onda0141.test.js`, `ShareImagePolicyTest.java`, `onda0141-browser.cjs` (novos), ajustes das expectativas de `onda014-browser.cjs` e `player-layout-browser.cjs`, registro completo das medições em `onda013-browser.cjs` |
| Documentação | Este arquivo e abertura do `LEIA-ME.md` |

`app/src/main/assets/www` continua sendo a fonte do APK. O script legado `sync_web.py` não recria os módulos adicionados diretamente desde a 0.12 a partir de uma distribuição web externa; não deve ser executado como etapa desta compilação. A referência de versão dele foi atualizada.
