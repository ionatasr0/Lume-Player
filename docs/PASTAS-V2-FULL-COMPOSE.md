# Pastas V2 Full Compose

Base: `labs/refinamento-final-v2`, `f4da3aeb36015cb40c99f8a9a1553c67602c21f3`, árvore limpa antes de iniciar. Branch isolada: `labs/pastas-v2-full-compose`. A referência anterior continua recuperável nesse commit; nenhuma outra branch foi sobrescrita.

## Auditoria e referências

A implementação anterior era `android-explorer.js`/CSS e a árvore de pastas em `app.js`, apoiada em NativeExplorer, ExplorerRepository, MediaStore, SAF e NativeMusicFiles. Permissões: READ_MEDIA_AUDIO ou READ_EXTERNAL_STORAGE nas versões antigas; ACTION_OPEN_DOCUMENT_TREE, grant persistente e validação de pertencimento à árvore. Nenhuma nova permissão de armazenamento.

O ZIP anexado foi inspecionado antes das alterações. Seu README identifica um protótipo; `PastasV2.dc.html` contém o desenho descartado com busca e Favoritadas/Todas/No aparelho. As duas imagens fornecidas na conversa prevalecem: lista definitiva com Interno/Cartão SD, card global, diretório e mosaicos; depois, a tela interna com voltar/caminho/menu, mosaico grande, informações, Tocar/Aleatório/estrela e faixas.

A Home, a Biblioteca, o miniplayer, o player expandido e a navegação inferior atuais foram preservados. A barra inferior do protótipo não foi recriada: a tarefa exige reutilizar a navegação existente.

## Implementação e preservação

- `PastasRepository`: adaptador Kotlin para o mesmo NativeExplorer da Activity. Usa seus pedidos canceláveis, streaming de lotes e acknowledgements. Não há um segundo leitor de armazenamento, banco musical ou motor de áudio.
- `PastasIndexBuilder`: grafo de diretórios e faixas, com identidade por volume/caminho e por documento. MediaStore e SAF sobrepostos não duplicam o mesmo arquivo na contagem nem na lista global. Volumes distintos conservam arquivos de mesmo nome. Diretórios vazios e arquivos comuns continuam disponíveis via SAF.
- `PastasViewModel`: StateFlow, projeções/ordenação/filtros fora da thread principal, proteção contra leituras antigas e histórico por armazenamento. SavedStateHandle mantém o destino; SaveableStateHolder conserva a rolagem por diretório. Atualizações mantêm o conteúdo anterior enquanto revalidam o armazenamento.
- `PastasScreen`: Foundation/Canvas, OLED preto, Inter/Inter Tight, seletores, card global com quantidade real, diretório, mosaicos ou ícones, estrelas, estados vazios/erro/permissão. A tela interna também é Compose. Pastas mistas mostram músicas e subdiretórios. Os menus conservam busca, ordem, todos os arquivos/áudio/FLAC, importação, fila, atalhos, compartilhamento e informações.
- `PastasArtwork`: cache decodificado limitado a 8 MiB, coalescência, leituras assíncronas e cancelamento de pedidos sem observadores. Reutiliza AudioArt para capa embutida, qualidade de 512 px quando disponível, miniatura do sistema, limite de decodificadores e expiração de falhas. Sem copiar arquivos de áudio.
- `ComposePastasHost`: viewport nativo com recorte e passagem de toque para a navegação atual, miniplayer existente acima dele, resposta nativa ao Voltar e observadores de MediaStore/árvores autorizadas com debounce. A tela fica ativa por padrão, sem switch experimental.
- `android-compose-pastas.js`: só comunica visibilidade e geometria do shell; não fornece conteúdo nem renderiza diretórios. A interface antiga fica oculta e inerte, inclusive atrás dos diálogos de gerenciamento. O runtime web sem ponte Android mantém sua implementação web.
- Comandos de reprodução, importação e playlists reutilizam os controladores existentes. As seleções viajam em lotes de 40; serialização e preparação ficam fora da thread principal, com entrega sequencial ao WebView. O gerenciamento/diálogo de playlists e faixas já existente foi conservado como fluxo secundário; a nova tela, menus de Pastas e navegação por diretórios não são renderizados por HTML.
- Abrir ou navegar em Pastas não envia Play/Seek/Pause. Somente uma ação explícita forma ou altera a fila existente. Reprodução normal/aleatória usa a identidade canônica quando já conhecida pelo controlador e o preview temporário existente para arquivos não importados. O menu oferece também reprodução apenas da pasta, além do conjunto com subpastas.

## Estrela, inclusão e fixação

O estado visual combina a seleção persistida no Explorer e as pastas configuradas no Library Engine. Os eventos reais do Engine atualizam a apresentação. Retirar uma raiz que esteja configurada no Engine remove sua configuração por `removeFolder`, preservando os documentos e as faixas já adicionadas. Uma raiz SAF já autorizada, quando incluída pela estrela, pode ser registrada no mesmo Engine; não é solicitado novo acesso nem alterada a configuração de recursão do Engine.

