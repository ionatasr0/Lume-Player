# Conta Onda e InterBus × Onda — configuração do proprietário

Implementação para revisão, campanha **não publicada**, sem data escolhida e sem projeto Firebase criado por esta alteração. O build padrão permanece local e não inclui SDK Firebase nem permissão de internet. O adaptador com conta está disponível com `-PondaAccount=true`; sem configuração real ele também apresenta a conta como indisponível, preservando o player.

## Arquitetura

`MainActivity.Bridge.account` encaminha somente seis ações permitidas para o adaptador `OndaAccount`. A configuração do Gradle seleciona uma implementação local ou uma implementação Firebase em source sets separados. A Activity mantém sua CSP local e não entrega tokens Google/Firebase ao JavaScript. Não há servidor de streaming e nenhum arquivo musical é enviado.

O adaptador Firebase usa Credential Manager (botão Google), Firebase Authentication e callable Functions. UID do Firebase identifica a conta; SDK mantém a sessão. Reautenticação confirma a mesma identidade para exclusão recente; logout limpa o estado do Credential Manager, a sessão e o cache privado. O erro ao limpar o seletor Google não restaura a sessão Firebase encerrada.

`theme-engine.js` registra as edições colecionáveis, separadas do tema base e de Glass. `onda:collection-theme` guarda apenas a seleção. Os temas escuro, claro e AMOLED e a preferência Glass permanecem nos controles existentes, recuperados ao desativar a edição. A camada InterBus muda cores e acabamento dos mesmos componentes; não altera Media3, fila, letras, efeitos ou biblioteca. Animação única de desbloqueio usa a Web Animations API existente e respeita movimento reduzido e a preferência do aplicativo. Não existe loop de animação adicionado.

Direitos retornados pelo servidor são guardados em SharedPreferences privadas, por UID, apenas pelo adaptador nativo. São cache para uso offline, não prova para resgate nem concessão no servidor. Uma resposta que falha não apaga esse cache. A página recebe somente estado sanitizado, nome de exibição e direitos. Após reinstalação, um novo login e sincronização reconstituem a coleção. Logout desativa a edição e limpa o cache. Um aparelho offline não consegue observar imediatamente uma exclusão realizada em outro aparelho: o cache pode permanecer até uma sincronização bem-sucedida ou novo login. Logout e exclusão concluída neste aparelho o removem imediatamente. Não existe promessa de revogação remota instantânea offline.

Prévia é oferecida somente quando o nativo informa `BuildConfig.DEBUG`. Não grava aquisição nem seleção persistente e não pode escrever direitos no backend. Uma modificação local do próprio cliente não concede propriedade recuperável.

## Configurações reais necessárias

1. Criar/selecionar um projeto Firebase do proprietário. Cadastrar Android `com.interbus.ondaplayer` com certificados SHA-1 e SHA-256 reais de cada distribuição. Habilitar Google no Firebase Authentication e configurar a tela de consentimento OAuth, suporte e política de privacidade.
2. Copiar `docs/onda-account.example.xml` para `app/src/account/res/values/onda-account.xml`. Preencher os quatro recursos com a configuração real: app ID Android Firebase, API key pública Firebase, project ID e **OAuth client ID de tipo Web** (não o ID Android). O arquivo está ignorado pelo git. Não colocar service-account JSON, chave privada, client secret ou token de administrador em recursos do Android.
3. As API keys Firebase do cliente são identificadores públicos de projeto, não credenciais administrativas. Restringir a chave ao pacote/certificados e APIs pertinentes no console. Credenciais de usuário são obtidas em tempo de execução e geridas pelos SDKs. Documentação: https://firebase.google.com/support/guides/security-checklist#api-keys-not-secret .
4. Provisionar Firestore e cadastrar o app no App Check com Play Integrity. As callables exigem App Check. O adaptador usa Play Integrity também no debug: **não desligar a proteção para testes**; o teste real precisa de uma distribuição/certificado reconhecido, por exemplo teste interno da Play Store, e configuração de integridade correspondente. A prévia local não depende disso.
5. Conferir a região: callables em `southamerica-east1`, igual no cliente. O trigger Auth de limpeza usa a região padrão do provedor (primeira geração). Não criar serviços nem habilitar cobrança antes da autorização do proprietário.

## Campanha

Criar pelo console/Admin SDK, após testes e autorização de publicação, o documento `campaigns/interbus_onda_limited_2026`:

| Campo | Tipo / valor |
| --- | --- |
| `enabled` | boolean, inicialmente `false` |
| `startsAt` | Firestore Timestamp escolhido pelo proprietário |
| `endsAt` | Firestore Timestamp exatamente `startsAt + 604800000 ms` |

