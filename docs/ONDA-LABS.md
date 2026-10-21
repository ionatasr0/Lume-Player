# Onda Labs — como criar um experimento

O Onda Labs é a página de experimentos do Onda (atalho no Início, logo depois de Sua Onda). A 0.14.2.4 entrega só **o terreno**: o atalho, a página, a grade de cartões e um palco vazio. Cada experimento monta a própria tela dentro desse palco.

Código: `app/src/main/assets/www/android-labs.js` (lógica) e a seção "Onda Labs" de `android-player-tools.css` (estilos).

## Registrar um experimento

Crie um arquivo `android-labs-<nome>.js` (os arquivos só do Android começam com `android-`), importe em `app.js` e registre:

```js
// android-labs-mix.js
export function registerMix({labs,media,getTracks,notify}){
  labs.register({
    id:'onda-mix',              // a-z, 0-9 e "-" (2 a 40 caracteres); mesmo id = substitui o cartão
    title:'Onda Mix',           // até 40 caracteres
    description:'Misture duas músicas com transição suave, como um DJ.',
    icon:'shuffle',             // nome de um <symbol id="i-…"> do index.html (padrão: flask)
    status:'beta',              // 'ready' (Pronto) · 'beta' (Beta) · 'soon' (Em breve, não abre)
    order:1,                    // menor aparece antes, dentro do mesmo status
    open(stage,{back,close,notify}){
      // stage é um <div> vazio dentro da página. Monte aqui a sua tela.
      stage.innerHTML='<p>Escolha duas músicas…</p>';
      // back() volta para a grade; close() fecha o Labs.
    },
    close(stage){ /* opcional: parar áudio, timers etc. ao sair */ }
  });
}
```

Em `app.js`, depois de `setupLabs(...)`:

```js
const labs=setupLabs({escape,icon,notify:toast});
registerMix({labs,media:audio,getTracks:()=>state.tracks,notify:toast});
```

O Onda Mix já vem registrado como "Em breve". Registrar de novo com o mesmo `id` troca o cartão.

## API

`window.OndaLabs` (também é o retorno de `setupLabs`):

| Método | O que faz |
|---|---|
| `register(experimento)` | Valida e adiciona (ou substitui) o cartão. Devolve `false` se faltar `id` ou `title`. |
| `open(id?)` | Abre a página; com `id`, já abre o experimento. |
| `openExperiment(id)` | Abre no palco (só `ready`/`beta` com `open`). |
| `list()` | Experimentos em ordem (sem as funções). |
| `page` | O `<dialog>` da página. |

Ordem da grade: Pronto → Beta → Em breve, depois `order`, depois nome.

## Regras da casa

- **Offline.** Nada de internet obrigatória. Se um experimento usar a rede, ela é um extra opcional.
- **Arquivos do usuário são só leitura.** Para criar algo (um mix, um corte), salve como arquivo novo. O caminho pronto é `MediaSaver` no nativo (Música/Onda e Imagens/Onda); veja `NativeTrimmer` como exemplo.
- **Um player só.** Para tocar, use o `audio` do app (o mesmo ExoPlayer). Se o experimento precisar de dois sons ao mesmo tempo (Onda Mix), isso pede um caminho nativo próprio, e não um segundo `<audio>` escondido.
- **Animações:** respeite `body.reduce-motion` e `prefers-reduced-motion`.
- **Testes:** um `tests/<versão>.test.js` para as regras e, se tiver tela, um teste de navegador em `tests/integration/`.
