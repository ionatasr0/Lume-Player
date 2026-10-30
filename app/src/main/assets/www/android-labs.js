// Onda Labs (0.14.2.4) — o terreno: atalho no Início, a página e um registro de experimentos.
// Cada experimento se registra com OndaLabs.register({...}) e ganha um cartão; ao abrir, recebe um
// palco vazio (stage) dentro da página para montar a própria interface. Tudo offline, no aparelho.
// Como criar um experimento: docs/ONDA-LABS.md.

import {compactLabsArt,watchCardArt} from './android-card-art.js';

export const LAB_STATUS={ready:'Pronto',beta:'Beta',soon:'Em breve'};
const ID=/^[a-z0-9][a-z0-9-]{1,39}$/;

/** Valida o que um experimento declara. Devolve null quando não dá para mostrar. */
export function cleanExperiment(value){
  if(!value||typeof value!=='object'||!ID.test(String(value.id||'')))return null;
  const title=String(value.title||'').trim().slice(0,40);if(!title)return null;
  return {
    id:value.id,title,
    description:String(value.description||'').trim().slice(0,160),
    icon:/^[a-z-]{2,24}$/.test(String(value.icon||''))?value.icon:'flask',
    status:Object.hasOwn(LAB_STATUS,value.status)?value.status:'soon',
    order:Number.isFinite(value.order)?value.order:100,
    open:typeof value.open==='function'?value.open:null,
    close:typeof value.close==='function'?value.close:null
  };
}
/** Prontos primeiro, depois beta, depois "em breve"; empate pela ordem e pelo nome. */
export function sortExperiments(list){
  const rank={ready:0,beta:1,soon:2};
  return [...list].sort((a,b)=>rank[a.status]-rank[b.status]||a.order-b.order||a.title.localeCompare(b.title,'pt-BR'));
}

