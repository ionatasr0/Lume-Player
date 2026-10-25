# Onda Explorer 3.0 — Etapa 2: fluidez e diagnóstico da reprodução

Base funcional: `c793f756adeb518397865903b3e39fd2b2bf19ea`, da `labs/onda-objetivo3`.
Branch: `feat/onda-explorer-3`. Android 1.0.3, build 40. Shell web 1.9.4.

## Mudança implementada

Ao chegar cada lote do armazenamento, a lista recriava inclusive as linhas que já estavam visíveis. Agora o Explorer mantém as linhas inalteradas, suas imagens, foco e alvo de toque. Só insere, move ou remove as linhas que mudaram. O cache é restrito à página visível e é descartado ao navegar.

Busca, ordenação, filtros, favoritos, adição explícita e “Mostrar mais” mantêm o comportamento atual. Os dados são reconsultados normalmente; nenhuma verificação de URI ou permissão foi retirada para ganhar tempo. Reprodução direta e fila temporária usam o mesmo ExoPlayer, decoder e Audio Lab.

## Medição anterior à otimização

Chromium 153.0.8010.0, viewport 390×844, 30 repetições por tamanho de pasta. Executado o módulo de interface real; armazenamento e reprodução são doubles explícitos. Medimos tempo de processamento dos lotes e inserções no DOM. Não são medidas de reprodução física ou do Galaxy M34.

| Arquivos | Mediana anterior | Mediana alterada | p95 anterior | p95 alterado | Linhas inseridas antes → depois |
|---|---:|---:|---:|---:|---:|
| 100 | 21,9 ms | 8,0 ms | 28,9 ms | 12,1 ms | 300 → 100 |
| 1.000 | 99,2 ms | 26,5 ms | 253,1 ms | 45,2 ms | 1.200 → 100 |
| 5.000 | 606,4 ms | 300,7 ms | 771,5 ms | 376,9 ms | 5.200 → 100 |

O tempo total soma o processamento de todos os lotes recebidos, sem incluir I/O de armazenamento nem esperar renderização física da tela. Nenhum resultado garante 60 fps no Android. As repetições, durações de cada lote e ambiente estão em `docs/performance/explorer3-browser-{baseline,stage2}.json`. A estabilidade dos nós é uma evidência determinística adicional à variação de tempo.

Reproduzir: executar `tests/integration/explorer3-performance-browser.cjs`, usando `ONDA_UI_BASE` para a árvore anterior, `ONDA_UI_BASELINE=1` para desabilitar as asserções da otimização e `ONDA_EXPLORER_REPORT` para guardar as amostras. `ONDA_CHROMIUM` aceita executável local; na CI usa o Chromium instalado pelo Playwright. O teste também verifica busca, identidade das linhas e foco de teclado após streaming. As primeiras amostras acima foram coletadas antes de acrescentar a asserção explícita de foco ao harness; não comparar rodadas de máquinas distintas como ganho de produto.

## Diagnóstico no Android

Código novo em Kotlin: `ExplorerPlaybackTrace.kt`. Mantém no máximo 30 tentativas em memória, sem gravar caminhos, nomes ou URIs. Mede separadamente:

- WebView: toque no Explorer → envio do comando Play, com `performance.now()`.
- Nativo: entrada da ponte → enfileiramento/início/fim do preview, recebimento do comando, serviço, construção da timeline, READY e primeiro evento `onAudioPositionAdvancing`.

Os tempos de WebView e Android têm relógios distintos. Não são subtraídos ou somados entre si. O marco nativo começa na entrada da ponte, depois do toque. A medição do player usa eventos reais do Media3; READY e audioAdvancing não provam que o som já saiu do DAC ou Bluetooth.

As linhas ficam no diagnóstico existente de reprodução, tanto na WebView quanto na tela Compose. “Copiar diagnóstico” na tela cheia inclui as amostras brutas de até 30 tentativas. Sem evento, exibe que a medição ainda não existe; não inventa um tempo. Tentativas que não iniciam áudio e retomadas da mesma faixa podem continuar sem evento audioAdvancing. Não interpretar ausência como zero.

O token de correlação acompanha apenas o primeiro Play da fila. Não é gravado nos registros da biblioteca nem enviado como metadado de cada MediaItem. Comandos seguintes sem token encerram a seleção de medição anterior. Eventos atrasados anteriores à seleção e eventos de outra faixa são rejeitados pelo registrador. O relatório desaparece ao encerrar o processo.

## Validação e limites

- 293 testes JavaScript passaram localmente, incluindo preservação da fila, cancelamento, abertura progressiva, busca/favoritas e sincronização de letras.
- Integração JSDOM do fluxo nativo passou.
- Regressão real no Chromium: Explorer com 1.105 faixas, navegação durante reprodução, fila completa, favoritos e reinício, sem importação ou reinício indevido do transporte.
- Testes novos: correlação enviada apenas no primeiro Play; amostras limitadas, relógio monotônico e eventos obsoletos; fixture de paridade das linhas WebView/Compose; foco durante listagem.
- CI do código `62f138e0bb0235818a597afe00f5546e3907bc1c`: https://github.com/ionatasr0/Onda-Player/actions/runs/40200448167 — jobs APK e browser aprovados.
- Gradle: 195 testes nativos passaram, 0 falhas e 0 ignorados, incluindo os 3 novos do registrador; compilação e empacotamento concluídos.
- Lint debug: 0 erros, 68 avisos e 1 nota. Os avisos não foram tratados como ausência de problemas nem ampliaram o escopo desta etapa.
- APK build 40: SHA-256 `2642c077f5d7d77a48a1d2c1578134522d42962f841627f4d7d0990d56e3962c`; hash conferido após baixar o artefato da CI. A validação documentada aqui corresponde ao SHA de código acima; este relatório pode ter um commit posterior de documentação.

**Medição física pendente:** não há aparelho/emulador disponível neste ambiente. Ainda não medimos toque → som no M34 nem comparativo cronometrado com Musicolet. Por isso não foram feitas alterações no decoder, nas consultas de validação ou na reconciliação Media3 com base em hipóteses. Esta é uma build experimental de fluidez e instrumentação; o aceite de latência da Etapa 2 depende do teste físico previsto na auditoria.

## Roteiro no M34

1. Instalar por cima da 1.0.3, mantendo assinatura e biblioteca. Confirmar build 40.
2. Abrir pasta grande, rolar, buscar, tocar antes de terminar a leitura e navegar para outra pasta enquanto toca. Conferir “Reproduzir” e “Aleatório”, ordem completa e troca manual da fila.
3. Testar MP3 e FLAC 16/24 bits no armazenamento interno e SD/SAF quando disponíveis; repetir com normalização e Audio Lab ligados/desligados, sem mudar mais de um fator por série.
4. Em Configurações → Seu som → Diagnóstico da reprodução → Tela cheia, copiar diagnóstico após uma série de toques. Guardar saída, SO, WebView, estado de cache e tamanho de pasta junto das amostras.
5. Conferir falha de permissão/arquivo ausente, retorno do background, notificação, pausa, seek e que tocar não adiciona faixas à biblioteca.
6. Para aceite de latência, executar as 30 repetições e medição acústica da auditoria; relatório do Media3 sozinho não substitui captura da saída física.

Letras automáticas, atalhos Android e mover músicas permanecem nas Etapas 3 e 4. Esta entrega não os declara implementados.
