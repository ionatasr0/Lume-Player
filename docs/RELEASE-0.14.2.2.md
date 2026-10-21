# Onda Player 0.14.2.2 Alpha — letras sem "..." e sincronia ajustável

- `versionName` **0.14.2.2-alpha** · `versionCode` **23** (instala por cima da 0.14.2.1, mesma chave). Branch `onda-0.14.2.2`.

## O que mudou
- **Pausas invisíveis:** linhas vazias, "...", "…", ♪ e afins não aparecem mais (nem como •••) e nunca recebem o destaque. Durante a pausa o último verso continua destacado, só um pouco mais apagado ("descansando"). Vários pontos seguidos viram um único descanso.
- **Texto limpo:** reticências no começo/fim do verso somem; no meio viram espaço ("Eu sei... que vou" → "Eu sei que vou"). Marcas de tempo por palavra do LRC "enhanced" (`<00:12.34>`) não aparecem mais no texto.
- **Correção de sincronia — `[offset:]`:** o Onda somava o offset do arquivo LRC ao contrário (desde a 0.13). Pela especificação, `[offset:+500]` adianta a letra em 0,5 s; agora é assim. Letras com offset estavam fora do tempo pelo dobro do valor.
- **Ajuste por música:** no "…" das letras, **Sincronia desta música**: "A letra está atrasada" (+0,5 s), "A letra está adiantada" (−0,5 s) e "Zerar". Fica guardado por música (até ±10 s). Tocar num verso já considera o ajuste. Útil para MP3 VBR, em que o Android às vezes informa a posição com atraso, e para LRC feito para outra versão da música.

## Testes
- `tests/onda01422.test.js` e `tests/integration/onda01422-browser.cjs` (`npm run test:lyrics-sync`); suítes anteriores passando.

## Para testar no aparelho
1. A música em que os "..." atrapalhavam: não aparecem mais pontinhos e o destaque não para neles.
2. A música que ficava atrasada/adiantada: conferir se melhorou sozinha (offset); se não, usar "A letra está atrasada/adiantada" até bater e ver que fica guardado ao voltar nela.
