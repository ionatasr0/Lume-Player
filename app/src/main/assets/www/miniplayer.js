// UI-only gestures: transport and the native playback session are never touched here.
export function shouldStore({distance,width,velocity=0}) {
  return distance>width*.4 || (distance>=32 && velocity>=.65);
}
export function bindMiniplayerDrag(surface,{restore=false,canStart=()=>true,onCommit}) {
  let gesture=null,suppressUntil=0;
  const reset=()=>{surface.classList.remove('mini-dragging');surface.style.removeProperty('--mini-drag-x');};
  const cancel=()=>{gesture=null;reset();};
  surface.addEventListener('pointerdown',event=>{
    if(event.isPrimary===false||event.button>0||!canStart()||document.querySelector('dialog[open]'))return;
    if(!restore&&event.target.closest('button:not([data-toggle-view]),input,a,select'))return;
    gesture={id:event.pointerId,x:event.clientX,y:event.clientY,lastX:event.clientX,time:event.timeStamp,velocity:0,dragging:false,rejected:false};
  });
  surface.addEventListener('pointermove',event=>{
    const g=gesture;if(!g||g.id!==event.pointerId||g.rejected)return;
    const dx=event.clientX-g.x,dy=event.clientY-g.y,direction=restore?-1:1;
    if(!g.dragging){
      if(Math.abs(dy)>8&&Math.abs(dy)>Math.abs(dx)*1.2){g.rejected=true;return;}
      if(Math.abs(dx)<10||Math.abs(dx)<Math.abs(dy)*1.3)return;
      if(dx*direction<=0){g.rejected=true;return;}
      g.dragging=true;surface.classList.add('mini-dragging');
      try{surface.setPointerCapture(event.pointerId);}catch{}
    }
    g.velocity=(event.clientX-g.lastX)/Math.max(1,event.timeStamp-g.time);g.lastX=event.clientX;g.time=event.timeStamp;
    surface.style.setProperty('--mini-drag-x',`${Math.max(0,dx*direction)*direction}px`);
    if(event.cancelable)event.preventDefault();
  });
  surface.addEventListener('pointerup',event=>{
    const g=gesture;if(!g||g.id!==event.pointerId)return;
    const direction=restore?-1:1,distance=Math.max(0,(event.clientX-g.x)*direction);
    // A pause at the end of a small drag must not count as a fling.
    const velocity=event.timeStamp-g.time>100?0:g.velocity*direction;
    const commit=g.dragging&&(restore?distance>20:shouldStore({distance,width:surface.getBoundingClientRect().width,velocity}));
    gesture=null;reset();
    if(g.dragging){suppressUntil=performance.now()+450;event.preventDefault();}
    if(commit)onCommit();
    try{surface.releasePointerCapture(event.pointerId);}catch{}
  });
  surface.addEventListener('pointercancel',cancel);
  surface.addEventListener('lostpointercapture',cancel);
  window.addEventListener('resize',cancel);
  surface.addEventListener('click',event=>{if(performance.now()<suppressUntil){event.preventDefault();event.stopImmediatePropagation();}},true);
}
