import {horizontalDirection} from './interface-motion.js';

// V2: only the three main pages participate in swipes. Folder/search routes remain addressable.
export const sectionOrder=['home','files','settings'];
export const sectionTab=section=>sectionOrder.includes(section)?section:'home';
export function miniPlayerVisible({section='home',expanded=false,hasTrack=false}={}) {
  return !expanded && hasTrack;
}

export function mainPlaylist(records,preferredId) {
  if(preferredId==='@queue')return null;
  return records.find(record=>record.id===preferredId) || records[0] || null;
}

// One gesture owns the page switch; sliders, tab strips and vertical scrolling keep theirs.
// 0.14.15.2: onDrag(dx) deixa a tela acompanhar o dedo; onCancel() devolve ao lugar quando não troca.
export function bindSectionSwipe(surface,{enabled,onSwipe,onDrag=null,onCancel=null,viewportWidth=()=>globalThis.innerWidth||Infinity}) {
  let gesture=null,suppressUntil=0;
  surface.addEventListener('pointerdown',event=>{
    if(!enabled() || event.isPrimary===false || event.button>0 || event.pointerType==='mouse')return;
    if(event.clientX<18 || event.clientX>viewportWidth()-18)return;
    if(event.target.closest('input,select,textarea,video,[role="slider"],[contenteditable="true"],[data-no-section-swipe]'))return;
    gesture={id:event.pointerId,x:event.clientX,y:event.clientY,time:event.timeStamp,locked:false};
  });
  surface.addEventListener('pointermove',event=>{
    if(!gesture || gesture.id!==event.pointerId)return;
    const dx=event.clientX-gesture.x,dy=event.clientY-gesture.y;
    if(!gesture.locked && Math.abs(dy)>10 && Math.abs(dy)>Math.abs(dx)){gesture=null;return;}
    if(!gesture.locked && Math.abs(dx)>14 && Math.abs(dx)>Math.abs(dy)*1.5){
      gesture.locked=true;try{surface.setPointerCapture(event.pointerId);}catch{}
    }
    if(gesture.locked){if(event.cancelable)event.preventDefault();onDrag?.(dx);}
  },{passive:false});
  function finish(event,cancelled=false){
    if(!gesture || gesture.id!==event.pointerId)return;
    const previous=gesture;gesture=null;
    const direction=cancelled || !enabled() ? 0 : horizontalDirection({dx:event.clientX-previous.x,dy:event.clientY-previous.y,elapsed:event.timeStamp-previous.time});
    if(previous.locked || direction)suppressUntil=performance.now()+450;
    try{surface.releasePointerCapture(event.pointerId);}catch{}
    if(direction)onSwipe(direction,{dx:event.clientX-previous.x});else if(previous.locked)onCancel?.();
  }
  surface.addEventListener('pointerup',event=>finish(event));
  surface.addEventListener('pointercancel',event=>finish(event,true));
  // Só a captura da própria superfície conta: ao capturar, o Chrome tira a captura implícita do toque do
  // elemento tocado (um filho), e esse evento sobe até aqui — antes ele cancelava todo deslize (0.14.15.2).
  surface.addEventListener('lostpointercapture',event=>{if(event.target!==surface)return;if(gesture?.locked)onCancel?.();gesture=null;});
  surface.addEventListener('click',event=>{if(performance.now()<suppressUntil){event.preventDefault();event.stopImmediatePropagation();}},true);
}

