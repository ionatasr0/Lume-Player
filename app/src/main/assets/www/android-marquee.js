// Onda 0.14.15.2 — nome da música numa linha só. Quando passa das bordas, ele rola (sem emenda: a cópia vem
// do ::after, então o texto do elemento continua sendo o nome uma vez só), volta ao início e espera 6,5 s.
export const MARQUEE_PAUSE=6500,MARQUEE_FIRST=1800,MARQUEE_SPEED=34,MARQUEE_GAP=48;

/** Duração (ms) para rolar `distance` px na velocidade do letreiro. */
export function marqueeDuration(distance,speed=MARQUEE_SPEED){return Math.max(1200,Math.round(Math.max(0,distance)/Math.max(1,speed)*1000));}

export function bindMarquee(element,{active=()=>true,motion=()=>true,pause=MARQUEE_PAUSE,first=MARQUEE_FIRST,gap=MARQUEE_GAP,watch=null,win=globalThis}={}){
  if(!element)return null;
  let inner=null,animation=null,timer=null,text='',building=false,running=false;
  element.classList.add('marquee');element.style.setProperty('--marquee-gap',`${gap}px`);
  const stop=()=>{clearTimeout(timer);timer=null;animation?.cancel();animation=null;running=false;};
  function build(){
    building=true;text=element.textContent;
    inner=element.ownerDocument.createElement('span');inner.className='marquee-inner';inner.textContent=text;
    element.replaceChildren(inner);
    building=false;
  }
  function measure(){
    stop();element.classList.remove('is-overflowing');
    if(!inner||!inner.isConnected)return;
    inner.dataset.text='';
    const overflow=inner.scrollWidth-element.clientWidth>1;
    if(!overflow||!motion()){element.classList.toggle('is-clipped',overflow);return;}
    element.classList.remove('is-clipped');element.classList.add('is-overflowing');inner.dataset.text=text;
    schedule(first);
  }
  function schedule(delay){
    clearTimeout(timer);
    timer=win.setTimeout(()=>{
      timer=null;
      if(!inner||!element.classList.contains('is-overflowing'))return;
      if(!active()||win.document?.hidden){schedule(pause);return;}
      const shift=Math.round((inner.scrollWidth+gap)/2); // texto + espaço até a cópia (::after)
      running=true;
      animation=inner.animate([{transform:'translateX(0)'},{transform:`translateX(-${shift}px)`}],{duration:marqueeDuration(shift),easing:'linear'});
      animation.finished.then(()=>{animation=null;running=false;schedule(pause);}).catch(()=>{running=false;});
    },delay);
  }
  const observer=new MutationObserver(()=>{if(building)return;if(element.firstElementChild===inner&&inner?.textContent===text&&element.childNodes.length===1)return;build();if(active())measure();else stop();});
  observer.observe(element,{childList:true,characterData:true,subtree:true});
  const resize=typeof ResizeObserver==='function'?new ResizeObserver(()=>{if(!running&&active())measure();}):null;resize?.observe(element);
  // Quando o player abre/fecha, recomeça medindo (a largura muda e o letreiro só anda visível).
  // Mede depois que o player termina de abrir: medir no meio da animação forçaria um recálculo da página.
  let settle=0;
  if(watch){let was=active();new MutationObserver(()=>{const now=active();if(now===was)return;was=now;clearTimeout(settle);stop();if(now)settle=win.setTimeout(measure,480);}).observe(watch,{attributes:true,attributeFilter:['class']});}
  build();measure();
  return {refresh:measure,stop,get running(){return running;},get overflowing(){return element.classList.contains('is-overflowing');}};
}
