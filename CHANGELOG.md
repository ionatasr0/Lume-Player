# Novidades do Lume

O app mudou de nome: o **Onda Player** agora é o **Lume**. Alguns textos e nomes internos do código ainda usam "Onda" e serão trocados aos poucos.

Este histórico descreve mudanças incorporadas ao código. Uma mudança só está disponível para download quando aparece nas notas do APK publicado correspondente.

## Em preparação para o lançamento público

Referência inicial desta documentação: revisão `c805d1d` da `main`, com versão interna `2.0.2-novo`. Esta seção não anuncia uma versão pública já lançada.

### Saída de áudio por AAudio

- O som agora sai por AAudio, em C++, no lugar do AudioTrack. No Android 8.0 e 8.1 continua o AudioTrack, para o equalizador do sistema funcionar.
- Ao trocar de fone no meio da música, a reprodução volta ao ponto que estava soando.
- Bit perfect: a saída reabre quando o Android aceita o modo, para valer já na faixa que está tocando.
- Detalhes em [docs/SAIDA-AAUDIO.md](docs/SAIDA-AAUDIO.md).

### Interface nova

- Barra de baixo só com os ícones das abas, sem cápsula, na mesma base da faixa atual. A aba Início agora se chama Faixas.
- No player, a capa aparece inteira, logo abaixo da barra de cima, sem véu por cima dela.
- Player com o fone e o tipo de arquivo juntos numa linha fina; tocar ali abre o Caminho do som, do arquivo até a saída.
- Lume Labs numa tela só, pastas separadas por local (memória interna e cartão SD) e Ajustes em três grupos: Som, Visual e App.
- Cantos mais discretos e menos contornos no Preto e no Claro. O Retrô saiu da lista de temas até ser adaptado; quem usava fica no Preto.

### Capas mais leves na rolagem

- Em bibliotecas de até 400 faixas, todas as miniaturas ficam prontas na memória: rolar não lê mais o disco.
- Cada capa da lista é um desenho só, sem remontar a célula quando a imagem chega. As que só passam correndo pela tela nem são lidas.
- As capas que faltam são preparadas em segundo plano, uma vez por faixa, em vez de no meio da rolagem.
- As capas grandes do player têm um cache próprio e não expulsam mais as miniaturas. Ao voltar para o app, as da tela continuam prontas.

### Fone no player

- Ajustes › Aparência › Mostrar a marca do fone: "HUAWEI FreeBuds" em vez de só "FreeBuds".

### Animações mais leves e abertura mais segura

- A abertura não depende mais de o sistema entregar o ícone do splash: sem ícone, o app entra direto.
- O ícone só começa a sair depois que a primeira tela está montada, para a animação não passar sem aparecer.
- Player, fila e telas abrem só deslizando (telas também com fade), sem mudar a escala da tela inteira.
- Com o player aberto, a lista de trás deixa de ser desenhada.
- A capa enviada à notificação e à tela de bloqueio ficou menor, e o cache de capas encolhe quando o app sai da tela.
- Perfil de compilação com o código do próprio app, para o Android pré-compilar as telas.

### Playlists: gaveta, arrastar e backup em arquivo

- **Gaveta ao criar ou editar:** a playlist fica sempre à vista, em lista ou em 4 por linha. A gaveta de baixo sobe e desce pela alça e traz a biblioteca (músicas, álbuns, pastas, artistas) com busca e visão em lista ou 4×4. Tocar adiciona ou tira; segurar e arrastar coloca no lugar onde você soltar, reordena dentro da playlist e, soltando de volta na gaveta, tira. Nas grades a sombra da faixa no dedo é quadradinha.
- **Arrastar até a aba Playlists:** segure uma faixa da Início, de qualquer lista ou o miniplayer e arraste até a aba Playlists. Abre uma bandeja com as playlists e "Nova playlist"; soltar adiciona. Segurar sem mexer continua abrindo o menu da faixa.
- **Backup em arquivo (.m3u8):** em Ajustes › Backup, escolha uma pasta e cada playlist vira um arquivo que é regravado sozinho a cada mudança. Na aba Playlists, **Carregar** lê um arquivo e restaura a playlist em outro celular, achando as músicas pelo caminho ou por título, artista e duração. As que não estiverem no aparelho ficam marcadas como ausentes e entram sozinhas quando os arquivos chegarem.

### Abrir áudio de outros apps

- O Lume aparece em "Abrir com" para áudio recebido por chat, e-mail ou gerenciador de arquivos. O arquivo é salvo em Música/Lume Recebidas, passa a aparecer em Todas as músicas e toca na hora, com a opção de mover para outra pasta. Requer Android 10 ou mais novo.

### Menus

- Os menus (⋮ e do player) não desenham mais uma faixa escura de sombra embaixo do cartão.

### Letras animadas: brilho que acompanha a intensidade da música

- Nas letras palavra por palavra, a palavra cantada brilha mais nos trechos fortes (refrão, nota segurada, grito): a própria letra clareia em direção ao branco, sem halo colorido em volta. Nos trechos calmos o visual continua o de sempre.
- A força vem do volume do que está saindo no alto-falante: o motor guarda o volume de cada trechinho de ~23 ms com o número do quadro em que ele toca, e as letras leem o do quadro atual (o AudioTrack guarda ~400 ms à frente). É relativo à própria música, então vale igual para faixa baixa e alta. Mede a mixagem toda, não só a voz.
- Respeita a chave de brilho das letras, só roda com a letra palavra por palavra na tela e a música tocando, e não existe no tema Retrô (que usa o marca-texto âmbar).

