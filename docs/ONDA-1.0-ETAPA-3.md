# Etapa 3 — Miniplayer

Base: 0.200.22.10b2, commit original 61172357c74900782b1a67fcf6a3e4ab9b89e316 (execucao 39890175464), com temas e navegacao das etapas 1 e 2. Branch beta/1.0-miniplayer, destino beta/1.0.

Miniplayer de 70px no retrato e 66px na paisagem, capa 44/50px, titulo com reticencias, controles com area de toque de 44px, progresso de 2px. Temas usam tokens semanticos. Areas seguras e espaco inferior de 190/110px respeitados.

Arrastar para a direita acompanha o dedo. Mais de 40% da largura, ou lancamento intencional acima de 32px e 0,65px/ms, guarda o player. Arraste curto retorna; movimento para a esquerda nao desloca a barra. Cancelamento e rotacao durante o gesto restauram a geometria. Botoes de transporte nao iniciam o gesto. Capa e titulo abrem o player completo.

A aba de retorno tem 30x62px e uma area de toque estendida para 44px; toque, teclado ou arraste para a esquerda restauram. Guardar tambem esta acessivel pelo botao com rotulo portugues. O estado global e salvo nas preferencias, preservando telas, orientacao e proximas aberturas.

Nao ha alteracoes ao motor Media3/ExoPlayer, DSP ou letras. Gestos nao emitem comandos de transporte.

Arquivos principais: miniplayer.js, miniplayer.css, app.js, index.html, design-tokens.css e sw.js. Testes: miniplayer.test.js e beta10-miniplayer-browser.cjs.

Validacao automatizada: testes unitarios, integracao de biblioteca, seis combinacoes de tema/orientacao no navegador, navegacao em quatro dimensoes. A ponte Android e simulada nesses testes.

Teste no aparelho:
1. Verificar splash de agua e ausencia do flash azul ao tocar na Biblioteca.
2. Tocar uma musica; guardar e restaurar varias vezes, incluindo lancamento rapido, gesto curto e cancelamento.
3. Com player guardado, visitar as cinco abas, girar o aparelho e reiniciar o app; restaurar pela aba.
4. Conferir os tres temas, barras do sistema, titulos longos, TalkBack, reproducao continua e ausencia de toques acidentais nos controles.

Pendente: homologacao em aparelho Android real, incluindo continuidade audivel e gestos com TalkBack.
