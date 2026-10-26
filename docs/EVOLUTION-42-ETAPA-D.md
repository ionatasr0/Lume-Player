# Evolution 42 — Etapa D

26/10/2026 · branch `labs/evolution-42` · base da Etapa C `7fcbc1c63170b1f3aeefed040f2d9ca57ad93a07`.

## Migração isolada

`MusicScanPolicy.java` foi migrada para `MusicScanPolicy.kt`. O componente reúne as regras de escopo, exclusões de diretórios, resolução de caminho autorizado e seleção de formatos. A escolha aproxima essa política das demais políticas Kotlin já existentes e permite validar seu contrato isoladamente, sem migrar scanners, banco ou motor de áudio simultaneamente.

A API estática usada pelos consumidores Java foi mantida com `@JvmStatic`, incluindo as duas sobrecargas de `relativePath`. Entradas nulas continuam aceitas onde o Java anterior as tratava. Foram preservados normalização Unicode, Locale.ROOT, regras de Music/Download, pastas excluídas, limites entre volumes/subárvores, formatos candidatos e filtro FLAC. Não houve ampliação do acesso ao armazenamento.

A implementação Java anterior foi copiada integralmente para `MusicScanPolicyOriginal.java` em fontes de teste, alterando somente o nome da classe. Ela não é empacotada como implementação alternativa em produção.

## Testes de equivalência

Os dois programas Java originais de verificação foram preservados como testes JUnit executados pelo Gradle. A antiga compilação direta com javac nos testes Node foi substituída pela mesma verificação de migração já adotada pelo projeto: Node verifica o contrato de arquivos/API; a execução funcional Kotlin/Java acontece no Gradle, sem declarar que Node compila Kotlin.

Um novo teste de equivalência compara a implementação Kotlin com o oráculo Java em mais de mil caminhos gerados, entradas nulas e casos de borda. Cobre allowedPath, devicePath, allowed, documentPath, withinTree, relativePath e audio, com ambos os escopos e vários MIME types. Os casos originais também verificam volumes irmãos, traversal, gravações, mensagens, nomes acentuados e filtro FLAC.

## Escopo preservado

Não foram alterados Media3/ExoPlayer, PlaybackService, Audio Lab, interface da Biblioteca, Pastas, miniplayer, player, temas, dados pessoais, grants ou bancos. Nenhuma dependência ou versão foi atualizada.

Não houve migração de interface para Compose nesta etapa. As telas Compose existentes permanecem preservadas. Anexar uma nova superfície ao host principal exigiria resolver seus owners de lifecycle/saved state e demonstrar benefício; não foi feito apenas para aumentar a quantidade de código Compose.

Não se declara ganho de desempenho por mudança de linguagem: esta entrega é uma modernização isolada com preservação de comportamento, não uma otimização medida.

Commit de implementação: `26567cc6e2f7656686805a225a8091c58bf22f0b`.

Validação: 301 testes JavaScript aprovados; CI Android aprovada com 231 testes nativos, zero falhas/ignorados e compilações debug/release. Nove scripts de navegador passaram localmente. `beta10-player-browser.cjs` falhou na geometria entre artista e selo de qualidade; a mesma falha foi reproduzida no checkout anterior da Etapa C, com os mesmos arquivos de teste e navegador. Os assets da interface são byte a byte iguais entre as duas etapas; não se classifica essa falha anterior como regressão causada pela migração. O job de navegador remoto ainda estava na preparação do Chromium ao registrar este relatório; não é contabilizado como aprovação.

CI: https://github.com/ionatasr0/Onda-Player/actions/runs/40340544359.

A validação em aparelho continua pendente para armazenamento e reprodução reais. A correção funcional das capas permanece na Etapa E, que requer autorização da InterBus.

Etapa D: migração concluída e validada na JVM/Android. A pendência visual anterior e o job remoto foram registrados explicitamente, sem alterar a interface para contornar o teste.