### Miniplayer sem vazamento de toque e toque longo nas faixas

- O toque na margem, na sombra ou no canto arredondado do miniplayer (e nos espaços vazios da barra de abas) não cai mais na lista que está atrás. Enquanto o player sobe, também não.
- Segurar uma faixa nas listas abre o mesmo menu do ⋮ (informações, editar informações, playlist, ocultar...), com uma vibração curta. O botão ⋮ continua lá.

### Abertura do app em um movimento só

- O ícone do splash do sistema agora sai animado: pulsa, encolhe até sumir e solta duas ondas. O segundo logo desenhado dentro do app (e a espera de 2,3 s por trás dele) foi removido.
- O splash espera a biblioteca carregar (no máximo 1,1 s) e, enquanto o ícone sai, os itens entram em cascata, a barra de abas sobe com mola, os ícones estouram um depois do outro e as capas aparecem com fade.
- Tudo respeita Ajustes › Aparência › Animação de entrada e o modo leve: desligado, o app abre direto.

### Fluidez da rolagem (Operação Alisa Pelo)

- Release com R8 ligado (`isMinifyEnabled`), mantendo intacto o pacote do motor nativo.
- Capa da pasta (PNG/JPG ao lado da música) decodificada uma única vez por pasta e lida direto do arquivo, em vez de uma leitura inteira por faixa.
- Miniaturas das capas guardadas também em disco (cache do app, até 128 MB): depois da primeira abertura, rolar a biblioteca só lê arquivos pequenos. "Limpar cache" nos Ajustes apaga tudo.
- Decodificação de capas em 3 threads de prioridade mais baixa, para não disputar CPU com a rolagem.

### Reprodução e qualidade de áudio

- Suporte a APE (Monkey’s Audio) e identificação correta de WMA Lossless.
- Selo do player alternando entre as informações do arquivo e a saída de áudio utilizada.
- Reconhecimento de alto-falante, fone P2, USB e Bluetooth, com o nome do dispositivo quando disponível.
- Modo bit perfect com solicitação ao sistema em DAC USB compatível no Android 14 ou superior. A indicação depende da confirmação do sistema.
- Suspensão dos processamentos do app enquanto o bit perfect estiver ativo.

### Letras sincronizadas e busca online

- Busca opcional no Better Lyrics e no LRCLIB com as informações da música.
- Acompanhamento por linha e, quando a fonte oferece os tempos, palavra por palavra.
- Fontes locais LRC/TTML e letras embutidas no arquivo de áudio.
- Letras encontradas podem ser guardadas para uso offline.
- Fontes e sincronização configuráveis, com acesso à rede controlado nos ajustes.
- Com internet, a letra online tem prioridade sobre a do arquivo; sem internet, com erro, sem resultado ou após ~4 s, vale a cópia online salva e depois a do arquivo. A tela de letras indica a origem.
- Menu da tela de letras, por música: escolher entre Letra automática, Da faixa e Arquivo escolhido; escolher um .lrc/.ttml do aparelho; ajustar a sincronia em passos de 0,5 s.
- A letra da internet aparece como “Letra automática”, com um selo pequeno no fim da letra.

### Onda Labs

- Organização em quatro partes: Equalizador, Efeitos, Fone e palco, Reprodução.
- Cartão “Ligado agora”, com os processamentos ativos e uma ação para desligar efeitos.
- Equalizações salvas no EQ de 10 bandas e no Modo Pro de 32 bandas, com renomeação, exclusão e inclusão no backup.
- Novos estilos: V, U, M, W, Mais graves, Mais médios, Mais agudos e JM-1.
- Referência neutra JM-1 para o perfil do fone. Perfis antigos recebem a opção de atualizar, preservando os ajustes existentes até a escolha da pessoa.

### Biblioteca e músicas

- Edição do nome do arquivo, título, artista, álbum e capa.
- Edição de etiquetas em MP3, FLAC, M4A e OGG, com verificações do áudio antes de salvar. Nos demais formatos, a edição disponível pode se limitar ao nome do arquivo.
- Opção de ocultar músicas com Desfazer e gerenciamento das faixas ocultas nos ajustes.
- Exclusão do arquivo com confirmação e, quando necessário, autorização do Android.
- Uso de cover/folder.jpg da pasta quando não existe capa embutida.

### Fluidez e interface

- Capas carregadas no tamanho adequado e fundos desfocados reutilizados.
- Preparação da capa do player ao mudar de música.
- Menos trabalho de busca e persistência na thread da interface.
- Ajustes de navegação entre abas, textos longos, contraste e menus.
- Correções na ordem de “Tocar tudo a seguir” e confirmação ao apagar playlists.
- Nome oficial Onda Player nos ícones, widgets e textos do app.

## Notas das próximas versões

Cada lançamento público deve informar a versão, a data, as novidades incluídas, os problemas conhecidos e os requisitos do APK. O modelo fica em [docs/NOTAS-DE-VERSAO.md](docs/NOTAS-DE-VERSAO.md).
