# Onda V2 — revisão visual da Etapa 6 (Fila)

Branch: `v2/etapa-6-fila-visual`.
Base preservada: `v2/etapa-6-fila`, commit `19de778dba5a080753ca187a521843da21db9728`.

## Referência e decisão confirmada

Foram lidos integralmente `Fila.dc.html` e o README do arquivo `V2 · Fila-html (2).zip`. O ZIP difere da captura proposta: nele há X para remover e alça à esquerda; a captura tem remoção por deslize e alça à direita. O usuário confirmou que a captura proposta é a referência principal de aparência e funcionamento, usando o HTML como apoio, e autorizou retirar Salvar.

A implementação segue essa decisão. O runtime React do mockup, fontes remotas, músicas e cores fictícias não foram copiados para o aplicativo. Usa fontes locais, faixas/capas reais, temas e ações existentes.

## Composição entregue

- Cabeçalho com Fila à esquerda, origem conhecida, quantidade restante e duração das próximas faixas; recolher à direita.
- Cartão Tocando agora, capa real, título, artista e equalizador. O indicador pausa quando a reprodução pausa e respeita Animações desligado/movimento reduzido.
- Aleatório e Repetir fila abaixo do cartão; repetição de uma música tem rótulo próprio. Usam os controladores existentes e seus estados reais.
- Adicionadas por você com contador e Limpar. Limpar remove somente as adições manuais futuras, preservando a atual, o histórico e a sequência automática. Esta revisão altera intencionalmente o escopo do antigo Limpar geral para corresponder à posição e função do botão na imagem.
- A seguir identifica a pasta quando a origem da sequência é conhecida. Origem mista não recebe um nome fictício.
- Alça de duas linhas à direita, área de toque 44×44; arraste por toque e teclado. A faixa arrastada ganha superfície elevada, acento na alça e indicação no artista.
- Deslizar a faixa à esquerda revela Remover. Não exclui automaticamente ao terminar o gesto; a remoção exige o botão. Cancelar o gesto conserva a faixa. Pelo teclado, o botão fica acessível por foco; Escape recolhe a ação.
- Rodapé fixo com progresso, tempos e anterior/play-pausa/próxima, ligados aos mesmos controles do player. Só o conteúdo da fila rola.
- Sem Salvar e sem Ver fila completa nessa superfície.
- Escuro clássico verde, AMOLED preto e Branco mantidos; horizontal adaptado em duas colunas dentro da fila, sem alterar a navegação lateral e o miniplayer do app. Insets preservados.

## Ordem e dados preservados

A marcação manual e sua restauração da Etapa 6 permanecem. A revisão não move automaticamente as adições manuais para a frente: os grupos seguem a ordem real existente, inclusive se intercalados por arraste ou shuffle. Não há ordenação apenas visual, inferência de adições antigas ou alteração no motor.

O cabeçalho calcula a duração a partir das faixas realmente restantes. Não inventa nome de pasta, quantidade ou duração. Remover tira da fila, mantendo o arquivo e a biblioteca. Cores fixas novas estão exclusivamente em design-tokens.css.

## Arquivos completos

| Arquivo | Alteração |
| --- | --- |
| app/src/main/assets/www/index.html | Cabeçalho, modos, equalizador e rodapé; nenhum arquivo de produto novo |
| app/src/main/assets/www/queue-ui.js | Grupos, contagem, Limpar manual, arraste e remoção por deslize, preservando nós e foco |
| app/src/main/assets/www/player-pages.css | Apresentação conforme captura, estados de gestos, temas, teclado, movimento reduzido e horizontal |
| app/src/main/assets/www/design-tokens.css | Cores da ação Remover e sombra da faixa elevada |
| app/src/main/assets/www/app.js | Apenas ligação de Limpar e rótulo do modo repetir |
| tests/interface-fluidity.test.js | Expectativas do novo cabeçalho e proteção do escopo de Limpar |
| tests/integration/beta10-player-browser.cjs | Referência visual, grupo manual explicitamente marcado, toques CDP de deslize/arraste, cancelamento, teclado e rodapé |
| docs/ONDA-V2-ETAPA-6-REVISAO-VISUAL.md | Relatório desta revisão |

Todos os arquivos integrais são entregues na branch e no ZIP do código. A revisão não inclui arquivos novos de execução, portanto a ordem de carregamento existente é mantida.

## Validação

- `npm test`: 315 aprovados, zero falhas, ignorados ou TODOs.
- `npm run test:integration`: aprovado.
- Navegador: player e fila em 12 combinações de tema/tamanho; gestos CDP, teclado, remoção, restauração das adições manuais, Limpar e comandos do rodapé.
- A remoção/ordenação não pausa, busca ou reinicia a faixa atual; o elemento de mídia é preservado.
- Fluidez com 2.000 faixas e fila de 1.000 itens: nós, capas e foco preservados; nenhuma leitura de retângulo durante o gesto medido do player.
- Capturas conferidas em retrato e horizontal; inspeção do estado de arraste, ação Remover e grupo manual.
- Sintaxe JavaScript e `git diff --check`: aprovados.

Os testes de navegador usam uma ponte nativa simulada. Não se declara teste físico no Galaxy M34, reprodução real de arquivos ou medição de FPS/PSS do Android.

## Compilação e APK

Commit compilado: `126d35cc688f58dd5b65cdcfe8999ab5b2f6db9d`.
Árvore fonte: `b672d2e3ca059761c33d7dc1303e0ff70291f64a`.
Execução aprovada: https://github.com/ionatasr0/Onda-Player/actions/runs/40494215635.

- Job `browser`: aprovado, dez scripts de regressão, incluindo os novos gestos de toque e a continuidade do player.
- Job `apk`: aprovado, incluindo 315 testes JavaScript, integração, debug/release, testes nativos, lint, assinatura e alinhamento.
- Gradle: `BUILD SUCCESSFUL in 3m 34s`.
- Lint: 86 avisos em 22 tipos; não se declara lint sem avisos.
- Assinatura APK v2 verificada, um signatário; versão, applicationId e chave existentes preservados.
- APK de teste (ZIP): https://github.com/ionatasr0/Onda-Player/actions/runs/40494215635/artifacts/12730047202.
- SHA-256 do APK: `e7ff0b2a35b2e609f57ae1765a861f6fb48b8dd33c8596a7b4ba563b740cfbfc`.
- Evidências de navegador: https://github.com/ionatasr0/Onda-Player/actions/runs/40494215635/artifacts/12730131891.

O commit final de documentação não modifica os arquivos de implementação compilados. A aceitação visual e os gestos no aparelho físico continuam para validação do APK pelo usuário.

## Escopo preservado

Nenhuma modificação em queue.js, core.js, dados da biblioteca, histórico, motor de áudio, normalização, DSP, Audio Lab, código nativo, Compose experimental, build, CI, service worker ou checksums. A Etapa 5 e a identificação/restauração das adições manuais da Etapa 6 são preservadas. Esta revisão não afirma integrar uma Etapa 4 de outra branch que não esteja na base acima.
