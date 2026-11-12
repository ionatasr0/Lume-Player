# Onda Player 1.0 — preparação de lançamento

Inspeção feita em 12/11/2026 na branch `codex/operacao-metrolist-flac`, commit `3af4b74`
(`versionCode 63`, `versionName "2.0.11-build42-flac-jni"`). Nenhum arquivo de código foi alterado.

**Resumo.** O app está bem encaminhado em compatibilidade e testes automáticos, mas a 1.0 **ainda
não pode ser publicada**: a build Release é assinada com uma chave de testes que está no
repositório, com as senhas em texto, e não existe geração de AAB. Isso também afeta a atualização
entre GitHub e Play Store (R05). Dos cinco requisitos dados como concluídos, só a R01 tem
evidência técnica suficiente no código; R02 depende de uma decisão de nome; R03 não tem teste em
aparelho físico registrado; R04 e R05 divergem do que o código mostra.

## Qual branch é a 1.0

| Branch | Base | O que tem | `applicationId` / `versionCode` |
| --- | --- | --- | --- |
| `codex/operacao-metrolist-flac` | `258d189` (Build42) + 1 commit | AudioTrack + libFLAC JNI/C++, DSP Build42, bit-perfect, reverb histórico | `com.interbus.ondaplayer` / **63** |
| `recovery/dsp-transplant-build42` | — | A base `258d189`, sem libFLAC JNI | `com.interbus.ondaplayer` / 62 |
| `claude/onda-online-player-nativo` | `258d189` + 39 commits | Onda Max (Onda Online), sem libFLAC JNI | `com.interbus.ondaplayer.online` / 4 |
| `novo-onda` | `b462ff2` (anterior à Build42) | Recomeço Kotlin, decodificador FLAC só em Kotlin | `com.interbus.ondaplayer` / 50 |
| `main` (padrão do GitHub) | linha antiga | Onda 0.14 | `com.interbus.ondaplayer` / 24 |

A `codex/operacao-metrolist-flac` é a única com o motor AudioTrack + libFLAC JNI/C++ exigido, e
o 63 é o maior `versionCode` já usado por `com.interbus.ondaplayer` em todas as branches. Por
isso ela foi tratada como candidata à 1.0. **Precisa de confirmação do responsável**, porque a
branch padrão do repositório ainda é a `main` (0.14).

## Checklist R01–R05

Legenda: **Confirmado tecnicamente** · **Confirmado pelo responsável, sem evidência no repositório** ·
**Necessita verificação** (há divergência ou falta um passo).

| Req. | Status | Resumo |
| --- | --- | --- |
| R01 Compatibilidade Android | Confirmado tecnicamente, com um item a verificar | Configuração correta; falta checar o alinhamento de 16 KB no APK gerado |
| R02 Bit-perfect | Necessita verificação (decisão) | Existe como bypass do DSP, com teste byte a byte; não é bit-perfect no DAC, mas a tela usa esse nome |
| R03 Estabilidade | Confirmado pelo responsável, sem evidência no repositório | 131 testes automáticos passam; nenhum teste em aparelho físico registrado |
| R04 Assinatura Release | **Necessita verificação — divergente** | Release assinada com a chave de testes do repositório; senhas em texto; sem AAB |
| R05 Atualização entre distribuições | **Necessita verificação — divergente** | Mesmo `applicationId` e `versionCode` crescente, mas a assinatura não permite atualizar entre GitHub e Play |

### R01 — Compatibilidade Android

Evidências (`app/build.gradle.kts`, `build.gradle.kts`, `app/src/main/cpp/CMakeLists.txt`,
`gradle/wrapper/gradle-wrapper.properties`):

