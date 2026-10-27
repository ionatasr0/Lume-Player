# Onda V2 — Etapa 2: navegação e miniplayer

Data: 26/10/2026. Branch: `v2/etapa-2-navegacao`.
Base cumulativa: Etapa 1 aprovada, commit `d6208624272684fb193ccafc9ef5d846381d0850`, descendente da base obrigatória `labs/player-1.0` (`d341360632ac91067db579498d8d21db24760e1c`). A etapa preserva as fontes, paletas e validações anteriores.

## Resultado

- A barra tem quatro botões: Sua Onda (fone com onda), Início, Biblioteca e Ajustes.
- A ordem de deslize/teclado das páginas principais é `home`, `files`, `settings`.
- Pastas e Pesquisa continuam sendo rotas reais com estado e rolagem próprios, abertas pelo Início. A aba Início fica selecionada nessas rotas.
- O botão de pesquisa no topo abre a busca existente e foca seu campo. O acesso a Pastas fica disponível mesmo sem pastas fixadas.
- O logo abre a superfície existente de Sua Onda, usando a API já retornada por `setupSuaOnda`. Seu estado aberto é refletido no botão. A reorganização da tela Sua Onda continua reservada para a Etapa 9.
- A barra flutuante em retrato tem margens laterais de 12 px, margem inferior de 16 px e altura de 68 px.
- O miniplayer em retrato tem 64 px de altura, capa de 46 px, raio de 22 px, controles de 44 px e progresso de 3 px na cor de marca. Fica 96 px acima da base, além da área segura.
- A navegação permanece no trilho à esquerda na horizontal, nas mesmas coordenadas da base. O miniplayer permanece à direita, com largura máxima de 470 px e altura de 66 px, preservando o gesto lateral de guardar/restaurar.
- A aba de restauração mantém uma faixa pintada de 30 px, com botão real de 44 px. Guardar por teclado continua disponível pelo ajuste existente de miniplayer; o controle visual extra de guardar não ocupa espaço na nova composição.
- O botão de fila abre a fila web existente. Sua abertura não encaminha para o player Compose, não cria outra sessão de áudio e não envia comandos de reprodução. Toque na capa, título ou espaço livre do miniplayer conserva o fluxo atual do player.
- Miniplayer e barra não usam blur nem sombra difusa. O token antigo de sombra foi removido para evitar que o CSS de tokens, carregado por último, a reaplicasse.
- As transições do miniplayer respeitam tanto o ajuste Animações quanto movimento reduzido do sistema.

## Arquivos alterados

Produção, todos em `app/src/main/assets/www/`:

1. `index.html`: quatro botões na navegação, SVG do fone/onda e pesquisa no topo.
2. `navigation.js`: ordem principal de três páginas, rotas independentes e associação de Pastas/Pesquisa ao Início.
3. `navigation-beta.css`: geometria, estados, foco e apresentação da barra/trilho.
4. `miniplayer.css`: composição V2, fila visível, progresso, áreas de toque e movimento reduzido.
5. `android-design.css`: remoção dos estilos antigos de cinco abas e da tintura do miniplayer baseada em valores de cor locais.
6. `design-tokens.css`: geometria compartilhada, par de contraste do logo ativo e remoção da sombra antiga. Continua sendo a fonte única de cores.
7. `app.js`: apenas pontos de ligação — entrada de Pesquisa, botão Sua Onda, rota da fila, retorno de foco e acesso a Pastas vazio. Nenhuma função de reprodução ou de dados foi reescrita.

Testes alterados:

8. `tests/navigation.test.js`: ordem nova, teclado, rotas secundárias, rolagem independente e seleção de Início.
9. `tests/miniplayer.test.js`: o botão de fila não inicia o gesto de guardar.
10. `tests/onda014152.test.js`: a vizinha do Início agora é Biblioteca; os testes de arrasto e resistência nas bordas continuam ativos.
11. `tests/onda200.test.js`: substitui a expectativa da aba Pastas pelo acesso via Início.
12. `tests/integration/beta10-navigation-browser.cjs`: quatro controles, três abas, rotas pelo Início, dimensões V2, Sua Onda, teclado, rotação e áreas seguras.
13. `tests/integration/beta10-miniplayer-browser.cjs`: dimensões, controles, ausência de sombra/blur, guardar/restaurar, movimento reduzido e separação entre a abertura da fila web e do player nativo.
14. `tests/integration/interface-fluidity-browser.cjs`: usa a nova entrada real de Pesquisa.
15. `tests/integration/beta10-tokens-browser.cjs`: usa as novas entradas reais de Pastas e Pesquisa, preservando a verificação de contraste.
16. `tests/integration/beta10-screens-browser.cjs`: usa as novas entradas reais das telas, preservando as verificações anteriores.
17. `tests/integration/explorer2-browser.cjs`: abre Pastas pelo Início; o cenário de reprodução direta foi preservado.
18. `tests/integration/pastas103-browser.cjs`: abre Pastas pelo Início; os cenários de estrela, importação e remoção de estrela foram preservados.

