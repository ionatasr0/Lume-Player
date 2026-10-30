# V2 em Kotlin: fila, informações da faixa, letras, Onda Labs e Audio Lab Pro

Base: `labs/audiotrack-engine` (`87ea8f4`, motor libFLAC → AudioTrack). Nenhuma mudança em `PlaybackService.kt`, Media3, MediaSession, sinks ou DSP. As telas novas mandam os mesmos comandos que a WebView mandava.

## Fila (`NativeQueueScreen.kt`)

- **Topo:** voltar, título "Fila" centralizado e **Limpar**, que tira da fila as músicas que vêm a seguir.
- **Tocando agora:** cartão tingido com a capa, o nome e o indicador de reprodução.
- **A seguir:** mostra de onde a fila veio, quantas faixas faltam e a duração. Aleatório e repetir viraram botões redondos ao lado do título.
- **Linhas:** alça à esquerda para arrastar e X à direita para tirar a faixa. Um toque na alça ou um toque longo na linha abre as opções (mover, remover, adicionar).
- **Fim da tela:** a barra de progresso e os controles ficam centralizados.
- **Arrasto:** o "Fica aqui", a rolagem nas bordas e a vibração continuam iguais.

Não entrou a seção "Adicionadas por você". A fila nativa não sabe quais músicas foram adicionadas à mão: essa informação só existe na WebView (`state.manualQueueIds`).

## Informações da faixa (`PlayerSheets.kt › TrackInfoSheet`)

- **Topo:** folha que sobe por cima do player, com capa, nome e artista · álbum.
- **Cartão de formato:** o formato aparece grande (FLAC), com taxa, bits e canais. Formatos sem perda ganham o selo "Sem perdas".
- **Números:** Duração, Tamanho (MB) e Taxa média. A taxa é calculada pelo tamanho do arquivo e pela duração.
- **Pasta:** mostra "Minhas Musicas › FLAC" e o botão **Abrir**, que leva às Pastas.
- **Mais detalhes:** mostra o tamanho exato em bytes e o caminho completo.
- **Ações:** **Editar informações** (o editor de arquivo de antes) e **Compartilhar** o arquivo.

## Letras

- **No player:**
  - O X de voltar à capa fica no topo, no mesmo lugar do botão **Letras**: toque para abrir, toque no mesmo ponto para fechar.
  - **Mais opções (⋯)** fica ao lado de **.LRC**.
- **Folha .LRC (`LyricsSheet`):**
  - **Origem:** cartão que mostra de onde vem a letra, quantas linhas tem e se é sincronizada. Quando existe mais de uma letra, chips permitem trocar a fonte.
  - **Sincronia:** controle **− / valor / +** e restaurar, em passos de 0,5 s.
  - **Ações:** escolher arquivo, escrever ou colar a letra (o editor só aparece quando é pedido) e voltar à letra do arquivo.
  - **Recarregar:** a folha recarrega as letras sozinha ao abrir. O botão "Recarregar" saiu.
  - **Pasta sem acesso:** um cartão com **Autorizar** abre o seletor de pastas do Android já na pasta da música.

### Por que o .lrc não era encontrado

1. **Causa principal:** a permissão de áudio do Android (`READ_MEDIA_AUDIO`, ou a leitura pelo MediaStore no Android 10 em diante) só mostra arquivos de mídia. O `.lrc` é texto, então fica invisível para o app, mesmo estando ao lado da música.
   - A única forma de lê-lo é uma pasta autorizada pelo seletor do Android (árvore SAF).
   - O botão "Permitir acesso" das Pastas pede a permissão de áudio, não uma pasta. Por isso, quem usa só "No aparelho" nunca tinha o `.lrc` lido.
2. **Só pastas da biblioteca:** o `LyricsRepository` aceitava apenas pastas registradas na biblioteca (`readableTrees`). Uma pasta autorizada para outra coisa não contava.
3. **Sem segunda chance:** quando a música vinha de uma árvore sem permissão, o app não tentava as outras pastas autorizadas.
4. **Raiz do volume:** um `.lrc` na raiz do volume (`primary:musica.lrc`) era descartado na comparação de pasta.

Correções:
- **Pastas aceitas:** o app aceita qualquer pasta que a pessoa autorizou, na ordem: a pasta da própria música, depois as demais.
- **Autorizar:** a folha de letras pede a pasta direto, com permissão só de leitura guardada pelo Android. Isso não adiciona músicas à biblioteca.
- **Raiz do volume:** a comparação de pasta corrigida passa a aceitar o `.lrc` na raiz.
- **Android 9 ou anterior:** leitura direta do `.lrc` ao lado do arquivo, onde a permissão de armazenamento permite.

Regra mantida: o nome do `.lrc` precisa ser o nome do áudio com `.lrc`, sem diferença de maiúsculas. Se houver dois candidatos, o app não escolhe nenhum.

## Onda Labs e Audio Lab Pro (`OndaLabsScreen.kt`, `ComposeLabsHost.kt`, `OndaLabsModel.kt`)

- `OndaLabs.open()` abre a tela em Kotlin, vindo do Início, do player ou de qualquer outro lugar. Os experimentos continuam registrados na WebView para o caminho antigo.
- **Comandos:** os mesmos de antes, `{action:'audioLab'|'fade'|'speed'}`, passando por `MainActivity.Bridge.command`. O estado chega pelo mesmo `publishAudioLab`. Os presets usam o `DspPresetStore` e o analisador usa o `SpectrumTap`.
- **Labs:**
  - **Equalizador básico:** 10 bandas verticais, graves, perfis e o atalho para o Pro.
  - **Cartão do Audio Lab Pro:** prévia da curva e o selo "No comando do equalizador".
  - **Fade de saída:** liga e desliga no cartão, com duração de 2, 3, 6 ou 10 s.
  - **Motor FLAC nativo:** cartão informativo, só na build Labs. O motor não tem chave.
- **Pro:**
  - **Topo:** liga e desliga, e A/B (ouvir a memória A ou B).
  - **Curva:** Gráfico (10, 16, 31 ou 64 bandas) ou Paramétrico. A curva tem pontos arrastáveis, e há barras verticais ou cartões de filtro (tipo, frequência, ganho, Q).
  - **Ajustes:** pré-amplificação e graves; reverb e crossfeed; velocidade (Slowed e Speed Up, tom mantido ou acompanhando).
  - **Analisador FFT.**
  - **Presets:** guardar, aplicar, excluir, e copiar ou colar JSON.
  - **Mais:** guardar em A ou B, modo experimental com mais de 31 filtros e voltar ao equalizador básico.
- **O que saiu:** o cartão do Onda Explorer (virou a aba Pastas) e o "Onda Mix · em breve".

## Testes

- `V2SurfacesTest.kt`:
  - O JSON do Labs e do Pro sobrevive à ida e volta pelo `DspConfigStore`.
  - Curva, rótulos em pt-BR e FFT (um tom de 1 kHz).
  - Números da faixa: 23,1 MB, 820 kbps, pasta, sem perdas.
  - Tela do Labs (equalizador, perfil, fade, abrir o Pro, paramétrico, voltar).
  - O X das letras ocupa exatamente o lugar do botão Letras.
- **Ajuste:** `PlayerSmoothV2Test` foi ajustado ao novo cabeçalho das letras.
- **Sem aparelho:** não houve teste em aparelho físico. Arrastar os pontos da curva, o analisador e a autorização de pasta precisam ser conferidos no celular.
