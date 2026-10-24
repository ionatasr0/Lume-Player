# Onda Explorer 2.0 — Etapa 2 / Onda Player 1.0.1

Base: beta/1.0-revisao, 8e607e63b8fcdff40e8ce9608293a98aac61f177. A main antiga não foi usada. O splash de água, temas, cinco abas e player Beta foram preservados. versionCode 34; assinatura e Media3 1.11.1 permanecem os mesmos.

## Entrega

- Listagem nativa em lotes de até 100 itens/128 KiB, com até dois lotes não confirmados. A bridge confirma cada lote após processá-lo. Cancelamento identifica a consulta e nunca cancela uma importação independente.
- MediaStore filtra o prefixo autorizado na consulta parametrizada, escapando curingas; filtros de escopo permanecem no Android. SAF mantém a validação de pertencimento à árvore. Nenhuma listagem abre os bytes de áudio.
- Corrigido o gate `hasTrack`: fontes temporárias registradas no ExternalOpen agora passam pela verificação da bridge, permitindo que o comando Play alcance o Media3. Antes, o preview era preparado mas a bridge de reprodução ainda podia rejeitá-lo por não estar cadastrado na biblioteca.
- Workers separados para navegador, preview e importação/validação. A faixa escolhida é preparada primeiro; o restante da fila é resolvido em lotes de 40. A fila não é truncada na antiga janela de 1.000 músicas.
- Reproduzir tudo e Aleatório na pasta atual. Recursão de importação continua explícita; as ações de reprodução usam os áudios diretos e filtros atuais. O shuffle captura o conjunto leve completo para evitar favorecer o primeiro lote.
- Navegação não troca a fila em execução. O coordenador tem revisão de Play; respostas antigas não substituem a seleção mais recente. Importar não anexa músicas acidentalmente à fila temporária.
- Pastas salvas em SQLite separado (`onda-explorer.db`), sem registrar músicas. Favoritos antigos do Explorer são migrados de forma aditiva, com marcador apenas após sucesso; pins e IDs legados da biblioteca permanecem intactos. Referências novas podem ser fixadas no Início e removidas independentemente dos originais.
- Cache limitado a oito listagens de até 5.000 itens/2 milhões de caracteres cada. Validade em memória de 15 segundos, invalidada por notificações MediaStore; novo processo revalida a origem. Atualizar ignora o cache. Dados descartáveis e pastas salvas têm tabelas separadas.
- A sessão de pasta é temporária, inclusive quando só contém músicas já cadastradas. Não sobrescreve o bookmark durável web/nativo. Serviço e widgets usam o estado vivo; ao morrer o processo volta a valer a última sessão durável.

## Escopo e limites transparentes

Esta entrega implementa o núcleo funcional da arquitetura, sem migração do LibraryEngine nem mudança na deduplicação por hash da importação. A otimização do hash para importações repetidas, atualização por delta de geração MediaStore, índice persistente de caminhos por linha, cache de metadados/capas e virtualização completa ficam para uma etapa posterior. O cache atual é de snapshots curtos: notificação invalida e provoca nova consulta da pasta, não um merge de deltas. Raízes frias e provedores SAF lentos ainda podem custar uma enumeração completa, com resultado progressivo.

Os descritores leves da pasta continuam em memória durante a listagem/fila; há renderização por páginas de 100, sem afirmar memória constante para bibliotecas ilimitadas. A ordenação é aplicada sobre os itens recebidos e pode estabilizar ao fim da carga. Reproduzir tudo/Aleatório ficam disponíveis após a carga; tocar uma linha já recebida pode iniciar imediatamente, preparando a fila completa por uma leitura independente.

A importação mantém verificação de conteúdo, IDs canônicos, edições, tombstones e a regra de nunca apagar os originais. Não foi adicionada permissão MANAGE_EXTERNAL_STORAGE. Salvar pasta não ativa sincronização automática. Falhas de permissão mantêm o atalho salvo para nova autorização.

## Verificação

Testes de fila do Explorer cobrem primeiro Play antes do segundo lote, 1.205 faixas sem truncamento, Play concorrente, reaproveitamento do ID canônico, shuffle e carga progressiva. O teste DOM cobre lotes antes de done, confirmação, salvar referência e comandos de pasta sem chamar importação. O teste anterior de importação foi atualizado para verificar navegação durante a operação.

Novos testes Robolectric cobrem SQLite/reinício/identidade por volume/cache descartável e listagem grande com contrapressão, Play prioritário e cancelamento. A rodada Android anterior à correção final do gate passou: 277 testes JavaScript, integração JSDOM, compilação, testes Robolectric, lint e assinatura. O resultado final deve ser conferido no Actions do commit entregue. O Chromium local passou 12 combinações de tema/viewport das telas Beta e o fluxo completo do Explorer com 1.105 faixas, navegação concorrente, persistência de pasta/fixação e zero músicas importadas. A ponte nativa nesses testes de navegador é simulada; não prova reprodução física. Testes físicos no Galaxy M34, cartão SD, concessões SAF após reinício e medições p50/p95 continuam pendentes; nenhum número de ganho é afirmado.