Não há data padrão no código. Configuração ausente, desabilitada ou com duração diferente de sete dias fecha novos resgates. O início é inclusivo; o fim, exclusivo. A tela pode ficar desatualizada entre consultas, mas a operação sempre verifica o horário do servidor no momento da transação. O relógio enviado pelo cliente não participa.

`ondaRedeem` aceita apenas o UID da autenticação verificada pelo Firebase. Tema e campanha são constantes no servidor. Transação lê usuário, campanha e direito, verifica existência/estado/revogação do usuário no Auth em cada tentativa, e cria um único `users/{uid}/entitlements/interbus_onda_limited_2026`. Registro: `themeId`, `campaignId`, `redeemedAt` (Timestamp do servidor) e `permanent: true`. Retry de um proprietário retorna o direito original, inclusive depois do fim da campanha. Erro de conexão após commit pode ser resolvido com Atualizar coleção ou retry.

`ondaCollection` devolve estado calculado no servidor e somente os direitos do UID autenticado. Sem login, devolve apenas estado público da campanha, com App Check. Não aceita UID de outro usuário no corpo.

`ondaDeleteAccount` exige `auth_time` recente (até cinco minutos). Marca o usuário como `deleting`, bloqueando transações concorrentes; apaga a subcoleção de direitos, exclui Auth e remove o documento de usuário. Falha intermediária mantém o bloqueio e permite nova tentativa. O trigger `ondaDeletedUserCleanup` também remove dados após exclusão pelo console/provedor e ajuda a concluir limpeza interrompida. In-flight resgates revalidam Auth dentro de cada tentativa da transação; tokens de contas excluídas não recriam direitos. Exclusão é permanente; não recria direitos em uma nova conta após fim da campanha. Músicas/playlists locais não são apagadas.

## Regras de acesso

`backend/firestore.rules`: nenhum cliente pode criar, alterar ou apagar campanhas, perfis ou direitos. Leitura de perfil/direitos somente pelo próprio UID autenticado; escrita exclusiva pelo Admin SDK em Functions. Todas as demais rotas são negadas. IAM/Admin SDK são confiáveis e devem ficar restritos ao proprietário/serviço. App Check complementa Auth e regras; não substitui autorização por UID.

## Comandos de validação (sem deploy)

```sh
npm install --no-audit --no-fund --package-lock=false
npm test
npm run test:integration
npm run test:account
npm run test:account-ui
npm ci --prefix backend
npm --prefix backend test
npx --yes firebase-tools@14.22.0 emulators:exec --only firestore,auth --project demo-onda-account "npm --prefix backend run test:rules"
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
./gradlew -PondaAccount=true :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

O teste de navegador usa Playwright/Chromium e aceita `ONDA_CHROMIUM` para navegador instalado. O teste DOM usa JSDOM. Os emuladores usam projetos `demo-*` isolados e recusam execução sem os hosts de emulador. Os testes de handlers `.run` exercitam nossa lógica, **não** a validação HTTP de tokens/App Check pelo Firebase.

`account-tests.yml` executa políticas, DOM e emuladores, sem deploy. O workflow original continua compilando/testando o Android local. O build com conta e a configuração OAuth devem ser validados antes da publicação; chaves administrativas nunca entram no CI do aplicativo.

## Dependências e custos

- SDKs opcionais Android: Firebase BoM 34.12.0, Auth, Functions, App Check Play Integrity, Credential Manager 1.3.0 e Google ID 1.1.1. Versões Media3/AGP existentes preservadas.
- Backend: Node 22, firebase-admin 14.5.0, firebase-functions 7.4.0; lockfile incluído. Sem Analytics/FCM, sem upload musical, sem autenticação por SMS.
- Firebase Authentication, Firestore, Functions, App Check/Play Integrity, OAuth/Google Cloud e distribuição de teste são dependências externas. Há cotas gratuitas; leituras, gravações, armazenamento, execução, build e rede podem gerar custos conforme uso/plano.
- Publicar Functions requer plano **Blaze**, com cobrança vinculada. Não foi habilitado nem foi feito deploy. `maxInstances: 2` limita escala das callables, mas não é teto financeiro. O proprietário deve revisar preços, alertas de orçamento e região antes de autorizar publicação. Fontes: https://firebase.google.com/docs/functions/get-started ; https://firebase.google.com/pricing .

## Marca

`assets/interbus-brand.png` é o arquivo original fornecido pelo proprietário nesta solicitação, sem redesenhar a marca. O enquadramento é CSS. `interbus-onda-route.svg` é uma composição vetorial leve criada para a colaboração; não usa fotografia nem arte de terceiros.
