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
- Instalação simultânea, reprodução audível, EQ real, chamadas/Bluetooth, tela bloqueada, bateria, retorno após morte de processo e rede móvel requerem validação em aparelho físico. Testes com renderer/ponte simulados não substituem isso.

## Validação

Resultados finais de CI e inspeção do APK serão registrados após a execução. Comandos reproduzíveis:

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
