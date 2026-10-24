# Onda Player — Operação Kotlin, Etapa 5/5

Data: 24/10/2026. Branch de trabalho: `labs/kotlin-migration`.
Base do Claude: `1a543ee0662eb175132a128ab7b466ad56c631ed`, branch
`labs/1.0.3-pastas`, autor Claude, posterior à Etapa 4.
Entrega desta etapa: **1.0.3 / versionCode 39**.

## Escolha e preservação da base

O pedido mencionou a última versão do Claude como 1.0.2. A auditoria encontrou
a última atualização dele identificada como **1.0.3 / build 38**, já descendente
da nossa 1.0.2 / 37 (`af64ac8`). Por isso a consolidação usa essa atualização
real, sem rebaixar sua versão nem reaplicar as etapas sobre uma base antiga.
A diferença foi informada durante a execução.

A atualização do Claude já continha Kotlin, Compose e o painel Seu dispositivo.
Não havia conflito entre as duas linhas: a branch experimental pôde avançar
preservando o histórico e todos os 32 arquivos alterados/adicionados por ele.
A cópia local foi comparada por hashes Git à árvore remota antes do trabalho.

Foram preservados, entre outros:
- Pastas diretamente no aparelho, capas e detalhes nas linhas e no tocar sem adicionar;
- estrela que favorita a pasta e adiciona músicas com subpastas pela importação rápida;
- Pastas favoritadas e remoção de estrela sem apagar músicas da biblioteca;
- cache de miniaturas em AudioArt.kt e identidade/regras em QuickImport.kt;
- referências em lote e detalhes posteriores, mantendo IDs e edições;
- reaproveitamento da lista de decodificadores e correção explorer-active.

A branch do Claude, main e outras branches não foram modificadas. Nenhuma
reescrita de reprodução, fila, Media3, Mix, Audio Lab ou permissões foi feita.

## Trabalho da Etapa 5

Esta etapa consolida o piloto, sem iniciar uma nova migração de telas.
Além do versionCode 39, as mudanças próprias são testes e pipeline:

- HybridReturnRegressionTest: owners Android e objeto Media3 reais, em SDK 26 e 35;
  abre/fecha o painel em OLED, Clássico e Claro, preserva a instância da WebView,
  URL, bookmark/fila persistidos, instância do serviço/player e flags de volume,
  repeat/shuffle/playWhenReady.
- Teste de navegador de Configurações ampliado: o clique em Ver detalhes envia
  tema/contagem atuais e não fecha Configurações, recria o elemento de áudio,
  muda preferências ou envia comandos de transporte.
- Job Chromium dedicado ao fluxo Pastas 1.0.3 do Claude, Explorer, Configurações
  e player; Playwright 1.62.1 instalado só para testes, sem dependência de produção.
- Pipeline Android já existente preservado: debug, release unsigned, testes
  Java/Kotlin/Compose, lint e validação de isolamento das variantes e assinatura.

playWhenReady no teste é intenção de reprodução de um player sem arquivo
preparado. Não é evidência de áudio físico. O teste verifica a fronteira de
navegação e a preservação do estado; os testes anteriores de Media3 continuam
validando fontes/extratores com renderer de teste. Não se afirma teste de DAC,
Bluetooth real ou funcionamento do aparelho do usuário.

## Compatibilidade e estado final da migração

Kotlin e Compose Compiler 2.2.21, BOM 2025.10.01, Activity 1.11.0, AGP 8.13.0,
Gradle 8.13, JDK 17, bytecode JVM 8, SDK 36/min 26 e Media3 1.11.1 foram mantidos.
A ressalva da matriz KGP/AGP das etapas anteriores permanece; não se declara
suporte integral da matriz nem validação de release minificado/R8.

O projeto está **híbrido**, com **54 arquivos Java e 9 arquivos Kotlin de produção**,
mais o host debug. A maior parte da interface ainda é WebView/HTML/CSS/JavaScript.
OndaTheme e MusicDiscoveryPlan foram migrados; o painel Seu dispositivo é a
primeira superfície utilizável em Compose; AudioArt e QuickImport são adições
do Claude. Encerrar as cinco etapas do piloto não significa que todo o
aplicativo tenha sido convertido para Kotlin ou Compose.

## Resultados e limitações

Antes das alterações próprias, a base do Claude já tinha CI aprovado
(40066938251), 278 testes npm, debug/release e isolamento das variantes.
Sobre essa base, executados localmente: **278 testes npm aprovados** e
**integração JSDOM aprovada**, sem falhas. git diff --check aprovado.
A compilação Android e a rodada Chromium abaixo foram executadas no Actions.

