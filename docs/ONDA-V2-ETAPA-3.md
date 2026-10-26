# Onda V2 — Etapa 3: Início

Branch: `v2/etapa-3-inicio`, cumulativa sobre `v2/etapa-2-navegacao` (`19c92d110fd0e99bb3ca86491bbf0d9520492b0c`), cuja origem é `labs/player-1.0` / 1.0.3.

## Entrega

- Início sem saudação, resumo de faixas ou Personalizar. Recepção e perfil continuam disponíveis.
- Título Pastas com quantidade; grade de duas colunas com até quatro pastas, favoritas primeiro, depois fixadas e ordem alfabética. Cartões de 96 px, aba de pasta, contagem real das faixas conhecidas e estrela preenchida.
- Atalhos No aparelho (tracejado) e Todas as pastas (acento) usam o Explorer existente. Ambos chegam à tela atual de Pastas; a distinção pelos segmentos será feita na Etapa 4.
- Onda Labs compacto, com frasco vetorial azul estático e chips derivados dos experimentos reais Fade de saída e Audio Lab. O registro e a execução dos experimentos não mudaram.
- Sua Onda continua acessível pelo logo da navegação; seu cartão saiu do Início.
- Playlists e Mais tocadas foram ocultados, mantendo a marcação antiga inerte e seus dados. Esta escolha reversível preserva as preferências existentes.
- Escuro clássico verde, AMOLED preto e Branco mantidos; cores novas exclusivamente em design-tokens.css. Componentes novos sem blur e sem animação contínua.
- Mantidos os insets, busca superior, navegação horizontal à esquerda e miniplayer guardável à direita.

## Dados e limites

A quantidade corresponde às pastas já identificadas na biblioteca e às favoritas já salvas, deduplicadas pelo armazenamento/caminho. As contagens correspondem às faixas conhecidas, incluindo o agrupamento existente das favoritas; não representam uma varredura completa de arquivos ainda desconhecidos. Abrir o Início não inicia uma varredura nova. Não foram criados dados fictícios, bridge ou API nativa.

Os botões usam as funções existentes de abertura de pasta. As futuras ações por toque longo ficam para a Etapa 8. A tela completa de Pastas fica para a Etapa 4.

## Arquivos completos alterados

Os arquivos integrais estão nesta branch (nenhum trecho substitui o arquivo). Nenhum arquivo novo de produto foi necessário, portanto não há nova entrada de carregamento no index.html.

| Arquivo | Mudança |
| --- | --- |
| app/src/main/assets/www/index.html | Estrutura do Início, prateleiras antigas ocultas e texto do perfil |
| app/src/main/assets/www/android-shell.js | Apresentação limitada a quatro pastas; preservação de foco e nomes seguros; proteção da apresentação antiga |
| app/src/main/assets/www/app.js | Ligações com as pastas, favoritas e Explorer existentes |
| app/src/main/assets/www/android-labs.js | Somente apresentação do atalho Labs |
| app/src/main/assets/www/android-card-art.js | Frasco vetorial compacto |
| app/src/main/assets/www/main-screens.css | Layout e componentes do Início V2 |
| app/src/main/assets/www/design-tokens.css | Tokens da borda tracejada e chips por tema |
| tests/main-screens.test.js | Prioridade, limite, deduplicação, contagem, segurança de nomes e identidade/foco |
| tests/onda-polish.test.js | Atualiza expectativa da prateleira para grade V2 |
| tests/onda01424.test.js | Atualiza expectativa do carrossel para Labs único |
| tests/integration/beta10-screens-browser.cjs | Grade, geometria, três temas, quatro tamanhos, Labs, perfil e Sua Onda |
| tests/integration/interface-motion-browser.cjs | Labs estático substitui expectativa de carrossel líquido; mantém vinil e movimento reduzido |
| tests/integration/library-catalog-browser.cjs | Marco de carregamento agora é o título Pastas |
| tests/integration/library-engine-browser.cjs | Marco de carregamento e histórico conferido nos dados, em vez da prateleira oculta |
| tests/integration/onda01424-home-browser.cjs | Home V2; registros reais da biblioteca substituem a consulta à prateleira oculta; regressão de remoção/restauração mantida |
| tests/integration/onda01424-browser.cjs | Labs compacto substitui arte animada do carrossel |
| tests/integration/onda014-browser.cjs | Sem saudação no Início, com recepção e nome persistido preservados |
| tests/integration/onda012-browser.cjs | Sua Onda pelo logo em vez do cartão removido |
| tests/integration/onda013-browser.cjs | Marco de carregamento atualizado |
| tests/integration/onda0141-browser.cjs | Marco de carregamento atualizado |
| tests/integration/player-layout-browser.cjs | Marco de carregamento atualizado |
| docs/ONDA-V2-ETAPA-3.md | Este relatório |

