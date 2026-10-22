# Validação e entrega — InterBus × Onda

Base: Onda Player 0.14.2.3, main `9b65864ed63f568cdf1febe790fa7ab963c329af`. Branch de revisão: `feat/interbus-onda-account-2026`. Sem merge, deploy, lançamento da campanha ou ativação de cobrança.

## Testes automatizados executados

- `npm test`: **193/193 aprovados**, incluindo regressões existentes de áudio/ponte, biblioteca, favoritos, playlists, navegação, persistência, temas e widgets, além das políticas do novo motor de temas.
- `npm run test:integration`: aprovado; biblioteca vinculada, fila, playlists, favoritos e restauração da sessão com ponte nativa simulada.
- `npm run test:account`: aprovado; fluxo DOM real e **9/9 testes de política** do resgate.
- `interbus-browser.cjs`: aprovado em Chromium, viewport móvel 360 × 800. Prévia, bloqueio sem resgate, carregamento, confirmação, ativação, cache offline, mudança de UID, persistência da seleção, tema claro/Glass, confirmação de exclusão, controles locais com ponte nativa simulada. Sem erros JavaScript nem transbordamento horizontal. Capturas inspecionadas de coleção, desbloqueio e player; conflito com Glass claro corrigido e cores verificadas por estilos computados.
- `onda01423-browser.cjs`: aprovado, regressão de gestos da capa/mini-player, toque nas informações e normalização.
- Emuladores **Auth + Firestore**, projetos demo isolados: **2/2 suites aprovadas**. Regras negam leitura de outro usuário, anônimo e escrita de direitos/campanha; transações concorrentes criam um único direito. Handlers validam identidade, ignoram UID/tema/horário do corpo, restauram coleção, preservam direito após fim, recusam novos resgates após fim, recusam token revogado, exigem login recente para exclusão e removem Auth/perfil/direitos. Token de usuário excluído não recria direito. Resgate e exclusão concorrentes não deixam perfil nem direito órfão.
- Importação dos exports do backend: aprovada com versões fixadas no lockfile.
- `npm audit --prefix backend --omit=dev`: **zero vulnerabilidades reportadas** nas dependências de produção no momento desta execução. Isso não substitui revisão futura de dependências.
- `git diff --check`: aprovado.

Os handlers `.run` testam a lógica própria. A validação de tokens HTTP e App Check do Firebase e o seletor Google real dependem de configuração do proprietário.

## Android

Compilação Java e geração de APK verificadas tanto no build local quanto no build com SDK de conta. A variante com conta fica indisponível sem os recursos reais, sem fabricar usuários ou direitos. O APK gerado usa a chave de testes já existente; não é uma publicação de produção.

Build com conta: `assembleDebug`, `testDebugUnitTest` e `lintDebug` **aprovados**. Os 29 testes nativos passaram, incluindo ausência de configuração e regressões Media3 nos SDKs do Android cobertos pela suíte. Build local: os mesmos três alvos também aprovados, com 29/29 testes nativos. O lint terminou sem erros nas duas variantes; os avisos existentes não foram corrigidos fora do escopo. A seleção de BoM compatível também removeu os diagnósticos de metadados Kotlin do lint. O ambiente exigiu resolver ferramentas/proxy localmente; uma primeira tentativa Robolectric falhou ao baixar SDKs por DNS/rede, antes das asserções, e foi repetida com a rede configurada para os testes.

## Cobertura dos requisitos e limites

| Requisito | Evidência automática | Verificação manual ainda necessária |
| --- | --- | --- |
| FLAC com e sem login | Regressões da ponte Media3, sem mudanças no serviço/decoder | Aparelho real com arquivo FLAC, conta real e conta desconectada |
| Segundo plano | Testes existentes de sessão/serviço/notificação | Bloqueio de tela, Bluetooth, interrupções e gerência de energia Android |
| Ativar/desativar | Motor de temas, DOM e navegador | Conferir em diferentes tamanhos/fontes do Android |
| Persistir após reiniciar | Seleção salva/reabertura no navegador e cache por UID no nativo | Encerrar processo e reabrir no aparelho com conta real |
| Dentro/fora do período | Limites inclusivo/exclusivo, janela inválida e emuladores | Campanha real de homologação sem publicação pública |
| Alterar relógio do aparelho | Backend ignora hora do corpo; usa relógio do servidor | Alterar hora/fuso em aparelho real |
| Resgates duplicados | Concorrência no Firestore Emulator e política idempotente | Rede móvel instável durante retries |
| Falhar conexão | UI não concede antes da confirmação, erro preserva cache | Cortar rede durante callable no Android configurado |
| Reinstalação | Restauração por UID no backend | Desinstalar, instalar, autenticar e conferir coleção |
| Outro dispositivo | Coleção do UID é retornada independentemente da sessão cliente | Dois dispositivos com a mesma Conta Onda |
| Direitos de terceiros | Regras reais no Emulator e corpo com UID falso ignorado | Validação HTTP/App Check na homologação |
| Temas anteriores | Suíte existente + claro/Glass sob edição e restauração no Chromium | AMOLED, contraste e TalkBack no aparelho |
| Desempenho/recursos | CSS estático, arte local, sem loop novo; layout móvel verificado | Medição de memória, fluidez, energia e GPU em aparelho intermediário |
| Sair/excluir conta | DOM e exclusão real Auth/Firestore nos emuladores | Sessão Google/SDK nativa real e falha intermediária de exclusão |

## Pendências de lançamento

Projeto Firebase/OAuth, configuração Android pública real, certificados de assinatura, App Check/Play Integrity, serviço implantado com regras e IAM revisados, testes em dispositivos e autorização explícita de cobrança/deploy. Nenhuma data de campanha foi definida. Firebase Functions requer Blaze; os custos e configurações estão em `INTERBUS-SETUP.md`.

Não declarar resgate/Google/restauração em produção concluídos antes dessas etapas. A implementação, o backend em emulador, a prévia e os testes de interface são revisáveis nesta branch.

## Arquivos alterados

- `.github/workflows/account-tests.yml`
- `.gitignore`
- `app/build.gradle`
- `app/src/account/AndroidManifest.xml`
- `app/src/account/java/com/interbus/ondaplayer/OndaAccount.java`
- `app/src/local/java/com/interbus/ondaplayer/OndaAccount.java`
- `app/src/main/assets/www/assets/interbus-brand.png`
- `app/src/main/assets/www/assets/interbus-onda-route.svg`
- `app/src/main/assets/www/index.html`
- `app/src/main/assets/www/interbus-theme.css`
- `app/src/main/assets/www/onda-account.js`
- `app/src/main/assets/www/sw.js`
- `app/src/main/assets/www/theme-engine.js`
- `app/src/main/java/com/interbus/ondaplayer/MainActivity.java`
- `app/src/test/java/com/interbus/ondaplayer/OndaAccountFallbackTest.java`
- `backend/firestore.rules`
- `backend/functions.js`
- `backend/package-lock.json`
- `backend/package.json`
- `backend/policy.js`
- `backend/test/account-flow.emulator.js`
- `backend/test/policy.test.js`
- `backend/test/security.emulator.js`
- `docs/INTERBUS-AUDIT.md`
- `docs/INTERBUS-SETUP.md`
- `docs/INTERBUS-VALIDATION.md`
- `docs/onda-account.example.xml`
- `firebase.json`
- `package.json`
- `tests/integration/interbus-browser.cjs`
- `tests/integration/interbus.mjs`
- `tests/interbus-theme.test.js`
