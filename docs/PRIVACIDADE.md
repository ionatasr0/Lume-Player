# Privacidade no Onda Player

Este documento descreve o funcionamento observado na revisão `c805d1d`. Ele deve acompanhar mudanças nos recursos de rede e no armazenamento do app.

## Biblioteca local

O Onda Player consulta os arquivos de áudio autorizados no aparelho para organizar e reproduzir a biblioteca. Favoritas, playlists, contagens, ajustes e equalizações salvas são mantidos localmente.

A reprodução de músicas locais não exige uma conta no Onda nem conexão com a internet.

## Letras online: recurso opcional

O acesso à rede começa **desligado** e pode ser controlado em **Ajustes › Rede e privacidade**. Também há opções para as fontes das letras.

Quando a busca online está permitida, o app pode consultar:

| Serviço | Dados usados na busca | Finalidade |
| --- | --- | --- |
| LRCLIB (`lrclib.net`) | Título, artista e, quando disponíveis, álbum e duração. | Encontrar letras simples ou sincronizadas. |
| Better Lyrics (`lyrics-api.boidu.dev`) | Título, artista e, quando disponíveis, álbum e duração. | Encontrar letras com sincronização, inclusive por palavra. |

Essas consultas enviam informações da faixa; não enviam o arquivo de áudio para esses serviços. Como em outras conexões de rede, o serviço recebe o endereço IP da conexão e informações técnicas da requisição. A disponibilidade e o tratamento de dados pelos serviços são de responsabilidade de seus operadores.

As letras encontradas podem ficar salvas no aparelho quando a opção de salvar offline está ligada. Desligar a rede impede novas consultas e permite continuar usando o conteúdo local já disponível.

## Permissões e ações sobre arquivos

- **Áudio/armazenamento:** localizar e reproduzir as músicas autorizadas.
- **Imagens:** localizar capas externas, conforme as permissões do Android.
- **Notificações:** mostrar controles de reprodução.
- **Biometria/bloqueio do aparelho:** autenticação dos recursos de pastas protegidas.
- **Internet:** consultas opcionais de letras.

Ocultar uma música afeta sua exibição na biblioteca. Excluir do aparelho remove o arquivo e exige confirmação. Editar informações pode modificar o arquivo escolhido e pode solicitar autorização do Android.

A proteção de uma pasta na interface não deve ser interpretada como garantia de criptografia dos arquivos.

## Backups e relatos de problemas

O backup exportado é um arquivo escolhido por você e pode conter preferências e informações da biblioteca. Guarde-o em um local de sua confiança.

Ao abrir uma issue, revise imagens e registros para não expor caminhos pessoais, títulos privados ou outros dados que não deseja publicar. Envie apenas as informações necessárias para reproduzir o problema.
