# Onda Player — build 44

## Base e resultado

- Branch: `labs/build44-home`.
- Base exata: `a7431834efef5b35ee346b30f9780be94f14b690`, relatório verificado da build 42. Código da build 42 compilado em `67ea9d656501a308f79cee9204f965b65a78eb0b`.
- A estabilidade no aparelho foi informada pelo usuário; a documentação da base registra CI aprovada em https://github.com/ionatasr0/Onda-Player/actions/runs/40213180502.
- Android 1.0.3, **versionCode 44**; shell 1.9.7. Preparação para 1.0.4, sem reconstruir biblioteca, Explorer ou player.
- Não incorpora commits da build 43. Sem merge na main ou nas branches anteriores.

A Home segue a referência aprovada `101325.png`: OLED, verde-lima, logo/busca, saudação por horário, grade de duas colunas, fixados editáveis, acesso ao Labs e miniplayer integrado à navegação. O nome vem do perfil, a contagem das referências disponíveis preservadas e os recentes do histórico real. Nenhum cartão da referência ou número de músicas é embutido como dado fictício. Uma instalação vazia apresenta instruções para começar em Pastas.

## Remoção e preservação

Retirados o motor Java da biblioteca, o catálogo/coordenador/worker MediaStore em Kotlin e a interface antiga com coleção, filtros, telas de álbuns/artistas, pin picker e sincronização. A ponte nativa e os callbacks de lifecycle do motor também saíram. A aba Biblioteca abre um aviso de reconstrução funcional com botão para Pastas.

O Explorer recebeu um host próprio, separado da Biblioteca. Sua mesclagem de metadados foi extraída para `preserved-media.js`; reprodução direta, filas temporárias e pastas salvas continuam existentes. Busca temporária só consulta referências já disponíveis, sem varrer armazenamento.

Playlists, favoritos, histórico, vínculos, banco SQLite legado, IndexedDB, preferências e grants não são apagados. O editor e menu de playlists usados pelo player permanecem; a antiga navegação visual da coleção foi retirada. Os novos fixados da Home não sobrescrevem `onda:library-pins`.

Media3, PlaybackService, o motor Kotlin, player expandido, letras, Audio Lab, temas e configurações permanecem na base 42. A Home usa o shell web desta base; não se migrou a Activity principal para Compose. Os componentes Compose existentes foram preservados.

Contratos e dados para 1.0.4: [BUILD44-ARCHITECTURE.md](BUILD44-ARCHITECTURE.md). Relação completa de arquivos adicionados, modificados e removidos: [BUILD44-CHANGES.txt](BUILD44-CHANGES.txt).

## Capturas

- [Home sem músicas](qa/build44/home-empty.png).
- [Home preenchida com dados isolados de teste](qa/build44/home-populated-test-data.png). Os títulos e registros desta captura são fixtures da suíte, não dados incluídos no APK.

## Validação

| Verificação | Resultado |
| --- | --- |
| Testes JavaScript / regras / JSDOM | 285 aprovados, 0 falhas, 0 ignorados |
| Testes nativos Robolectric/JVM | 207 aprovados, 0 falhas, 0 erros, 0 ignorados |
| Compilação debug e release | Aprovada pelo Gradle wrapper 8.13 e `build.py` |
| Assinatura do APK e zipalign | Verificados; mesma chave de teste do projeto |
| Limite entre variantes | Compose Lab somente no debug; tela nativa de informações em ambas |
| Lint debug | 0 erros, 67 avisos |
| Home / cinco rotas / busca / fixar e editar / player expandido | Aprovados no Chromium 141, transporte nativo simulado |
| Tamanhos e temas | 320×740, 390×844, 780×1000 e 844×390, nos três temas; sem overflow horizontal |
| Explorer e fila temporária | 1.105 faixas, navegação concorrente, pin, reinício e ausência de importação/restart indevido no teste |
| Preservação de dados | Banco legado e prefs após criar/recriar Activity; playlists com IDs ausentes, favoritos, old pins e opt-out no navegador |
| Assets entregues | Comparados byte a byte com o APK final; módulos da biblioteca removidos ausentes do pacote |

A suíte Media3 usa fixtures MP3 e FLAC e renderizador de teste; inclui serviço/notificação e a regressão de retorno entre telas. Isso verifica integração automatizada, não áudio acústico. O navegador confirma envio dos IDs MP3/FLAC ao transporte, sem alegar reprodução física. O teste standalone do antigo catálogo e suas asserções de UI foram retirados com o subsistema; as regras e testes de preservação, Explorer e playlists do player foram mantidos e adaptados.

[Resultados de navegador](qa/build44/browser-results.json), [desempenho do Explorer](qa/build44/explorer-performance.json) e [validação/checksum](qa/build44/validation.json). A medição de 100/1.000/5.000 entradas é do DOM com bridge simulada; não representa MediaStore físico, taxa de quadros ou latência de áudio.

## APK

`Onda-Player-1.0.3-Build44.apk` — SHA-256:

`81eba029998931002f0e0232e1d2c31c771bf0f1c3ec52b0029db14b6d2c84bc`

## Pendências de validação e 1.0.4

- Testar no Galaxy M34 e em outro Android: MP3/FLAC reais, segundo plano/tela bloqueada, notificação, miniplayer, player, letras, permissões e SD.
- Conferir proporções e fluidez na WebView real e medir frames/traces antes de prometer 60 FPS.
- Para 1.0.4, decidir o novo catálogo e sua migração sem perder IDs, capas, playlists ou favoritos. A reconstrução não foi iniciada nesta build.
