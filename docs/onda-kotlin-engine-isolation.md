# Onda Kotlin — isolamento do motor (etapa 1)

A branch `rewrite/onda-kotlin` mantém o motor original intacto nesta etapa.

## Fronteira criada
- `onda-audio-api` é um módulo Kotlin/Android separado, sem dependências de WebView, Compose, Media3 ou JNI.
- A interface `OndaAudioEngine` define transporte, fila inicial e estado observável.
- O aplicativo agora declara dependência da API, mas **ainda não possui adaptador de produção**.

## Dependências ainda a isolar antes da limpeza
- `OndaAudioController.kt`: `AudioLabBackend`, `DspConfig`, `OndaSettings`, `PlaybackService`, `OndaLoudness`.
- `OndaRendererFactory.kt` (labs): `OndaSettings`, `AudioLabBackend`, `OndaLoudness`.
- `OndaFlacDsp.kt`: `AudioLabBackend`, `OndaLoudness`.
- `PlaybackService.kt`: estado legado em JSON, preferências, efeitos, filas e integração com UI antiga.
- JNI/libFLAC em `onda-flac-native` deve permanecer preservado.

## Critérios para autorizar descarte
1. Adaptador implementa `OndaAudioEngine` sem referências à interface antiga.
2. App mínimo Kotlin consegue inicializar MediaSession, reproduzir FLAC e controlar play/pause/seek/fila.
3. Testes de PCM 16/24 bits, gapless, cancelamento e troca de faixa passam.
4. Gradle compila flavors standard/labs e testes automatizados.
5. Só então remover Java, HTML, JS, WebView, telas e assets antigos e verificar a árvore final.

**Não afirmar isolamento completo ou APK validado antes dos testes.**
