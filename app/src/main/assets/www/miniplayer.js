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

// One recognizer owns mini-player transport and hide/expand. Kotlin decides the APK action.
export function bindMiniTransport(surface,{enabled=()=>true,onNext,onPrevious,onHide,onExpand,native=globalThis.OndaAndroid}){
 let gesture=null,suppressUntil=0;
 const blocked='button:not([data-toggle-view]),input,textarea,select,a';
 function start(p,input){
  if(!enabled()||document.querySelector('dialog[open]')||p.target.closest(blocked)||p.button>0||p.isPrimary===false)return;
  if(gesture&&!(input==='touch'&&gesture.input==='pointer'))return;
  suppressUntil=0;gesture={id:p.pointerId,input,x:p.clientX,y:p.clientY,time:p.timeStamp,axis:null};
 }
 function move(p,input,event){
  const g=gesture;if(!g||g.input!==input||g.id!==p.pointerId)return;
  const dx=p.clientX-g.x,dy=p.clientY-g.y;
  if(!g.axis){if(Math.abs(dx)>10&&Math.abs(dx)>Math.abs(dy)*1.3)g.axis='x';else if(Math.abs(dy)>10&&Math.abs(dy)>Math.abs(dx)*1.35)g.axis='y';}
  if(g.axis&&event.cancelable)event.preventDefault();
 }
 function end(p,input,cancel=false){
  const g=gesture;if(!g||g.input!==input||g.id!==p.pointerId)return;gesture=null;
  const dx=p.clientX-g.x,dy=p.clientY-g.y,dt=Math.max(1,p.timeStamp-g.time),width=surface.getBoundingClientRect().width||320;
  if(!g.axis||cancel){if(g.axis)suppressUntil=performance.now()+450;return;}
  suppressUntil=performance.now()+450;
  let action='';
  if(native?.miniGesture)action=native.miniGesture(dx,dy,dt,width);
  else { // Legacy preview fallback uses the existing direction/distance policy.
   if(Math.abs(dx)>Math.abs(dy)*1.3&&(Math.abs(dx)>=Math.max(48,Math.min(64,width*.22))||Math.abs(dx)>=24&&Math.abs(dx)/dt>=.45))action=dx<0?'next':'previous';
   else if(Math.abs(dy)>Math.abs(dx)*1.35&&Math.abs(dy)>=28&&(Math.abs(dy)>=72||Math.abs(dy)/dt>=.5))action=dy>0?'hide':'expand';
  }
  ({next:onNext,previous:onPrevious,hide:onHide,expand:onExpand})[action]?.();
 }
 surface.addEventListener('pointerdown',e=>start(e,'pointer'));
 surface.addEventListener('pointermove',e=>move(e,'pointer',e),{passive:false});
 for(const type of ['pointerup','pointercancel'])surface.addEventListener(type,e=>end(e,'pointer',type==='pointercancel'));
 const point=(e,t)=>({target:e.target,pointerId:t.identifier,clientX:t.clientX,clientY:t.clientY,timeStamp:e.timeStamp,button:0,isPrimary:true});
 surface.addEventListener('touchstart',e=>{if(e.touches.length!==1){gesture=null;return;}start(point(e,e.touches[0]),'touch');},{passive:true});
 surface.addEventListener('touchmove',e=>{const t=[...e.touches].find(t=>t.identifier===gesture?.id);if(t)move(point(e,t),'touch',e);},{passive:false});
 for(const type of ['touchend','touchcancel'])surface.addEventListener(type,e=>{const t=[...e.changedTouches].find(t=>t.identifier===gesture?.id);if(t)end(point(e,t),'touch',type==='touchcancel');},{passive:true});
 surface.addEventListener('click',e=>{if(performance.now()<suppressUntil){e.preventDefault();e.stopImmediatePropagation();}},true);
 window.addEventListener('resize',()=>{gesture=null;});
}
