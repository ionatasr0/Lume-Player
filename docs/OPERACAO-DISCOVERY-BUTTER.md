# Operação Discovery + Butter 2X

Branch `labs/audiotrack-engine`. Commit inicial: `e9b1c37`. Commits da operação:

| Área | Commit |
|---|---|
| Descoberta (MediaStore incremental, observador, sem polling) | `6ebb4a1` |
| Bateria (WebView fora da tela, poll das Configurações) | `28d2169` |
| Barras do sistema no player | `b3138f9` |
| Contrato dos gestos | `21291af` |

## Auditoria: o que já estava certo (e foi mantido)

- **MediaStore:**
  - janela por geração (API 30+);
  - paginação por `_id` em blocos de 256;
  - `CancellationSignal`;
  - volume indisponível ou permissão revogada nunca viram "excluído";
  - recuperação após falha;
  - reconciliação de exclusões por conjunto de `_id`.
- **SAF:** reutilização por tamanho e data, identidade estável, aliases canônicos e jornal com ack. Nada disso foi refeito.
- **Sessão do player:** o laço de 80 ms já dormia até o serviço avisar (commit `91797cf`).
- **Listas Compose:** chaves estáveis e paginação nas telas principais.
- **Capas:** LRU de 12 MB.
- **Gestos:** implementação correta. A esquerda, baixo e cima já tinham teste; a direita não.

## Gargalos encontrados e corrigidos

1. **Toda mudança no MediaStore disparava uma sincronização da biblioteca.**
   - O observador ficava em `content://media` inteiro, então foto, vídeo e captura de tela também disparavam.
   - Cada sincronização lia o catálogo da origem **duas vezes**, com parse de JSON por música, e regravava a origem.
   - No fim chamava `publish()` **completo**: lia o catálogo inteiro, fazia parse de tudo e uma consulta por música.
   - **Agora:**
     - o observador cobre só as coleções de áudio, de todas as unidades;
     - o catálogo é lido uma vez;
     - só os registros alterados são gravados, e só os IDs afetados são publicados (em blocos de 400, abaixo do limite de parâmetros do SQLite);
     - sem mudanças, a sincronização só avança o checkpoint.
2. **`status()` fazia parse de todo o catálogo publicado só para contar.** Isso acontecia ao fim de toda sincronização, inclusive a de cada retorno ao app. Agora a contagem é feita por SQL.
3. **Polling permanente:** um laço acordava a cada 5 minutos enquanto o processo existia. Foi removido. A sincronização do retorno ao app já aplica a regra dos 5 minutos para as pastas autorizadas.
4. **O WebView nunca sabia que estava fora da tela.** O app não chamava `web.onPause()`, então `document.hidden` nunca virava verdadeiro e as guardas de timers do JS não funcionavam em segundo plano.
   - Agora `onStop` chama `web.onPause()`, e `onStart` chama `web.onResume()`.
   - Isso não acontece no `onPause`, porque o player translúcido e o PiP mantêm a página ativa.
   - O poll de 700 ms das Configurações rodava sempre; agora só existe com a aba Configurações visível.
5. **Barras pretas no player.**
   - **Causa:** o `OndaPlayerActivity` desenha atrás das barras, mas elas ficavam opacas (padrão do tema), e o fundo do player ficava dentro de `systemBarsPadding`.
   - **Agora:**
     - barras transparentes, sem véu de contraste forçado;
     - a superfície do player e o fundo da fila vão até as bordas; o conteúdo recua;
     - ícones claros ou escuros pela luminância do fundo da música, trocando só quando o lado muda, para não piscar;
     - relógio, bateria e indicador de navegação continuam visíveis;
     - ao fechar, o app volta com as cores dele.

## Medições

**Medido, mesma carga antes e depois.** O Python + SQLite reproduz as mesmas consultas e o mesmo parse de JSON de `MediaStoreCatalogSource.volume()` e `LibraryEngine.status()`, com registros do tamanho real. A consulta de `_id` ao provedor é igual nos dois cenários e ficou fora. Não é medição no Android: o org.json é mais lento que o JSON do Python, então no aparelho a diferença absoluta tende a ser maior.

| Músicas | Sincronização sem mudança | `status()` |
|---|---|---|
| 2 000 | 67,7 → 12,8 ms (5,3×) | 14,3 → 1,2 ms (11,6×) |
| 10 000 | 378,5 → 75,6 ms (5,0×) | 115,3 → 7,6 ms (15,1×) |
| 20 000 | 706,0 → 203,9 ms (3,5×) | 186,0 → 27,7 ms (6,7×) |

**Esperado, não medido:**
- **Atualizações da biblioteca:** menos sincronizações (fotos e vídeos não as disparam mais).
- **Despertares em segundo plano:** menos, porque o polling de 5 minutos e o poll de 700 ms saíram, e os timers do WebView com guarda de visibilidade param fora da tela.
- **Memória:** sem alteração intencional. Não houve medição de RAM nesta operação, e os valores da Lightweight (≈210 MB) não foram reavaliados.

## Testes

- **Novos (Robolectric/Compose, rodam no CI):**
  - sincronização sem mudança não regrava nem republica, e uma mudança real publica só aquela música;
  - contagem por SQL igual à por JSON, inclusive com o texto `"availability":"available"` dentro de um título;
  - publicação de mais de 999 IDs;
  - foto e vídeo não acordam a biblioteca, e áudio acorda;
  - barras do player transparentes, sem contraste forçado, com ícones pelo fundo;
  - gestos: direita = anterior, esquerda = próxima, baixo = fecha (expandido) e cima = abre (mini).
- **JS (`tests/butter-battery.test.js`, jsdom no CI):** o poll das Configurações existe só com a aba visível e para com o app oculto. Também confiro a ligação `onStart`/`onStop` do WebView. O mesmo cenário foi conferido localmente no Chromium.
- **Locais:** `npm test`, com 300 aprovados. As falhas restantes são arquivos que dependem de `jsdom`/`fake-indexeddb`, indisponíveis neste ambiente; o CI tem os dois.
- **Não executados (exigem aparelho):**
  - SD físico;
  - provedores SAF de terceiros;
  - revogar permissão pelo sistema;
  - FLAC 16/24 audível;
  - segundo plano prolongado;
  - medição de RAM, bateria e quadros (Perfetto/Macrobenchmark);
  - aparência das barras em navegação por gestos e por 3 botões.

## Pendências e limitações

- **Montagem de cartão SD:** detectada quando o MediaStore indexa o áudio da unidade, ou no próximo retorno ao app (a sincronização sempre confere as unidades). Não houve teste com cartão físico.
- **`publishRecords()` do SAF** ainda republica o conjunto das pastas autorizadas. Só roda quando a regra dos 5 minutos permite ou quando alguma pasta muda; fica para uma próxima etapa, com medição.
- **Caminho de leitura do áudio** (MediaStore/SAF → `openInputStream` → decodificador): auditado, sem mudança. Não havia cópia desnecessária, e a orientação era não trocar por caminho físico sem validar com provedores reais.
- **Compose:** não houve mudança sem medição de recomposições no aparelho.
- **2×:** só onde há medição comparável (tabela acima). Para navegação e tempo de abertura não há números antes/depois, e não se afirma ganho.
