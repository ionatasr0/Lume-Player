// Onda 0.14.2.4 — tocar e segurar numa faixa abre as opções dela (playlist, fila, editar…).
// Vale para a biblioteca, a fila, as tocadas recentemente e o histórico. No computador, o botão direito faz o mesmo.

export const HOLD_MS=500,HOLD_SLOP=10;
export const TRACK_SELECTOR='[data-track],[data-queue-item],[data-recent-track],[data-history-track]';
/** Não começa a segurar em alças de arrastar, controles deslizantes nem campos de texto. */
const IGNORE='[data-queue-drag],input,textarea,select,[contenteditable=true]';

export function trackIdOf(element){
  const d=element?.dataset||{};
  return d.track||d.queueItem||d.recentTrack||d.historyTrack||null;
}

export function bindLongPress(root,{selector=TRACK_SELECTOR,onHold,enabled=()=>true,delay=HOLD_MS,slop=HOLD_SLOP}={}){
  if(!root||typeof onHold!=='function')return null;
  let press=null,suppressUntil=0,held=null;
  const cancel=()=>{if(press){clearTimeout(press.timer);press.target.classList.remove('is-pressing');press=null;}};
  function fire(target){
    const id=trackIdOf(target);if(!id)return;
    suppressUntil=performance.now()+700;held=target;
    target.classList.remove('is-pressing');target.classList.add('is-held');setTimeout(()=>target.classList.remove('is-held'),420);
    try{navigator.vibrate?.(12);}catch{}
    onHold(id,target);
  }
  root.addEventListener('pointerdown',event=>{
    cancel();
    if(event.button>0||event.isPrimary===false||!enabled())return;
    if(event.target.closest?.(IGNORE))return;
    const target=event.target.closest?.(selector);if(!target||!root.contains(target)||!trackIdOf(target))return;
    press={target,x:event.clientX,y:event.clientY,pointer:event.pointerId,timer:setTimeout(()=>{const t=press?.target;press=null;if(t)fire(t);},delay)};
    target.classList.add('is-pressing');
  });
  root.addEventListener('pointermove',event=>{
    if(press&&event.pointerId===press.pointer&&Math.hypot(event.clientX-press.x,event.clientY-press.y)>slop)cancel();
  },{passive:true});
  for(const type of ['pointerup','pointercancel','scroll'])root.addEventListener(type,cancel,{passive:true,capture:type==='scroll'});
  // O toque que terminou o "segurar" não deve também tocar a música.
  root.addEventListener('click',event=>{
    if(performance.now()<suppressUntil&&held?.contains(event.target)){suppressUntil=0;held=null;event.preventDefault();event.stopPropagation();}
  },true);
  // Android dispara contextmenu ao segurar; o computador, no botão direito. Um só menu em qualquer caso.
  root.addEventListener('contextmenu',event=>{
    const target=event.target.closest?.(selector);
    if(!target||!root.contains(target)||!trackIdOf(target)||event.target.closest?.(IGNORE)||!enabled())return;
    event.preventDefault();
    if(press?.target===target){cancel();fire(target);}
    else if(!(performance.now()<suppressUntil&&held===target))fire(target);
  });
  return {cancel};
}
