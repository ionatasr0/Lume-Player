# Lume Player

**Sua música, do seu jeito.**

Player de música local para Android, com **busca online de letras, letras sincronizadas por linha ou por palavra**, uma biblioteca organizada e o Lume Labs para personalizar o som. Ouça os arquivos do seu aparelho, monte suas playlists e escolha a aparência que combina com você.

**Android 8.0 ou superior · Música local · Kotlin e Jetpack Compose**

[Downloads](https://github.com/ionatasr0/Onda-Player/releases) · [Novidades](CHANGELOG.md) · [Como instalar](docs/INSTALACAO.md) · [Privacidade](docs/PRIVACIDADE.md) · [Relatar um problema](https://github.com/ionatasr0/Onda-Player/issues)

> **Lançamento público em preparação.** Os recursos abaixo descrevem o código atual. A disponibilidade de cada novidade depende da versão do APK. Compilações de desenvolvimento e versões antigas de diagnóstico não substituem o lançamento oficial.

## Conheça o Onda

| Recurso | O que você encontra |
| --- | --- |
| Sua biblioteca | Músicas organizadas por álbuns, artistas, pastas e playlists, com busca e favoritas. |
| Player | Capas em destaque, fila reordenável, reprodução em segundo plano e timer. |
| Letras e busca online | Busca de letras no LRCLIB e Better Lyrics, sincronização por linha ou palavra, arquivos LRC/TTML e letras salvas para uso offline. |
| Lume Labs | Equalizador de 10 bandas, Modo Pro de 32 bandas, curvas salvas e efeitos de áudio. |
| Fone e palco | Perfil do fone, referência JM-1, crossfeed e largura estéreo. |
| Aparência | Temas Grafite, Preto AMOLED, Verde lodo, Claro e Retrô, além de ícones alternativos e navegação personalizável. |
| Widgets | Controles, capas, letras e atalhos na tela inicial do Android. |
| Biblioteca do seu jeito | Editar informações e capas, ocultar faixas e organizar playlists. |

### Formatos de áudio

O Lume reúne a reprodução do Media3 com o Motor Lume e decodificadores próprios para ampliar a compatibilidade. Entre os formatos contemplados estão **MP3, AAC, OGG, Opus, WAV, FLAC, WMA e APE (Monkey’s Audio)**.

A compatibilidade depende do codec dentro do arquivo, do aparelho e da compilação instalada. A extensão sozinha não garante que todo arquivo daquele tipo será reproduzido.

## Letras sincronizadas e busca online

Acompanhe a música **linha por linha** ou **palavra por palavra**, quando a letra incluir os tempos de cada palavra.

- **Busca online:** com sua autorização, o Onda consulta **Better Lyrics** e **LRCLIB** usando as informações da música.
- **Fontes locais:** arquivos **LRC e TTML** ao lado da faixa e letras incluídas nas informações do arquivo.
- **Uso offline:** as letras encontradas podem ser guardadas no aparelho quando a opção de salvar offline está ligada.
- **Você escolhe:** ative o acesso em **Ajustes › Rede e privacidade** e confira as fontes e a sincronização em **Ajustes › Letras**. A rede começa desligada.

A disponibilidade da letra e a precisão dos tempos dependem da fonte. A busca de letras não oferece streaming de músicas: o áudio continua vindo da sua biblioteca local.

[Saiba como usar as letras](docs/LETRAS.md) · [Dados usados na busca online](docs/PRIVACIDADE.md)

## Lume Labs — seu jeito de ouvir

Quatro áreas para ajustar o som: **Equalizador**, **Efeitos**, **Fone e palco** e **Reprodução**.

| Equalizador de 10 bandas | Modo Pro de 32 bandas | Perfil do fone |
| --- | --- | --- |
| <img src="docs/imagens/labs/equalizador.webp" alt="Lume Labs com equalizador de 10 bandas e estilos de som" width="220"> | <img src="docs/imagens/labs/modo-pro.webp" alt="Modo Pro com curva desenhável e ajuste de 32 bandas" width="220"> | <img src="docs/imagens/labs/perfil-do-fone.webp" alt="Perfil do fone com referência JM-1 e controles de crossfeed" width="220"> |

### Equalização do seu jeito

Escolha um estilo ou ajuste as **10 bandas** manualmente. O **Modo Pro** oferece **32 bandas, de 20 Hz a 20 kHz**, desenho da curva e expansão em tela cheia. Salve suas equalizações para aplicar depois.

### Efeitos e ambientes

Experimente **Nightcore**, **Festa ao lado**, **Imersivo**, **slowed + reverb** e **surround 8D**. Ajuste eco, chorus, brilho, redução de sibilância (“Menos S”), graves e agudos. Os modos **Vinil**, **Fita cassete** e **Rádio AM** recriam características de sonoridades antigas; o volume noturno aproxima os trechos baixos e altos.

### Fone, palco e reprodução

Use o perfil do seu fone com referência **JM-1**, ajuste o crossfeed e a largura estéreo ou experimente o karaokê, que reduz a voz central em gravações compatíveis. Na área Reprodução ficam o fade de saída, pular silêncios e o Motor Lume.

O **modo bit perfect** solicita uma saída compatível com DAC USB no Android 14 ou superior. Sua ativação depende do Android e do dispositivo de áudio; o selo do player indica quando o sistema confirma o modo. Nesse estado, os processamentos de áudio do app são suspensos para preservar o sinal.

[Veja os nove prints e conheça os recursos do Lume Labs](docs/ONDA-LABS.md).

## Baixar e instalar

Quando o lançamento oficial estiver disponível:

1. Abra a página de [Releases](https://github.com/ionatasr0/Onda-Player/releases).
2. Escolha a versão pública indicada para o Lume Player e abra **Assets**.
3. Baixe o arquivo que termina em **.apk**. Os arquivos “Source code” contêm o código do projeto.
4. Abra o APK no Android e autorize a instalação pelo aplicativo usado para abri-lo, se o sistema solicitar.
5. Ao iniciar o Onda, permita o acesso às músicas que deseja ouvir.

Consulte os [requisitos, as atualizações e as dúvidas de instalação](docs/INSTALACAO.md). Se a página ainda mostrar apenas compilações antigas ou de diagnóstico, aguarde a versão oficial anunciada.

## Novidades em preparação

As mudanças recentes incluem melhorias no carregamento de capas e na navegação, edição de informações das músicas, uma nova organização do Lume Labs, equalizações salvas, identificação da saída de áudio e modo bit perfect com DAC USB compatível.

O [histórico de mudanças](CHANGELOG.md) detalha o que já entrou no código e o que ainda depende da publicação de um APK.

## Encontrou um problema?

Abra uma [issue](https://github.com/ionatasr0/Onda-Player/issues) e informe a versão do Onda, o modelo do aparelho, a versão do Android e os passos para reproduzir o problema. Em falhas de áudio, inclua também o formato do arquivo e a saída utilizada: alto-falante, Bluetooth, P2 ou USB.

## Desenvolvimento

A interface é feita em Kotlin com Jetpack Compose. A reprodução utiliza Media3/ExoPlayer, o Motor Lume e componentes nativos de áudio.

- [Como compilar e contribuir](CONTRIBUTING.md)
- [Preparação do lançamento](docs/LANCAMENTO.md)
- [Avisos de dependências](docs/DEPENDENCIAS.md)

O código estar disponível para consulta não define uma licença de uso ou redistribuição. A licença do projeto será informada pelo mantenedor antes do lançamento.

---

Criado por **Jooj**.
