# Desenvolvimento e contribuições

Relatos de bugs e sugestões podem ser enviados pelas [Issues](https://github.com/ionatasr0/Onda-Player/issues). Para uma alteração maior, descreva primeiro o comportamento esperado e o problema que pretende resolver.

## Código e estrutura

- Kotlin e Jetpack Compose na interface.
- Media3/ExoPlayer e Motor Onda na reprodução.
- Componentes nativos em C/JNI para parte da decodificação.

As pastas principais ficam em `app/src/main/kotlin/com/interbus/ondaplayer/`: `data`, `engine`, `lyrics`, `playback`, `ui` e `widget`.

## Ambiente de compilação

A configuração atual usa JDK 17, Android SDK 36 e Gradle Wrapper. Os componentes nativos precisam do Android NDK em um ambiente Linux compatível.

O fluxo de referência está em [.github/workflows/build-apk.yml](.github/workflows/build-apk.yml). Antes de compilar localmente:

1. Prepare o SDK e configure `ANDROID_HOME` ou o `local.properties` local.
2. Disponibilize as fontes Bricolage Grotesque, Sora, Shrikhand e Space Mono em `app/src/main/res/font`, com os nomes utilizados no workflow. Inter já consta no projeto.
3. Execute `tools/build-ffmpeg-wma.sh` com `ANDROID_NDK_HOME` apontando para o NDK, conforme o workflow.
4. Compile e rode as verificações:

```sh
./gradlew --no-daemon :app:assembleDebug
./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug
```

O script nativo baixa o FFmpeg e prepara os componentes ARM64. A compilação local pode precisar de rede na preparação das dependências e das fontes.

## Antes de enviar uma alteração

Descreva o problema, o comportamento após a mudança e as verificações realizadas. Em mudanças de reprodução, informe também os formatos, as saídas de áudio e o aparelho utilizados nos testes reais.

Preserve os avisos das dependências. A licença do código próprio ainda precisa ser definida pelo mantenedor; esta documentação não concede uma licença adicional.

## Builds e lançamentos

O workflow atual produz artefatos temporários e rascunhos de release. Eles servem para desenvolvimento. Publicar uma versão recomendada exige selecionar e validar o APK correspondente, preparar as notas e resolver as pendências de [lançamento](docs/LANCAMENTO.md).