export function setupSectionNavigation({panels,buttons,initial='home',motionEnabled,onChange,readScroll=()=>window.scrollY,writeScroll=top=>{
  const root=document.documentElement,previous=root.style.scrollBehavior;
  root.style.scrollBehavior='auto';window.scrollTo({top,left:0,behavior:'instant'});root.style.scrollBehavior=previous;
}}) {
  const routes=Object.keys(panels);
  let active=routes.includes(initial)?initial:'home',animation=null,transitionSerial=0;
  const scroll=new Map(routes.map(id=>[id,0]));
  function render(){
    // Uma tela pode servir a mais de uma aba: some só quando nenhuma aba ativa a usa.
    for(const panel of new Set(Object.values(panels).filter(Boolean))){
      const shown=panel===panels[active];
      panel.hidden=!shown;panel.inert=!shown;panel.setAttribute('aria-hidden',String(!shown));
    }
    for(const button of buttons){
      const selected=button.dataset.section===sectionTab(active);
      button.classList.toggle('active',selected);
      if(button.getAttribute('role')==='tab'){
        button.setAttribute('aria-selected',String(selected));button.tabIndex=selected?0:-1;
      }else if(selected)button.setAttribute('aria-current','page');else button.removeAttribute('aria-current');
    }
    onChange(active);
  }
  function show(section,{focus=false,resetScroll=false,dragged=0}={}){
    if(!routes.includes(section))return false;
    if(active===section){if(resetScroll)writeScroll(0);return false;}
    const hiddenFocus=panels[active].contains?.(globalThis.document?.activeElement);
    const direction=sectionOrder.indexOf(sectionTab(section))>sectionOrder.indexOf(sectionTab(active))?1:-1;
    scroll.set(active,readScroll());
    if(animation){animation.cancel();animation=null;}
    globalThis.__ondaNativeNavigation={id:Date.now()+'-'+(++transitionSerial),from:active,to:section,direction,motion:!!motionEnabled(),duration:dragged?240:220};
    active=section;render();writeScroll(resetScroll?0:scroll.get(active)||0);
    const panel=panels[active];
    if(motionEnabled() && typeof panel.animate==='function'){
      // Vindo de um arrasto, a tela nova entra do lado do dedo, mais rápida (continua o movimento).
      const from=dragged?Math.max(24,Math.min(80,Math.abs(dragged)*.45)):16;
      const current=panel.animate([{opacity:1,transform:`translateX(${direction*from}px)`},{opacity:1,transform:'translateX(0)'}],{duration:dragged?220:190,easing:'cubic-bezier(.16,1,.3,1)'});
      animation=current;current.finished.then(()=>{if(animation===current)animation=null;}).catch(()=>{});
    }
    if(focus || hiddenFocus)panel.focus({preventScroll:true});
    return true;
  }
  for(const button of buttons){
    button.addEventListener('click',()=>show(button.dataset.section));
    if(button.getAttribute('role')==='tab')button.addEventListener('keydown',event=>{
      const offset=['ArrowRight','ArrowDown'].includes(event.key)?1:['ArrowLeft','ArrowUp'].includes(event.key)?-1:0;
      if(!offset && !['Home','End'].includes(event.key))return;
      event.preventDefault();
      const index=event.key==='Home'?0:event.key==='End'?sectionOrder.length-1:Math.max(0,Math.min(sectionOrder.length-1,sectionOrder.indexOf(sectionTab(active))+offset));
      show(sectionOrder[index]);buttons.find(item=>item.dataset.section===sectionOrder[index] && item.getAttribute('role')==='tab')?.focus({preventScroll:true});
    });
  }
  render();
  // A tela atual segue o dedo; sem vizinha naquele lado, resiste (efeito de borda).
  function drag(dx){
    if(animation){animation.cancel();animation=null;}
    const panel=panels[active];if(!panel?.style)return;
    const target=sectionOrder.indexOf(sectionTab(active))+(dx<0?1:-1),edge=target<0||target>=sectionOrder.length;
    const width=globalThis.innerWidth||390,move=edge?dx*.16:dx*.55;
    panel.classList?.add('is-dragging');panel.style.transform=`translateX(${move.toFixed(1)}px)`;panel.style.opacity=String(edge?1:Math.max(.55,1-Math.abs(dx)/width*.45));
  }
  function release(animateBack=true){
    const panel=panels[active];if(!panel?.style)return;
    const transform=panel.style.transform,opacity=panel.style.opacity;
    panel.classList?.remove('is-dragging');panel.style.transform='';panel.style.opacity='';
    if(animation){animation.cancel();animation=null;}
    if(animateBack&&transform&&typeof panel.animate==='function'&&motionEnabled()){
      const current=panel.animate([{transform,opacity:opacity||1},{transform:'translateX(0)',opacity:1}],{duration:200,easing:'cubic-bezier(.16,1,.3,1)'});
      animation=current;current.finished.then(()=>{if(animation===current)animation=null;}).catch(()=>{});
    }
  }
  function step(direction,{dragged=0}={}){
    const target=sectionOrder[Math.max(0,Math.min(sectionOrder.length-1,sectionOrder.indexOf(sectionTab(active))+direction))];
    if(dragged)release(target===active);
    return show(target,{dragged});
  }
  return {get active(){return active;},show,step,drag,release};
}


/** Mantém o mesmo DOM, aba e sessão; a orientação só muda a apresentação da navegação. */
export function setupResponsiveNavigation({nav,win=globalThis.window,readScroll=()=>win.scrollY,writeScroll=top=>win.scrollTo({top,left:0,behavior:'instant'})}){
  if(!nav||!win)return {destroy(){}};
  const media=win.matchMedia('(orientation: landscape)');
  let width=win.innerWidth,height=win.innerHeight,saved=readScroll(),frame=null,restoring=false;
  const orient=()=>nav.setAttribute('aria-orientation',media.matches?'vertical':'horizontal');
  function remember(){if(!restoring&&width===win.innerWidth&&height===win.innerHeight)saved=readScroll();}
  function resize(){
    if(width===win.innerWidth&&height===win.innerHeight){orient();return;}
    const top=saved;restoring=true;orient();
    if(frame!==null)win.cancelAnimationFrame(frame);
    frame=win.requestAnimationFrame(()=>{writeScroll(top);width=win.innerWidth;height=win.innerHeight;saved=top;restoring=false;frame=null;});
  }
  orient();win.addEventListener('scroll',remember,{passive:true});win.addEventListener('resize',resize);if(media.addEventListener)media.addEventListener('change',resize);else media.addListener?.(resize);
  return {destroy(){if(frame!==null)win.cancelAnimationFrame(frame);win.removeEventListener('scroll',remember);win.removeEventListener('resize',resize);if(media.removeEventListener)media.removeEventListener('change',resize);else media.removeListener?.(resize);}};
}
