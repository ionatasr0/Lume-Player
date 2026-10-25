# Onda Explorer 3.0 — Etapa 3: letras, atalhos e pastas fixadas

Base: `2d235c1e00737fbd616ec7bc56f9bc12966dfec0`, incluindo a build 40 da Etapa 2.
Branch: `feat/onda-explorer-3`. Android **1.0.3 (41)**; shell 1.9.5.

## Implementação

- `LyricsRepository.kt`: leituras offline em corrotinas de I/O com cancelamento por ciclo de vida. Reutiliza o parser existente de MP3 USLT/SYLT e FLAC/Vorbis/Opus, sem alterar o ExoPlayer ou o Audio Lab.
- Faixas temporárias conservam seu descritor nativo no registro em memória de ExternalOpen. O leitor também abre diretamente as fontes temporárias, corrigindo o caso em que a música tocava sem ter letras acessíveis. Não adiciona registros à biblioteca nem copia o áudio.
- `.lrc` de mesmo nome-base na pasta autorizada; inclui áudio do MediaStore quando a pasta correspondente possui grant SAF independente. Permissão de áudio não é usada como permissão de leitura de texto. IDs e limites da árvore são validados, inclusive para providers com IDs opacos.
- Cache de cabeçalhos, resultados vazios, diretórios e letras, com limite de 2 MiB/32 entradas e validade de 5 segundos; tamanho/data/URI compõem a identidade. Atualizar letras ignora o cache; reabrir o painel após expirar reconsulta. Alterações externas com o painel já aberto exigem atualizar/reabrir. Não há polling contínuo no player.
- `.txt` continua sendo letra somente quando selecionado explicitamente. Texto manual e .lrc/.txt selecionados permanecem privados. Decodificação de texto reconhece UTF-8, Latin-1 e UTF-16 com BOM. Nunca há geração ou busca remota de letras.
- O relógio, pausas, busca, offset LRC e ajuste por faixa permanecem no sistema atual; não foi criado um segundo relógio.

## Atalhos Android

`FolderShortcuts.kt` usa ShortcutManager, ShortcutInfo e requestPinShortcut, disponíveis desde o minSdk 26. O menu da pasta oferece **Adicionar à tela inicial**. O app pede a confirmação ao launcher; envio da solicitação não é tratado como criação confirmada. Um receiver privado recebe o callback oficial.

O atalho usa Intent explícito com ID de um registro privado de pasta. O endereço completo fica persistido no Onda, com volume/grant/documento verificados. Na abertura fria, a navegação aguarda a inicialização do Explorer; em app aberto, onNewIntent entrega a mesma ação. Não começa a tocar nem importa músicas.

Pasta removida, cartão ausente ou grant revogado geram erro com a pasta identificada e ação **Reconectar pasta do atalho**. O seletor Android permite associar a pasta novamente ao mesmo ID. Uma pasta MediaStore sem áudios acessíveis pode ser indistinguível de pasta removida e é informada como indisponível; pastas vazias são navegáveis via SAF.

IDs inválidos, arquivos individuais, listagens de “Todas as músicas” e caminhos com travessia não são aceitos como pasta de atalho. Nenhuma permissão ampla de armazenamento foi acrescentada.

## Fixar pasta no Onda

O menu de uma pasta também oferece **Fixar pasta no Onda**, reaproveitando a persistência de pastas salvas. Aparece na seção de pastas e nos acessos do Início. Essa ação não chama importação. O atalho do launcher é independente. A estrela mantém sua semântica anterior de favoritar e adicionar referências à biblioteca; desafixar não apaga músicas.

## Verificação

- 294 testes JavaScript passaram localmente e na CI, assim como a integração JSDOM.
- CI do código `1a37d3447586c6606673e2eec9242affb22a3836`: https://github.com/ionatasr0/Onda-Player/actions/runs/40206957984 — jobs APK e navegador aprovados.
- 205 testes nativos passaram, 0 falhas e 0 ignorados; inclui 6 testes do repositório de letras e 4 de atalhos.
- Debug/release compilaram. Lint debug: 0 erros, 76 avisos e 1 nota. Não é uma declaração de ausência de avisos.
- APK build 41 baixado e conferido com SHA-256 `2112996a204039e89307c22dea00a68e2fa2acf1775b915c47f50c2ff9e5f7bc`.
- A primeira rodada encontrou uma falha no carregador do fixture de teste. Foi corrigida; a segunda rodada validou o conjunto completo, incluindo fallback privado quando a origem fica sem acesso.
- Novos testes nativos cobrem letras de fonte temporária, cache, atualização de LRC, revogação, rejeição de TXT automático, UTF-16, API de atalhos, persistência, abertura fria/quente, launcher sem suporte e recuperação de permissão.
- Teste de navegador exercita a interface real com doubles explícitos de armazenamento/launcher, verificando os menus, navegação exata e ausência de importação/reprodução.
- O SHA de código acima identifica o APK testado. Este registro de validação pode estar num commit posterior de documentação, sem mudança do APK.

## Teste no M34

1. Instalar a build 41 sobre a 40. Tocar um MP3/FLAC diretamente no Explorer, sem adicionar, e abrir Letras.
2. Autorizar no Explorer uma pasta com `musica.flac` e `musica.lrc`; conferir a letra, pausar e buscar para frente/trás. Editar o LRC e usar Atualizar.
3. Na pasta, abrir ⋯ → Adicionar à tela inicial, confirmar no Android e testar o atalho com o app aberto e depois de encerrá-lo.
4. Revogar o acesso ou retirar o SD e verificar o aviso e a reconexão pelo seletor.
5. Usar Fixar pasta no Onda e conferir o acesso no Início sem aumentar o número de músicas da biblioteca.

A CI/Robolectric não substitui o teste com o launcher físico do M34, providers reais e arquivos do usuário. Movimentação de arquivos permanece na Etapa 4; nenhuma exclusão ou movimentação foi incluída aqui.
