# Onda Labs e gerenciamento — entrega experimental

## Base auditada

- `novo-onda` remota: `b462ff231567011fe0401000b5e3102f77e3b7c2`.
- Base mais recente da entrega anterior: `codex/ressurreicao-novo-onda`, commit `3b055a3d98f429c368c0bbccd35485837f1cb124` (PR #34).
- Trabalho atual: `codex/labs-interfaces-pcm`, descendente dessa entrega. Sem importar arquivos das branches antigas.
- Kotlin/Compose, Media3 1.11.1, MediaSessionService e decodificador FLAC Kotlin continuam existentes. Não foram reconstruídos o player, o decodificador nem a saída AudioTrack administrada pelo Media3. Sem JavaScript, WebView, JNI próprio ou libFLAC.

## Etapa 1 — interfaces e arquivos

Referência Figma: arquivo `IoJies8sQkTJMFqeyWURHY`, frames `4:2` (Opções da pasta) e `4:42` (Opções da música). Implementação Compose com tipografia Inter existente, tokens locais de cor, conteúdo responsivo, capas e metadados reais. Os quatro frames de playlist do arquivo estão fora deste escopo.

As capturas dos testes, em 390 × 844, ficam em `app/build/reports/management-screens/`. Elas foram inspecionadas contra as imagens do Figma. Capas e metadados são dinâmicos; as imagens das músicas não são recursos estáticos do protótipo. Nenhuma imagem da tela foi usada como interface do app.

- Música: tocar a seguir, fim da fila, favoritos, playlist, álbum, artista, abrir pasta, compartilhar via chooser Android, detalhes técnicos, excluir com confirmação e acesso ao OndaMix mais abaixo na rolagem. O menu também fica acessível pelo player.
- Pasta: resumo e três faixas de prévia, tocar/aleatório, inserir toda a pasta na fila, mover, renomear, favoritar, compartilhar as faixas listadas, fixar/desafixar na Home e detalhes.
- Mover/renomear: primeiro autorizar a pasta que contém a origem; depois selecionar o destino, quando necessário. A operação é do DocumentsProvider, inclui subpastas e arquivos não musicais e não faz cópias manuais ou sobrescrita de destinos existentes.
- Exclusão: confirmação explícita no app; Android 11+ usa `MediaStore.createDeleteRequest`, Android 10 trata consentimento recuperável e Android 8–9 solicita escrita legada quando necessária. Cancelar não exclui nem remove referências. A limpeza só ocorre depois de conferir que o arquivo não está mais no MediaStore.
- Referências: atualiza IDs nas playlists, favoritos, contagens, recentes, fila e retomada, além dos caminhos fixados/favoritados e rotas abertas. Mantém ocorrências repetidas na retomada, posição e ordem do aleatório. Durante o ajuste do player, a persistência da fila é agrupada para evitar gravações repetidas e contagens artificiais de reprodução.
- Registro persistente antes da operação nativa e antes do consentimento de exclusão. Em caso de encerramento do processo, a recuperação apenas reconcilia o resultado já ocorrido; não repete exclusões ou movimentações automaticamente. Falha de indexação após mover mantém o registro para Tentar novamente.
- I/O, MediaScanner e persistência durável ocorrem fora da thread principal. As alterações do Player são feitas na thread exigida pelo Media3. A faixa atual é pausada se pertencer à pasta que será movida ou renomeada.

### Limites do seletor

Movimentação e renomeação são suportadas pelo provedor local `ExternalStorageProvider` quando ele oferece a operação nativa e os diretórios necessários podem ser autorizados. Destinos existentes são recusados. Android pode impedir acesso a raízes, Download e Android/data, ou recusar movimento entre volumes; o app relata a recusa e não contorna as permissões nem implementa uma cópia seguida de exclusão como alternativa. Provedores de nuvem não fazem parte da biblioteca MediaStore desta versão.

## Etapa 2 — efeitos reais

Pipeline: decodificação existente → PCM16/float (com conversões PCM8/24/32 quando presentes) → EQ/graves → Crossfeed → Reverb → saída Media3. A velocidade continua sendo administrada pelo motor atual. Buffers somente de leitura são copiados para um buffer reutilizável; escritas parciais não processam o mesmo áudio duas vezes.

- **Reverb:** quatro filtros comb amortecidos em paralelo e dois all-pass por canal, pré-delay, mistura suavizada e feedback relacionado ao tempo de decay. Controles: mistura 0–60%, decay 0,2–8 s, amortecimento 0–95%, pré-delay 0–80 ms. Presets Sala, Estúdio e Hall.
- **Crossfeed:** filtro passa-baixas e atraso entre os canais estéreo, com mistura normalizada e suavizada. Controles: intensidade 0–60%, corte 300–1500 Hz e atraso 0,05–0,80 ms. Presets Suave, Natural e Intenso. Mono e multicanal não são misturados pelo Crossfeed.
- Ambos começam desligados. Controles, estados e presets escolhidos persistem; combinações personalizadas podem ser salvas, renomeadas, recuperadas e excluídas.
- Buffers de delay são alocados na configuração e reutilizados; não há alocação de listas por amostra. Processamento ocorre na thread de reprodução, sem arquivos ou preferências de disco no laço PCM.
- Seek/flush, descontinuidade e mudança de fluxo limpam a memória dos filtros. Não há cauda da faixa anterior invadindo a seguinte. Não se acrescenta silêncio extra ao final da fonte para prolongar a cauda.
- Bit-perfect suspende todo o estágio, inclusive Reverb/Crossfeed, preservando os parâmetros para quando for desligado. Os testes verificam igualdade byte a byte nesse bypass. Isso não transforma a saída do Android em USB exclusivo nem garante a configuração do mixer/DAC.
- Prévia e exportação OndaMix compartilham o estágio de efeitos. Os parâmetros são copiados dos Labs ao abrir a tela e os dois efeitos podem ser ligados/desligados na versão. Os arquivos originais continuam somente para leitura. WAV16, limite RIFF e interpolação de velocidade mantêm as limitações documentadas da entrega anterior.

## Etapa 3 — validação

Gates: `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`. Lint bloqueia erros. O workflow só publica `Onda-APK` depois da etapa de compilação aprovada; logs, XML de testes, relatório de lint e capturas são publicados em `Onda-verificacao`.

Resultado local aprovado: **52 testes, 0 falhas, 0 erros e 0 ignorados**; lint com **0 erros/fatais**, 36 avisos e 1 hint(s). Compilação completa aprovada e assinatura do APK verificada. Versão `2.0.2-labs-interfaces-experimental`, código 52.

A suíte cobre os testes anteriores e os novos fluxos: renderização e ações dos dois menus, validação de caminhos, consentimento/cancelamento, verificação de remoção no MediaStore simulado antes de limpar referências, movimentação/renomeação em provedor simulado com subpastas e conteúdo não musical, colisão e recusa, recuperação após falha de indexação, remapeamento do Player real sem preparar áudio, ordem do aleatório, impulsos/caudas, decay, mono/multicanal, taxas de amostragem, valores inválidos, persistência, efeitos simultâneos, buffers FLAC16/24 decodificados, escritas parciais, seek e troca de fluxo, bypass bit-perfect e efeitos gravados no WAV.

### Validação prática pendente

O ambiente não tem dispositivo Android ou KVM. Testes Android usam Robolectric API 28; eles não comprovam audição, latência nem o comportamento do seletor e consentimento de cada fabricante.

1. Android 8–9, 10 e 11+: excluir/cancelar, negar permissão, encerrar o processo durante consentimento e conferir arquivo, playlists, favoritos e fila.
2. Autorizar origem e destino reais, mover/renomear pastas com FLAC, subpastas e arquivos extras; conferir hashes e caminhos, duplicidade de destino, volumes diferentes, recusa e reinicialização. Conferir a rota aberta, a origem da fila e retomada após fechar o app.
3. Reproduzir FLAC16 e FLAC24, MP3/AAC; ativar EQ31 + Reverb + Crossfeed + velocidade; buscar posição, mudar faixa e verificar ausência de caudas antigas, estalos, travamentos e perdas de fila.
4. Selecionar bit-perfect e confirmar suspensão dos efeitos e velocidade; desligar e confirmar restauração dos ajustes.
5. Ouvir com fones estéreo, testar mono/multicanal e presets após encerrar o processo. Comparar a prévia com o WAV OndaMix salvo.

A aprovação funcional em aparelho permanece pendente, mesmo com os gates automáticos aprovados.
