# Onda V2 — Etapa 1: tokens e fontes

Base: `labs/player-1.0`, commit `d341360632ac91067db579498d8d21db24760e1c`.
Branch: `v2/etapa-1-tokens`. Data: 26/10/2026.

## Escopo

A série V2 altera a interface WebView. Nenhuma tela foi migrada para Compose nesta etapa.
Os IDs persistidos continuam `classic` (Escuro verde), `dark` (AMOLED) e `light` (Branco).
O Clássico conserva o verde escuro e o AMOLED conserva o fundo preto absoluto.
O fundo neutro V2 é usado no token de fundo do player web; a exceção AMOLED foi expressamente definida pelo usuário.

## Alterações

- `design-tokens.css`: fontes locais, superfícies V2, bordas, textos, acento `#C5F06A`, estrela, frasco azul e tipografia. Os nomes dos tokens existentes foram preservados.
- `android-neutral.css`: remoção dos blocos vazios e da referência CSS a um ID `amoled` que o aplicativo não persiste.
- `themes.css`: pares semânticos de cor nos controles e toast do tema Branco.
- `index.html`: preload das duas fontes locais. A ordem dos estilos foi preservada, incluindo os tokens por último.
- `assets/fonts/inter-variable.woff2` e `inter-tight-variable.woff2`: fontes variáveis normais, pesos 100–900; Inter inclui seu eixo óptico original. Cobrem os pesos solicitados e os caracteres portugueses.
- `assets/fonts/OFL-inter.txt` e `OFL-inter-tight.txt`: licenças originais.
- `tests/beta10-tokens.test.js`: contratos V2, contraste, consistência entre hexadecimal e RGB, IDs persistidos, fontes locais e licenças.
- `tests/onda20022.test.js`: expectativa do verde alterada intencionalmente de `#C8E77A` para `#C5F06A`.
- `tests/offline.test.js`: distingue as fontes empacotadas no APK dos recursos do service worker web, que permanece fixado.
- `tests/integration/beta10-tokens-browser.cjs`: carregamento real das fontes e expectativa do novo fundo neutro do player web.
- `app/src/test/kotlin/com/interbus/ondaplayer/OndaPaletteTest.kt`: substitui a exigência de igualdade entre todas as cores web e nativas por uma verificação explícita de preservação da paleta nativa inteira. Os fundos de inicialização continuam iguais entre web e nativo.
- `app/src/test/kotlin/com/interbus/ondaplayer/DeviceInfoStateTest.kt`: verifica a projeção da paleta nativa na tela nativa de informações, mantendo os testes de dados existentes. A paleta inteira continua protegida por `OndaPaletteTest`.

O cinza `#71717A` é reservado para elementos decorativos/desabilitados. Textos auxiliares e ícones funcionais usam cores com contraste adequado. A cor de marca do Branco conserva o verde escurecido para legibilidade.

## Fontes

Arquivos TTF oficiais obtidos do repositório Google Fonts e convertidos para WOFF2 com FontTools/Brotli, sem remover glifos ou pesos:

- https://github.com/google/fonts/blob/main/ofl/inter/Inter%5Bopsz,wght%5D.ttf
- https://github.com/google/fonts/blob/main/ofl/intertight/InterTight%5Bwght%5D.ttf

O aplicativo usa somente os arquivos locais. Nenhum acesso a Google Fonts foi introduzido na interface.

## Validação local

- Base antes das alterações: 301 testes JavaScript aprovados.
- `npm test`: 304 testes aprovados, zero falhas, ignorados ou TODOs.
- `npm run test:integration`: aprovado.
- `beta10-tokens-browser.cjs`: 6 casos aprovados (3 temas × retrato/paisagem), zero erros JavaScript e zero problemas de contraste detectados pelo teste nas superfícies visitadas. Fontes carregadas a partir de arquivos locais, nos pesos 400/500/600 e 700/800.
- Inspeção da captura de Início em AMOLED: fontes e cores aplicadas; estrutura antiga preservada para a etapa de Início.
- `git diff --check`: aprovado.

Esses testes não representam validação física em Android. O resultado da compilação Android está registrado abaixo.

A primeira CI (`40414275305`) compilou debug/release e aprovou as dez regressões de navegador, mas falhou em 1 dos 236 testes nativos: outro teste de paleta, `DeviceInfoStateTest`, ainda comparava os valores nativos com o novo CSS. Esse contrato foi atualizado para preservar a paleta nativa; nenhum código de produção foi alterado para contornar a falha.

## Resultado final da CI

Commit validado: `bea9e78d41556cde34b3da1713fa7f3fa080e653`.
Execução aprovada: https://github.com/ionatasr0/Onda-Player/actions/runs/40415128683.

- JavaScript e integração JSDOM: aprovados.
- As dez regressões de navegador do workflow: aprovadas.
- Gradle debug/release, testes nativos e lint: aprovados. Build concluído em 3 min 7 s.
- Lint registra 86 avisos; não se declara uma execução sem avisos.
- Verificação de assinatura APK v2 aprovada, com um signatário; alinhamento verificado pelo build existente.
- APK de teste, com versão e chave existentes da base: https://github.com/ionatasr0/Onda-Player/actions/runs/40415128683/artifacts/12695107422.
- SHA-256 do APK: `4f8fd24cf3278bf4fcbfc9939592dd181df90dbaba79dbfa684c4b8f27b1e88b`.

Esta etapa entrega 15 arquivos novos/alterados, listados acima, incluindo fontes, licenças, testes e este relatório. A atualização final deste relatório não modifica os arquivos de implementação validados.

## Limites e continuidade

Nenhum arquivo de produção Java/Kotlin foi modificado, incluindo o player Compose isolado.
Não foram alterados motor, DSP, normalização, Audio Lab, dados, fila, permissões, build, CI, `sw.js`, `sync_web.py` ou `SHA256SUMS.txt`.
Os estilos dos componentes de Audio Lab continuam consumindo os tokens compartilhados; seu código de áudio não mudou.

Navegação, geometria do miniplayer, Início, Pastas, player, fila, Biblioteca, menus e Sua Onda continuam para as etapas seguintes. Os títulos, rótulos dos temas em Configurações e os fluxos existentes não foram reestruturados nesta etapa.
O service worker de navegador não foi atualizado: o alvo offline desta entrega é o APK Android, que empacota os assets.
