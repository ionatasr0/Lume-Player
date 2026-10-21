# Onda API 0.1.0-alpha

Laboratório independente criado em 20/10/2026. Base Media3: `aa9b67b8525dd95f4f91c58082570cc385caf0aa` (Onda 0.14.2.3). A investigação anterior à implementação está em [ONDA-API-INVESTIGACAO.md](ONDA-API-INVESTIGACAO.md).

## Instalação e isolamento

- Nome: **Onda API**, versionName **0.1.0-alpha**, versionCode **1**.
- Pacote: `com.interbus.ondaapi`; oficial: `com.interbus.ondaplayer`.
- Ícone próprio com a onda e a marca API. Provider `com.interbus.ondaapi.share`, ações de widget com prefixo do pacote API.
- Namespace Java original mantido; dados internos, preferências, WebView/IndexedDB, Vault e sessão pertencem ao novo sandbox. Nenhuma migração ou limpeza do aplicativo oficial.
- O aplicativo começa com biblioteca própria; autorize os mesmos originais pelo seletor/identificação do Android se desejar. Os originais continuam nos locais escolhidos.
- Branch de trabalho: `feature/onda-api-0.1.0-alpha`. PR contra `lab/onda-api`; nenhuma dessas duas branches é a main ou a branch oficial Media3. Sem merge automático.

## O que está implementado

| Função | Comportamento |
| --- | --- |
| Área Online | Quarta página na navegação do Onda, com os mesmos temas e player compacto/expandido. Trocar de página não interrompe o áudio. |
| Pesquisa | MusicBrainz: músicas, artistas e álbuns. De 2 a 120 caracteres; 20 resultados por página, limite de offset 1000. |
| Navegação | Artista → álbuns → edições → faixas; música → edições. Voltar e paginação disponíveis. Listas detalhadas não paginadas limitadas a 300 linhas. |
| Metadados e imagens | Título, créditos do artista, data quando informada; capa ilustrativa própria claramente identificada. Não há busca automática de capas comerciais. |
| Streaming | Duas gravações de domínio público de Paul Pitman/Musopen (Adagio e Presto da Sonata ao Luar), via Wikimedia Commons. Atribuição e fonte disponíveis na página. |
| Fila mista | Ouvir, adicionar à fila, reordenar e alternar entre arquivo local e gravação livre usando o mesmo ExoPlayer/MediaSessionService. Fila e IDs online restaurados por fonte auditada, sem depender de nova pesquisa. |
| Segundo plano | Usa o serviço/notificação, foco, EQ, controles, timer e retomada existentes. Disponibilidade online depende de rede; não há download/cache de áudio. |
| Rede e falhas | Requisições nativas de metadados com timeout, resposta limitada, cache de memória, uma chamada a cada 1,1 s e backoff de 60 s em 429/503. UI descarta respostas obsoletas e permite tentar novamente. Biblioteca local não depende dessas chamadas. |

O MusicBrainz não é um serviço de streaming. Seus resultados NÃO são conectados a gravações por coincidência de nomes. Só as duas faixas explicitamente auditadas exibem Ouvir/Fila. Não há cliente do YouTube Music, login Google, scraping, extração de URLs, proxy de streams ou cópia de módulos GPL. Esta entrega aproxima a organização de catálogo do SimpMusic, não reproduz todo seu backend.

## Arquivos novos e pontos alterados

- `OnlineCatalog.java`: adaptador nativo MusicBrainz, apenas operações semânticas em endpoint fixo; WebView permanece sem acesso a origens externas.
- `OnlineSources.java`: registro fechado de IDs/URLs de gravações auditadas. URL recebida na ponte não é autoridade para reprodução.
- `online-catalog.js`, `online-catalog-ui.js`, `online-catalog.css`, `assets/online-cover.svg`: modelo, UI, requisições canceláveis e apresentação.
- `MainActivity.java`: rota local de catálogo e abertura explícita da fonte no navegador externo; navegação privilegiada continua restrita aos assets.
- `OndaAudioController.java`, `NativeSessionStore.java`, `android-media.js`, `app.js`: resolução/serialização/retomada dos IDs online, mantendo motor e fila existentes. Catálogo não vira arquivo local, não passa pelo importador nem pelo Vault.
- Manifesto, Gradle, widget/provider, `build.py` e workflow: identidade independente, INTERNET, APK e relatórios específicos.
- `OnlineCatalogTest.java`, `online-catalog.test.js`, teste opcional de quarta página em `navigation.test.js` e `onda-api-browser.cjs`: cobertura de fontes, metadados, falhas, isolamento e regressão.

## Limitações e riscos

