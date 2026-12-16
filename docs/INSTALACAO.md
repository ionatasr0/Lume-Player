# Instalação e atualizações

## Requisitos

- Android 8.0 (API 26) ou superior.
- Arquivos de música disponíveis no aparelho.
- Espaço livre para o APK, a instalação e os dados do app.
- A compilação atual inclui componentes nativos para ARM64 (`arm64-v8a`). Outros tipos de processador precisam de uma compilação compatível.

O modo bit perfect exige Android 14 ou superior, DAC USB compatível e confirmação do sistema. Ter um arquivo sem perdas ou conectar um DAC não garante sua ativação.

## Download oficial

Use os [Releases do Onda Player](https://github.com/ionatasr0/Onda-Player/releases) e confira o nome, a versão e as notas do lançamento.

O lançamento público ainda está em preparação. Releases antigos, builds de diagnóstico e rascunhos internos não representam automaticamente a versão recomendada. Rascunhos não ficam disponíveis para o público.

Em **Assets**, baixe o arquivo **.apk**. “Source code (zip)” e “Source code (tar.gz)” são arquivos do projeto, não instaladores. O arquivo **.sha256**, quando fornecido, permite conferir a integridade do APK.

## Primeira instalação

1. Abra o APK baixado.
2. Se o Android solicitar, permita que o navegador ou gerenciador de arquivos instale esse aplicativo.
3. Conclua a instalação e abra o Onda Player.
4. Autorize o acesso às músicas que deseja incluir na biblioteca.

A leitura de imagens pode ser usada para localizar capas soltas nas pastas. As notificações permitem exibir os controles de reprodução. O funcionamento das permissões varia com a versão do Android.

## Atualizar

Baixe o APK mais recente do mesmo canal e instale sobre o anterior. A atualização precisa ser compatível com o aplicativo instalado e usar a mesma assinatura.

Se o Android recusar a atualização, confira a versão e as notas do release. Evite desinstalar de imediato: a remoção do app pode apagar configurações e dados locais. Exporte o backup disponível nos ajustes antes de uma migração indicada pelo mantenedor.

## Dúvidas comuns

**Precisa de internet para ouvir?**  
A biblioteca local funciona offline. A rede é opcional para buscar letras.

**Por que a letra não acompanha palavra por palavra?**  
A fonte precisa incluir os tempos de cada palavra. Uma letra sincronizada apenas por linha continuará sendo apresentada por linha.

**Por que uma música não aparece?**  
Confira a permissão de áudio, os filtros, as pastas ignoradas e a lista de músicas ocultas nos ajustes.

**O selo mostra a qualidade do arquivo. Isso comprova a saída final?**  
Não. Formato, bits e frequência do arquivo não comprovam sozinhos o sinal entregue ao dispositivo. O modo bit perfect tem indicação própria, condicionada à confirmação do Android.

**Encontrei um erro.**  
Abra uma [issue](https://github.com/ionatasr0/Onda-Player/issues) com a versão do app e os passos para reproduzir.
