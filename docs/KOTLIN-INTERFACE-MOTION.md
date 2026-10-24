# Kotlin — interface, cartões e limpeza visual

Data: 24/10/2026. Base aprovada pelo usuário: `labs/kotlin-playback-corrected`,
`6844f0d7f493e02b2e76ec414ca1cd30fd0f10e6`.
Branch experimental: `labs/kotlin-interface-motion`. Versão mantida: **1.0.3 / 39**.

## Migração da apresentação Android

Partes da interface antes implementadas em Java dentro de `MainActivity` foram extraídas para Kotlin:

- `WebViewPresentation`: aplicação das margens de barras/cutout/teclado por API, cor inicial,
  barras do sistema, ícones claros/escuros, detecção do tema e configuração das barras de rolagem.
- `WebFullscreenController`: sobreposição de vídeo, rejeição de abertura duplicada, restauração da
  mesma WebView e callback de fechamento. O fechamento também ocorre antes de destruir a WebView;
  o callback é limpo antes de ser chamado para evitar fechamento duplicado por reentrada.
- `DeviceInfoSnapshot`: JSON usado em Configurações/Seu dispositivo, incluindo versão e rótulo da
  saída de áudio. Mantidos os campos e prioridade Bluetooth > fio > USB > alto-falante.

A Activity e a ponte pública continuam Java e delegam para as novas classes Kotlin via `@JvmStatic`
ou métodos de instância. A página principal continua WebView/HTML/CSS/JavaScript. Esta entrega não
transforma toda a interface em Compose. As telas Compose já existentes são preservadas.

Os arquivos do motor Kotlin, `PlaybackService`, `FloatPcmCheck`, os algoritmos DSP, as permissões,
a resolução de fontes e a política de alta resolução não foram modificados.

## Mudanças solicitadas

### Líquido acompanha o arraste

`card-liquid-motion.js` acompanha o deslocamento horizontal e a rolagem nativa do carrossel. Funciona
após `pointercancel` e durante a inércia da rolagem, nos dois sentidos. A posição do líquido segue
uma mola amortecida e retorna ao repouso quando o gesto termina. Não cancela eventos nem intercepta
cliques; não emite comandos de áudio. A animação só mantém requestAnimationFrame enquanto há
movimento e termina ao estabilizar, ocultar o documento ou desativar movimento.

Novos grupos SVG `.lab-surface` e `.onda-surface` recebem a inclinação/deslocamento sem substituir
os transforms das ondas e bolhas existentes. Respeita a preferência do app e `prefers-reduced-motion`.
O binding é único por carrossel e oferece descarte de listeners e frame pendente.

### Barra lateral escondida

As barras vertical/horizontal da WebView são desligadas na apresentação Android. CSS oculta também
as barras dos painéis internos, inclusive regras antigas com `scrollbar-width:thin`, preservando
rolagem por toque, teclado e trackpad. Não foi usado `overflow:hidden` para bloquear a rolagem.

### Sombra do vinil

A regra posterior em `player-beta.css` reintroduzia a sombra pesada do disco. Foi removida, junto
aos tokens `--shadow-vinyl`; o disco e sua cena ficam sem sombra externa/filtro e mantêm o recorte
circular, sulcos, reflexo discreto e rotação. Verificado nos temas Escuro, Clássico e Branco.

### Glass removido

Removidos o seletor em Configurações, a escolha no onboarding, o fundo ambiental, os observers,
os arquivos `android-glass.js/css` e os seletores/tokens Glass dos estilos restantes. Seletores
normais compartilhados foram preservados com remoção por parser CSS, sem apagar estilos vizinhos.

A preferência antiga `glass` é retirada do armazenamento sem apagar tema, fila, ajustes de áudio
ou preferências desconhecidas. O boot não aplica Glass nem por um quadro. O cache offline recebeu
uma nova chave e inclui os módulos novos para não reativar arquivos antigos.

## Validação

| Verificação | Resultado |
| --- | --- |
| Build limpo e build final debug/release | Aprovados |
| JVM/Robolectric | **168 testes em 42 suítes**, 0 falhas/erros/ignorados |
| JavaScript | **285 testes**, 0 falhas/ignorados |
| Integração JSDOM | Aprovada; biblioteca, fila, preferências desconhecidas e áudio nativo preservados |
| Lint debug/vital release | Aprovados; debug: 0 erros, 54 avisos |
| Assinatura e zipalign | Assinatura v2 válida, 1 signatário; alinhamento aprovado |
| Isolamento debug/release | Laboratório Compose debug fora do release |
| Inspeção do APK | Assets finais idênticos às fontes; novas classes Kotlin e FloatPcmCheck presentes; arquivos Glass ausentes |
| `git diff --check` | Aprovado |

`InterfacePresentationTest`: quatro verificações em API **26, 28 e 35** (12 casos). Confere margens
aplicadas uma vez, atualização do teclado, documento preservado na troca de tema, flags existentes,
scrollbars, tela cheia/callback e dados do aparelho. Os testes anteriores do motor continuam aprovados.

`card-liquid-motion.test.js`: quatro testes de direção, repouso sem loop permanente, rolagem após
pointercancel, movimento reduzido, documento oculto, binding único e descarte.

`interface-motion-browser.cjs`: Chromium real, gestos de toque por CDP nos dois sentidos e rolagem
nativa, retorno ao repouso, ausência de comandos de áudio, migração de preferência Glass, scrollbar
interna, vinil com tamanho real/circular/sem sombra nos três temas, movimento reduzido e horizontal.
Capturas internas foram inspecionadas visualmente depois do fim da transição de abertura.
O teste foi adicionado ao job de navegador do workflow.

`beta10-settings-browser.cjs`: **12 combinações de tema/viewport** aprovadas, incluindo configurações,
dados do aparelho, cópia e FAQ. Testes de aparência antigos foram atualizados para exigir a remoção
de Glass e preservar as outras verificações.

### Falha visual preexistente reproduzida

O teste geral `beta10-player-browser.cjs` falha na asserção **“artist and quality badge share a line”**
no Chromium local. O mesmo teste foi executado contra uma cópia sem alterações dos assets de
**6844f0** e falhou na mesma asserção, no mesmo ambiente. Não se declara esse teste aprovado e ele
não foi enfraquecido para esconder a falha. A regressão específica do vinil desta entrega passou.

Ambiente de navegador local: Playwright 1.56.1 / Chromium 141, instalados como ferramentas temporárias,
sem adicioná-los às dependências do aplicativo. O runtime pré-instalado não conseguiu baixar seu
Chromium; uma instalação isolada funcional permitiu executar a QA. O workflow mantém sua versão
Playwright já definida. APIs Android antigas usadas para manter compatibilidade geram avisos de
obsolescência, sem erros de compilação/lint.

## APK

`Onda-Player-1.0.3-Kotlin-Interface.apk`

SHA-256: `d75f1363a583646b8572f80d0f868622f1e3da5f0e57af996c3907d79b702d61`.

A verificação nativa foi feita com Robolectric, não no aparelho físico. Validar no M34 a rolagem,
o líquido ao puxar os cartões, as barras/teclado, o vinil nos temas, tela cheia de vídeo e o retorno
à música. As correções de ruído e chavinhas da base aprovada permanecem nesta versão.
