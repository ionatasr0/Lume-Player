# Etapa 6 — Configurações

Branch: beta/1.0-configuracoes, PR para beta/1.0. Base: Etapa 5 (beta/1.0-player, PR #22), que por sua vez depende da Etapa 4 (PR #21).

## Mudanças

- Todos os ajustes que já existiam continuam no mesmo lugar e com os mesmos controles (tema, estilo, animações, abertura animada, entrada dos ícones, som, widgets, biblioteca, Vault, arquivos). Eles passam a aparecer em grupos: fundo de coleção, raio 22, rótulo em maiúsculas no topo e linhas de pelo menos 54dp separadas por 1dp.
- Card do app no topo: ícone, "Onda", selo BETA, versão e build lidos do aparelho, e o botão Novidades (abre o diálogo Sobre).
- Sobre o Onda: "Código no GitHub" (ionatasr0/onda-player) e "Reportar um problema" (issues), ambos abrindo o navegador; card do desenvolvedor JoojDevs.
- Seu dispositivo: aparelho, Android e API, versão do Onda com build, músicas na biblioteca e saída de áudio. O que o aparelho não informar aparece como "Indisponível". Copiar coloca tudo na área de transferência em texto simples; nada é enviado.
- Perguntas frequentes: quatro perguntas em lista sanfonada, uma aberta por vez, e "Fazer uma pergunta" (abre as issues até o destino ser definido).
- Rodapé "Feito por JoojDevs".
- Horizontal: grupos em duas colunas; cabeçalho, card do app e rodapé ocupam a largura toda.

## Android

Três métodos novos na ponte, em MainActivity:

- `deviceInfo()`: fabricante, modelo, versão do Android, nível da API, versionName, versionCode e um rótulo da saída de áudio (Bluetooth, Fone com fio, USB ou Alto-falante, pelo AudioManager).
- `openLink(key)`: aceita só `repo` e `issues` e abre o endereço correspondente no navegador. Qualquer outro valor é recusado.
- `copyText(text)`: copia até 4000 caracteres pela ClipboardManager.

Esses métodos não foram compilados neste ambiente (sem Android SDK); conferir no build.

## Arquivos

- app/src/main/assets/www/settings-beta.css e settings-beta.js
- app/src/main/assets/www/app.js, index.html e sw.js
- app/src/main/java/com/interbus/ondaplayer/MainActivity.java
- package.json
- tests/settings-beta.test.js e tests/integration/beta10-settings-browser.cjs

## Verificação

Navegador com 12 combinações de tema e tamanho: card, versão, dados do dispositivo vindos da ponte, blocos novos, áreas de toque, duas colunas na horizontal e sem rolagem lateral. Também: os três links chamam `openLink` com a chave certa, Copiar entrega o texto esperado, só uma pergunta fica aberta por vez, e tema e abertura animada continuam funcionando. Regressões de navegação, temas, miniplayer, telas e player continuam passando.

## Testar no aparelho

1. Abrir Configurações nos três temas e nas duas orientações.
2. Conferir versão, build, aparelho, Android e saída de áudio (trocar entre alto-falante e fone).
3. Tocar em Código no GitHub, Reportar um problema e Fazer uma pergunta: o navegador abre no endereço certo.
4. Copiar e colar em outro app.
5. Desligar a abertura animada, fechar e abrir o app: a escolha fica salva.
6. TalkBack nos links, no Copiar e nas perguntas.
