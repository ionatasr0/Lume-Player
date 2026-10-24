// Gesture-driven liquid on the home cards. Native scrolling and clicks keep their normal behavior.
const bindings=new WeakMap();
export function bindCardLiquidMotion(root,{doc=root?.ownerDocument,win=doc?.defaultView,motionEnabled=()=>!doc.body?.classList.contains('reduce-motion')}={}){
  if(!root||!win?.requestAnimationFrame)return null;
  if(bindings.has(root))return bindings.get(root);
  const reduced=win.matchMedia?.('(prefers-reduced-motion: reduce)');
  let frame=null,lastFrame=0,lastInput=0,value=0,velocity=0,target=0,pointer=null,lastScroll=root.scrollLeft;
  const enabled=()=>!doc.hidden&&!reduced?.matches&&motionEnabled();
  const paint=()=>{
    root.style.setProperty('--liquid-drift',`${(value*10).toFixed(3)}px`);
    root.style.setProperty('--liquid-tilt',`${(-value*8).toFixed(3)}deg`);
  };
  const reset=()=>{if(frame!==null)win.cancelAnimationFrame(frame);frame=null;value=velocity=target=0;lastFrame=0;paint();};
  function tick(now){
    frame=null;
    if(!enabled()){reset();return;}
    const dt=Math.min(32,Math.max(1,lastFrame?now-lastFrame:16))/1000;lastFrame=now;
    if(now-lastInput>85)target=0;
    velocity+=(target-value)*180*dt;
    velocity*=Math.exp(-13*dt);
    value=Math.max(-1.25,Math.min(1.25,value+velocity*dt));paint();
    if(Math.abs(value)<.001&&Math.abs(velocity)<.008&&target===0){reset();return;}
    frame=win.requestAnimationFrame(tick);
  }
  function feed(dx){
    if(!enabled()){reset();return;}
    target=Math.max(-1,Math.min(1,dx/18));lastInput=win.performance.now();
    if(frame===null){lastFrame=0;frame=win.requestAnimationFrame(tick);}
  }
  const down=e=>{if(e.isPrimary===false||e.button>0)return;pointer={id:e.pointerId,x:e.clientX,y:e.clientY,last:e.clientX};};
  const move=e=>{
    if(!pointer||e.pointerId!==pointer.id)return;
    const dx=e.clientX-pointer.last;pointer.last=e.clientX;
    if(Math.abs(e.clientX-pointer.x)>Math.abs(e.clientY-pointer.y))feed(dx);
  };
  const up=e=>{if(pointer&&e.pointerId===pointer.id){pointer=null;target=0;}};
  // Scroll covers touch scrolling after pointercancel, fling momentum, mouse/trackpad and keyboard.
  const scroll=()=>{const next=root.scrollLeft,dx=lastScroll-next;lastScroll=next;if(dx)feed(dx);};
  const visibility=()=>{if(doc.hidden){pointer=null;reset();}};
  const motionChange=()=>{if(!enabled())reset();};
  root.addEventListener('pointerdown',down,{passive:true});root.addEventListener('pointermove',move,{passive:true});
  win.addEventListener('pointerup',up,{passive:true});win.addEventListener('pointercancel',up,{passive:true});
  root.addEventListener('scroll',scroll,{passive:true});doc.addEventListener('visibilitychange',visibility);
  reduced?.addEventListener?.('change',motionChange);
  const api={destroy(){reset();root.removeEventListener('pointerdown',down);root.removeEventListener('pointermove',move);
    win.removeEventListener('pointerup',up);win.removeEventListener('pointercancel',up);root.removeEventListener('scroll',scroll);
    doc.removeEventListener('visibilitychange',visibility);reduced?.removeEventListener?.('change',motionChange);bindings.delete(root);}};
  bindings.set(root,api);return api;
}