- `minSdk 26` (Android 8.0), `targetSdk 36` e `compileSdk 36` (Android 16). A Play exige API 36
  para apps novos e atualizações ([Play Console](https://support.google.com/googleplay/android-developer/answer/11926878)).
- AGP 8.13.0, Gradle 8.13, Kotlin 2.2.21, NDK `27.2.12479018`, CMake 3.22.1, STL `c++_static`.
- ABIs distribuídas: `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`. O
  `tools/verify-recovery-apk.py` confere `libonda_flac_jni.so` nas quatro, e que o único outro
  `.so` é o `libandroidx.graphics.path.so`.
- libFLAC 1.5.0 oficial, baixado no build com hash SHA-256 fixo, compilado estático e com os
  símbolos escondidos (`--exclude-libs,ALL`, `-fvisibility=hidden`, `-Werror`).
- 16 KB: o link usa `-Wl,-z,max-page-size=16384`, e a AGP 8.13 (≥ 8.5.1) alinha as bibliotecas
  sem compressão. A Play exige suporte a 16 KB em apps com alvo Android 15 ou mais, e a partir de
  **1/2/2027** bloqueia atualizações que não suportem
  ([Android Developers](https://developer.android.com/guide/practices/page-sizes)).

A verificar:
- Para o NDK r27, a documentação oficial recomenda também `-Wl,-z,common-page-size=16384`, que não
  está no `CMakeLists.txt`. Antes de mexer, rodar `zipalign -c -P 16 -v 4` e
  `check_elf_alignment.sh` no APK Release. Se der `ALIGNED`, não há o que mudar.
- Nenhuma checagem de 16 KB roda no CI hoje.

### R02 — Bit-perfect

Evidências (`LabsScreen.kt`, `EffectsAudioSink.kt`, `PlaybackService.kt`, `PlaybackSpeed.kt`,
`docs/RESSURREICAO.md`, `docs/AUDIOTRACK-RECOVERY.md`, `docs/LABS-INTERFACES.md`):

- A chave **"Reprodução bit-perfect"** desliga EQ, graves, reverb, crossfeed, velocidade, fade e
  corte de silêncio, fixa o volume em 1 e bloqueia o OndaMix. Há teste de igualdade byte a byte
  do bypass, inclusive com escritas parciais.
- A própria documentação limita o alcance: *"não promete saída exclusiva nem taxa de amostragem
  nativa no DAC"*, *"A base não implementa USB exclusivo"*, e *"bit-perfect exclusivo e driver USB
  continuam sendo etapas futuras"*.

Condição adotada: **implementado como bypass do processamento do app**, validado por testes
automáticos. O bit-perfect de ponta a ponta (saída exclusiva, DAC/USB) **foi adiado**.

Divergência: o nome na tela promete mais do que a função entrega. Para a 1.0 é preciso escolher:
(a) renomear a chave para algo como "Sem processamento do Onda" e manter a explicação; ou
(b) manter o nome e não citar bit-perfect na Play Store nem nas notas. Esta tarefa não altera a
tela; a decisão fica registrada aqui.

### R03 — Estabilidade

Evidências:
- 32 arquivos e 131 testes (`@Test`) em `app/src/test`, com Robolectric API 28: motor AudioTrack,
  FLAC, DSP, reverb/crossfeed, fila, aleatório, arquivos, OndaMix e interface. O CI roda
  `testDebugUnitTest` e `lintDebug` (`abortOnError = true`) a cada envio, e o verificador exige pelo
  menos 131 testes sem falha nem pulo.
- Serviço: `PlaybackService` é `MediaSessionService` com `foregroundServiceType="mediaPlayback"`.
  `onTaskRemoved` salva a fila e para o serviço só quando não está tocando; `onDestroy` salva e
  libera player e sessão; `onPlaybackResumption` permite retomar pelo sistema.

Lacunas:
- **Nenhum teste em aparelho físico registrado.** `DSP-TRANSPLANT-BUILD42.md` e
  `HISTORICAL-REVERB.md` dizem que escuta, estalos, DAC/rotas, desempenho/bateria e **segundo
  plano real com tela apagada continuam pendentes**. O protocolo físico de
  `AUDIOTRACK-RECOVERY.md` (5 passos) não tem resultado registrado.
- Não há relatório de falhas no app (nem Crashlytics/ACRA/Sentry, nem handler próprio). A
  ausência de relatos não prova ausência de crashes.
- Há um defeito conhecido no reverb (repete trechos, como eco excessivo), tratado à parte.

### R04 — Assinatura Release

Evidências (`app/build.gradle.kts`, `signing/`, `.github/workflows/build-apk.yml`):

- O build `release` usa o `signingConfig` **`ondaTest`**: `signing/onda-test.keystore`,
  **versionado no repositório desde o primeiro commit**, com senha da loja e da chave em texto no
  `build.gradle.kts`. O alias é `androiddebugkey` e o titular `CN=Onda Player Test`. O
  certificado (SHA-256 `03:B1:50:CA…:CE:8D:D0`) é o mesmo que o CI exige no debug.
- Debug e Release usam a mesma chave: não há separação.
- O CI só gera `assembleDebug`. Nenhum workflow roda `assembleRelease` ou `bundleRelease`, e
  nenhum AAB foi encontrado.
- Os APKs das pré-releases do GitHub (`apk-<branch>`) são builds **debug** com essa chave.

Divergência com "AAB e APK Release assinados corretamente": pelo repositório, não estão. Se
houver uma chave de produção e um processo fora do repositório, ele precisa ser documentado
(sem expor a chave). Riscos:
- Como a chave privada é pública para quem acessa o repositório, qualquer um pode assinar um APK
  que instala **por cima** do Onda de quem baixou pelo GitHub.
- Build debug não é aceita pela Play.

Nenhuma chave foi criada ou alterada nesta tarefa.

### R05 — Atualização entre distribuições

Evidências:
- `applicationId com.interbus.ondaplayer` em todas as linhas do Player; o Onda Max usa
  `com.interbus.ondaplayer.online` e não conflita.
- O maior `versionCode` já usado é **63** (esta branch, já publicada como pré-release). A 1.0
  precisa de **64 ou mais**; com 63 ou menos, quem tem a pré-release não recebe a atualização.
- Dados: preferências em `onda_settings`, `onda_user` e `onda_lyrics`, com os mesmos nomes da
  linha `novo-onda` (versões antigas da linha 0.x não foram conferidas). Não há rotina de
  migração no código. `allowBackup="false"`: desinstalar
  apaga tudo.

Divergência: o Android só atualiza por cima quando o certificado é o mesmo. Hoje, quem instalou
pelo GitHub tem o certificado de testes. Na Play, com o Play App Signing (obrigatório para apps
novos), a Play assina com a chave dela, salvo se você enviar a sua. Então:
- usando a chave do Google, **GitHub e Play não se atualizam entre si**, e quem trocar de
  loja perde os dados;
- enviar a chave de testes à Play resolveria a compatibilidade, mas fixaria uma chave pública como
  chave de produção para sempre. **Não é recomendado.**

Caminho a decidir: criar uma chave de produção privada, assinar com ela a 1.0 do GitHub e da Play,
e avaliar a **rotação de chave** (APK Signature Scheme v3, `apksigner rotate`) a partir da chave
de testes, para quem já tem as pré-releases atualizar sem perder dados. Isso precisa de teste real
(instalar a 63 do GitHub → atualizar para a 1.0 → conferir fila, playlists, ajustes e letras)
antes de ser dado como confirmado.

## Divergências encontradas

1. **Assinatura (R04/R05):** a Release usa a chave de testes versionada, com senhas em texto; não
   há AAB nem chave de produção documentada.
2. **Bit-perfect (R02):** a tela diz "bit-perfect"; o recurso é bypass do DSP, e a documentação diz
   que não garante bit-perfect no DAC.
3. **Versão:** `versionName` é `"2.0.11-build42-flac-jni"` e o lançamento é "1.0". O `versionCode`
   precisa ser ≥ 64.
4. **Branch:** a padrão do GitHub é a `main` (0.14); a candidata é a `codex/operacao-metrolist-flac`.
5. **Testes físicos (R03):** pendentes segundo a própria documentação.
6. **16 KB (R01):** falta `common-page-size` recomendado para o NDK r27 (verificar antes de mexer).
7. **Letras (PR #44):** o trabalho de letras palavra por palavra e Ajustes › Letras está num PR para
   a `novo-onda`, que é **anterior** à linha da 1.0. Ele não entra na 1.0 assim. Pela regra desta
   fase (sem funcionalidades novas), o melhor é deixá-lo para a 1.1.

## Pendências de publicação (continuam abertas)

1. **Reverb:** corrigir e validar o defeito que repete trechos, como eco excessivo. Tratado à parte;
   o processamento não foi alterado aqui.
2. **Licenças:** o aviso do libFLAC (BSD-3) vai no APK (`assets/licenses/libFLAC.txt`), mas não
   aparece em nenhuma tela. As fontes Inter e Inter Tight (`res/font`) não têm o aviso da licença
   SIL OFL 1.1. Falta auditar as dependências AndroidX, Media3 e Kotlin (Apache 2.0) e criar uma
   tela ou página de licenças.
3. **Onda Online:** avaliar a conformidade para distribuição pública. Ele está num app separado
   (`com.interbus.ondaplayer.online`) e **não faz parte desta branch**: ela não tem a permissão
   `INTERNET` nem código online. Não foi modificado.
4. **Play Store:** política de privacidade (mesmo sem coleta), formulário de segurança dos dados,
   permissões declaradas (incluindo serviço em primeiro plano de mídia), classificação etária,
   ficha da loja e capturas.
5. **Testes beta e Play Console:** conta pessoal criada depois de 13/11/2023 precisa de um teste
   fechado com **pelo menos 12 testadores por 14 dias seguidos** antes de pedir acesso à produção
   ([Play Console](https://support.google.com/googleplay/android-developer/answer/14151465)).

## Critérios para autorizar a 1.0

Todos precisam estar cumpridos e registrados:

- [ ] Branch da 1.0 confirmada pelo responsável.
- [ ] Chave de produção privada criada fora do repositório; Release e AAB assinados com ela; senhas
      fora do `build.gradle.kts` (variáveis de ambiente ou segredos do CI).
- [ ] `bundleRelease` e `assembleRelease` gerados e verificados (`apksigner verify`, `bundletool`).
- [ ] `versionCode` ≥ 64 e `versionName` definido para a 1.0.
- [ ] Atualização testada em aparelho: pré-release 63 → 1.0 (GitHub) e 1.0 Play → atualização
      seguinte, sem perder fila, playlists, ajustes e letras.
- [ ] 16 KB verificado no APK Release (`zipalign -P 16` e `check_elf_alignment.sh`: `ALIGNED`).
- [ ] Protocolo físico de `AUDIOTRACK-RECOVERY.md` executado e registrado em pelo menos um
      aparelho, incluindo tela apagada e segundo plano.
- [ ] Reverb corrigido, ou desativado e não anunciado na 1.0.
- [ ] Decisão sobre o nome "bit-perfect" aplicada (tela ou textos da loja).
- [ ] Licenças visíveis no app.
- [ ] Política de privacidade publicada e segurança dos dados preenchida.
- [ ] Teste fechado com 12 testadores por 14 dias concluído, sem crash crítico aberto.

## Próximas ações, por prioridade

1. **Assinatura** (bloqueia R04 e R05): decidir a chave de produção e a rotação; tirar as senhas
   do repositório. Precisa da autorização do responsável.
2. **Release/AAB no CI:** um workflow manual que gera e verifica o AAB e o APK Release com
   segredos, sem publicar nada.
3. **Teste em aparelho:** protocolo físico, segundo plano com tela apagada e atualização 63 → 1.0.
4. **Reverb:** correção à parte.
5. **Versão e textos:** `versionCode`/`versionName` e decisão do bit-perfect.
6. **Licenças e Play Store:** tela de licenças, política de privacidade e ficha.
7. **Teste fechado:** 12 testadores, 14 dias.

## Riscos

- **Chave pública no repositório:** permite APKs maliciosos que atualizam o Onda instalado pelo
  GitHub. Também vale para qualquer cópia antiga do repositório.
- **Troca de chave sem rotação:** quem tem as pré-releases precisaria desinstalar e perderia os
  dados (`allowBackup="false"`).
- **Sem relatório de crashes:** problemas em aparelhos reais só chegam por relato.
- **NDK r27 e 16 KB:** se o alinhamento falhar, atualizações ficam bloqueadas na Play a partir de
  1/2/2027.
- **Reverb:** anunciar o recurso com o defeito afeta a primeira impressão.
