# Kotlin + Jetpack Compose — sequência de execução

Branch: `labs/audiotrack-engine`.
Base auditada: `fb12afb94e1d66a801fdbd734d86db86cbc11b2d`.

Regra: substituir, testar e só depois remover o legado. Ausência de JavaScript não é critério de sucesso por si só.

| Etapa | Prioridade | Situação desta entrega |
| --- | --- | --- |
| 1. Playlists e persistência | Crítica | Editor grava e exclui diretamente pelo Kotlin/SQLite; validação automática e teste no aparelho são os critérios de aceite. |
| 2. Letras .lrc e sincronização | Crítica | Caminho ativo do player usa armazenamento/importação Kotlin, descoberta local e apresentação Compose; validação automática e teste no aparelho são os critérios de aceite. |
| 3. Biblioteca, pastas e gerenciamento musical | Alta | Auditar os comandos ainda enviados pelos hosts Compose à WebView; manter LibraryEngine, identidades, permissões e referências existentes. Não concluída por esta entrega. |
| 4. Player, miniplayer, fila e gestos | Alta | Superfícies principais já são Compose. Falta encerrar dependências de navegação/projeção da shell após regressão. Não concluída por esta entrega. |
| 5. AudioLab, equalizador e ferramentas | Alta | Ferramentas do player já têm orquestração nativa; AudioLab e painéis legados exigem migração individual com paridade. Não concluída por esta entrega. |
| 6. Configurações, aparência e animações | Média | Persistência e aplicação de preferências ainda têm caminhos na shell. Migrar depois das funcionalidades de maior prioridade. Não concluída por esta entrega. |
| 7. Remoção de JS obsoleto e regressão | Final | Não executada. Arquivos de compatibilidade permanecem disponíveis até a validação das substituições e dos seus consumidores. |

## Etapa 1

- `NativePlaylistRepository`: mantém ordem, IDs e capa; importa referências pelo NativeExplorer existente e só confirma a playlist completa.
- `PlayerLibraryStore`: grava playlist e metadados importados numa transação; controla revisões de edição e exclusão. Uma edição antiga não recria uma playlist excluída.
- `ComposePlaylistHost`: salva sem `evaluateJavascript`, `fetch`, Blob ou IndexedDB. A shell recebe somente aviso para atualizar a projeção.
- Importações nativas sobrevivem a projeções antigas do catálogo e a falhas do espelho IndexedDB. Exclusões explícitas continuam removendo seus vínculos.
- O primeiro carregamento do IndexedDB continua necessário para migrar playlists antigas com segurança. Ele não foi removido nem marcado como descartável.

## Etapa 2

- `NativeLyricsStore`: abre LRC/TXT com ContentResolver, decodifica UTF-8/UTF-16/Latin-1 e guarda a escolha no armazenamento privado usando AtomicFile.
- `LyricsRepository`: leitura cancelável, cache limitado e descoberta do LRC vizinho somente com permissão de pasta válida.
- `NativePlayerTools`: rejeita respostas de solicitações antigas, inclusive na sequência A → B → A, e mantém o ajuste de sincronização por faixa.
- `PlayerLyricsPanel`: seleção da fonte ignora arquivos sem versos válidos; relógio segue posição, pausa, seek e velocidade do serviço. Não mantém relógio periódico para letra sem timestamps.
- A permissão de áudio do MediaStore não concede acesso aos arquivos de texto vizinhos. Sem autorização SAF, a interface explica como autorizar a pasta ou escolher o LRC diretamente.

## Validação

`npm test` cobre regressão da shell e compatibilidade. `build.py` executa testes unitários de Labs **e Standard** e o lint da Labs; o workflow também compila a Standard e verifica seu isolamento de JNI/libFLAC.

Testes novos: salvamento sem navegador, ordem/capa após reabrir o banco, concorrência, exclusão, importação incompleta, rollback transacional, projeção atrasada do catálogo, LRC UTF-16, persistência da letra e preservação do texto anterior após gravação inválida.

Teste de aceite no aparelho antes da limpeza final:

1. Criar playlist a partir da Biblioteca e de Pastas, com capa própria e capa do Onda; fechar o app, reabrir e conferir nome, ordem e capa.
2. Editar, reordenar, remover faixas e excluir somente a playlist. Conferir os arquivos originais e as demais playlists.
3. Escolher LRC manualmente, fechar/reabrir, trocar A → B → A rapidamente, pausar, fazer seek e testar slowed/speed up.
4. Conferir LRC vizinho com pasta autorizada e o comportamento com permissão revogada.
5. Reproduzir FLAC nativo na Labs e repetir a reprodução básica na Standard.

O motor FLAC/JNI, AudioTrack e as fontes específicas das variantes não são alterados nesta entrega. Nenhum JS foi excluído. As etapas 3–7 continuam pendentes.
