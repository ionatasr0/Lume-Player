// Onda 0.14.2 — movimento do player.
// Só observa o DOM que o app já atualiza (classe is-expanded, modo, capa, título, ícone de play)
// e toca animações curtas de transform/opacity pela Web Animations API. Nada aqui toca no áudio,
// na fila ou no layout: nenhuma leitura de layout por quadro, nenhuma animação de blur/width/height.
// Com "Animações" desligado ou prefers-reduced-motion: sem movimento, só uma troca de opacidade curta.

const system=globalThis.matchMedia?.('(prefers-reduced-motion: reduce)');
export const reducedMotion=()=>document.body.classList.contains('reduce-motion')||!!system?.matches;

/** Lê os tokens de movimento definidos no CSS (android-motion.css), com valores de reserva. */
export function motionTokens(root=document.documentElement){
  const style=getComputedStyle(root),ms=(name,fallback)=>{const value=parseFloat(style.getPropertyValue(name));return Number.isFinite(value)?value:fallback;};
  const ease=(name,fallback)=>style.getPropertyValue(name).trim()||fallback;
  return {
    fast:ms('--dur-fast',140),med:ms('--dur-med',280),slow:ms('--dur-slow',420),stagger:ms('--stagger',30),
    out:ease('--ease-out','cubic-bezier(.22,1,.36,1)'),in:ease('--ease-in','cubic-bezier(.55,0,1,.45)'),spring:ease('--ease-spring','cubic-bezier(.34,1.56,.64,1)')
  };
}

/**
 * Entrada: parte de `from` e termina no valor do CSS (keyframe implícito).
 * Reduzido: só opacidade, curta, sem deslocamento.
 */
const running=new Set();
function track(animation){
  if(!animation)return null;running.add(animation);
  const done=()=>running.delete(animation);animation.finished.then(done,done);return animation;
}
/** Conclui na hora as entradas em andamento (ex.: o dedo começou a arrastar o player). */
export function settleMotion(){for(const animation of [...running]){try{animation.finish();}catch{}}running.clear();}
export function enter(element,from,{duration,delay=0,easing}={}){
  if(!element?.animate)return null;
  const t=motionTokens();
  try{
    // Só o quadro inicial: o final é o valor atual do CSS (ex.: verso ativo em scale(1.04), opacidade por distância).
    if(reducedMotion())return track(element.animate([{offset:0,opacity:0}],{duration:Math.min(t.fast,140),easing:'linear'}));
    return track(element.animate([{offset:0,...from}],{duration:duration??t.slow,delay,easing:easing||t.out,fill:'backwards'}));
  }catch{return null;}
}

