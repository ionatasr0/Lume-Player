/** Keep only the latest visual state per frame. flush/cancel prevent stale gesture writes. */
export function latestFrame(draw,{request=globalThis.requestAnimationFrame?.bind(globalThis)||((fn)=>setTimeout(fn,16)),cancel=globalThis.cancelAnimationFrame?.bind(globalThis)||clearTimeout}={}){
  let frame=null,value;
  function run(){frame=null;const next=value;value=undefined;draw(next);}
  return {
    schedule(next){value=next;if(frame===null)frame=request(run);},
    flush(){if(frame===null)return;cancel(frame);run();},
    cancel(){if(frame!==null)cancel(frame);frame=null;value=undefined;}
  };
}

export function horizontalDirection({dx,dy,elapsed=400}) {
  if(!Number.isFinite(dx) || !Number.isFinite(dy) || Math.abs(dx)<42 || Math.abs(dx)<Math.abs(dy)*1.5)return 0;
  if(Math.abs(dx)<75 && Math.abs(dx)/Math.max(1,elapsed)<.35)return 0;
  return dx<0 ? 1 : -1;
}

export function bindTabSwipe(surface,{enabled,onSwipe}) {
  let gesture=null,suppressUntil=0;
  surface.addEventListener('pointerdown',event=>{
    if(!enabled() || event.isPrimary===false || event.button>0 || event.pointerType==='mouse' || document.querySelector('dialog[open]') || event.target.closest('input,select,textarea,video,[data-no-swipe]'))return;
    gesture={id:event.pointerId,x:event.clientX,y:event.clientY,time:event.timeStamp,locked:false};
  });
  surface.addEventListener('pointermove',event=>{
    if(!gesture || gesture.id!==event.pointerId)return;
    const dx=event.clientX-gesture.x,dy=event.clientY-gesture.y;
    if(!gesture.locked && Math.abs(dy)>12 && Math.abs(dy)>Math.abs(dx)){gesture=null;return;}
    if(!gesture.locked && Math.abs(dx)>14 && Math.abs(dx)>Math.abs(dy)*1.5){gesture.locked=true;try{surface.setPointerCapture(event.pointerId);}catch{}}
    if(gesture.locked && event.cancelable)event.preventDefault();
  });
  function finish(event,cancelled=false) {
    if(!gesture || gesture.id!==event.pointerId)return;
    const previous=gesture;gesture=null;
    const direction=cancelled || !enabled() ? 0 : horizontalDirection({dx:event.clientX-previous.x,dy:event.clientY-previous.y,elapsed:event.timeStamp-previous.time});
    if(previous.locked || direction)suppressUntil=performance.now()+450;
    try{surface.releasePointerCapture(event.pointerId);}catch{}
    if(direction)onSwipe(direction);
  }
  surface.addEventListener('pointerup',event=>finish(event));
  surface.addEventListener('pointercancel',event=>finish(event,true));
  surface.addEventListener('lostpointercapture',event=>{if(event.target===surface)gesture=null;});
  surface.addEventListener('click',event=>{if(performance.now()<suppressUntil){event.preventDefault();event.stopImmediatePropagation();}},true);
}

export const logoRestPath='M3 17c3-13 7-13 10 0s7 13 10 0 5-13 6-4';
export function greetingPath(progress) {
  const phase=Math.max(0,Math.min(1,progress));
  const envelope=Math.sin(Math.PI*phase);
  let path='';
  for(let i=0;i<=52;i++) {
    const x=3+i/52*26;
    const y=16-Math.sin((x-3)/26*Math.PI*3+phase*Math.PI*4)*(7+envelope*3);
    path+=`${i ? 'L' : 'M'}${x.toFixed(2)} ${y.toFixed(2)}`;
  }
  return path;
}

export function setupLogoGreeting({paths,enabled}) {
  let frame=0;
  function reset(){cancelAnimationFrame(frame);frame=0;paths.forEach(path=>path.setAttribute('d',logoRestPath));}
  function greet() {
    reset();if(!enabled() || document.hidden)return;
    const start=performance.now();
    function draw(now) {
      if(!enabled() || document.hidden){reset();return;}
      const progress=(now-start)/1150;
      if(progress>=1){reset();return;}
      const d=greetingPath(progress);paths.forEach(path=>path.setAttribute('d',d));
      frame=requestAnimationFrame(draw);
    }
    frame=requestAnimationFrame(draw);
  }
  return {greet,reset};
}

export function playerBarHidden({layoutMode,sheetOpen,collapsed}) {
  return layoutMode==='compact' || sheetOpen || collapsed;
}
