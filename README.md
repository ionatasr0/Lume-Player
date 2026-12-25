# Lume Player

Operação Beija-Flor 🐦: a interface do Lume refeita em Flutter, para testar fluidez e animações. O som é o do próprio Lume.

Este código é a `main` do [Lume-Player](https://github.com/ionatasr0/Lume-Player). O app anterior, em Kotlin e Compose, está guardado lá na branch `arquivo/lume-kotlin`. O histórico da reescrita, passo a passo, está no [Lume-Flutter](https://github.com/ionatasr0/Lume-Flutter).

- **Tela e estado:** Dart, em `lib/`
- **Motor, fila, notificação e foco de áudio:** C++ e Kotlin copiados do Lume (veja [docs/MOTOR.md](docs/MOTOR.md))
- **Ligação entre os dois:** `lib/player.dart` ↔ `PlayerBridge.kt`
- **Por onde começar a ler:** `lib/shell.dart` (abas, barra, player e fila), `lib/theme.dart` (cores e letras, iguais às do Lume), `lib/landscape.dart` (o que muda com o celular deitado), `lib/rest.dart` (modo de descanso: quando entra e sai), `lib/lyrics_feed.dart` (a letra dividida entre a prévia e o painel), `lib/playlist_editor.dart` e `lib/song_drawer.dart` (criar playlist e a gaveta)
- **Conferir a aparência sem celular:** `LUME_TELAS=/tmp/telas flutter test test/app_test.dart` grava uma imagem de cada tela (a pasta precisa existir)
- A pasta `android/` é criada na hora por `tool/preparar_android.sh`; o que é nosso fica em `android_overlay/`

O APK sai em **Actions → Compilar APK → LumePlayer-APK**. A chave em `signing/` é só de teste.
Para compilar em casa: `tool/preparar_android.sh && flutter build apk --release --target-platform android-arm64`
(precisa do NDK 27.0.12077973 e do CMake 3.22.1).
