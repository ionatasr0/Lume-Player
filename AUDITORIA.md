# Auditoria da branch codex/secagem-total

A revisão compara o código com a ponta de `labs/efeitos-2` em `52efe1f`. Cada etapa tem um commit. Os resultados de compilação e as medições acompanham os APKs.

| Item | Situação | Resultado da verificação |
|---|---|---|
| B1 | Corrigido | O controlador era liberado em `onStop`. A Activity mantém a sessão enquanto está fora da tela e libera o controlador ao ser destruída. |
| B2 | Corrigido | Erros de arquivo, contêiner ou decodificação podem avançar na ordem atual, inclusive no aleatório. O fallback FLAC tem prioridade. A recuperação termina no fim da fila. |
| B3 | Corrigido | A reabertura acontece só quando muda a exigência de formato de saída. Mudanças próximas são agrupadas em 150 ms, com espera por `STATE_READY` e preservação da posição. |
| B4 | Refutado | O código 7 pode representar 65.536 na leitura bruta, mas o máximo aceito no formato FLAC é 65.535. O limite foi mantido e coberto por teste de rejeição. |
| B5 | Corrigido | O deslocamento LPC negativo passou a gerar erro explícito antes de calcular a previsão. |
| B6 | Corrigido | O seletor de playlists ganhou rolagem com os mesmos itens e ações. |
| B7 | Corrigido | Uma playlist vazia usa o marcador sem álbum, evitando colidir com um ID do MediaStore. |
| E1 | Corrigido | O ciclo de 150 ms roda quando há reprodução ou timer ativo. |
| E2 | Corrigido | O widget agenda a próxima linha segundo a posição e a velocidade. Reavalia em mudanças da faixa, play/pause, busca ou velocidade. Com pulo de silêncio ativo, mantém uma espera de até 500 ms para cobrir saltos ainda sem evento do Media3. |
| E3 | Corrigido | Os relógios de interface acompanham o estado STARTED da Activity. O contador do timer atualiza com seu menu aberto. |
| E4 | Corrigido | As barras da etiqueta mantêm a aparência parada em pausa e animam só com reprodução, interface visível e animações habilitadas. |
| E5 | Confirmado em parte, otimizado | A fila já salvava o arraste ao soltar. Eventos próximos da timeline passaram a compartilhar uma janela de persistência de 300 ms. Saída da tarefa ou serviço ainda força o salvamento. |
| F1 | Corrigido | O Labs atualiza o DSP de imediato, agrupa gravações em 250 ms e limita o EQ do sistema a alterações relevantes com janela de 40 ms. Saída da Activity e backup gravam ajustes pendentes. |
| F2 | Corrigido | O controlador reaproveita fila e índices futuros quando os dados correspondentes permanecem iguais. Eventos sem efeito sobre o estado exibido dispensam a atualização. |
| F3 | Corrigido | Início observa o álbum, a etiqueta observa o estado de reprodução e as linhas observam o próprio destaque. |
| F4 | Corrigido | O desfoque mantém a linha ativa nítida e atua em até quatro vizinhas. O restante mantém a hierarquia por cor. |
| F5 | Corrigido | Posição, escala e interpolação de cor das abas são lidas nas fases de posicionamento, transformação e desenho. |
| F6 | Corrigido | Ordenações e listas derivadas usam memoização. A lista de adicionadas atualiza na próxima expiração enquanto visível. |
| F7 | Corrigido | A transição compartilha a identidade da capa no cache do álbum, com busca por faixa quando falta a capa. |
| F8 | Corrigido | O progresso do miniplayer atualiza no desenho, sem recalcular a largura como layout. |
| F9 | Corrigido | O decodificador reutiliza 32 coeficientes LPC e usa apenas a ordem efetiva. Os testes comparam as amostras após trocar a ordem do preditor. |
| V1 | Corrigido | A capa da coleção em paisagem fica centralizada e limitada a 52% da altura da janela informada ao app. |
| V2 | Confirmado em parte, corrigido | Busca geral, progresso, sliders e EQ do Labs usam o destaque de maior contraste. O cursor da busca de coleção já é desenhado sobre o campo escuro e mantém o destaque original. |
| V3 | Corrigido | O botão de fila usa o mesmo fundo circular dos controles vizinhos. A camada escura adicional foi retirada. |
| V4 | Corrigido | Texto e selo compartilham os dados e a formatação da taxa FLAC, com rótulos próprios em cada espaço. |
| M1 | Removido | `SeekBar` antiga. A `WaveSeekBar` permanece em uso. |
| M2 | Removido | Cores `Glass` e `Dock`, sem referências a partir da interface. |
| M3 | Removido | Família e arquivo Inter Tight, sem referência nos estilos ativos. |
| M4 | Removido | Estado e diálogo de criação inacessíveis. O editor de playlists e o diálogo de renomear continuam ativos. |
| M5 | Removido | `gentle`, `drawTopLine`, `Sort`, `Phone`, `Toasted`, `clearManual`, `hasManual`, `moveItem`, `readLongSigned`, `lastFrameBytes` e dois auxiliares exclusivos do contador de bytes. |
| M6 | Removido | Comentário duplicado que descrevia os temas de forma desatualizada. |

## Achados durante a revisão

- O decodificador FLAC podia tratar bits desperdiçados inválidos e partições não divisíveis como dados de áudio. Esses casos agora geram erro de decodificação.
- O relógio do karaokê interpolava como se a reprodução estivesse sempre a 1×. Agora usa a velocidade do player e se ancora novamente após buscas e mudanças de velocidade, inclusive ao buscar pausado.
- O Media3 pode adiantar a posição após pular silêncio antes de anunciar a descontinuidade. O relógio do widget mantém o limite de 500 ms nesse modo para preservar o comportamento anterior.
- O lint encontrou usos de APIs experimentais do Media3 sem opt-in e um BOM invisível no fonte do parser de letras. Os opt-ins ficaram no escopo dos usos e o BOM passou a ser representado por um escape equivalente.
- O formato de retomada existente guarda até 2.000 IDs e o indicador de aleatório. A sequência sorteada exata só existe durante a sessão. Essa limitação antecede a auditoria.

Referência do limite FLAC em [format.h da Xiph](https://github.com/xiph/flac/blob/master/include/FLAC/format.h).
