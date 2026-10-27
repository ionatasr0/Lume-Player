# Onda V2 — Etapa 7: Biblioteca

Branch: `v2/etapa-7-biblioteca`.
Base: `v2/etapa-6-fila-visual`, commit `0b226992c6523e88cc55337bb6e0ef4999f43dc5`.
A fila revisada e o player dessa base são preservados. Não se presume integrar alterações de outras branches.

## Auditoria antes da implementação

- `app.js` já concentra seleção da categoria, snapshots de apresentação, ações e conexões com o transporte. Alterações desta etapa limitam-se a ligações de interface e apresentação.
- `android-library-engine.js`, `android-library.js`, `library-rows.js`, `track-metadata.js`, `core.js` e os repositórios/serviços nativos fornecem o catálogo, leitura incremental, agrupamentos e dados. Foram reutilizados sem alterações.
- `starred-folders.js` já oferece grupos de pastas favoritas com membros e caminhos; `android-explorer.js` já oferece a operação de remover somente a estrela. Foram reutilizados sem alterações.
- `playlist-ui.js` e `playlists.js` já oferecem criação, edição, capas personalizadas, mosaicos, seleção e reprodução. Foram reutilizados sem alterar seu código, esquema ou banco.
- `android-library-pins.js` conserva os quatro tipos de fixados. Seu callback recebe também a identidade do item para distinguir a playlist tocada.
- `videos-beta.js` já lista, ordena, filtra e abre vídeos. Apenas o texto de metadados do cartão foi ampliado para exibir duração e os detalhes disponíveis.

## Mapeamento de Biblioteca.dc.html e referência principal

Foram lidos integralmente `Biblioteca.dc.html` e README do ZIP enviado. O HTML é um mockup, não código de produção; o runtime React, músicas, cores de capas e contagens de exemplo não foram copiados.

| Componente/interação do HTML | Aplicação nesta etapa |
| --- | --- |
| Título, busca e ordenação | Título Biblioteca e resumo real; pesquisa abre a tela existente, ordenação continua nas listas |
| Abas Músicas, Álbuns, Artistas, Pastas favoritadas e Vídeos | Destinos existentes preservados; abas detalhadas incluem também Favoritas, Playlists e No aparelho |
| Tocar tudo e Aleatório | Botões para Músicas/Favoritas, ligados à reprodução existente |
| Linhas de músicas com capa e opções | Lista incremental preservada, dimensões V2 e artista/álbum com dados reais |
| Grade de álbuns | Duas colunas, capas quadradas e ano quando disponível |
| Lista de artistas | Grupos existentes, capa/avatar e contagens reais |
| Pastas favoritas | No print são cartões com formato de pasta e mosaico; prevalece essa composição na tela principal |
| Vídeos | Linhas com miniatura 128×72 e metadados existentes; player de vídeo preservado |
| Miniplayer e navegação | Componentes das etapas anteriores preservados; não foram recriados a partir do mockup |

O print é a referência principal, conforme instrução expressa: grade inicial de seis categorias, seção de pastas com formato próprio e seção de playlists em linhas diferentes das pastas. A barra de navegação V2 existente de quatro itens permanece; o trabalho desta etapa é a Biblioteca.

## Comportamento entregue

- Categorias: Músicas, Álbuns, Artistas, Playlists com Criar, Favoritas e Vídeos. Ver pastas abre as pastas favoritadas; Ver playlists abre todas as playlists.
- Mosaicos com até quatro capas reais de álbuns distintos, obtidas das faixas da coleção. Sem capa disponível, usa-se um ícone neutro, não uma arte inventada. Capas personalizadas de playlist permanecem prioritárias.
- Cartões de pasta exibem contagem real e tamanho somente se todos os membros têm tamanho conhecido. Valores ausentes não são estimados como GB fictícios.
- Playlists favoritas são uma preferência local múltipla, com botão de estrela na categoria Playlists. Preferências antigas de playlist fixada são aproveitadas na primeira inicialização. Desfavoritar nesta tela não apaga a playlist nem altera a preferência antiga de fixar no Início.
- A linha Favoritas reutiliza os corações das músicas, sem criar uma playlist artificial no banco.
- Tela principal limitada a quatro pastas e quatro playlists favoritas, além da linha Favoritas, com acesso às listas completas pelos links. Isso evita montar uma biblioteca inteira de capas na primeira tela.
- Pasta: abrir coleção, Tocar, Aleatório, abrir no aparelho ou tirar a estrela; as músicas ficam na biblioteca.
- Playlist: abrir, reproduzir, favoritar/desfavoritar, criar e editar por seus controladores existentes. Não há migração dos registros salvos.
- Contorno e superfície verde identificam a origem explicitamente reproduzida. Abrir outra pasta ou playlist não troca a indicação. Pausar remove o destaque; retomar restaura. A marcação exige que a faixa atual ainda pertença à coleção e à fila.
- Entrada leve de 180ms, resposta ao toque e navegação existente; sem blur e sem animações contínuas. Animações desligadas e movimento reduzido são respeitados.
- Temas AMOLED preto, clássico verde e Branco preservados; margens/insets, controles de 44px, landscape e miniplayer guardável mantidos.
- Seus fixados permanece abaixo das novas seções, preservando suas escolhas e funções.

## Dados mínimos novos de apresentação

- `onda:library-playlist-stars`: IDs das playlists favoritadas nesta tela.
- `onda:library-playing-source`: identidade da origem e IDs da sequência, exclusivamente para restaurar o destaque visual com uma fila compatível.

