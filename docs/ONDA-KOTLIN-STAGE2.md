# Onda Player — Operação Kotlin, Etapa 2/5

Data: 24/10/2026. Branch exclusiva: `labs/kotlin-migration`.

## Base e auditoria complementar

Base remota: `e2de310a75b9ca5d2031aeece55af8c7c22baaca`, versão Android 1.0.1,
versionCode 34. A branch experimental e `feat/onda-explorer-2-stage2` estavam
idênticas antes das alterações. A inspeção das versões de `app/build.gradle`
nas 40 branches encontrou 1.0.1 apenas nessas duas; as demais ainda eram
anteriores. `main` permaneceu em `9b65864ed63f568cdf1febe790fa7ab963c329af`,
0.14.2.3, versionCode 24. Nenhuma dessas outras branches foi modificada.

A base possui 56 arquivos Java de produção, MainActivity derivada de
`android.app.Activity`, interface principal em WebView com HTML/CSS/JavaScript,
dois layouts XML de widgets e nenhum Fragment. Não é um projeto de telas XML
pronto para conversão direta para Compose. Os estilos Android cuidam da janela;
os três temas oficiais são definidos em `design-tokens.css`.

Gradle 8.13, AGP 8.13.0, JDK 17, compile/target SDK 36, min SDK 26,
build-tools 36.0.0 e Media3 1.11.1 foram preservados. O bytecode Java já era 8;
o Kotlin também usa JVM 1.8, sem exigir Java 17 no dispositivo.

O pipeline existente executa npm, integração JSDOM e `build.py`. Este último
executa `assembleDebug`, `testDebugUnitTest` e `lintDebug`, verifica a assinatura
e o alinhamento do APK. O pipeline e a chave de assinatura não foram alterados.

## Versões e compatibilidade

- Kotlin Android / compilador: **2.2.21**.
- Compose Compiler Gradle plugin: **2.2.21**, alinhado ao Kotlin.
- Compose BOM estável: **2025.10.01**; UI, Runtime e Foundation sem versões avulsas.
- Sem Material3, Navigation Compose, activity-compose, KSP, kapt ou atualização do Media3.

A seleção é deliberadamente conservadora para manter AGP 8.13.0. A documentação
Android informa que o suporte R8 a Kotlin 2.3 foi adicionado no AGP 8.13.2.
A tabela do KGP 2.2.21 cobre Gradle até 8.14, mas seu intervalo de AGP plenamente
testado termina em 8.11.1. Assim, a combinação com 8.13.0 precisa da evidência
real de CI abaixo; não se afirma suporte integral pela matriz. Uma futura
atualização conjunta AGP 8.13.2 + Kotlin 2.3 pode ser avaliada separadamente.
O build release/minificado também precisa de validação própria antes de distribuição.

Fontes primárias consultadas:
- https://kotlinlang.org/docs/gradle-configure-project.html
- https://developer.android.com/build/releases/agp-8-13-0-release-notes
- https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler
- https://developer.android.com/develop/ui/compose/bom/bom-mapping

## Primeira migração

`app/src/main/java/com/interbus/ondaplayer/OndaTheme.java` foi substituída por
`app/src/main/kotlin/com/interbus/ondaplayer/OndaTheme.kt`.

Justificativa: classe pura, pequena, sem Media3, permissões, I/O ou estado mutável.
Mantém exatamente os fundos OLED #000000, Clássico #101B16 e Claro #FFFFFF.
`null`, tema ausente, desconhecido, espaços e variações de caixa continuam
caindo em `dark`. Não se mudou nenhum token nem a aparência oficial.

`@JvmStatic` preserva `OndaTheme.clean(String)` e `OndaTheme.background(String)`
nas chamadas Java existentes; parâmetros são explicitamente anuláveis.
A classe é `internal` em Kotlin. O bytecode passa a expor a classe e métodos
como públicos (Kotlin não possui visibilidade package-private), ampliando a
visibilidade JVM sem remover assinaturas usadas pelo aplicativo. Não são API pública
suportada para outros módulos. A classe permanece final e não instanciável.

O teste Java nativo anteriormente invocado por javac a partir do npm foi movido
para Gradle, que compila fontes mistas. Sua comparação com o CSS de produção
foi preservada. Os testes verificam chamadas Java→Kotlin, Kotlin→Java,
valores nulos, temas oficiais, entradas inválidas e 1.000 strings aleatórias
contra um oráculo Java congelado da versão original. A redução de 277 para
276 testes npm corresponde à mudança de local dessa cobertura, não à exclusão
do teste funcional.

## Experimento Compose

`OndaComposeExperiment.kt` contém um cartão sem estado ou ações, usando
BasicText/Foundation e as cores oficiais. A fábrica Java-callable
`createView(Context, String)` devolve ComposeView com
`DisposeOnViewTreeLifecycleDestroyed`. Nada a instancia na navegação existente.

Integração futura requer um host com ViewTreeLifecycleOwner e
ViewTreeSavedStateRegistryOwner. A MainActivity atual é Activity de plataforma
e ainda não fornece esse contrato. Não anexar a ComposeView diretamente nela:
na Etapa 3, preparar ComponentActivity ou um host específico, com ciclo de vida
e estado salvo, sem trocar reprodução, WebView ou navegação inteira.

## Validação

