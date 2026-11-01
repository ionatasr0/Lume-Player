# Configurações 2.0 em Kotlin

Base: `labs/audiotrack-engine`.

As preferências existentes continuam onde estavam. As opções novas ficam num arquivo próprio, `onda_settings`.

- **Continuam onde estavam:**
  - os controles da WebView, `onda_audio`, a biblioteca, as playlists e os favoritos;
  - as letras, o Onda Vault e os presets do Audio Lab.

## Como a tela funciona

`ComposeSettingsHost` desenha a tela no lugar de `#settings-screen` e deixa a hotbar visível embaixo.

**Opções antigas** (tema, normalização, miniplayer, nome, boas-vindas, biblioteca):
- continuam guardadas nos controles da WebView;
- a tela nativa grava pelo `android-compose-settings.js`, que muda o controle e dispara o mesmo `change` de um toque.

**Diálogos da WebView** (Vault, Músicas removidas, Sobre, recepção):
- abrem por cima;
- a tela nativa se esconde enquanto o diálogo está aberto e volta na mesma página.

**Busca:** procura em todas as páginas, nos três idiomas.

## O que cada seção faz

### Áudio e reprodução
- **Fade ao pausar e retomar:** de 0,1 a 2 s, no `PlaybackService` (`userPlay` e `userPause`).
- **Equalizador:**
  - Desligado: desliga o Audio Lab.
  - Android: abre o painel do sistema com a sessão de áudio.
  - Onda AudioLab: liga o Audio Lab.
- **Decodificador** (só na build Labs): Standard (Media3) ou Onda Pulse Engine. Vale quando o player é criado, ou seja, na próxima abertura.
- **Saída de áudio:** mostra o dispositivo, a taxa do sistema, o motor e o caminho, e tem link para o diagnóstico completo.
- **Toque prolongado em próxima:** 2× enquanto o dedo está no botão (`holdSpeed`, sem salvar a velocidade) ou pula N segundos.
- **Toque prolongado em anterior:** sempre volta N segundos.

### Fones e alto-falantes
- **Pausar ao desconectar:** `setHandleAudioBecomingNoisy`, ligado ou desligado.
- **Retomar com Bluetooth ou com fio:** usa `AudioDeviceCallback`, com 1,2 s de espera para o Bluetooth virar a rota de áudio.
- **Só se a pausa foi pela desconexão:** usa o motivo `AUDIO_BECOMING_NOISY` do Media3.
- **Não tocar pelo alto-falante:** ignora o "play" da sessão nos 4 s depois da desconexão, sem fone conectado.

### Aparência
- **Estilos do Início:**
  - Pastas: o atual.
  - Clássico: o Início da WebView, com cards, músicas, playlists e pastas.
  - Resumido: sem miniplayer (o nativo some) e sem o cartão do Labs, com Player na hotbar quando há espaço.
- **Fundo do player:** Dinâmico mostra a capa desfocada; Reduzido usa a cor da capa quase sólida; Desligado usa a cor do tema.
- **Tema:** Branco, Escuro OLED ou Clássico. Mais a capa e o fundo do player.
- **Ícone do app:** Original, Onda Smile ou Onda Flow, com um `activity-alias` para cada um.
- **Hotbar:**
  - adicionar, tirar, mover e restaurar o padrão;
  - no máximo 5 atalhos, e Configurações fica sempre;
  - atalhos novos: Pastas, Player e Labs.
- **Sua Onda no Início:** um cartão quando ela sai da hotbar.
- **Também aqui:** movimento, nome e boas-vindas.

### Widgets
- **Modelos:** pequeno (2 × 1, novo), médio, grande, avançado (novo, com as próximas faixas) e playlists e pastas (novo).
- **Aparência:** cores da capa, transparência de 0 a 80% e tema (seguir o app, claro ou escuro), valendo para todos os widgets.
  - O fundo virou uma forma branca tingida com `setColorFilter` e `setImageAlpha`.
  - Por isso funciona desde o Android 8.
- **Prévia:** a tela mostra o widget antes de adicionar.

