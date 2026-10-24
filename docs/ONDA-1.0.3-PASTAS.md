# Onda 1.0.3 — Pastas

Branch: `labs/1.0.3-pastas`, PR para `labs/kotlin-migration`. Base: final da Etapa 4 da Operação Kotlin (`af64ac8`).
Versão: **1.0.3 / versionCode 38** (instala sobre a 1.0.2 / 37).

## Problema

O Musicolet mostra uma pasta do aparelho na hora, com capa e detalhes de cada faixa. No Onda, abrir uma pasta já era rápido, mas:

- a lista do aparelho e o "tocar sem adicionar" mostravam a capa genérica, porque a capa só era extraída quando a música entrava na biblioteca;
- adicionar à biblioteca era lento: para cada música, o Onda lia o arquivo inteiro para calcular o SHA-256, montava a lista de decodificadores do aparelho, extraía e salvava a capa e gravava a referência com uma escrita no disco por música;
- a aba Pastas tinha duas páginas ("Na biblioteca" e "No aparelho").

## O que mudou

**Pastas é o aparelho.** As abas "Na biblioteca / No aparelho" saíram. Pastas abre direto nas pastas do aparelho. Pastas fixadas no Início e a faixa "Suas pastas" da Biblioteca abrem a pasta no aparelho.

**Capa e detalhes na hora.** Cada música mostra capa, título, artista, álbum e duração. A capa vem da miniatura que o próprio Android gera e guarda (`ContentResolver.loadThumbnail`, Android 10+). Sem miniatura, ou no Android 9, vem da imagem embutida no arquivo. A miniatura é carregada só nas linhas visíveis (`loading="lazy"`), com cache em memória de 8 MB, e as músicas sem capa não são consultadas de novo a cada rolagem. "Tocar sem adicionar" leva a mesma capa para o miniplayer e o player.

**Estrela = biblioteca.** A estrela fica no topo da pasta, no botão "Favoritar" e em cada subpasta:

- favoritar põe a pasta em "Pastas favoritadas" e as músicas dela, com as subpastas, na biblioteca;
- tirar a estrela tira só a pasta, e as músicas continuam na biblioteca (playlists, favoritas e estatísticas não mudam);
- a seleção por caixas saiu; o "+" de cada música adiciona só aquela música;
- "Fixar no Início" das pastas favoritadas foi para o ⋯ da pasta em Pastas.

**Adição rápida.** A música entra com o que o índice do Android já sabe (nome, tamanho, data, título, artista, álbum, duração, faixa):

- identidade rápida `quick:` (SHA-256 de endereço + tamanho + data), sem ler o arquivo;
- uma referência que já existia mantém o id e o hash, então playlists e favoritas continuam ligadas;
- referências gravadas em lotes de 100 (`NativeMusicFiles.registerAll`), com um commit por lote;
- a capa da biblioteca sai da miniatura do Android na primeira vez que é pedida (rota `native-art`) e fica guardada em `art/<id>.jpg`.

Depois, em segundo plano e uma música por vez, o Onda lê formato real, taxa de amostragem, tags completas e capa em alta, como a importação completa fazia, e envia as mudanças em lotes de 20 (evento `details`). A interface aplica com `mergeLibraryRecord`: id, playlists e edições do usuário ficam como estavam.

**Biblioteca: Gêneros → Pastas favoritadas.** Usa a mesma tela de Artistas. Cada pasta favoritada mostra as músicas da biblioteca que estão nela ou nas subpastas, com "Ouvir tudo" e "Aleatório".

**Leitura completa mais rápida também.** A lista de decodificadores do aparelho passou a ser montada uma vez só (`AndroidMusicDiscovery.codecs()`), o que acelera também a busca de músicas das Configurações.

## Correções encontradas no caminho

- **`body.explorer-open`.** A classe que o app põe no `body` com o Explorer aberto é a mesma das linhas do Explorer (`.explorer-open{display:flex;padding:8px 10px}`). O `body` virava flex com 8 px a mais no topo. Agora a classe do `body` é `explorer-active`.
- **Estado vazio.** "Sua trilha começa aqui" aparecia embaixo da lista de Pastas favoritadas.
- **Busca e filtros de Pastas.** Os três numa linha cortavam o texto ("Buscar r", "Só áudic"). Agora a busca fica em cima e os filtros embaixo; na horizontal, numa linha só.

