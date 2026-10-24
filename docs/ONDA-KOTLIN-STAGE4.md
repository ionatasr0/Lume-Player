# Onda Player — Operação Kotlin, Etapa 4/5

Data: 24/10/2026. Branch exclusiva: `labs/kotlin-migration`.
Base confirmada: `c0628bbd7a75114bebda73e32846609a10bbc571`, final da Etapa 3.
Versão Android: **1.0.2 / versionCode 37**. Nenhuma publicação estável.

## Primeira superfície real em Compose

A área escolhida foi a informação do dispositivo, por ser pequena, somente de
leitura e separada da reprodução. No APK Android atualizado, o caminho é:
**Configurações → Seu dispositivo → Ver detalhes**.

O novo painel contém aparelho, versão Android/API, versão/build do Onda,
quantidade de músicas e saída de áudio, além de Copiar e Voltar. Os três temas
usam as cores oficiais; o painel respeita barras de sistema, área segura,
rolagem e texto ampliado. Não há informação técnica da migração na interface.

Esta é uma introdução opcional e reversível da superfície nativa. Os dados e o
botão de copiar existentes na WebView foram preservados. Navegador e APK antigo
continuam no fluxo anterior; só uma bridge que oferece openDeviceInfo habilita
o novo botão. Uma falha mantém o fallback visível e apresenta retorno ao usuário.
Não se afirma que Configurações ou a interface inteira tenham sido migradas.

## Contrato de integração

1. JavaScript lê o tema atual do documento e a quantidade atual de músicas no
   clique; normaliza o tema e limita a contagem a um inteiro não negativo.
2. A bridge Java utiliza o deviceInfo nativo já existente para o snapshot do
   aparelho, pacote e saída de áudio. O navegador não fornece esses dados.
3. DeviceInfoNavigator prepara um Intent explícito e agenda a abertura na
   thread principal; recusa uma Activity já finalizada/destruída e trata falhas
   de abertura. true significa pedido agendado, não conclusão do ciclo de vida.
4. OndaDeviceInfoActivity é ComponentActivity privada, exported=false e singleTop.
   Instala proprietários Android e ComposeView com ID estável e descarte ligado
   ao ciclo de vida. Os extras do Intent mantêm o snapshot na recriação.
5. DeviceInfoState mapeia os campos para linhas e relatório imutáveis. A tela
   recebe estado e callbacks, sem acessar Media3, biblioteca ou preferências.
6. Copiar grava o relatório no clipboard mediante ação do usuário; Voltar fecha
   somente o painel nativo. Não há upload, serviço ou nova permissão.

O snapshot corresponde ao momento da abertura; não é um monitor de dispositivos
de áudio nem consulta continuamente a biblioteca. A tela nativa não altera o
tema salvo do Onda. MainActivity permanece Java/Activity de plataforma, com a
mesma WebView. Sua única alteração funcional é a nova entrada da bridge.

Um fixture comum é consumido pelos testes JavaScript e Kotlin para verificar
mesmos valores, placeholders e relatório: campos ausentes/nulos, identificação
Samsung/Google, espaços, contagens negativas e metadados de versão. O modelo
não inventa dados ausentes e usa Indisponível quando não há valor no snapshot.

## Arquitetura e dependências

Novos arquivos Kotlin de produção:
- DeviceInfoState.kt: modelo de apresentação e relatório.
- DeviceInfoNavigator.kt: fronteira Java/Android e agendamento da navegação.
- OndaDeviceInfoActivity.kt: ciclo de vida, insets e ações Android.
- DeviceInfoScreen.kt: componentes sem estado e paleta dos três temas.

AndroidX Activity 1.11.0 passou de debugImplementation para implementation,
porque o painel agora pertence ao aplicativo e não apenas ao laboratório de
validação visual. Não foi adicionado activity-compose, Material3, Navigation,
ViewModel, KSP ou kapt. ComposeView continua sendo a API de interoperabilidade.

Kotlin/Compose Compiler 2.2.21, BOM 2025.10.01, AGP 8.13.0, Gradle 8.13, JDK 17,
bytecode JVM 8, compile/target SDK 36, min 26 e Media3 1.11.1 foram preservados.
A ressalva da matriz KGP/AGP registrada na Etapa 2 continua válida.

O cache do shell web ganhou uma revisão para distribuir settings-beta.js/css
atualizados, sem descartar biblioteca ou preferências. O cache de dependências
do Actions ganhou chave Kotlin/Compose/Activity e fallback para a chave antiga,
permitindo guardar as dependências que antes não eram salvas por cache-hit.

## Validação planejada e executada

Local:
- **278 testes npm aprovados**, sem falhas.
- **Integração JSDOM aprovada**, com ponte Android simulada.
- git diff --check aprovado; sintaxe do build.py conferida pelo Python.
- SDK/Gradle locais continuam indisponíveis; validação Android ocorre no Actions.
- Chave de assinatura não foi copiada para este ambiente.

Novos testes Android:
- contrato comum de linhas/relatório, JSON inválido e paleta contra CSS oficial;
- chamada à bridge Java real a partir de worker, com Intent explícito e snapshot;
- normalização de entradas e rejeição de Activity destruída;
- renderização dos três temas, cópia para clipboard, retorno, recriação/paisagem
  e ação de copiar alcançável com texto ampliado em largura de 320 dp.