### Biblioteca e pastas
- **Atualizar:** busca músicas novas, alteradas e removidas, com progresso e Cancelar.
- **Pastas autorizadas:** cada uma tem o botão **Excluir**.
- **Pastas excluídas:** restaurar uma por uma ou todas.
  - O acesso do Android continua guardado, então restaurar não pede a pasta de novo.
- **Atalhos:** permissões e originais de versões anteriores.

### Comportamento
- **Tocar ao abrir:** toca a música retomada.
- **Retomar a última música:** desligada, o app abre sem a faixa e a posição.
- **Tocar em segundo plano e continuar com a tela bloqueada:** tratados no `onStop` da `MainActivity`.
- **Parar ao fechar nos recentes:** `onTaskRemoved`.

### Idioma
- Seguir o sistema, Português, English ou Español.
- Por enquanto só as Configurações trocam de idioma.

### Onda Labs
- Atalhos para o Labs, o Pro e o Labs Tempo.
- Detalhes do Pulse Engine e diagnóstico de reprodução.

### Dados e armazenamento
- **Espaço por tipo:** cache, letras, Vault, cópias antigas e dados do app.
- **Limpar cache.**
- **Onda Vault.**
- **Restaurar configurações:**
  - pede confirmação;
  - limpa só o `onda_settings`;
  - volta fade, velocidade e volume forçado ao padrão;
  - volta os controles da WebView ao padrão, menos o nome.

### Sobre
- **O app:** logo, versão, build, JoojDevs e motor de áudio.
- **Mais:** novidades, licenças, créditos e informações técnicas.
- **Ajuda:** copiar diagnóstico, enviar feedback e relatar um problema (pelo compartilhamento do Android).

## PlaybackService
As mudanças só somam código e só leem as preferências novas. Media3, MediaSession e AudioSink não mudaram.

- **Novas ações:**
  - `userPlay`, `userPause` e a rampa `pauseGain`;
  - `HeadsetWatcher`;
  - `onTaskRemoved`;
  - os comandos `settings` e `holdSpeed`.

## O que ficou de fora
- **Reler metadados e capas de todas as músicas:** o motor de biblioteca só relê arquivos alterados. Não existe um "reprocessar tudo".
- **Tradução do resto do app:** fica para depois.
- **Ícone do app na tela inicial:** trocar o ícone desativa o alias anterior. Na primeira atualização, o atalho antigo da `MainActivity` sai da tela inicial e precisa ser colocado de novo.

## Testes
- `SettingsV2Test.kt`:
  - valores padrão e validação;
  - hotbar;
  - fones, fade e toque prolongado;
  - estilo do widget e "A seguir";
  - busca nos três idiomas;
  - a tela: navegação, chaves, hotbar, estilos, ícone, idioma e confirmação de restauração.
- `tests/settings-v2.test.js`:
  - os controles da WebView, os eventos e a hotbar;
  - os estilos do Início;
  - a tela nativa ao lado dos diálogos;
  - o manifest com os aliases.
- `tests/check_widgets.py`: os cinco widgets.

## Revisão de 30/10
1. **Última música ao reabrir:** quem tocava pelas Pastas (No aparelho) nunca era salvo, porque a fila era "só desta sessão". Agora a sessão é salva com o necessário para registrar os arquivos de novo, e o app volta na mesma música e no mesmo ponto.
2. **Widget sem capa:** músicas ligadas ao aparelho e tocadas pelas Pastas não têm cópia da capa. O widget agora lê a capa do próprio arquivo, como o app.
3. **Saiu:** "Deslizar entre Labs e Sua Onda".
4. **Audio Lab Pro:** a curva virou só uma prévia. "Abrir equalizador" leva a uma tela própria, com Concluir, Desfazer e Curva neutra.
5. **Fundo do player:** o desfoque é uma cópia de 12 px da capa esticada, então funciona em qualquer Android e custa quase nada.
6. **Saiu:** "Mostrar miniplayer". O miniplayer nativo nunca obedecia a essa chave.
7. **Configurações:** o conteúdo sobe ao entrar, e as páginas deslizam para o lado.
8. **Fluidez:**
   - as cores do tema ficam em cache no Início e nas Configurações, em vez de 11 medições de estilo a cada atualização;
   - o miniplayer ignora mudanças de estilo longe dele;
   - as Configurações não reagem mais a cada texto que muda na tela.

