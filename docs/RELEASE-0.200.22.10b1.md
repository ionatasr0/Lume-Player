# Onda Player 0.200.22.10b1 (dia 22/10, build 1): neutro, biblioteca estilo coleção

`versionName` **0.200.22.10b1**, `versionCode` **29**. Instala por cima da b3.

## Cores
- **Neutro (cinza)** no lugar do azul:
  - Escuro: preto profundo com superfícies cinza (`#121212`, `#1C1C1C`) e destaque branco. Os botões cheios são brancos com texto preto, como no Tidal.
  - Claro: cinzas claros com destaque preto.
- **Logo verde de volta:** o ícone do app, a onda do logo dentro do app, a abertura e o widget usam o verde de antes (`#D0E89D` no escuro, `#436525` no claro). O resto é neutro.
- **Como foi feito:** as folhas de estilo voltaram ao verde de antes da b3 e cada verde virou o cinza de mesma claridade. Os valores exatos ficam em `android-neutral.css`, e o `android-blue.css` saiu.

## Onda Glass mais transparente
- O preenchimento caiu de 30% para 16% no escuro (34% no claro). O desfoque subiu de 20 px para 26 px, com mais saturação e borda de luz.
- O fundo atrás do vidro ganha a cor da capa que está tocando. É um elemento próprio, então não recalcula a página.

## Minha Biblioteca no estilo coleção (referência: Tidal)
- A Biblioteca abre numa lista de categorias: **Playlists, Álbuns, Músicas, Pastas e Favoritas**, com contagem. Embaixo vem a **Atividade recente**, uma fileira de capas grandes; tocar numa capa toca a música.
- Cada categoria abre com o **voltar** no topo. O voltar do Android e tocar de novo em "Minha Biblioteca" também levam de volta à coleção.
- **Playlists** viram uma lista: botão **"+ Criar…"** no topo e, em cada linha, a capa (mosaico, foto ou capa do Onda), o nome, "por você", "N MÚSICAS" e o ⋮.
- As abas de filtro saíram da tela, porque a coleção substitui. Na coleção, a lista de músicas nem é montada, o que deixa tudo mais leve.

## Mantido
Capas do Onda (as 8 artes azuis), tema automático, Pastas, Fade de saída, Forçar volume e as otimizações da b2.

## Testes
- `tests/onda20022.test.js` (era `onda200b3`): capas, nenhuma cor de identidade sobrando fora da marca, logo verde, preto profundo, coleção (categorias, Atividade recente, voltar, Criar…, playlists em lista) e Glass.
- Os testes de navegador que abriam a Biblioteca agora entram em "Músicas", e as abas escondidas são acionadas pelo código. O `onda012` passou a esperar o vidro novo (26 px; 16% ou 34%).