Os testes antigos foram atualizados porque o exemplar V2 remove intencionalmente a saudação, o carrossel e as prateleiras visíveis. As verificações de dados, reprodução e preservação de referências foram mantidas.

## Validação

- `npm test`: 307 aprovados, zero falhas, ignorados ou TODOs.
- `npm run test:integration`: aprovado.
- `beta10-screens-browser`: 12 combinações de tema/tamanho e quatro telas aprovadas, incluindo geometria dos cartões, Labs, entrada de Sua Onda, busca, rotação e continuidade do áudio.
- As dez regressões do workflow de navegador passaram localmente: fluidez, movimento, Pastas 1.0.3, Explorer 2, catálogo, biblioteca, atalhos, desempenho do Explorer, Configurações e player web.
- Navegação beta: 12 casos aprovados. Temas: seis casos aprovados, sem erros JavaScript ou problemas de contraste encontrados nas superfícies verificadas.
- Recepção/perfil (`onda014-browser`), ferramentas/Labs (`onda01424-browser`) e remoção/restauração (`onda01424-home-browser`): aprovados.
- Capturas do Início AMOLED em retrato e horizontal inspecionadas. `git diff --check`: aprovado.

As medições de navegador usam dublês explícitos de armazenamento e áudio nativo e não equivalem a teste físico de Android.

## Compilação e entrega

Commit de implementação validado: `ac2889bb11e214e8cb1d6f3e54495c3cda3abee4`.
Execução: https://github.com/ionatasr0/Onda-Player/actions/runs/40422558491.

- Job `browser` remoto: aprovado, incluindo os dez scripts de regressão do workflow.
- Job `apk`: aprovado, incluindo JavaScript, integração JSDOM, debug/release, testes nativos, lint, assinatura e alinhamento.
- Gradle: `BUILD SUCCESSFUL in 3m 8s`.
- Lint: 86 avisos em 22 tipos; não se declara lint sem avisos.
- Assinatura APK v2 verificada, um signatário; versão e chave existentes preservadas.
- APK de teste (ZIP): https://github.com/ionatasr0/Onda-Player/actions/runs/40422558491/artifacts/12698381088.
- SHA-256 do APK: `a08370dbcc054f7e7eb4c6ca04b2db733af57c91d3a20724a982e332304d0ada`.
- Relatórios de navegador: https://github.com/ionatasr0/Onda-Player/actions/runs/40422558491/artifacts/12697951854.

O cenário `onda012-browser.cjs sua-onda` também passou localmente: entrada pelo logo, períodos, rankings, reprodução e confirmação de apagar histórico. O texto antigo de saída do script ainda chama o atalho de cartão; suas verificações agora usam o logo.

A atualização final deste relatório não altera nenhum arquivo de implementação compilado. Não houve teste físico no Android.

## Área preservada e continuidade

Nenhum arquivo fixado foi alterado: motor, DSP, normalização, implementação dos experimentos de áudio, dados, fila, código nativo, build, workflows, service worker e checksums.

O player Compose experimental OndaPlayerActivity.kt continua isolado e intacto. A rolagem e o fundo vistos nas imagens recebidas não foram corrigidos nesta etapa do Início. O trabalho no player web fica para a Etapa 5; a migração de telas para Kotlin não faz parte desta série.