## Horizontal, Onda Resumido e letras (30/10, tarde)
- **Player horizontal:** a capa fica à esquerda e os controles à direita. Com as letras abertas, os controles vão para a esquerda e as letras ocupam a direita, embaixo do botão Letras/X.
- **Fila horizontal:** o que toca e os controles ficam à esquerda; a lista usa toda a altura à direita.
- **Onda Resumido:**
  - a hotbar é fixa: Início, Biblioteca, o player, Labs e Configurações;
  - o player mostra capa, nome, play/pause e progresso, e abre o player completo;
  - o Início tem Continuar, quatro entradas e as tocadas há pouco;
  - os atalhos da hotbar que a pessoa salvou voltam ao trocar de estilo.
- **Letras:** Inter Tight 800, em 30 sp.
  - A "piscadinha" vinha do relógio das letras: um retrato do serviço chegando atrasado fazia o verso voltar por um instante. Agora, durante a reprodução, recuos menores que 0,7 s são ignorados.
- **.lrc:** "Escolher arquivo" filtrava por `text/*`, e o Android não dá esse tipo ao .lrc, então o arquivo aparecia cinza no seletor. Agora o seletor mostra tudo e a extensão é conferida depois. Cancelar a escolha não muda mais a fonte da letra.

## 31/10: hotbar em Compose, horizontal e bateria
- **Configurações na horizontal:** a barra vira um trilho lateral. Antes, o topo do trilho era lido como o fim da tela e a página encolhia até sumir. Agora a tela começa depois do trilho.
- **Player horizontal:**
  - a capa usa a altura toda (um quadrado), sem a margem vazia à esquerda;
  - com as letras abertas, a capa aparece ao lado do título.
- **Fundo Reduzido:** a cor da capa, sólida (62%, escurecida no tema escuro). Antes era 22% e parecia sem cor.
- **Hotbar em Compose (`ComposeHotbarHost`):**
  - **Posição:** a barra da WebView fica na página, invisível, como geometria; Início, Pastas, Ajustes e o miniplayer continuam medindo por ela.
  - **Toque:** um toque nativo clica o mesmo botão da WebView, então a navegação continua num lugar só.
  - **Camadas:** a barra nativa fica logo acima da WebView. As telas nativas já deixam o recorte da barra livre, e os painéis delas cobrem a barra como antes.
  - **Onda Resumido:** só a capa do que está tocando, com borda verde enquanto toca; tocar abre o player. A capa vem do estado do player, sem timer.
- **Bateria e fluidez:**
  - **Letras:** dormem até o próximo verso, em vez de 30 despertares por segundo.
  - **Título que rola (marquee):** uma passada e uma pausa sem quadros, em vez de redesenhar para sempre (o miniplayer fica no Início o tempo todo).
  - **Sessão nativa do player:** acorda quando o serviço publica um estado (`PlaybackSignal`), em vez de olhar a cada 80 ms.
  - **Widgets:** sem widget na tela inicial, nada é lido. A fila salva só é lida de novo quando muda.
- **Migrado para Kotlin:** `NativeSessionStore`, `OndaWidgets`, `OndaWidgetProvider` e `OndaCompactWidgetProvider`.

## 31/10, noite: Onda Agora
Novo estilo do Início em Configurações › Aparência, ao lado de Pastas, Clássico e Resumido. É o Início sem biblioteca.
- **Momentos:**
  - começam vazios; existe só o **Automático** (as mais tocadas e as favoritas, com o que está tocando primeiro);
  - **+ Criar momento** pede um nome e de onde vêm as músicas: Favoritas, Só FLAC, Recentes, Adicionadas, playlists e pastas;
  - um toque longo no momento o exclui;
  - ficam no `onda_settings` (`agoraMoments`), no máximo 12, cada um com até 8 fontes.
