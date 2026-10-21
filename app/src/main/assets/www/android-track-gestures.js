// Onda 0.14.2.3 — gestos de faixa.
// Capa do player (Capa, Vinil e a capinha das Letras) e mini player: deslizar para a esquerda = próxima,
// para a direita = anterior. Tocar na capa do player abre as informações da música.
// Só o movimento horizontal é nosso: o vertical continua com o gesto de abrir/fechar o player.
// 0.200: deslizar troca a faixa com a mesma animação de tocar em Próxima/Anterior (sem a capa seguir o dedo).

export const SWIPE_DISTANCE=64;   // px mínimos para trocar de faixa
export const SWIPE_FRACTION=.22;  // ...ou esta fração da largura da capa
export const SWIPE_VELOCITY=.45;  // px/ms: um "peteleco" rápido também troca
export const LOCK_SLOP=10;        // px até decidir se o gesto é horizontal ou vertical
export const TAP_SLOP=8,TAP_TIME=450;

/** 'next' (dedo para a esquerda), 'previous' (para a direita) ou null (volta ao lugar). */
export function swipeDecision({dx,dy=0,dt=1000,width=320}){
  if(Math.abs(dx)<Math.abs(dy)*1.2)return null;
  const fast=Math.abs(dx)/Math.max(1,dt)>=SWIPE_VELOCITY&&Math.abs(dx)>=24;
  if(!fast&&Math.abs(dx)<Math.max(SWIPE_DISTANCE*.75,Math.min(SWIPE_DISTANCE,width*SWIPE_FRACTION)))return null;
  return dx<0?'next':'previous';
}

/** Espera a faixa mudar (src/texto do elemento) ou um tempo máximo. */
export function nextChange(element,timeout=900){
  return new Promise(resolve=>{
    if(!element||typeof MutationObserver!=='function'){setTimeout(resolve,200);return;}
    const observer=new MutationObserver(()=>{observer.disconnect();clearTimeout(timer);resolve();});
    observer.observe(element,{attributes:true,attributeFilter:['src'],childList:true,characterData:true,subtree:true});
    const timer=setTimeout(()=>{observer.disconnect();resolve();},timeout);
  });
}
export function bindTrackSwipe(surface,{target=surface,changeSignal=null,onNext,onPrevious,onTap,enabled=()=>true,motionEnabled=()=>true}){
  let g=null,suppressUntil=0;
  surface.addEventListener('pointerdown',event=>{
    if(event.button>0||event.isPrimary===false||!enabled()||event.target.closest('button:not([data-toggle-view]),input,[data-no-track-swipe]'))return;
    g={id:event.pointerId,x:event.clientX,y:event.clientY,t:performance.now(),dx:0,dy:0,mode:null,width:surface.getBoundingClientRect().width||320};
  });
  surface.addEventListener('pointermove',event=>{
    if(!g||event.pointerId!==g.id)return;
    g.dx=event.clientX-g.x;g.dy=event.clientY-g.y;
    if(!g.mode){
      if(Math.abs(g.dx)>LOCK_SLOP&&Math.abs(g.dx)>Math.abs(g.dy)*1.3){g.mode='swipe';try{surface.setPointerCapture(event.pointerId);}catch{}}
      else if(Math.abs(g.dy)>LOCK_SLOP){g=null;return;} // vertical: é do gesto de abrir/fechar o player
    }
    // 0.200: a capa não acompanha mais o dedo (era o que travava). A troca usa a mesma animação dos botões.
  },{passive:true});
  const finish=(event,cancelled)=>{
    if(!g||event.pointerId!==g.id)return;
    const gesture=g;g=null;const dt=performance.now()-gesture.t;
    if(gesture.mode==='swipe'){
      suppressUntil=performance.now()+450;
      const decision=cancelled?null:swipeDecision({dx:gesture.dx,dy:gesture.dy,dt,width:gesture.width});
      if(decision==='next')onNext?.();else if(decision==='previous')onPrevious?.();
      return;
    }
    if(!cancelled&&onTap&&Math.hypot(gesture.dx,gesture.dy)<=TAP_SLOP&&dt<=TAP_TIME){suppressUntil=performance.now()+450;onTap();}
  };
  surface.addEventListener('pointerup',event=>finish(event,false));
  surface.addEventListener('pointercancel',event=>finish(event,true));
  // Depois de deslizar (ou do toque que abriu as informações) o clique não abre/fecha nada por baixo.
  surface.addEventListener('click',event=>{if(performance.now()<suppressUntil){event.preventDefault();event.stopImmediatePropagation();}},true);
  return {get active(){return !!g;}};
}