A auditoria mostrou que `ExplorerRepository.saved` também armazena atalhos fixados. Foi necessário acrescentar um campo JSON opcional `included`: novo registro criado apenas por Pin recebe false; Save recebe true; Pin sobre uma inclusão a preserva. Registros antigos sem o campo conservam seu significado anterior. Não há alteração de schema, reset ou migração destrutiva. A estrela é atualizada quando o salvamento real termina, antes do fim da importação.

A regra anterior de desfavoritar foi mantida: retirar a seleção da pasta não apaga músicas nem originais. Importação recursiva, deduplicação, IDs, tags editadas, favoritos de músicas e playlists continuam com seus donos atuais. Arquivos sem duração legível são indicados como indisponíveis/parciais; números do mockup não são utilizados.

## Validação e limites

Resultados finais, APK e hashes registrados abaixo após a compilação. As capturas em `app/build/reports/pastas-v2/` foram inspecionadas contra as duas referências. Elas usam capas sintéticas para verificar geometria; não equivalem a uma instalação com a coleção musical do usuário.

| Área | Evidência executada |
| --- | --- |
| Abertura e apresentação nativa | Testes Compose e handoff Chromium; HTML anterior inerte |
| Fidelidade das duas telas | Capturas Compose inspecionadas, medidas e ações verificadas |
| Interno e subpastas | ContentResolver/NativeExplorer em Robolectric; histórico e retorno Compose |
| SD presente/ausente | Identidades por volume, seleção e estados sem fonte acessível |
| Contagem e duplicações | Sobreposição MediaStore/SAF, nomes iguais em volumes distintos e inclusão repetida |
| Duração e mosaicos | Somatórios conhecidos, limite de quatro fontes, cache/decodificação PNG e decoder AudioArt existente |
| Inclusão/remoção | Estado real do Engine, gravação nativa e comandos do controlador com 125 faixas |
| Persistência | Reabertura do banco, recarga do shell e restauração do destino Android |
| Reprodução e aleatório | Contrato do controlador existente e filas progressivas; pontes de navegador são doubles explícitos |
| Fila Media3 | Testes existentes com ExoPlayer em Robolectric, preservação de faixa/posição e fila de 1105 faixas no Explorer |
| Player/miniplayer | Integrações Compose existentes, geometria e ausência de transporte ao abrir Pastas |
| Muitas pastas | LazyColumn com 2000 pastas, salto de rolagem e retorno ao mesmo ponto |
| Permissões | Negação/revogação, SAF autorizado, rejeição de travessia e originais preservados |
| Home/Biblioteca | Integrações de regressão e preservação dos arquivos Compose existentes |

Não houve aparelho físico ou cartão SD real conectado. Instalação/atualização do APK, acesso ao armazenamento real, capas da coleção do usuário, estabilidade prolongada de background/Bluetooth e fluidez/FPS no aparelho permanecem pendentes de validação no dispositivo. Não foram declarados como testados fisicamente. Os testes automatizados não substituem esses ensaios.

## Resultado final local

- `python3 build.py`: BUILD SUCCESSFUL; debug e release compilados, assinatura v2, zipalign e isolamento do laboratório debug verificados. Lint: 0 erros, 113 avisos e 1 hint; os avisos incluem sugestões de estilo/KTX nos arquivos novos, além dos avisos anteriores do projeto.
- 319 testes Android, zero falhas/erros/skips. Inclui construção do ViewModel pela factory Android, estado restaurado, diretórios/arquivos, SD separado, sobreposição SAF/MediaStore, rolagem/restauração de posição, estrela versus Pin/Engine, persistência, cache de capas e testes Media3 existentes.
- `npm test`: 333 testes JavaScript aprovados, zero falhas. A verificação estática antiga das boas-vindas foi atualizada para aceitar o pedido nativo e continuar exigindo o comportamento web anterior.
- Chromium: compose-pastas, compose-library, compose-home e compose-player aprovados; também pastas103, explorer2 e explorer3-shortcuts. Sem erro de página nas integrações Compose. Os testes anteriores do Explorer exercitam fila progressiva de 1105 faixas e navegação concorrente.
- `npm run test:integration`: Alpha 9 aprovado, incluindo IDs, edição, fila, playlists/favoritos, falha de gravação e reinício.
- Assets modificados conferidos byte a byte dentro do APK; classes Pastas, Biblioteca e miniplayer encontradas no DEX. Nenhuma alteração em NativeExplorer, LibraryEngine, PlaybackService, OndaAudioController, Home Compose, Biblioteca Compose ou miniplayer Compose.
- A CI passa a executar `compose-pastas-browser.cjs` junto das regressões anteriores e publica os relatórios e o APK próprios dessa execução.

APK local: `Onda-Player-Pastas-V2-Compose.apk`, 17.062.831 bytes. SHA-256: `b2bc5cabf8b39123862c36db511ad9542836a3ee64315caf1af59d079ae4e78a`. Mesmo binário do arquivo padrão registrado em `SHA256SUMS.txt`. Application ID, versionCode e chave existentes preservados para atualização sem limpeza de dados. O APK da CI tem seu próprio checksum e pode diferir do binário local.