### Resultado final

**Etapa 5 concluída no escopo de consolidação e validação automatizada.**
Código validado: `946eb9af3647aae214f5056909b7318f1ba78bc0`.
CI: https://github.com/ionatasr0/Onda-Player/actions/runs/40098328725

- **278 testes npm aprovados**, sem falhas; integração JSDOM aprovada.
- **117 testes Gradle aprovados**, zero falhas e zero ignorados, conferidos no HTML.
- O novo teste híbrido passou em **API 26 e API 35**, com os três temas.
- Os cinco testes QuickImport do Claude foram executados e aprovados.
- **Debug e release unsigned compilados**; BUILD SUCCESSFUL.
- Isolamento por Manifest/DEX aprovado: painel de informações nas duas variantes,
  laboratório experimental somente no debug.
- APK debug: assinatura v2 e zipalign verificados.
- Lint: **52 avisos/indicações em 19 categorias**, sem erros bloqueantes.
- **Quatro fluxos Chromium aprovados**: Pastas 1.0.3 (capa/estrela/importação rápida),
  Explorer (fila de 1.105 faixas), Configurações e player; os dois últimos cobrem
  **12 combinações de tema/viewport cada**, incluindo retrato, paisagem e 320 px.
- Inspeção visual das imagens Pastas, player OLED e Configurações Clássico:
  nenhum problema visual novo foi identificado nas imagens conferidas.
  A miniatura de teste de Pastas é um JPEG mínimo simulado; a imagem não comprova
  extração de capas de arquivos reais. Os testes validam a rota e o carregamento.

APK debug **1.0.3 / build 39**:
https://github.com/ionatasr0/Onda-Player/actions/runs/40098328725/artifacts/12562355659

Relatórios Gradle:
https://github.com/ionatasr0/Onda-Player/actions/runs/40098328725/artifacts/12562051683

Evidências de navegador:
https://github.com/ionatasr0/Onda-Player/actions/runs/40098328725/artifacts/12561069128

SHA-256 do APK:
`32b7c4663e49081d2ee09ab6df28d1bbbf241d4cf6ac7389381023753373488a`.

Nenhuma regressão foi detectada na validação executada. A conclusão é do piloto
híbrido e de seus testes automatizados, não da migração integral do aplicativo.
O commit final acrescenta apenas este relatório com [skip ci]; não altera o
código validado acima.
As pontes de armazenamento/transporte usadas pelo Chromium são dublês explícitos.
Os testes de estado, conteúdo e renderização Android usam Robolectric, não
instrumentação em aparelho. Não houve publicação estável nem merge em main.

## Validação manual ainda necessária

No Galaxy M34, sem limpar os dados do app:

1. Atualizar a partir de 1.0.2 / 37 (ou 1.0.3 / 38) e conferir biblioteca,
   playlists, favoritas, temas e pastas salvas.
2. Durante uma música, abrir Configurações → Seu dispositivo → Ver detalhes,
   copiar e voltar; conferir áudio, fila e posição, com OLED, Clássico e Claro.
3. Conferir Pastas no aparelho: capas, tocar sem adicionar, estrela/adicionar,
   remoção de estrela mantendo as músicas e Fixar no Início.
4. Conferir cartão SD, concessão SAF após reinício, Bluetooth, tela bloqueada,
   rotação, texto ampliado e leitor de tela.

Esses passos não foram executados remotamente. A chave de assinatura existente
foi mantida e o versionCode incrementado, mas isso não substitui um teste real
de atualização/instalação do Android. Não foi medido ganho de desempenho físico.

## Commits e arquivos próprios

1. `e242b14285cf53550190dc77782f3dc211d3863f`: base Claude 1.0.3 e build 39.
2. `946eb9af3647aae214f5056909b7318f1ba78bc0`: regressão híbrida e Chromium no CI.
3. Commit final de documentação: este relatório, sem alterações funcionais.

Arquivos: app/build.gradle, app/src/main/AndroidManifest.xml,
tests/onda0141.test.js (identificação 39),
app/src/test/java/com/interbus/ondaplayer/HybridReturnRegressionTest.java,
tests/integration/beta10-settings-browser.cjs, .github/workflows/build-apk.yml
e este relatório. As mudanças funcionais do Claude permanecem no commit base.

## Continuidade

Concluir os testes físicos antes de promover uma versão estável. A próxima
migração deve escolher uma superfície pequena, com estado e eventos explícitos,
paridade dos três temas e testes de retorno/estado salvo. Manter o backend e
o player estáveis; não converter dezenas de arquivos automaticamente.
