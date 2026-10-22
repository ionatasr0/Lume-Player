# Onda Player 0.14.15.1

versionName **0.14.15.1** · versionCode **30** (instala por cima da 0.200.22.10b1). A série 0.200 foi de testes; a numeração volta para 0.14.x e o restante segue até a 0.15.

## Início — Mais tocadas
- "Últimas tocadas" virou **Mais tocadas**: ordena pelo número de vezes que a música tocou (cada escuta real de pelo menos 1 s conta uma vez; repetir a mesma música conta de novo). Empate: a mais recente primeiro.
- No máximo **6 cartões (3 linhas de 2)**, com um selo "9×" mostrando quantas vezes tocou.
- Tocar num cartão segue pela lista das mais tocadas. "Ver todas" mostra as 50 mais tocadas com a contagem.

## Minha Biblioteca
- Saiu a **Atividade recente** (o Início já mostra o que você ouve).
- **Seus fixados**: quatro espaços — artista, álbum, música e playlist preferidos. Toque em "Fixar…" e escolha na lista (com busca, sem precisar de acento). Fixado, o cartão mostra a capa e o botão de play: um toque e toca (artista: todas as músicas dele; álbum: na ordem das faixas; playlist: na ordem dela). O ⋮ troca ou desafixa. Fica salvo no aparelho (`onda:library-pins`).
- **Álbuns** em capas quadradas, dois por linha (mais em telas largas), com nome, artista e número de faixas.
- Seta de voltar alinhada com o título.

## Correção
- **Onda Glass**: em "Suas playlists" a linha virava um cartão de vidro com bordas arredondadas e a capa encostava na borda, saindo do limite. Agora o cartão tem respiro e a capa fica por dentro, com cantos arredondados.

## Arquivos
- Novo: `android-library-pins.js` (Seus fixados + escolha).
- `listening-history.js`: `mostPlayed()`.
- `android-shell.js`, `app.js`, `index.html`, `android-neutral.css`, `android-card-art.css`.
- Testes: `tests/onda01415.test.js`, `tests/integration/onda01415-browser.cjs`.