Criado:

19. `docs/ONDA-V2-ETAPA-2.md`: este relatório.

Nenhum novo arquivo de produção CSS/JS foi criado. Os módulos existentes continuam registrados em `index.html`, na ordem anterior.

## Validação local

- `npm test`: 305 testes aprovados, zero falhas, ignorados ou TODOs.
- `npm run test:integration`: aprovado.
- Navegação no navegador: 12 combinações de tema/tamanho aprovadas, com teclado, logo funcional, rotas secundárias e rotação.
- Miniplayer no navegador: 6 combinações de tema/orientação aprovadas; gestos, teclado, fila web com bridge nativa presente, preferência de movimento e identidade do elemento de áudio preservados.
- Fluidez: 2.000 faixas, fila de 1.000 itens, preservação de nós/foco na fila e nenhuma leitura de retângulo durante o arrasto do player. Medição de navegador não equivale a FPS ou desempenho em aparelho.
- Pastas 1.0.3 e Explorer 2: aprovados, incluindo estrela/remover estrela, preservação de músicas e reprodução direta com navegação simultânea.
- Temas: 6 casos, zero erros JavaScript e zero problemas de contraste detectados nas superfícies visitadas.
- Capturas de retrato AMOLED e horizontal Branco inspecionadas. A estrutura antiga do Início permanece para a Etapa 3.
- `git diff --check`: aprovado.

As dez regressões do job de navegador do workflow também passaram localmente, incluindo os sete cenários adicionais: animação da interface, catálogo, motor de biblioteca (regressão sem alteração de implementação), atalhos de pasta, desempenho do Explorer, Configurações e player web.

## Compilação Android e entrega

Commit validado: `8c3e5a51a45442a580b1809a48ca7b6c717499ab`.
Execução: https://github.com/ionatasr0/Onda-Player/actions/runs/40419416340.

- Job Android aprovado: JavaScript, integração JSDOM, debug/release, testes nativos, lint, assinatura e alinhamento do APK.
- Gradle: `BUILD SUCCESSFUL`, em 4 min 32 s.
- Lint: 86 avisos. Não se declara lint sem avisos.
- Assinatura APK v2 verificada, com um signatário. A versão e a chave existentes foram preservadas.
- APK de teste: https://github.com/ionatasr0/Onda-Player/actions/runs/40419416340/artifacts/12696968042.
- SHA-256 do APK: `cdc55eaaffd7b5e55a743b167824751b60f77d6fa8e6dc993bfc0e447be9bb01`.

O job remoto `browser` ainda estava na preparação de Chromium na conferência de entrega; seu resultado não é contado como aprovado. Seus dez scripts foram executados e aprovados localmente. O resultado remoto posterior pode ser consultado na execução acima. A atualização final deste relatório não altera os arquivos de implementação compilados.

## Limites, imagens recebidas e continuidade

As capturas `102118.jpg` e `102117.jpg` mostram o player Compose isolado, cuja implementação contém uma coluna com `verticalScroll` e fundo obtido de uma amostra de um pixel da capa. Esse arquivo permanece bloqueado pelo mapa de mudanças: `OndaPlayerActivity.kt` não foi alterado. Portanto esta etapa não declara corrigidos a rolagem e o fundo desse player. O novo player web sem blur e com ajuste de apresentação continua previsto para a Etapa 5.

O motor, DSP, normalização, Audio Lab, lógica de fila, bancos, repositórios, todo o código nativo de produção, build, workflows, service worker e checksums permanecem intactos. Não foram introduzidos dados ou APIs de áudio novos.

Não houve teste físico no Android. Gestos de sistema, aparência em aparelho e aceitação visual final continuam exigindo teste do APK. As próximas telas não foram implementadas nesta resposta.
