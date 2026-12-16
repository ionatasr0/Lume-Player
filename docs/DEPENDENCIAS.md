# Dependências e créditos

O Onda Player utiliza projetos de terceiros. Cada componente conserva sua própria licença; a licença do código do Onda é uma decisão separada do mantenedor.

| Componente | Uso no projeto | Referência |
| --- | --- | --- |
| AndroidX, Jetpack Compose e Media3 | Interface, integração com Android e reprodução. | [AndroidX](https://developer.android.com/jetpack/androidx) |
| Kotlin e corrotinas | Código do aplicativo e tarefas assíncronas. | [Kotlin](https://kotlinlang.org/) |
| FFmpeg | Parte da decodificação nativa de áudio. | [Aviso incluído](../app/src/main/assets/FFMPEG_LICENSE.txt) |
| AutoEq | Base utilizada nos perfis de fones. | [Aviso incluído](../app/src/main/assets/AUTOEQ_LICENSE.txt) |
| JAudioTagger | Edição de etiquetas e capas. | [Projeto](https://bitbucket.org/ijabz/jaudiotagger) |
| Google Fonts | Bricolage Grotesque, Sora, Shrikhand e Space Mono. | [Fontes](https://github.com/google/fonts) |
| LRCLIB e Better Lyrics | Fontes opcionais de letras. | [Uso de rede](PRIVACIDADE.md) |

Os avisos das fontes baixadas pelo workflow são colocados em `app/src/main/assets/licencas` durante a compilação. Antes da distribuição, conferir os avisos dentro do APK e as obrigações das versões e configurações efetivamente utilizadas.

Esta relação apresenta os componentes principais e não substitui os textos completos das licenças nem uma conferência das dependências transitivas.