- **Cartões para navegar:**
  - gradientes coloridos;
  - os padrão são Pastas, Playlists, Favoritas e Audio Lab Pro;
  - em **+ Cartão** entram Recentes, Só FLAC, Onda Labs e Adicionadas;
  - um toque longo tira o cartão do Início (`agoraCards`).
- **Tema:** verde lodo (Clássico) ou AMOLED (Escuro OLED), na escolha de tema que já existe.
- **Player:** é o mesmo player. No estilo Agora, o play e o favorito ficam no verde do Onda, e uma onda fina passa embaixo da capa.
- **Fluidez e bateria:**
  - a onda é desenhada uma vez e só desliza (uma translação de camada, sem redesenhar);
  - ela só se move enquanto a música toca e a tela está à vista;
  - o relógio do topo acorda uma vez por minuto, só com o Início visível;
  - tocar um momento não esconde nem redesenha o Início;
  - o resumo da biblioteca é calculado de novo só quando a biblioteca muda.
- **Código:**
  - `HomeAgora.kt` (tela e `AgoraStore`);
  - `android-agora.js` (as filas, testadas em `tests/agora.test.js`);
  - `__ondaAgoraData` e `__ondaAgoraAction` em `app.js`.
- **Ficou de fora:**
  - "mais lentas" e "mais rápidas", porque o Onda ainda não mede o ritmo das músicas;
  - "Com letra", porque a biblioteca não sabe quais músicas têm .lrc sem abrir cada uma.
- **Sem hotbar:**
  - embaixo fica só o miniplayer;
  - Configurações e Pesquisar ficam no topo do Início, ao lado do logo;
  - nas outras telas, o voltar do Android traz de volta ao Início;
  - a barra da WebView some (`display:none`), e com ela a hotbar nativa, que só aparece quando a barra está visível.

## Novo Onda (branch `novo-onda`)
Daqui em diante o Onda tem um Início só, o Agora. Os estilos Pastas, Clássico e Resumido saíram, junto com a escolha de estilo e o editor da hotbar em Aparência.
- **Topo:** o dia e a saudação sobem para o lugar do logo, com Pesquisar e Configurações à direita.
- **Sem queixo:** sem hotbar, o miniplayer desce até 10 px da borda (mais a área segura do sistema).
- **Player:** a onda embaixo da capa saiu. O verde do Onda continua no play e no favorito.
- **Sem biblioteca:** no lugar dos momentos ficam **Músicas, Artistas e Álbuns**.
  - Tocar numa música a toca dentro dessa fila.
  - Um artista ou um álbum abre a lista dele.
  - "Ver tudo" abre a lista completa.
- **Tudo abre dentro do Início:**
  - Todas as músicas, Favoritas, Playlists, Recentes, Só FLAC e Adicionadas;
  - um artista, um álbum, uma playlist;
  - a pesquisa, que acha músicas, artistas e álbuns.
  - Cada lista tem Tocar e Aleatório e carrega 60 linhas por vez (Mostrar mais).
  - O voltar do Android fecha a lista antes de sair do Início.
- **Cartões:**
  - o novo **Todas as músicas** (todas as do aparelho) entra em primeiro;
  - os padrão são Todas as músicas, Pastas, Playlists, Favoritas e Audio Lab Pro.
  - Pastas e Audio Lab Pro continuam abrindo as telas deles.
- **Código:**
  - os grupos (artistas e álbuns), as listas e a pesquisa ficam em `android-agora.js`. Os grupos são calculados uma vez a cada mudança da biblioteca;
  - o Kotlin pede as listas por `__ondaAgoraList(kind, key, offset)`.
