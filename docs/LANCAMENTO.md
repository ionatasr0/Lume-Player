# Preparação do lançamento público

## Apresentação preparada

- [x] README com descrição do app, recursos, requisitos e acesso aos downloads.
- [x] Histórico de novidades separado das versões efetivamente publicadas.
- [x] Guia de instalação e atualizações.
- [x] Descrição das consultas opcionais de letras e dos dados usados.
- [x] Modelos de issues e notas de versão.

## Descrição curta para o campo About

> Player de música local para Android, com letras sincronizadas, temas e Onda Labs: equalizador, efeitos e perfis de fones.

Sugestões de tópicos: `android`, `music-player`, `kotlin`, `jetpack-compose`, `media3`, `offline-music`, `equalizer`.

## Decisões e verificações antes de abrir ao público

### Assinatura do aplicativo

A revisão usada para esta preparação inclui `signing/onda-test.keystore` no Git e usa essa chave tanto no build debug quanto no release.

- [ ] Definir uma chave de distribuição privada e o plano de atualização dos APKs já instalados.
- [ ] Retirar a chave de distribuição do código versionado e disponibilizá-la ao CI por um mecanismo privado.
- [ ] Rever a exposição no histórico, nas branches e nas tags; apagar um arquivo apenas da versão atual não o remove das revisões antigas.
- [ ] Validar instalação e atualização com a assinatura escolhida.

Não trocar a chave silenciosamente: APKs com assinatura diferente podem não atualizar as instalações existentes.

### Licença e componentes

- [ ] Escolher e adicionar a licença do código próprio.
- [ ] Conferir os avisos das dependências no APK e as obrigações de distribuição do FFmpeg, JAudioTagger, fontes e base de fones.
- [ ] Confirmar o material de fonte e os avisos necessários para a configuração nativa efetivamente distribuída.

### Versão pública

- [ ] Definir a versão pública e incrementar o `versionCode` a cada nova atualização distribuída. A base desta documentação ainda usa 50.
- [ ] Validar o APK selecionado em aparelhos reais: instalação, atualização, biblioteca, fila, reprodução em segundo plano, letras e permissões.
- [ ] Testar os formatos anunciados, especialmente WMA e APE, e confirmar o comportamento do bit perfect com DAC USB compatível.
- [ ] Conferir testes e lint da revisão escolhida. O workflow atual permite gerar um APK independentemente do resultado do job de verificação; APK gerado não equivale a testes aprovados.
- [ ] Preencher as notas de versão, anexar APK e SHA-256 e identificar a revisão do código.
- [ ] Revisar os releases antigos que já estão publicados: eles também ficarão visíveis se o repositório for aberto.
- [ ] Adicionar capturas reais do app correspondentes ao APK selecionado.
- [ ] Aplicar a descrição curta no About e revisar os links de download.
- [ ] Confirmar a publicação do release e a mudança de visibilidade quando o lançamento estiver pronto.

## Limite desta preparação

A documentação descreve o código da `main` na revisão `c805d1d`. Ela não certifica um APK como estável, não decide a licença e não altera a visibilidade do repositório. Os itens abertos acima precisam ser resolvidos na preparação da distribuição.
