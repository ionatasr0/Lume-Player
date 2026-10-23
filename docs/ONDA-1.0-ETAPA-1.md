# Onda 1.0 Beta — Etapa 1: tokens e temas oficiais

Base corrigida: execução [39890175464](https://github.com/ionatasr0/Onda-Player/actions/runs/39890175464), commit `61172357c74900782b1a67fcf6a3e4ab9b89e316`, branch `claude/onda-polish`, versão 0.200.22.10b2. A Etapa 1 original usou uma base que não preservava a splash de água e o bloqueio global do flash azul. Os temas foram reaplicados sobre o commit explicitamente indicado pelo usuário, sem transportar mudanças de DSP da outra base. A consolidação em `beta/1.0` conserva o histórico, sem force-push. A Etapa 2 parte dessa base corrigida.

## Mudanças

- `design-tokens.css` centraliza as paletas semânticas, pares de contraste, raios, tipografia e sombra do miniplayer. Os estilos legados consomem esses tokens e os nomes antigos são aliases definidos só nesse arquivo.
- Temas: Escuro OLED (`dark`, #000000), Clássico (`classic`, verde-escuro) e Branco (`light`, #FFFFFF). O Escuro usa a paleta do documento, incluindo marca #C8E77A e fundo do player #110E0C. No Branco, a marca recebe um verde mais escuro para manter contraste.
- Cores e raios fixos dos componentes CSS foram substituídos por tokens. Os tamanhos de fonte existentes têm aliases de compatibilidade: esta etapa não reorganiza as telas. A composição definitiva dos layouts permanece nas próximas etapas.
- Três opções disponíveis no seletor existente de Aparência, sem redesenhar Configurações. Aplicação imediata via `data-theme` e persistência em `onda:settings`, com migração idempotente de AMOLED para Escuro. O antigo Automático é resolvido uma vez para claro/escuro; não sobrescreve uma escolha explícita.
- O script anterior ao primeiro quadro e a hidratação usam a mesma regra de migração, inclusive para armazenamento inválido. `OndaTheme.java` espelha somente os fundos da janela Android, e `NativeSessionStore` aceita `classic`.
- Glass permanece opcional sobre a paleta escolhida, com preenchimentos que preservam legibilidade. Apenas o miniplayer mantém sombra. Artes de capas e imagens exportadas são conteúdo, não paletas de interface, e permanecem preservadas.
- O cache web inclui o novo stylesheet e ganha uma geração própria. A versão Android e o motor Media3/ExoPlayer não foram alterados. Nenhuma lógica de DSP, fila, letras ou serviço de reprodução foi alterada; no analisador, apenas o fallback de cor do canvas passa a herdar a cor do tema.

## Verificação

- A execução original teve 255 testes aprovados; a base corrigida é novamente verificada junto à Etapa 2, incluindo incluindo sincronização entre fundos nativos e web, contraste dos pares de tokens, migração antes/depois da hidratação e regressões de fila, navegação, Explorer e Audio Lab.
- `tests/integration/beta10-tokens-browser.cjs`: página real com ponte Android simulada, 390×844 e 844×390, três temas. Verifica as cinco abas, player, Audio Lab Pro, preferência após recarregar cada tema, pares de cor do ícone/botão principal e ausência de comandos de transporte ao trocar o tema. Também verifica Glass no Início. Sem exceções JavaScript ou falhas de contraste nos textos visíveis examinados.
- O Chromium foi executado com flags de ambiente para Linux em contêiner. A ponte nativa e o áudio são dublês: estes testes não comprovam saída sonora nem comportamento em hardware Android.
- `npm run test:integration`: aprovado, com adição manual nativa, proteção contra falha de gravação e preservação de IDs/fila/playlists.
- Nenhum erro novo de parsing CSS em comparação à base.

## Teste no Galaxy M34

1. Instale o APK desta branch por cima da base compatível; não limpe os dados. O número da versão continua 0.200.22.10b2 nesta etapa — identifique a execução pelo commit da branch, não só pelo nome do APK.
2. Toque uma música local e anote faixa, posição, fila e estado do Audio Lab.
3. Em Configurações → Aparência, alterne Escuro, Clássico e Branco. A mudança deve ser imediata, sem pausa ou reinício da faixa.
4. Confira Início, Pastas (Na biblioteca/No aparelho), Biblioteca, Pesquisar, Configurações, miniplayer, player e Onda Labs. Teste também menus, avisos e campos de busca.
5. Gire para as duas posições horizontais. Confira ícones, textos, áreas seguras e se faixa/fila continuam iguais. Os novos layouts de trilho/miniplayer ainda não pertencem a esta etapa.
6. Feche e reabra o aplicativo em cada tema. A escolha e a cor da janela na abertura devem permanecer coerentes.
7. Se usar Glass, repita a inspeção nos três temas.

## Pendências e limites

- Homologação visual e continuidade de áudio no aparelho físico. Use o APK da Etapa 2 com base corrigida, não o APK original da Etapa 1.
- Resultado da compilação/lint Android do Actions do commit final; registrar no PR.
- Layouts, gestos do miniplayer, tela nova de Configurações e vídeos pertencem às Etapas 2–7. A atualização de versão para 1.0 Beta pertence à Etapa 8.
- A base indicada já traz reprodução temporária em No aparelho e adição automática desligada por padrão. Essa política foi preservada.

## Arquivos alterados

- `app/src/main/assets/www/android-card-art.css`
- `app/src/main/assets/www/android-design.css`
- `app/src/main/assets/www/android-enhancements.css`
- `app/src/main/assets/www/android-explorer.css`
- `app/src/main/assets/www/android-fluid.css`
- `app/src/main/assets/www/android-glass.css`
- `app/src/main/assets/www/android-launch.css`
- `app/src/main/assets/www/android-library-engine.css`
- `app/src/main/assets/www/android-lyrics.css`
- `app/src/main/assets/www/android-neutral.css`
- `app/src/main/assets/www/android-player-extras.css`
- `app/src/main/assets/www/android-player-layout.css`
- `app/src/main/assets/www/android-player-polish.css`
- `app/src/main/assets/www/android-player-tools.css`
- `app/src/main/assets/www/android-queixo.css`
- `app/src/main/assets/www/android-share.css`
- `app/src/main/assets/www/android-shell.css`
- `app/src/main/assets/www/android-sua-onda.css`
- `app/src/main/assets/www/android-vault.css`
- `app/src/main/assets/www/android-video.css`
- `app/src/main/assets/www/android-vinyl.css`
- `app/src/main/assets/www/android-welcome.css`
- `app/src/main/assets/www/app.js`
- `app/src/main/assets/www/appearance-init.js`
- `app/src/main/assets/www/appearance.js`
- `app/src/main/assets/www/audio-lab-analyzer.js`
- `app/src/main/assets/www/design-tokens.css`
- `app/src/main/assets/www/expanded.css`
- `app/src/main/assets/www/index.html`
- `app/src/main/assets/www/motion.css`
- `app/src/main/assets/www/music-discovery.css`
- `app/src/main/assets/www/navigation.css`
- `app/src/main/assets/www/offline.css`
- `app/src/main/assets/www/player-pages.css`
- `app/src/main/assets/www/player-refresh.css`
- `app/src/main/assets/www/style.css`
- `app/src/main/assets/www/sw.js`
- `app/src/main/assets/www/themes.css`
- `app/src/main/assets/www/workspace.css`
- `app/src/main/java/com/interbus/ondaplayer/MainActivity.java`
- `app/src/main/java/com/interbus/ondaplayer/NativeSessionStore.java`
- `app/src/main/java/com/interbus/ondaplayer/OndaTheme.java`
- `docs/ONDA-1.0-ETAPA-1.md`
- `tests/alpha10.test.js`
- `tests/beta10-tokens.test.js`
- `tests/equalizer.test.js`
- `tests/integration/beta10-tokens-browser.cjs`
- `tests/onda01415.test.js`
- `tests/onda0142.test.js`
- `tests/onda01424.test.js`
- `tests/onda200.test.js`
- `tests/onda20022.test.js`