// Direção da troca de faixa (1 = próxima, −1 = anterior), marcada por botões e gestos.
let direction=1,directionUntil=0;
export function markDirection(value){direction=value<0?-1:1;directionUntil=performance.now()+1500;}
export function setupMotion(){
  const panel=document.getElementById('expanded-player');if(!panel?.animate)return;
  // 0.200 b2: os tokens do CSS são lidos uma vez a cada poucos segundos (getComputedStyle por troca de música custava caro).
  let tokens=null,tokensAt=0;
  const t=()=>{const now=performance.now();if(!tokens||now-tokensAt>3000){tokens=motionTokens();tokensAt=now;}return tokens;};
  const expanded=()=>panel.classList.contains('is-expanded');
  const visible=element=>element&&element.offsetParent!==null;

  // Abrir o player: o conteúdo sobe em cascata junto com a folha (a folha já anima em app.js).
  function riseContent(){
    const {stagger}=t();
    const mode=panel.dataset.playerMode;
    const parts=['.expanded-header',mode==='lyrics'?'.lyrics-panel':'#player-art-space','.player-track-info','.sheet-timeline','.expanded-actions','.expanded-bottom-tools','.player-queixo']
      .map(selector=>panel.querySelector(selector)).filter(visible);
    parts.forEach((part,index)=>enter(part,{opacity:0,transform:`translateY(${18+index*3}px)`},{delay:40+index*(stagger+8)}));
  }

  // Capa / Letras / Vinil: quem chega entra com fade + escala/deslocamento curto.
  // Quem sai some na hora (saída mais rápida que a entrada) e o modo muda sem atraso para o app e os testes.
  function modeChanged(mode){
    const {slow,stagger}=t();
    if(mode==='lyrics'){
      enter(panel.querySelector('.lyrics-heading'),{opacity:0,transform:'translateY(8px)'},{duration:slow});
      enter(panel.querySelector('.lyrics-compact-cover'),{opacity:0,transform:'scale(.82)'},{easing:t().spring});
    }else if(mode==='vinyl')enter(document.getElementById('vinyl-scene'),{opacity:0,transform:'scale(.9) rotate(-14deg)'},{duration:slow+120});
    else enter(document.getElementById('media-stage'),{opacity:0,transform:'scale(.92)'});
    enter(panel.querySelector('.player-track-info'),{opacity:0,transform:'translateY(10px)'},{delay:stagger*2});
  }

  // Troca de faixa: capa antiga sai deslizando por baixo da nova (crossfade + slide curto).
  let lastArt=document.getElementById('expanded-art')?.getAttribute('src')||'',lastText='';
  document.addEventListener('click',event=>{
    if(event.target.closest?.('[data-previous],#previous'))markDirection(-1);
    else if(event.target.closest?.('[data-next],#next'))markDirection(1);
  },true);
  const dir=()=>performance.now()<directionUntil?direction:1;
  function artChanged(art,previous){
    const stage=document.getElementById('media-stage');
    // Troca feita deslizando a capa: o próprio gesto anima a capa.
    if(document.documentElement.dataset.trackSwipe)return;
    if(!expanded()||!previous||panel.dataset.playerMode!=='classic'||panel.dataset.kind!=='audio'||!visible(stage))return;
    const {fast,slow,in:easeIn,out}=t(),d=dir();
    if(reducedMotion()){enter(art,{opacity:0});return;}
    const ghost=document.createElement('img');ghost.className='art-ghost';ghost.alt='';ghost.setAttribute('aria-hidden','true');ghost.src=previous;
    stage.append(ghost);
    const out1=ghost.animate([{opacity:1,transform:'none'},{opacity:0,transform:`translateX(${-22*d}%) scale(.94)`}],{duration:fast+120,easing:easeIn,fill:'forwards'});
    const remove=()=>ghost.remove();out1.finished.then(remove,remove);
    art.animate([{opacity:0,transform:`translateX(${26*d}%) scale(.96)`},{opacity:1,transform:'none'}],{duration:slow+60,delay:40,easing:out,fill:'backwards'});
  }
  function textChanged(){
    if(!expanded())return;
    const d=dir(),{stagger}=t();
    [panel.querySelector('#expanded-title'),panel.querySelector('#expanded-artist')].filter(visible)
      .forEach((element,index)=>enter(element,{opacity:0,transform:`translateX(${18*d}px)`},{delay:60+index*stagger*1.5}));
    if(panel.dataset.playerMode==='lyrics')enter(panel.querySelector('.lyrics-compact-cover'),{opacity:0,transform:'scale(.9)'});
  }
  const dockText=document.querySelector('#player-bar .now-playing-text'),dockArt=document.getElementById('player-art');
  function dockChanged(){
    if(expanded()||!visible(dockText))return;
    enter(dockText,{opacity:0,transform:`translateY(6px)`},{duration:t().med});
    enter(dockArt,{opacity:0,transform:'scale(.86)'},{duration:t().med,easing:t().spring});
  }

  // Play/pause: o app troca o <svg> do botão; o ícone novo entra girando de leve com retorno elástico.
  const icons=new WeakMap();
  function iconChanged(button){
    const svg=button.querySelector('svg'),href=svg?.querySelector('use')?.getAttribute('href')||'';
    const before=icons.get(button);icons.set(button,href);
    if(!before||before===href||!svg)return;
    enter(svg,{opacity:0,transform:'scale(.5) rotate(-30deg)'},{duration:t().med+60,easing:t().spring});
  }
  const playButtons=[...document.querySelectorAll('#expanded-play,#play,[data-play-toggle]')];
  for(const button of playButtons)icons.set(button,button.querySelector('use')?.getAttribute('href')||'');

  // Barra de progresso: o ponto cresce enquanto o dedo arrasta.
  for(const input of document.querySelectorAll('input[data-seek],#seek')){
    const row=input.closest('.sheet-timeline,.seek-row');if(!row)continue;
    const on=()=>row.classList.add('is-scrubbing'),off=()=>row.classList.remove('is-scrubbing');
    input.addEventListener('pointerdown',on,{passive:true});
    for(const name of ['pointerup','pointercancel','change','blur'])input.addEventListener(name,off,{passive:true});
  }

  // Arrastar o player tem prioridade: entradas que ainda estão rodando terminam na hora.
  let dragging=false;
  new MutationObserver(()=>{const now=document.body.classList.contains('is-dragging-player');if(now&&!dragging)settleMotion();dragging=now;})
    .observe(document.body,{attributes:true,attributeFilter:['class']});

  let mode=panel.dataset.playerMode,wasExpanded=expanded();
  new MutationObserver(()=>{
    const now=expanded(),nextMode=panel.dataset.playerMode;
    if(now&&!wasExpanded&&!document.body.classList.contains('is-dragging-player'))riseContent();
    else if(now&&nextMode!==mode)modeChanged(nextMode);
    wasExpanded=now;mode=nextMode;
  }).observe(panel,{attributes:true,attributeFilter:['class','data-player-mode']});

  const art=document.getElementById('expanded-art');
  if(art)new MutationObserver(()=>{const src=art.getAttribute('src')||'';if(src===lastArt)return;const previous=lastArt;lastArt=src;artChanged(art,previous);})
    .observe(art,{attributes:true,attributeFilter:['src']});
  const title=document.getElementById('expanded-title'),artist=document.getElementById('expanded-artist');
  lastText=`${title?.textContent}\u0000${artist?.textContent}`;
  if(title)new MutationObserver(()=>{
    const text=`${title.textContent}\u0000${artist?.textContent}`;if(text===lastText)return;lastText=text;textChanged();dockChanged();
  }).observe(title,{childList:true,characterData:true,subtree:true});
  const iconObserver=new MutationObserver(records=>{for(const button of new Set(records.map(record=>record.target)))iconChanged(button);});
  for(const button of playButtons)iconObserver.observe(button,{childList:true});
}

if(typeof document!=='undefined'&&document.getElementById('expanded-player'))setupMotion();