export function setupLabs({escape=v=>String(v),icon=()=>'',notify=()=>{},doc=document}={}){
  const $=id=>doc.getElementById(id);
  const registry=new Map();let active=null;
  // Operação Labs 29/10 (só a build Labs usa): ferramenta fixa no topo da página, fora da grade de cartões.
  let feature=null,featureHost=null,featureMounted=false;

  // Compact Home shortcut. The experiment registry and its execution paths stay unchanged.
  const card=$('home-labs');
  function renderCard(){
    if(!card)return;card.hidden=false;
    const list=sortExperiments([...registry.values()]);
    card.innerHTML=`<button class="labs-card" type="button" id="labs-open" aria-haspopup="dialog">
      <span class="v2-labs-copy"><strong class="labs-card-title">Onda Labs</strong>
      <span class="labs-card-chips">${['fade',feature&&!registry.has('audio-lab')?'audio-lab-pro':'audio-lab'].map(id=>list.find(x=>x.id===id)).filter(Boolean).map(x=>`<span>${escape(x.title)}${x.status==='soon'?' · em breve':x.status==='beta'?' · beta':''}</span>`).join('')}</span></span>
      ${compactLabsArt()}</button>`;
    $('labs-open').addEventListener('click',()=>open());
  }

  // Página (tela cheia, no mesmo formato da Sua Onda).
  const page=doc.createElement('dialog');page.id='onda-labs';page.className='labs-page';page.setAttribute('aria-labelledby','labs-title');
  page.innerHTML=`<div class="labs-scroll">
    <header class="labs-header"><button class="icon-button" type="button" id="labs-back" aria-label="Voltar">${icon('down')}</button><div><p class="eyebrow">EXPERIMENTOS</p><h1 id="labs-title">Onda Labs<span>.</span></h1><p class="labs-subtitle" id="labs-subtitle">Mixe, misture e se divirta. Tudo acontece no seu aparelho, sem internet.</p></div></header>
    <div id="labs-grid" class="labs-grid" role="list"></div>
    <section id="labs-stage" class="labs-stage" aria-live="polite" hidden></section>
    <footer class="labs-footer"><p>${icon('info')} Experimentos podem mudar ou sair. Suas músicas originais nunca são alteradas.</p></footer>
  </div>`;
  doc.body.append(page);
  const grid=$('labs-grid'),stage=$('labs-stage');

  function renderGrid(){
    const list=sortExperiments([...registry.values()]);
    grid.innerHTML=list.length?list.map(x=>`<button type="button" role="listitem" class="labs-tile" data-lab-open="${escape(x.id)}" data-lab-status="${x.status}">
      <span class="labs-tile-icon">${icon(x.icon)}</span>
      <span class="labs-tile-text"><strong>${escape(x.title)}</strong>${x.description?`<small>${escape(x.description)}</small>`:''}</span>
      <span class="labs-badge">${LAB_STATUS[x.status]}</span></button>`).join('')
      :'<p class="labs-empty">Nenhum experimento por aqui ainda.</p>';
  }
  function unmountFeature(){if(featureMounted){featureMounted=false;try{feature.unmount?.(featureHost);}catch{}}if(featureHost){featureHost.hidden=true;featureHost.replaceChildren();}}
  function mountFeature(){
    if(!feature||!page.open)return;
    if(!featureHost){featureHost=doc.createElement('section');featureHost.id='labs-feature';featureHost.className='labs-feature';featureHost.setAttribute('aria-labelledby','labs-feature-title');grid.before(featureHost);}
    if(featureMounted)return;
    featureHost.hidden=false;
    featureHost.innerHTML=`<div class="labs-stage-bar"><strong id="labs-feature-title">${escape(feature.title)}</strong><span class="labs-badge">${LAB_STATUS[feature.status]}</span></div>`;
    const body=doc.createElement('div');body.className='labs-stage-body';body.dataset.labStage=feature.id;featureHost.append(body);
    featureMounted=true;
    try{feature.mount(body,{notify,openExperiment});}catch(error){unmountFeature();console.error(error);}
  }
  function showGrid(){
    if(active){try{active.close?.(stage);}catch{}}
    active=null;stage.hidden=true;stage.replaceChildren();grid.hidden=false;
    $('labs-title').firstChild.nodeValue='Onda Labs';$('labs-subtitle').hidden=false;
    mountFeature();
  }
  /** Abre o experimento no palco. `open(stage,{back,notify})` monta a interface dele. */
  function openExperiment(id){
    if(feature&&id===feature.id&&!registry.has(id)){
      if(!page.open)page.showModal();
      showGrid();featureHost?.scrollIntoView?.({block:'start'});return true;
    }
    const x=registry.get(id);if(!x)return false;
    if(x.status==='soon'||!x.open){notify(`${x.title} chega em breve no Onda Labs.`);return false;}
    showGrid();unmountFeature();active=x;grid.hidden=true;stage.hidden=false;
    const bar=doc.createElement('div');bar.className='labs-stage-bar';
    bar.innerHTML=`<button type="button" class="subtle-button" data-lab-back>${icon('arrow')} Todos os experimentos</button><span class="labs-badge">${LAB_STATUS[x.status]}</span>`;
    const body=doc.createElement('div');body.className='labs-stage-body';body.dataset.labStage=x.id;
    stage.append(bar,body);$('labs-title').firstChild.nodeValue=x.title;$('labs-subtitle').hidden=true;
    try{x.open(body,{back:showGrid,notify,close:()=>page.close()});}catch(error){showGrid();notify('Este experimento não abriu. Tente de novo.');console.error(error);}
    page.querySelector('.labs-scroll').scrollTop=0;return true;
  }
  // Android: a página do Labs e o Audio Lab Pro são telas em Kotlin. Os experimentos continuam registrados aqui.
  const bridge=()=>globalThis.OndaAndroid;
  const nativeLabs=()=>{try{return bridge()?.composeLabsAvailable?.()===true;}catch{return false;}};
  function themeColors(){
    try{const css=getComputedStyle(doc.documentElement);return ['--color-bg','--color-text','--color-surface','--color-surface-2','--color-border','--color-brand','--color-on-brand','--color-home-chip','--color-card-potion','--color-text-2','--color-folder-dashed'].map(name=>{const probe=doc.createElement('span');probe.style.color=css.getPropertyValue(name);doc.body.append(probe);const value=getComputedStyle(probe).color;probe.remove();return value;});}catch{return [];}
  }
  function openNative(id){
    const motion=!!doc.getElementById('settings-animations')?.checked&&!globalThis.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches;
    try{bridge().composeLabsOpen(JSON.stringify({experiment:typeof id==='string'?id:'',colors:themeColors(),motion}));return true;}catch{return false;}
  }
  function open(id){
    if(nativeLabs()&&(!id||id==='audio-lab'||id==='audio-lab-pro'||id==='fade')&&openNative(id))return;
    renderGrid();showGrid();if(!page.open)page.showModal();page.querySelector('.labs-scroll').scrollTop=0;
    if(id)openExperiment(id);else mountFeature();
  }
  grid.addEventListener('click',event=>{const tile=event.target.closest('[data-lab-open]');if(tile)openExperiment(tile.dataset.labOpen);});
  stage.addEventListener('click',event=>{if(event.target.closest('[data-lab-back]'))showGrid();});
  $('labs-back').addEventListener('click',()=>page.close());
  page.addEventListener('close',()=>{showGrid();unmountFeature();});

  function register(value){
    const x=cleanExperiment(value);if(!x)return false;
    registry.set(x.id,x);renderCard();if(page.open&&!active)renderGrid();return true;
  }
  /** Uma ferramenta fixa no topo da página (não vira cartão). `mount(host,{notify,openExperiment})`, `unmount(host)`. */
  function setFeature(value){
    const x=cleanExperiment({...value,status:value?.status||'beta'});
    if(!x||typeof value.mount!=='function')return false;
    if(feature)unmountFeature();
    feature={...x,mount:value.mount,unmount:typeof value.unmount==='function'?value.unmount:null};
    registry.delete(x.id);renderCard();if(page.open&&!active){renderGrid();mountFeature();}return true;
  }
  const api={register,open,openExperiment,setFeature,feature:()=>feature&&{id:feature.id,title:feature.title},list:()=>sortExperiments([...registry.values()]).map(({open,close,...x})=>x),page};
  globalThis.OndaLabs=api;

  // Primeiro morador: o Onda Mix (a página dele vem depois).
  register({id:'onda-mix',title:'Onda Mix',description:'Misture duas músicas com transição suave, como um DJ.',icon:'shuffle',status:'soon',order:1});
  renderCard();watchCardArt(doc.getElementById('home-cards'),doc);
  return api;
}
