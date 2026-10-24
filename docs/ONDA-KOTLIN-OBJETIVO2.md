# Operação Kotlin — Objetivo 2: modelos, utilitários, preferências e temas

Branch: `labs/kotlin-objetivo2`. Base: `labs/flac-nativo` (PR #28), porque as preferências e o diagnóstico novos dependem dela. PR para `labs/kotlin-migration`.

## O que foi migrado

### 1. Regras puras (Java → Kotlin)

São nove classes sem Android, chamadas pelo código Java do app:

| Classe | O que decide |
| --- | --- |
| `EqualizerCurve` | Bandas e curva do equalizador de 10 bandas |
| `FadePolicy` | Fade de saída |
| `ListenPolicy` | Tempo ouvido e reprodução válida (Sua Onda) |
| `WidgetPlaybackPolicy` | Ações e progresso dos widgets |
| `VaultPolicy` | Nomes, espaço e cópias do Cofre |
| `PlayerModesPolicy` | Aleatório e temporizador |
| `LibraryScanPolicy` | Busca incremental da biblioteca |
| `LegacyCopyPolicy` | Quando aposentar cópias antigas |
| `ShareImagePolicy` | Limites do compartilhamento de imagens |

Como foi feito, no padrão das Etapas 2 e 3:

- Cada classe virou um `object` Kotlin com `@JvmStatic` e `const`/`@JvmField`, então as chamadas Java não mudaram.
- `ShareImagePolicy` continua pública, porque o `OndaShareFileProvider` usa. `resolve` declara `@Throws(IOException::class)` para o Java seguir tratando a exceção.
- A versão Java original de cada uma ficou **congelada nos testes** como `*Original`, para servir de oráculo.
- Os testes que o npm compilava com javac (`tests/java/*Test.java`) foram para o Gradle, com `@org.junit.Test`. No npm ficou uma verificação de que a migração está completa (`tests/kotlin-migrated.js`).
- `PolicyEquivalenceTest.kt` compara Kotlin com Java em milhares de entradas aleatórias e de borda: NaN, infinitos, `Long.MIN_VALUE`/`MAX_VALUE`, nulos, maiúsculas, caminhos fora da pasta e links simbólicos. Os `float` são comparados bit a bit.
- `tests/run-native-library.py` passa a usar o oráculo Java do `LibraryScanPolicy`.

### 2. Modelos de dados e formatação

- **`TrackInfo`** (data class): dados de uma música como a WebView manda ao nativo — título, artista, álbum, duração, arquivo, formato, taxa, bits, canais e vídeo.
  - Mantém a regra antiga do `optString(nome, padrão)`: o padrão só entra quando o org.json decide que o valor falta.
  - Usado nos metadados da sessão Media3 (notificação, Bluetooth e tela bloqueada), nos widgets e na duração do `PlaybackService`.
- **`AudioText`**: formatação em pt-BR igual à da interface web: "44,1 kHz", relógio "4:05" e "1:02:05", "FLAC · 24 bits · 96 kHz · 2 canais".

### 3. Preferências e temas

- **`AudioPreferences` e `AudioSettings`** (data class): normalização, velocidade, Forçar volume, fade e saída em alta resolução.
  - Mesmo arquivo (`onda_audio`), chaves, padrões e limites de antes, então quem atualiza o app mantém os ajustes.
  - Os métodos estáticos do `PlaybackService` só delegam.
  - **Correção:** o ajuste "Saída em alta resolução" era perdido quando mudado antes de o serviço de reprodução existir. Agora o `MainActivity` também o grava.
- **`OndaPalette`** (data class): as cores oficiais dos temas Escuro, Clássico e Branco, copiadas do `design-tokens.css`.
  - Cobre fundo, superfícies, borda, três níveis de texto, marca, ação, perigo, sucesso, aviso e o modo das barras do sistema.
  - `OndaPaletteTest` confere cada valor contra o CSS.
  - `OndaTheme.background` e o painel "Seu dispositivo" passam a usar a paleta. Os valores são os mesmos, então o visual não muda.

### 4. Compose em tela isolada

**"Diagnóstico da reprodução"** (da Operação FLAC nativo) em tela nativa, seguindo o padrão do painel "Seu dispositivo":

- **Arquivos:**
  - `OndaPlaybackDiagnosticsActivity`: ComponentActivity privada (`exported=false`), com bordas do sistema respeitadas e barras claras só no Branco;
  - `PlaybackDiagnosticsScreen`: composable sem estado próprio, com as cores da `OndaPalette`;
  - `PlaybackDiagnosticsState`: as linhas.
- **Como abre:** pelo botão **Tela cheia**, em Configurações › Seu som › Diagnóstico da reprodução. O botão só aparece com o APK novo; no navegador e em APKs antigos, o diagnóstico continua na própria página.
- **O que faz:** atualiza sozinha a cada 2 s enquanto está aberta, e tem "Atualizar agora", "Copiar diagnóstico" e "Voltar".
- **Paridade com a web:** as linhas são as mesmas da versão web. O fixture `tests/fixtures/playback-diagnostics-parity.json`, gerado do `audio-fidelity.js`, é conferido pelo teste JS e pelo `PlaybackDiagnosticsStateTest` (Kotlin).

## O que não mudou

- A WebView, a interface aprovada e os três temas continuam como estavam.
- `MainActivity`, `PlaybackService`, Media3, fila, biblioteca, Explorer, Audio Lab e widgets seguem em Java. Só trocaram as chamadas para as classes Kotlin.
- Continuam em Java, por ora:
  - `ListeningStats` (SQLite);
  - `AudioFileProbe` (o teste FLAC na JVM compila esse arquivo com javac);
  - `MusicScanPolicy` (testado pelo npm com javac);
  - `HiResPolicy` (usado pelo teste FLAC na JVM).

## Verificação

- **GitHub Actions** (Gradle: compilação Kotlin e Java, testes JUnit e Robolectric, lint e APK assinado):
  - parte 1 (regras puras): execução 40107192036, **sucesso**;
  - código completo: execução 40107956069, **sucesso**.
- **`npm test`:** 255 aprovados. As 9 falhas são as mesmas da base: dependem do jsdom, que não existe neste ambiente.
- **Testes de navegador:** `flac-diagnostics-browser` (inclui o botão Tela cheia) e `beta10-settings-browser`.
- **`tests/flac-native/run.sh`:** continua passando.
- **Não verificado no aparelho:** a tela Compose nova, os widgets e a notificação com o `TrackInfo`. Os testes Robolectric cobrem a leitura dos dados, não o desenho no aparelho.

## Testar no aparelho

1. Configurações › Seu som › Diagnóstico da reprodução › **Tela cheia**, nos três temas, nas duas orientações e com TalkBack.
2. Com uma música tocando, os valores mudam sozinhos. "Copiar diagnóstico" funciona.
3. Notificação, tela bloqueada e widgets mostram título e artista como antes (sem título → "Onda Player" na notificação e "Sua música" no widget).
4. Velocidade, Forçar volume, fade, normalização e alta resolução continuam salvos depois de atualizar o app e de reiniciar o aparelho.
5. Mudar "Saída em alta resolução" com o app recém-aberto, antes de tocar algo: o ajuste fica salvo.
