# Onda Player — Operação Kotlin, Etapa 3/5

Data: 24/10/2026. Branch exclusiva: `labs/kotlin-migration`.
Base: `18797c4e008194140c82fd82e81f79942ce5187b`, Etapa 2 validada.
Identificação desta etapa: **1.0.2 / versionCode 36**. Sem release estável.

## Escopo

A autorização da Etapa 3 foi aplicada à recomendação do relatório anterior:
preparar um host Compose isolado com ciclo de vida e estado salvo; exercitar
os três temas, recriação e acessibilidade; migrar somente mais um utilitário puro.
Não houve substituição de telas oficiais nem alteração da reprodução, fila,
serviço, permissões, Explorer, Mix ou Audio Lab. MainActivity permanece em Java,
com a mesma WebView e navegação.

A branch experimental ainda apontava para o commit final da Etapa 2. A base do
Explorer permanecia em `e2de310` e main em `9b65864`. Nenhuma outra branch foi
modificada. A versão Android permanece 1.0.2; o código de instalação foi incrementado
de 35 para 36, de forma consistente no Manifest, Gradle e testes de metadados.

## Host Android + Compose

`app/src/debug/kotlin/com/interbus/ondaplayer/OndaComposeLabActivity.kt` é uma
ComponentActivity exclusiva do source set debug. O Manifest debug declara uma
entrada explícita para ferramentas de desenvolvimento, sem ícone de launcher
ou link na interface oficial. O componente é exportado apenas no APK debug
para permitir abertura por adb; aceita somente a opção de tema normalizada.
Não abre arquivos, serviços, configurações persistentes ou ações de reprodução.
O Manifest e a Activity não integram o source set release.

O host combina um TextView Android com uma ComposeView; ComponentActivity
instala os proprietários de ciclo de vida e estado salvo. Cada ComposeView
recebe ID de recurso estável e usa DisposeOnViewTreeLifecycleDestroyed. O
contador e o tema de demonstração usam rememberSaveable e não alteram as
preferências oficiais. A área rolável, os alvos de pelo menos 48 dp, papéis de
botão/radio e grupo de seleção permitem testar texto ampliado e semântica de
acessibilidade. Insets e ícones de barras de sistema pertencem apenas a essa
janela experimental.

A fábrica existente `createView(Context, String)` foi preservada, recebendo
ID estável. A nova `createHostView(Context, int)` permite conteúdo diferente e
IDs distintos em futuras integrações. A MainActivity oficial não foi convertida
para ComponentActivity nesta etapa.

Abrir em um aparelho conectado com o APK debug instalado:

```sh
adb shell am start -n com.interbus.ondaplayer/.OndaComposeLabActivity --es theme classic
```

Valores de tema: `dark`, `classic`, `light`; ausentes/inválidos usam `dark`.
Esse comando é um roteiro manual, não evidência de execução em aparelho físico.

## Segunda migração experimental

`MusicDiscoveryPlan.java` foi convertido manualmente em `MusicDiscoveryPlan.kt`.
É uma função pura sobre uma coleção de nomes; não consulta armazenamento nem
controla permissões. Preserva:

- remoção de duplicatas, null, vazio e aliases internal/external;
- external_primary primeiro somente se realmente estiver presente;
- comparação Java de strings para os demais nomes, inclusive Unicode e caixa;
- entrada intocada, resultado mutável e independente;
- ausência de volume primário inventado em dispositivos só com SD;
- NullPointerException para coleção nula recebida de Java;
- assinatura Java estática via @JvmStatic.

A visibilidade Kotlin é internal, com ampliação package-private→public no
bytecode, como na Etapa 2. Não é uma nova API pública de módulos.
O teste Java executável anterior foi transferido do npm para JUnit/Gradle,
preservando seus limites. Um oráculo Java congelado é comparado com a
implementação Kotlin em 500 coleções determinísticas, incluindo nulos,
aliases, duplicatas, nomes Unicode e strings incomuns. Também são testadas
mutabilidade do resultado e ausência de alteração da entrada.

## Dependências

Kotlin/Compose Compiler 2.2.21 e Compose BOM 2025.10.01 foram preservados,
assim como AGP 8.13.0, Gradle 8.13, JDK 17, JVM 8, SDK 36/min 26 e Media3 1.11.1.

- debugImplementation: `androidx.activity:activity:1.11.0`, necessária para o host.
- testImplementation: `androidx.compose.ui:ui-test-junit4`, alinhada ao BOM.
- Sem activity-compose, Material3, Navigation Compose, KSP, kapt ou dependências
  novas de produção além das já existentes na Etapa 2.

A ressalva da matriz KGP/AGP registrada na Etapa 2 continua válida. Nenhuma
versão foi atualizada para mascarar falhas. Compilação release/minificada e
aparelhos físicos exigem validação própria antes de distribuição estável.

Referências oficiais consultadas:
- https://developer.android.com/develop/ui/compose/migrate/interoperability-apis/compose-in-views
- https://developer.android.com/develop/ui/compose/testing
- https://developer.android.com/jetpack/androidx/releases/activity

## Testes e evidências

Local:
- npm: **275 testes aprovados**, sem falhas.
- Integração JSDOM: **aprovada**, com ponte Android simulada.
- git diff --check: **aprovado**.
- A redução de 276 para 275 testes npm é a transferência do teste nativo de
  MusicDiscoveryPlan para Gradle, com cobertura ampliada.
- A compilação local continua sem SDK/Gradle disponíveis; validação Android
  ocorre no Actions. A chave de assinatura não foi copiada para o ambiente.

