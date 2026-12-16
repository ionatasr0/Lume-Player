# Onda Player

**Sua música, do seu jeito.**

Player de música local para Android, com uma biblioteca organizada, letras sincronizadas e o Onda Labs para personalizar o som. Ouça os arquivos do seu aparelho, monte suas playlists e escolha a aparência que combina com você.

**Android 8.0 ou superior · Música local · Kotlin e Jetpack Compose**

[Downloads](https://github.com/ionatasr0/Onda-Player/releases) · [Novidades](CHANGELOG.md) · [Como instalar](docs/INSTALACAO.md) · [Privacidade](docs/PRIVACIDADE.md) · [Relatar um problema](https://github.com/ionatasr0/Onda-Player/issues)

> **Lançamento público em preparação.** Os recursos abaixo descrevem o código atual. A disponibilidade de cada novidade depende da versão do APK. Compilações de desenvolvimento e versões antigas de diagnóstico não substituem o lançamento oficial.

## Conheça o Onda

| Recurso | O que você encontra |
| --- | --- |
| Sua biblioteca | Músicas organizadas por álbuns, artistas, pastas e playlists, com busca e favoritas. |
| Player | Capas em destaque, fila reordenável, reprodução em segundo plano e timer. |
| Letras | Acompanhamento por linha e, quando a fonte oferece os tempos, palavra por palavra. |
| Onda Labs | Equalizador de 10 bandas, Modo Pro de 32 bandas, curvas salvas e efeitos de áudio. |
| Fone e palco | Perfil do fone, referência JM-1, crossfeed e largura estéreo. |
| Aparência | Temas Grafite, Preto AMOLED, Verde lodo, Claro e Retrô, além de ícones alternativos e navegação personalizável. |
| Widgets | Controles, capas, letras e atalhos na tela inicial do Android. |
| Biblioteca do seu jeito | Editar informações e capas, ocultar faixas e organizar playlists. |

### Formatos de áudio

O Onda reúne a reprodução do Media3 com o Motor Onda e decodificadores próprios para ampliar a compatibilidade. Entre os formatos contemplados estão **MP3, AAC, OGG, Opus, WAV, FLAC, WMA e APE (Monkey’s Audio)**.

A compatibilidade depende do codec dentro do arquivo, do aparelho e da compilação instalada. A extensão sozinha não garante que todo arquivo daquele tipo será reproduzido.

### Personalize o som

Use os estilos de equalização ou crie sua própria curva. O Onda Labs inclui recursos como reforço de graves, reverb, eco, chorus, slowed, efeitos retrô e ajustes de palco. As equalizações salvas podem ser renomeadas e incluídas no backup.

O **modo bit perfect** solicita uma saída compatível com DAC USB no Android 14 ou superior. Sua ativação depende do Android e do dispositivo de áudio; o selo do player indica quando o sistema confirma o modo. Nesse estado, os processamentos de áudio do app são suspensos para preservar o sinal.

### Letras e conexão

A reprodução da biblioteca local funciona sem internet. As letras podem vir de arquivos LRC/TTML, das informações da música ou, com sua autorização, de serviços online. O acesso à rede começa desligado. Veja [como a busca de letras usa os dados da música](docs/PRIVACIDADE.md).

## Baixar e instalar

Quando o lançamento oficial estiver disponível:

1. Abra a página de [Releases](https://github.com/ionatasr0/Onda-Player/releases).
2. Escolha a versão pública indicada para o Onda Player e abra **Assets**.
3. Baixe o arquivo que termina em **.apk**. Os arquivos “Source code” contêm o código do projeto.
4. Abra o APK no Android e autorize a instalação pelo aplicativo usado para abri-lo, se o sistema solicitar.
5. Ao iniciar o Onda, permita o acesso às músicas que deseja ouvir.

Consulte os [requisitos, as atualizações e as dúvidas de instalação](docs/INSTALACAO.md). Se a página ainda mostrar apenas compilações antigas ou de diagnóstico, aguarde a versão oficial anunciada.

## Novidades em preparação

As mudanças recentes incluem melhorias no carregamento de capas e na navegação, edição de informações das músicas, uma nova organização do Onda Labs, equalizações salvas, identificação da saída de áudio e modo bit perfect com DAC USB compatível.

O [histórico de mudanças](CHANGELOG.md) detalha o que já entrou no código e o que ainda depende da publicação de um APK.

## Encontrou um problema?

Abra uma [issue](https://github.com/ionatasr0/Onda-Player/issues) e informe a versão do Onda, o modelo do aparelho, a versão do Android e os passos para reproduzir o problema. Em falhas de áudio, inclua também o formato do arquivo e a saída utilizada: alto-falante, Bluetooth, P2 ou USB.

## Desenvolvimento

A interface é feita em Kotlin com Jetpack Compose. A reprodução utiliza Media3/ExoPlayer, o Motor Onda e componentes nativos de áudio.

- [Como compilar e contribuir](CONTRIBUTING.md)
- [Preparação do lançamento](docs/LANCAMENTO.md)
- [Avisos de dependências](docs/DEPENDENCIAS.md)

O código estar disponível para consulta não define uma licença de uso ou redistribuição. A licença do projeto será informada pelo mantenedor antes do lançamento.

---

Criado por **Jooj**.