## Arquivos

Android:
- `AudioArt.kt` (novo): miniaturas do Android e imagem embutida, cache, rota `native-audio-thumb/<volume>/<id>.jpg` e capa da biblioteca da adição rápida.
- `QuickImport.kt` (novo): regras puras da adição rápida (identidade, formato, título, artista, filtro FLAC).
- `NativeExplorer.java`: `addQuick` e `completeDetails`.
- `NativeMusicFiles.java`: `registerAll`.
- `MainActivity.java`: ponte `explorerAddQuick` e as rotas `native-audio-thumb` e `native-art` (que gera a capa quando falta).
- `AndroidMusicDiscovery.java`: lista de decodificadores reaproveitada.
- Versão em `build.gradle`, `AndroidManifest.xml`, `version()`, `package.json` e `build.py`.

Web (`app/src/main/assets/www`):
- `android-explorer.js`: linhas com capa, artista, álbum e duração; estrela e adição rápida; detalhes em segundo plano; "Fixar no Início" no ⋯.
- `explorer-queue.js`: capa no "tocar sem adicionar".
- `starred-folders.js` (novo): grupos das pastas favoritadas.
- `app.js`: Pastas sempre no aparelho, Pastas favoritadas, detalhes aplicados na biblioteca, capa no tocar sem adicionar.
- `index.html`: abas de Pastas removidas, ícones de estrela e de confirmação, Pastas favoritadas na Biblioteca.
- `pastas-103.css` (novo), `design-tokens.css` (`--color-star`), `main-screens.css`, `android-design.css`, `sw.js`.

Testes:
- `tests/integration/pastas103-browser.cjs` (novo) e `app/src/test/kotlin/.../QuickImportTest.kt` (novo).
- Atualizados para o fluxo novo: `explorer.test.js`, `onda-polish.test.js`, `onda200.test.js`, `onda20022.test.js`, `onda0141.test.js`, `beta10-screens-browser.cjs`, `beta10-player-browser.cjs` e `explorer2-browser.cjs`.

## Verificação neste ambiente

- **`pastas103-browser` passou.** Ele confere:
  - Pastas sem as abas;
  - linha com capa (`native-audio-thumb/external_primary/100.jpg`), artista, álbum e "4:05";
  - capa no player ao tocar sem adicionar;
  - estrela chama a adição rápida com subpastas, e 7 músicas entram com identidade `quick:`;
  - os detalhes trocam o formato sem duplicar;
  - Pastas favoritadas lista a pasta com 7 músicas;
  - tirar a estrela mantém as 7;
  - voltar do Android sobe as pastas e vai para o Início.
- **Testes de navegador:**
  - passaram: `explorer2`, as telas, o player, as configurações, os vídeos, o miniplayer, a navegação, os tokens e a água;
  - 13 testes antigos falham igual sem estas mudanças.
- **Testes unitários:** `npm test` com 252 aprovados. As 9 falhas são as mesmas de antes: dependem do jsdom, que não está disponível aqui.
- **Java:** sintaxe conferida com o javac.
- **Não conferido:**
  - Kotlin e Android sem compilação: não há Android SDK, e o compilador Kotlin não pôde ser baixado.
  - `QuickImportTest.kt` e os testes jsdom atualizados não rodaram aqui.

## Testar no aparelho

1. Pastas → Armazenamento interno → uma pasta com músicas: capas e detalhes aparecem enquanto rola, sem travar.
2. Tocar uma música sem adicionar: a capa aparece no miniplayer e no player.
3. Estrela numa pasta com umas 300 músicas: elas aparecem na biblioteca em poucos segundos. Depois, os selos de formato e as capas se completam sozinhos.
4. Tirar a estrela: a pasta sai de Biblioteca → Pastas favoritadas, e as músicas continuam em Músicas, nas playlists e nas favoritas.
5. Favoritar uma pasta que já tinha músicas na biblioteca: nada duplica, e as playlists continuam funcionando.
6. Cartão SD e uma pasta autorizada pelo seletor do Android (essas não têm tags no índice: título pelo nome do arquivo até os detalhes chegarem).
7. ⋯ de uma pasta favoritada → Fixar no Início.