Os novos testes de UI usam Compose real sob Robolectric SDK 35 e rasterização
nativa. Verificam proprietários Android, renderização/pixels dos três temas,
semântica de seleção, recriação com recursos paisagem, preservação de estado,
texto ampliado com rolagem e descarte da composição ao destruir a Activity.
As imagens diagnósticas são gravadas em `app/build/reports/compose-lab` e
incluídas no artefato de relatórios do pipeline. Isso não equivale a execução
instrumentada nem a teste de TalkBack em aparelho físico.

A primeira execução (40060692207) compilou o APK e passou 99 de 100 testes
Android. O teste restante falhou em `captureToImage`: timeout de 2 s no callback
de janela/PixelCopy sob Robolectric. O commit `6b60ba0` substitui exclusivamente
a captura por desenho da ComposeView anexada e medida em Canvas Android nativo.
As verificações de pixel, temas e semântica foram mantidas. Os demais testes de
estado/restauração e descarte já haviam passado nessa execução.

### Resultado final

**Etapa 3 aprovada no escopo automatizado**, commit
`6b60ba0e7e9ffae3a6fd1daa529e7f540808a398`.
CI: https://github.com/ionatasr0/Onda-Player/actions/runs/40061132513

- **275 testes npm**, zero falhas; integração JSDOM aprovada.
- **100 testes Gradle**, zero falhas e zero ignorados, conferidos no relatório.
- Os **4 testes de Compose** passaram: cores/temas/semântica/proprietários,
  recriação e estado salvo, fonte ampliada/rolagem e descarte.
- `assembleDebug`, testes Kotlin/Java e `lintDebug`: aprovados;
  **BUILD SUCCESSFUL**.
- Lint: **51 avisos/indicações em 18 categorias**, sem erros bloqueantes.
  Não se adicionou dependência KTX apenas para satisfazer sugestão do lint.
- As três PNGs foram abertas e inspecionadas: OLED, Clássico e Claro com
  texto legível e sem cortes no cartão ou nos controles exibidos. São capturas
  da ComposeView usando Canvas nativo no Robolectric, não de aparelho físico.
- Assinatura APK v2 e zipalign: verificados pelo build existente.

APK debug 1.0.2 / build 36:
https://github.com/ionatasr0/Onda-Player/actions/runs/40061132513/artifacts/12547292445

Relatórios e imagens de diagnóstico:
https://github.com/ionatasr0/Onda-Player/actions/runs/40061132513/artifacts/12546883755

SHA-256 do APK:
`ca6497c251b16cf9dfa6ca9394f1bf9b48ef2f8d0e42a78b5f83120430028a48`.

Não foram executados testes instrumentados, rotação física, TalkBack real,
processo encerrado pelo Android ou reprodução em aparelho. A recriação e
mudança de recursos paisagem são simulações automatizadas; não equivalem a
esses testes físicos. O build release/minificado não foi executado nesta etapa.
Nenhuma regressão foi detectada pelos testes disponíveis.

O commit final de documentação usa `[skip ci]`; não muda o código validado acima.

## Commits

1. `fe056dd367317867d9a3b2669afd7728f030b91f`: MusicDiscoveryPlan em Kotlin e testes.
2. `72822737400606766504ebe09fb609fb6c09f5ad`: host debug, IDs estáveis,
   testes de Compose e identificação build 36.
3. `6b60ba0e7e9ffae3a6fd1daa529e7f540808a398`: captura nativa por Canvas nos testes,
   preservando as verificações visuais.
4. Commit final de documentação: este relatório, sem mudanças de código.

## Arquivos alterados

- `app/build.gradle`: dependências debug/teste e versionCode 36.
- `app/src/main/AndroidManifest.xml`: somente versionCode 36.
- `app/src/main/kotlin/com/interbus/ondaplayer/OndaComposeExperiment.kt` e
  `app/src/main/res/values/compose_ids.xml`: contrato de host e IDs estáveis.
- `app/src/debug/AndroidManifest.xml`,
  `app/src/debug/kotlin/com/interbus/ondaplayer/OndaComposeLabActivity.kt`,
  `app/src/debug/res/values/compose_lab.xml`: host e recursos exclusivos debug.
- `app/src/main/java/com/interbus/ondaplayer/MusicDiscoveryPlan.java`: removido;
  substituído por `app/src/main/kotlin/com/interbus/ondaplayer/MusicDiscoveryPlan.kt`.
- `tests/java/MusicDiscoveryPlanTest.java`: movido para
  `app/src/test/java/com/interbus/ondaplayer/MusicDiscoveryPlanTest.java` e ampliado.
- `app/src/test/kotlin/com/interbus/ondaplayer/MusicDiscoveryPlanEquivalenceTest.kt`
  e `app/src/test/kotlin/com/interbus/ondaplayer/OndaComposeLabTest.kt`: novos testes.
- `tests/music-discovery-native.test.js`: apenas a cobertura nativa transferida
  para Gradle; demais verificações mantidas.
- `tests/onda0141.test.js`: expectativa do versionCode 36.
- `docs/ONDA-KOTLIN-STAGE3.md`: este relatório.

## Próxima etapa

Usar os resultados deste host para planejar a primeira superfície real em
Compose, pequena e reversível. Escolher uma área de configurações ou informação,
mapear explicitamente estado, eventos e integração com WebView e manter o player
em sua arquitetura atual. Não migrar permissões ou reprodução com a interface.
A Etapa 4 depende de nova autorização e não foi iniciada.