O pipeline agora compila **debug e release**. O release é unsigned e não é
publicado. A verificação de Manifest e DEX exige a superfície real nas duas
variantes e o laboratório da Etapa 3 somente no debug. Assinatura e zipalign
continuam sendo verificados no APK debug entregue.

Os testes de Compose usam Robolectric SDK 35, Canvas Android nativo e imagens
em app/build/reports/device-info, incluídas no artefato de relatórios. São testes
simulados; não equivalem a instrumentação, TalkBack, rotação física ou reprodução
em um aparelho real. O release padrão não usa minificação; R8 minificado ainda
exige validação separada.

A primeira rodada (40063412367) compilou debug e release e aprovou 105 dos
110 testes Android. Os cinco testes da nova Activity falharam com a mesma
NullPointerException: consulta ao controlador das barras antes da criação do
DecorView. O commit `61c2dc5` move setContentView antes dessa configuração.
Nenhum teste foi removido ou afrouxado. O APK dessa rodada não foi publicado
pelo pipeline, pois a validação falhou.

### Resultado final

**Etapa 4 aprovada no escopo automatizado**, código validado no commit
`61c2dc53f7ac4ed01d78d4fed63c8bcae6fbe800`.
CI: https://github.com/ionatasr0/Onda-Player/actions/runs/40063934579

- **278 testes npm e integração JSDOM aprovados**.
- **110 testes Gradle, zero falhas e zero ignorados**, conferidos nos relatórios.
- Os **5 testes da nova Activity** e os **2 testes da bridge** passaram.
- Compilação Kotlin/Java de debug e release: **BUILD SUCCESSFUL**.
- Verificação por Manifest/DEX: painel de informações presente nas duas
  variantes; laboratório Compose da Etapa 3 ausente do release.
- Lint: **51 avisos/indicações em 18 categorias**, sem erros bloqueantes.
- Assinatura APK v2 e zipalign: verificados.
- Três capturas abertas e inspecionadas: texto e valores legíveis, cartão e
  controles sem cortes, cores OLED/Clássico/Claro preservadas. As imagens usam
  dados de teste Samsung e Canvas no Robolectric, não captura física de celular.

APK debug 1.0.2 / build 37:
https://github.com/ionatasr0/Onda-Player/actions/runs/40063934579/artifacts/12549130236

Relatórios e imagens:
https://github.com/ionatasr0/Onda-Player/actions/runs/40063934579/artifacts/12548388768

SHA-256 do APK:
`8f1025d133cb22a4b7b872a12d752eff09793467a2c69e395deebbb6851acffe`.

Nenhuma regressão foi detectada pelos testes executados. Reprodução e retorno
no Galaxy M34, instrumentação, TalkBack e rotação físicos ainda dependem de
validação no aparelho. O release unsigned foi apenas compilado e inspecionado;
não houve publicação de release estável. O commit final de documentação usa
`[skip ci]` e não altera o código aprovado acima.

## Commits

1. `f581668abc360e0a86ad8b2bf0cb58dd92d84959`: estado/painel nativo, testes e build 37.
2. `8a0ec455487719f4cb3e0ced3121814d24343e58`: integração com Configurações,
   fallback, bridge e testes de contrato.
3. `97f83f2dae5350541a595f0202d02f420c8fde99`: validação das variantes e cache Kotlin.
4. `61c2dc53f7ac4ed01d78d4fed63c8bcae6fbe800`: ordem correta da criação da janela
   antes de configurar barras de sistema.
5. Commit final de documentação: este relatório, sem mudança de código.

## Arquivos alterados

- `.github/workflows/build-apk.yml`
- `app/build.gradle`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/assets/www/settings-beta.css`
- `app/src/main/assets/www/settings-beta.js`
- `app/src/main/assets/www/sw.js`
- `app/src/main/java/com/interbus/ondaplayer/MainActivity.java`
- `app/src/main/kotlin/com/interbus/ondaplayer/DeviceInfoNavigator.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/DeviceInfoScreen.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/DeviceInfoState.kt`
- `app/src/main/kotlin/com/interbus/ondaplayer/OndaDeviceInfoActivity.kt`
- `app/src/main/res/values/device_info.xml`
- `app/src/test/java/com/interbus/ondaplayer/DeviceInfoBridgeTest.java`
- `app/src/test/kotlin/com/interbus/ondaplayer/DeviceInfoStateTest.kt`
- `app/src/test/kotlin/com/interbus/ondaplayer/OndaDeviceInfoScreenTest.kt`
- `build.py`
- `tests/fixtures/device-info-parity.json`
- `tests/onda0141.test.js`
- `tests/settings-beta.test.js`
- `docs/ONDA-KOTLIN-STAGE4.md`: relatório final.

## Próxima etapa

Consolidar a arquitetura híbrida: conferir o painel no Galaxy M34, validar
retorno às Configurações durante reprodução e os três temas, repetir os testes
de atualização a partir do build anterior e documentar os contratos usados
pela próxima superfície. Corrigir apenas regressões comprovadas. Não converter
player, fila, Explorer, Mix, Audio Lab ou permissões em massa. A conclusão da
operação piloto não equivale à migração de todo o aplicativo.
A Etapa 5 depende de nova autorização e não foi iniciada.

Referências oficiais:
- https://developer.android.com/develop/ui/compose/migrate/interoperability-apis/compose-in-views
- https://developer.android.com/develop/ui/views/layout/webapps/webview
- https://developer.android.com/guide/components/processes-and-threads