- Letras online, contas, favoritos remotos, playlists remotas, recomendações e catálogo comercial reproduzível não implementados.
- Capas comerciais não carregadas; as ilustrações próprias evitam presumir autorização de uso de imagens.
- Serviço MusicBrainz gratuito para uso não comercial; antes de monetizar ou distribuir em escala, revisar plano e limites com MetaBrainz. Dados centrais CC0 não significam direitos sobre gravações ou capas.
- Wikimedia e MusicBrainz podem ficar indisponíveis, mudar conteúdo ou limitar tráfego; URLs de novas gravações só entram após revisão da licença e da fonte. Sem extração alternativa em caso de erro.
- APK assinado com chave pública de testes do projeto. Usar somente para testar; preparar chave de distribuição separada antes de lançamento público.
- Instalação paralela e isolamento foram testados em emulador Android 15 (API 35). Reprodução audível, EQ real, chamadas/Bluetooth, tela bloqueada, bateria, retomada da reprodução após morte do processo e rede móvel ainda requerem validação em aparelho físico. Testes com renderer/ponte simulados não substituem isso.

## Validação

Código e APK verificados no [pipeline 39537529840](https://github.com/ionatasr0/Onda-Player/actions/runs/39537529840), commit `d9a4ceb08c548c94cf07dc2bb6acc3f48d0b39f9`:

- **194/194 testes JavaScript**, sem ignorados.
- **37/37 testes Android Robolectric**, sem falhas ou ignorados: 9 do catálogo/isolamento e 28 de reprodução, serviço, sessão, notificação e normalização herdados.
- Integração JSDOM e teste nativo do LibraryEngine aprovados. SQLite real, 3.000 arquivos inalterados sem reler mídia; SAF e decodificadores do harness são dublês.
- `assembleDebug`, `testDebugUnitTest` e `lintDebug` aprovados: **0 erros e 46 avisos de lint**.
- Chromium: regressão do player aprovada; catálogo, detalhes/paginação, erro/retry, fila mista, reinício, isolamento do FLAC local e **12 combinações de tela/tema** aprovados. Ponte nativa simulada. Capturas de 320, 360, 800 e 1280 px nos temas escuro, claro e AMOLED revisadas.
- Consulta real MusicBrainz: no [pipeline 39537074095](https://github.com/ionatasr0/Onda-Player/actions/runs/39537074095), as três pesquisas por Belchior responderam com 916 gravações (20 na página), 3 artistas e 55 álbuns (20 na página). Na execução seguinte, músicas e artistas responderam, mas a busca de álbuns ficou indisponível. A disponibilidade do serviço é intermitente; a checagem pública é separada dos testes simulados e não bloqueia o build por falha transitória do provedor.
- Streaming Wikimedia respondeu HTTP 206 ao pedido parcial; Presto completo foi obtido e decodificado sem erro pelo FFmpeg: Ogg/Vorbis estéreo, 44.100 Hz, 493,714 s. Isso não testa saída audível ou codec físico Android.
- APK **7.050.314 bytes**, assinatura v2 e alinhamento verificados; pacote `com.interbus.ondaapi`, nome Onda API, versão 0.1.0-alpha, mínimo Android 8 (API 26), alvo API 36. Classe da Activity/serviço mantém namespace original, provider é exclusivo e não existe sharedUserId.
- SHA-256: `63aa3f74b1a071c23add899b3560cae332f3378f552a3f6dbd85663966e377f9`. O arquivo entregue tem o mesmo digest do APK gerado nesse pipeline.
- A main permaneceu em `996a14633ae608923ddd519db23bc90ce2ebff5f` e a branch Media3 oficial em `aa9b67b8525dd95f4f91c58082570cc385caf0aa`.
- **Instalação paralela aprovada no emulador Android 15/API 35**: APK oficial da base e Onda API coexistem e abrem; cada app lê seu próprio marcador privado, leitura cruzada é negada; reabrir e reinstalar o laboratório preserva ambos; desinstalar e instalar novamente o Onda API preserva o marcador e a instalação do oficial. `tests/parallel-install-smoke.py` executa essas ações somente no emulador descartável do CI. Esse teste não mede saída de áudio nem bateria.

Comandos reproduzíveis:

```sh
npm install --no-audit --no-fund --package-lock=false
npm test
npm run test:integration
npm run test:library-native
python3 build.py
# Ambiente com Chromium e Playwright instalado:
npm run test:gestures
node tests/integration/onda-api-browser.cjs
```

O CI compila, executa testes nativos Robolectric e lint, assina/alinha o APK e publica checksum; job separado confere interface e preserva capturas para revisão. Não confundir teste de interface com teste de áudio físico.