- **Deslizar no player:**
  - **O defeito:** só a primeira troca de música funcionava.
  - **A causa:**
    - Depois de deslizar, a capa nova já estava na tela quando o serviço confirmava a troca.
    - Por isso o deck nunca limpava o pedido "pendente". O plano B de 1,5 s, que limparia, tinha acabado de ser cancelado.
    - Com o pedido preso, todo gesto seguinte era ignorado. Valia para o player e para o miniplayer.
  - **A correção:** agora qualquer troca de faixa confirma o pedido.
  - **O teste:** `everySwipeWorksNotOnlyTheFirst` desliza três vezes seguidas.

## Novo Onda: destaques e organização (01/11)
- **A ordem padrão do Início:**
  1. Músicas/Artistas/Álbuns: começa fechada. Uma aba abre a fileira e a aba aberta fecha. O app lembra se ficou aberta.
  2. Navegar (os cartões).
  3. Pastas favoritas: cartões em formato de pasta, com estrela. O toque longo abre o menu da pasta.
  4. Onda Labs em destaque, com o estado do Audio Lab Pro, do Pulse Engine e dos experimentos.
- **Organizar o Início:** abre por "Organizar" em Navegar, pelo botão no fim do Início ou com um toque longo num cartão.
  - Sobe, desce, mostra e oculta as seções.
  - Muda a posição dos cartões (escolhe e move com as setas), tira e adiciona cartões.
  - "Padrão" volta a ordem original.
  - Fica salvo em `agoraSections`, `agoraCards2` e `agoraLibraryOpen`.
- **Playlists de volta:** a página Playlists tem "Nova playlist" e cada playlist tem "Editar playlist". Os dois abrem o editor nativo. Ao salvar, o app volta ao Início e a lista é lida de novo.
- **Player mais simples:** saíram o fundo **Dinâmico** (a capa desfocada) e a capa em **Vinil**.
  - O fundo agora é Reduzido (a cor da capa) ou Desligado (a cor do tema).
  - Quem tinha Dinâmico ou Vinil salvo passa a ver Reduzido e a capa do álbum.

## Novo Onda: borda a borda, cartões fixos e Audio Lab em primeiro (01/11)
- **Sem margem invisível:**
  - O Início nativo ocupa a largura toda. O texto continua com a margem da página (`inset`, que vem da WebView).
  - As fileiras de cartões, pastas e músicas deslizam até a borda da tela. Antes elas eram cortadas a ~20 px de cada lado.
- **Cartões fixos:**
  - **Todas as músicas, Pastas, Playlists e Favoritas** sempre aparecem primeiro e não saem.
  - Os extras (Audio Lab Pro, Recentes, Só FLAC, Onda Labs, Adicionadas) são adicionados, tirados e reordenados em Organizar.
  - Ficam salvos em `agoraCards3`.
- **Audio Lab em primeiro:** é uma seção nova (`audio`), no topo por padrão. Ela mostra:
  - o equalizador (ligado ou desligado) e o motor (Pulse Engine ou Media3);
  - a qualidade da música que está tocando (formato, bits e kHz), em verde quando é sem perdas;
  - os botões "Abrir Audio Lab" (abre o Pro) e "Onda Labs".
- **Organizar mais visível:**
  - "Organizar" virou um botão com contorno verde, ao lado de Navegar.
  - No fim do Início há um cartão "Organizar o Início" que explica o que dá para mudar.
  - Seções novas entram no lugar padrão delas, não no fim.
- **Chave do Audio Lab no topo:**
  - Uma chave ao lado de Pesquisar liga e desliga o Audio Lab sem sair do Início.
  - Usa o mesmo caminho de Configurações › Equalizador: manda o comando `audioLab` e grava `equalizer`.
  - Ao entrar no Início, ela lê o estado real do motor.
- **Sua Onda no lugar do cartão do Audio Lab:**
  - Mostra as horas escutadas na semana, a música mais escutada (com capa e quantas vezes) e a semana em barrinhas.
  - Tocar abre a página Sua Onda.
  - Os dados vêm do histórico nativo (`ListeningStats`). Eles são lidos quando o Início aparece e quando a música muda, sem timer.
- **Entrada:** as seções do Início sobem uma depois da outra (uma animação só, 560 ms). Com menos movimento, aparecem direto.
