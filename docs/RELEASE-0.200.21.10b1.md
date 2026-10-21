# Onda Player 0.200.21.10b1

**Nova numeração:** `0.200` · dia `21` · mês `10` · `b1` = build 1. `versionName` **0.200.21.10b1**, `versionCode` **26**. Mesmo `applicationId` e mesma chave de teste: instala por cima da 0.14.2.4. Inclui tudo da 0.14.2.4 (PR #8).

## Novidades

| Pedido | Como ficou |
|---|---|
| Tema automático do celular | Novo tema **Automático · igual ao celular** em Configurações → Aparência. O Onda segue o modo claro/escuro do Android e troca na hora quando o celular troca (inclusive no horário programado), junto com a barra de status e a de navegação. Quem estava no Escuro (o padrão) passa para Automático na atualização. Quem tinha escolhido Branco ou AMOLED continua como estava. |
| Pastas na Biblioteca | Nova aba **Pastas** em Minha Biblioteca, com cada pasta que tem música (ex.: Music/Rock, Download/WhatsApp Audio, cartão SD), quantas músicas tem e quanto tempo dura. Ao abrir uma pasta, aparecem só as músicas dela, com **Ouvir esta pasta** e **Aleatório**, e a fila passa a ser só aquela pasta, sem misturar. As músicas encontradas antes desta versão não tinham a pasta guardada; o Onda pergunta ao Android uma vez (só leitura) e lembra. O botão Voltar do Android sai da pasta. |
| Travadas ao deslizar | A capa não segue mais o dedo (era isso que travava). Deslizar decide próxima ou anterior quando você solta e troca a faixa com **a mesma animação dos botões** Próxima/Anterior. |
| Onda Labs: Fade in e fade out | Primeiro experimento do Labs (Beta). Quando ligado, cada música começa subindo o volume e termina descendo antes do fim, e também volta da pausa subindo. A duração vai de 0,5 s a 12 s (padrão 3 s), com um desenho da curva. Quem faz o fade é o serviço de áudio do Android, então funciona com a tela apagada, na notificação e no Bluetooth. Vem desligado. |
| Forçar volume até 300% | **Mais → Forçar volume**: 100%, 150%, 200%, 250% ou 300% da faixa original. Acima de 100%, o botão Mais mostra o valor e aparece o aviso: *o som distorce, o Onda não garante a qualidade, cuidado com fones*. O ganho é aplicado no áudio (antes do EQ), e um limitador suave segura os picos: a música distorce, mas não "estoura". |

## Nativo
- `FadePolicy` (curva seno, sem fade out em faixas curtas ou de duração desconhecida) e o fade no `PlaybackService` (volume do ExoPlayer a cada 40 ms só enquanto toca, multiplicado com o timer e a margem do EQ).
- `OndaLoudness.setBoost` (1× a 3×) no mesmo processador da normalização.
- `NativeFolders` (RELATIVE_PATH no Android 10+, caminho completo no 8–9). `relativePath` passa a ir junto nas músicas novas do MediaStore.
- `systemTheme()` na ponte e aviso ao WebView em `onConfigurationChanged`. O `uiMode` já estava em `configChanges`, então a tela não é recriada.
- Comandos `boost` e `fade` também valem antes de o serviço nascer (`audioExtras()` na ponte).

## Testes
- `tests/onda200.test.js`: tema, pastas, gesto, Forçar volume e fade (regras e nativo).
- `tests/integration/onda200-browser.cjs` (`npm run test:200`):
  - tema seguindo e trocando com o celular;
  - escolha fixa mantida;
  - AMOLED preservado;
  - Pastas (lista, pasta antiga perguntada ao Android, ouvir só a pasta, voltar);
  - deslizar sem arrastar a capa;
  - 300% com aviso;
  - fade no Labs.
- `Onda200Test` (Robolectric, APIs 28 e 35): curva do fade, ajustes guardados, ganho de 3× com pico limitado e caminhos de pasta.
- Ajustado: `onda01421` (o fade entra na mesma conta de volume do timer).

## Conferir no aparelho
1. **Tema:** deixar em Automático e trocar o celular entre claro e escuro pelo painel rápido. O Onda deve trocar na hora, com as barras do sistema juntas.
2. **Pastas:** abrir Minha Biblioteca → Pastas, conferir os nomes (inclusive do cartão SD), abrir uma pasta e tocar **Ouvir esta pasta**. A fila deve ter só ela.
3. **Deslizar:** deslizar a capa várias vezes seguidas. Não deve travar, e a animação deve ser igual à do botão.
4. **Fade:** em Labs → Fade in e fade out, ligar com 5 s, deixar uma música acabar (deve descer e a próxima subir) e pausar/voltar.
5. **Forçar volume:** 200% e 300% com uma música baixa. Volta para 100% normalmente.
