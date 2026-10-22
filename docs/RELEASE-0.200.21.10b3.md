# Onda Player 0.200.21.10b3 (build 3 de 21/10): identidade azul

`versionName` **0.200.21.10b3**, `versionCode` **28**. Instala por cima da b2.

## Azul no lugar do verde
- **Escuro = preto profundo.** O fundo é `#000`, as superfícies (cartões, mini player, folhas) são azul-naval (`#0B1020`) e o destaque é azul claro `#5C8DFF` (contraste de cerca de 6,7:1 no preto). Os botões cheios usam esse azul com texto escuro.
- **Claro:** fundo branco levemente azulado. O destaque é `#1A23B8` e os botões cheios usam o azul do logo `#0A0A8C`, com texto branco.
- **AMOLED** saiu da lista porque ficou igual ao Escuro. Quem usava passa automaticamente para o Escuro.
- **Como foi feita a troca:** cada cor verde das folhas de estilo teve o matiz girado para o azul, mantendo a claridade de cada uma, então contrastes e degradês continuam proporcionais. Os valores exatos da marca ficam em `android-blue.css`. Um teste garante que não sobrou verde.
- **Também azuis:** Onda Glass, os desenhos do Início (Labs e Sua Onda), o cartão story, a imagem do Onda Share, os widgets, a barra do sistema, a cor de destaque do Android e o ícone do app (feito a partir do logo novo enviado).

## Capas do Onda
- No editor de playlist, a seção **Capas do Onda** traz 8 artes azuis: Mar aberto, Madrugada, Ressaca, Farol, Na onda, Profundo, Fim de tarde e Sua onda. Cada miniatura já mostra o nome que você está digitando.
- A capa escolhida mostra **o nome da playlist** (até 2 linhas, com tamanho ajustado e reticências se for muito longo). Se você renomear a playlist, a capa acompanha.
- A capa é SVG, então fica nítida do mini cartão do Início até a página da playlist, e funciona offline.
- Foto da galeria continua valendo e substitui a capa do Onda. "Usar capa do ONDA" volta ao mosaico das músicas.

## Testes
- `tests/onda200b3.test.js`: capas (8 artes, nome escapado, quebra em 2 linhas, ids únicos), playlist guardando a capa, nenhuma cor verde sobrando, preto profundo, AMOLED migrado, cor de destaque nativa e ícone.
- `onda200-browser.cjs`:
  - criar a playlist "Rock da Madrugada" com a capa Madrugada, conferindo o nome na miniatura, na página, no banco e no Início;
  - Escuro = `rgb(0, 0, 0)`.
- Ajustado: `player-layout` (o tema AMOLED virou Escuro).

## Conferir no aparelho
1. Escuro e claro em Início, Biblioteca, Player e Configurações. Procure algum verde perdido.
2. Ícone novo na tela inicial e widget.
3. Nova playlist → Capas do Onda → escolher uma → salvar. Depois renomear e ver a capa mudar.