São preferências locais da interface. Não alteram tracks, playlists, tags, banco, comandos Media3, arquivo original, motor, normalização ou marcação manual da fila. A identidade de reprodução é capturada em uma ação de tocar, não inferida apenas pela música coincidir com várias coleções. Pastas de origem ambígua não recebem destaque inventado.

## Arquivos completos

Criados:

- `app/src/main/assets/www/android-library-v2.js`: modelo visual, mosaicos, preferências e ações da nova apresentação.
- `app/src/main/assets/www/android-library-v2.css`: aparência do print, categorias detalhadas, animações e temas.
- `tests/library-v2.test.js`: mosaicos reais, metadados completos, compatibilidade de fila e identidade do destaque.
- `tests/integration/v2-library-browser.cjs`: categorias, favoritos, playlists, reprodução, persistência e geometria.
- `docs/ONDA-V2-ETAPA-7-BIBLIOTECA.md`: auditoria, mapeamento e entrega.

Alterados:

- `app/src/main/assets/www/index.html`: marcação e registro dos novos arquivos; CSS antes de android-motion.css e módulo antes de app.js.
- `app/src/main/assets/www/app.js`: apresentação das categorias e ligações às funções existentes; rastreamento exclusivamente visual da origem.
- `app/src/main/assets/www/android-library-pins.js`: identidade da playlist no callback existente.
- `app/src/main/assets/www/design-tokens.css`: token da superfície verde; nenhuma cor fixa nova em outros CSS.
- `app/src/main/assets/www/videos-beta.js`: duração e metadados no subtítulo da miniatura.
- `tests/onda200.test.js`: inclui Vídeos na navegação das categorias.
- `tests/onda20022.test.js`: título Biblioteca conforme print.
- `tests/integration/beta10-screens-browser.cjs`: grade de seis categorias e cabeçalho V2.
- `tests/integration/beta10-videos-browser.cjs`: linhas de vídeos substituem a expectativa antiga de grade.

Os arquivos são entregues completos na branch e no ZIP do código.

## Validação local

- `npm test`: 318 aprovados, zero falhas, ignorados ou TODOs.
- `npm run test:integration`: aprovado, preservação de biblioteca, IDs, favoritos, playlists e reprodução.
- Biblioteca V2: todas as categorias, mosaicos, pastas favoritas, favoritos de músicas, criação/edição de playlist, preferência após reload e contorno da origem correta; 12 combinações de tema/tamanho.
- O teste confirma que navegar não envia comandos de reprodução e que tirar a estrela mantém os 12 registros de áudio da fixture.
- Player/fila: regressão da Etapa 6 aprovada em 12 combinações.
- Vídeos: seis combinações, filtros, permissão, controles, legendas, PiP e ouvir apenas áudio aprovados em navegador com bridge simulada.
- Telas principais: 12 combinações e quatro telas aprovadas.
- Fluidez: biblioteca de 2.000 faixas/fila de 1.000; nós, capas e foco preservados, sem leituras de retângulos no arraste medido do player.
- Capturas AMOLED, clássico em 320px e Branco horizontal inspecionadas. Sintaxe JavaScript e `git diff --check`: aprovados.

Os dados de teste são fixtures explícitas. Não se declara teste físico Android, reprodução real de FLAC/MP3 ou desempenho de aparelho.

## Compilação e APK

Commit compilado: `b7847fdf9062f3e7ccec1e9f0d365950a825bd8e`.
Árvore fonte: `c8eb489f7ea267d37dbd4573c9404be525f672f3`.
Execução aprovada: https://github.com/ionatasr0/Onda-Player/actions/runs/40501331297.

- Job `apk`: aprovado, 318 testes JavaScript, integração JSDOM, debug/release, testes nativos, lint, alinhamento e assinatura.
- Job `browser`: aprovado, dez scripts de regressão incluindo biblioteca, pastas, vídeos relacionados ao shell e player/fila da base.
- Gradle: `BUILD SUCCESSFUL in 3m 2s`.
- Lint: 86 avisos em 22 tipos; não se declara lint sem avisos.
- Assinatura APK v2 verificada, um signatário; versão/applicationId/chave existentes preservados.
- APK de teste (ZIP): https://github.com/ionatasr0/Onda-Player/actions/runs/40501331297/artifacts/12733411399.
- SHA-256 do APK: `9395e676f61755bb4acf5f6564d09a02788432c5f5a41005e20ad117779adcd1`.
- Evidências do navegador na CI: https://github.com/ionatasr0/Onda-Player/actions/runs/40501331297/artifacts/12733047038.

O cenário novo específico `v2-library-browser.cjs` e a regressão dedicada de vídeos foram executados localmente e aprovados, conforme seção acima. O workflow existente foi preservado, portanto não se afirma que executou esses dois scripts adicionais.

A proteção final também cobre a preparação progressiva da fila de pasta: a origem visual considera os membros conhecidos da pasta, não somente o primeiro item disponível. O avanço para outro membro mantém o destaque. Não foi alterado o mecanismo que prepara a fila.

A atualização final deste relatório não altera arquivos de implementação compilados. Não houve teste físico no Android.

## Área preservada

Nenhuma alteração em Library Engine, biblioteca nativa, bancos, core.js, queue.js, histórico, motor de áudio, normalização, DSP, Audio Lab, Kotlin/Java de produção, Compose experimental, build, CI, service worker ou checksums. Os testes com expectativas antigas foram ajustados somente quando a apresentação mudou intencionalmente.
