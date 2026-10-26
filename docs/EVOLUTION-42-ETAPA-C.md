# Evolution 42 — Etapa C

26/10/2026 · branch `labs/evolution-42` · base Etapa B `3562d71f5c29189301a384c27dc1690274dbf3d9`.

A Biblioteca existente recebeu reconciliação de linhas por ID e assinatura visual. Ao favoritar ou atualizar uma faixa, os elementos não alterados permanecem no DOM, preservando suas imagens, foco e alvos de toque. O carregamento progressivo continua em lotes; acrescentar um lote não reprocessa todo o prefixo. Atualizações que mantêm o mesmo prefixo preservam a quantidade de linhas já carregadas, evitando recolher a lista durante a rolagem.

O novo módulo está incluído no shell offline e o identificador do cache foi atualizado. A apresentação, os temas e as animações existentes foram preservados. Não houve migração para Compose, alteração do motor de reprodução ou reconstrução de Biblioteca/Pastas. Capas continuam com os problemas e correções reservados à Etapa E.

## Medição pareada

Chromium 153.0.8010.0 headless, Node 24.22.1, viewport 390×844, 2.000 faixas e fila de 1.000 itens. Três processos por versão, alternando antes/depois, sem testes de navegador concorrentes. Originais da Etapa B extraídos por `git archive`; mesmas interações e instrumentação em ambas as versões.

| Operação | Antes | Depois |
|---|---:|---:|
| Favoritar: mediana de 3 ações | 15,3 ms | 7,3 ms |
| Linhas preservadas nessa ação | 0/80 | 79/80 |
| Abrir Biblioteca: mediana de 21 ações | 14,8 ms | 16,0 ms |
| Abrir Pesquisa: mediana de 21 ações | 17,8 ms | 19,1 ms |
| Aplicar pesquisa: mediana de 21 ações | 19,3 ms | 19,6 ms |

O ganho demonstrado é na atualização de favorito, aproximadamente 52% menos tempo síncrono nesse cenário. A navegação não melhorou nessa amostra: apresentou medianas ligeiramente maiores. Não se atribui ganho geral ao aplicativo ou garantia de FPS. São tempos JavaScript; armazenamento/transporte nativos simulados, sem medir paint, RAM/PSS ou tempo físico do MediaStore.

O gesto do player manteve 0 leituras de retângulo, 1 leitura de altura e 24 escritas de estilo para 60 movimentos. A fila preservou nós/foco e a redução de movimento continuou funcionando. Amostras completas em `performance/evolution-42-etapa-c.json`.

## Validação e limites

301 testes JavaScript passaram localmente. O teste de navegador de fluidez recebeu uma verificação obrigatória de identidade das linhas e foco após favoritar; também passou. A regressão legada completa da Biblioteca passou. O teste unitário novo cobre edição, reordenação, remoção, esvaziamento e foco de linha não alterada.

Commit de implementação: `9079e6579520b2b6ce7187046f854513be1b1002`.
CI: https://github.com/ionatasr0/Onda-Player/actions/runs/40339340271 — aprovada: compilação debug/release, testes nativos, lint e dez scripts de navegador.

A assinatura ainda é calculada para as linhas renderizadas. Mudanças de ordem/índice podem recriar as linhas afetadas. Não foi introduzida virtualização completa nem cache persistente de agrupamentos; essas mudanças exigem medição própria e invalidação segura. Animações decorativas adicionais não foram acrescentadas.

A validação física de rolagem/âncora durante inserção e exclusão, acessibilidade, temas no M34, memória, FLAC/MP3 e reprodução em segundo plano permanece pendente. Os testes automatizados não substituem essa validação.

A Etapa D requer autorização da InterBus.