CI de implementação: **aprovado**, commit `20ae6bbf1f15251fa0060839c76bdbd41cac0d49`.
Execução: https://github.com/ionatasr0/Onda-Player/actions/runs/40058067113

- Gradle: **BUILD SUCCESSFUL**, compilação Kotlin e Java reais.
- `assembleDebug`, `testDebugUnitTest` e `lintDebug`: **aprovados**.
- Relatórios Gradle conferidos: **92 testes, zero falhas, zero ignorados**.
  Incluem os dois testes Java da classe migrada e o teste Kotlin com 1.000 entradas.
- npm no CI: **276 aprovados**; integração JSDOM também aprovada.
- Lint: **zero erros bloqueantes, 49 avisos em 17 categorias**. Existe aviso
  novo de BOM Compose mais recente; versões não foram atualizadas automaticamente.
- Assinatura APK v2 e zipalign: **verificados**.
- APK de validação da implementação ainda identificado como 1.0.1; somente
  após esse sucesso foram atualizados versão Android, nome do APK no build.py
  e androidVersion no package.json para 1.0.2, versionCode 35. Esse código não
  estava em uso nas branches auditadas. Nenhuma release estável foi publicada.

A primeira rodada de versionamento (`11f97cf`, execução 40058454149) falhou em
**dois testes npm de metadados** porque Manifest e fallback da bridge ainda
estavam em 1.0.1/34. O commit `06b4b60` sincronizou essas identificações e as
expectativas da versão. Uma nova rodada npm local passou os 276 testes; o teste
que compara Manifest, Gradle e bridge foi mantido, sem afrouxar a verificação.

Não confundir compilação com execução visual ou reprodução física no aparelho.

Validação final da versão **1.0.2 / 35**: **aprovada**, commit
`06b4b60fe1cbbf05a54474bbf502fb1e21d59446`.
Execução: https://github.com/ionatasr0/Onda-Player/actions/runs/40058632059

- **276 testes npm e integração JSDOM aprovados**.
- **92 testes Gradle, zero falhas e zero ignorados**, conferidos no relatório final.
- Compilação Kotlin/Java e Compose: **aprovada**; `BUILD SUCCESSFUL`.
- Lint: **49 avisos, sem erros bloqueantes**.
- Assinatura v2 e zipalign: **verificados**.
- APK: `Onda-Player-1.0.2.apk`, disponível como artefato experimental do Actions:
  https://github.com/ionatasr0/Onda-Player/actions/runs/40058632059/artifacts/12547005445
- SHA-256 do APK: `e4f9b1e2ad24de25f075d51c17ee2489796096efba41bb45ffbe7d18705a0d85`.

**Etapa 2 concluída no escopo de implementação e validação automatizada.**
Nenhuma regressão foi detectada nos testes executados. A renderização do
cartão Compose, testes instrumentados e o teste físico continuam pendentes;
não se afirma que tenham sido executados. O último commit apenas registra este
relatório com CI omitido (`[skip ci]`); o código entregue é exatamente o validado
no commit acima.

Validação local:
- `npm test`: **276 aprovados, zero falhas**.
- `npm run test:integration`: **aprovado**, com ponte Android simulada.
- `git diff --check`: **aprovado**.
- Gradle local: **bloqueado antes da configuração**, download de Gradle 8.13
  falhou com `Network is unreachable`; não havia SDK/toolchain em cache.
- Playwright de temas e Explorer: **não executaram o navegador**, Chromium
  headless não instalado. Nenhuma aprovação visual local é afirmada.
- Instrumentação Android e aparelho físico: **não executados**.

A revisão automática bloqueou a tentativa de baixar a chave de assinatura por
conter credenciais. Ela foi preservada remotamente sem cópia local. O CI usa o
fluxo de assinatura já existente; não foi criado nem substituído um certificado.

## Arquivos e commits

1. `f9d4211e40fee24e074917e79f1d240c1da3824c`: Kotlin, Compose build infrastructure,
   migração OndaTheme, testes e ajuste do npm.
2. `20ae6bbf1f15251fa0060839c76bdbd41cac0d49`: componente Compose isolado.
3. `11f97cfbccbd836e2391d1aa16a5304764a13058`: identificação 1.0.2 / 35,
   após aprovação do primeiro CI.
4. `06b4b60fe1cbbf05a54474bbf502fb1e21d59446`: sincronização do Manifest,
   fallback da bridge e expectativas dos testes de versão.
5. Commit de documentação: este relatório, sem novas mudanças de código.

Arquivos alterados: `build.gradle`, `app/build.gradle`, `.gitignore`,
remoção do `OndaTheme.java`, novos `OndaTheme.kt`, `OndaComposeExperiment.kt`,
`OndaThemeInteropTest.java`, `OndaThemeTest.kt`, ajuste de
`tests/beta10-tokens.test.js`, `build.py`, `package.json`,
`app/src/main/AndroidManifest.xml`, a string de versão em `MainActivity.java`,
`tests/onda0141.test.js` e este relatório.

## Recomendação para a Etapa 3

Preparar um host experimental de Compose com ciclo de vida e estado salvo,
exercitar o cartão nos três temas, em rotação, restauração e acessibilidade.
Migrar apenas mais um utilitário puro após testes; não começar pelo player,
bridge, permissões, Explorer, Mix ou Audio Lab. Planejar a coexistência
WebView/Compose antes de escolher a primeira tela real. A Etapa 3 depende de
nova autorização; não foi iniciada.
