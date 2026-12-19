# Novidades do Onda Player

Este histórico descreve mudanças incorporadas ao código. Uma mudança só está disponível para download quando aparece nas notas do APK publicado correspondente.

## Lume FM 1.0 (branch `claude/lume-fm`)

App separado (`com.interbus.ondaplayer.fm`), feito em cima do Lume mais recente: instala ao lado do Lume, com o mesmo orbe no ícone e uma antena no lugar da nota.

- Aba **Rádio** logo depois do Início: Início da rádio (ouvidas há pouco, favoritas, seu estado, em alta no Brasil, Japão, anime e J-Pop, FLAC, AAC+, notícias, mundo), **Estados** (os 27), **Países** (com bandeira e busca), **Gêneros** (Brasil, Japão ou mundo) e **Favoritas**.
- Capa de cada rádio: o logo do diretório (Radio Browser), reduzido a 256 px e guardado em cache; sem logo, as iniciais num fundo colorido. O logo vira a capa do player, do miniplayer e da notificação.
- Filtro de qualidade nas listas: Todas, AAC+, FLAC e Alta (256 kbps ou mais).
- Motor das rádios: conexão própria (aceita Shoutcast antigo com "ICY 200 OK"), títulos ICY, playlists .m3u/.pls, HLS (.m3u8 com MPEG-TS ou AAC puro). Os quadros são separados no app (MP3, AAC/ADTS, FLAC puro, Ogg Vorbis/Opus/FLAC) e decodificados pelo Android: AAC+ v1 e v2 (SBR e PS) e FLAC até 24 bits saem em float. As músicas do aparelho continuam só no Lume.
- Player ao vivo: selo "AO VIVO · AAC+ · 48 kHz" no lugar da barra de tempo, sem aleatório, repetir e fila; anterior/próxima (também na notificação e no fone) trocam de emissora; estrela favorita a rádio; pausar fecha a conexão e o play volta ao vivo; queda de sinal reconecta sozinho.

## Em preparação para o lançamento público

Referência inicial desta documentação: revisão `c805d1d` da `main`, com versão interna `2.0.2-novo`. Esta seção não anuncia uma versão pública já lançada.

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
