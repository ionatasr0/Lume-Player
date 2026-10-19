import {horizontalDirection} from './interface-motion.js';

export const sectionOrder=['settings','home','files'];
export function miniPlayerVisible({section='home',expanded=false,hasTrack=false}={}) {
  return !expanded && hasTrack;
}

export function mainPlaylist(records,preferredId) {
  if(preferredId==='@queue')return null;
  return records.find(record=>record.id===preferredId) || records[0] || null;
}

// One gesture owns the page switch; sliders, tab strips and vertical scrolling keep theirs.
export function bindSectionSwipe(surface,{enabled,onSwipe,viewportWidth=()=>globalThis.innerWidth||Infinity}) {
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
    if(gesture.locked && event.cancelable)event.preventDefault();
  },{passive:false});
  function finish(event,cancelled=false){
    if(!gesture || gesture.id!==event.pointerId)return;
    const previous=gesture;gesture=null;
    const direction=cancelled || !enabled() ? 0 : horizontalDirection({dx:event.clientX-previous.x,dy:event.clientY-previous.y,elapsed:event.timeStamp-previous.time});
    if(previous.locked || direction)suppressUntil=performance.now()+450;
    try{surface.releasePointerCapture(event.pointerId);}catch{}
    if(direction)onSwipe(direction);
  }
  surface.addEventListener('pointerup',event=>finish(event));
  surface.addEventListener('pointercancel',event=>finish(event,true));
  surface.addEventListener('lostpointercapture',()=>{gesture=null;});
  surface.addEventListener('click',event=>{if(performance.now()<suppressUntil){event.preventDefault();event.stopImmediatePropagation();}},true);
}

export function setupSectionNavigation({panels,buttons,initial='home',motionEnabled,onChange,readScroll=()=>window.scrollY,writeScroll=top=>{
  const root=document.documentElement,previous=root.style.scrollBehavior;
  root.style.scrollBehavior='auto';window.scrollTo({top,left:0,behavior:'instant'});root.style.scrollBehavior=previous;
}}) {
  let active=sectionOrder.includes(initial)?initial:'home',animation=null;
  const scroll=new Map(sectionOrder.map(id=>[id,0]));
  function render(){
    for(const id of sectionOrder){
      panels[id].hidden=id!==active;panels[id].inert=id!==active;
      panels[id].setAttribute('aria-hidden',String(id!==active));
    }
    for(const button of buttons){
      const selected=button.dataset.section===active;
      button.classList.toggle('active',selected);
      if(button.getAttribute('role')==='tab'){
        button.setAttribute('aria-selected',String(selected));button.tabIndex=selected?0:-1;
      }else if(selected)button.setAttribute('aria-current','page');else button.removeAttribute('aria-current');
    }
    onChange(active);
  }
  function show(section,{focus=false,resetScroll=false}={}){
    if(!sectionOrder.includes(section))return false;
    if(active===section){if(resetScroll)writeScroll(0);return false;}
    const hiddenFocus=panels[active].contains?.(globalThis.document?.activeElement);
    const direction=sectionOrder.indexOf(section)>sectionOrder.indexOf(active)?1:-1;
    scroll.set(active,readScroll());
    if(animation){animation.cancel();animation=null;}
    active=section;render();writeScroll(resetScroll?0:scroll.get(active)||0);
    const panel=panels[active];
    if(motionEnabled() && typeof panel.animate==='function'){
      const current=panel.animate([{opacity:.45,transform:`translateX(${direction*34}px)`},{opacity:1,transform:'translateX(0)'}],{duration:320,easing:'cubic-bezier(.16,1,.3,1)'});
      animation=current;current.finished.then(()=>{if(animation===current)animation=null;}).catch(()=>{});
    }
    if(focus || hiddenFocus)panel.focus({preventScroll:true});
    return true;
  }
  for(const button of buttons){
    button.addEventListener('click',()=>show(button.dataset.section));
    if(button.getAttribute('role')==='tab')button.addEventListener('keydown',event=>{
      const offset=event.key==='ArrowRight'?1:event.key==='ArrowLeft'?-1:0;
      if(!offset && !['Home','End'].includes(event.key))return;
      event.preventDefault();
      const index=event.key==='Home'?0:event.key==='End'?sectionOrder.length-1:Math.max(0,Math.min(sectionOrder.length-1,sectionOrder.indexOf(active)+offset));
      show(sectionOrder[index]);buttons.find(item=>item.dataset.section===sectionOrder[index] && item.getAttribute('role')==='tab')?.focus({preventScroll:true});
    });
  }
  render();
  return {get active(){return active;},show,step:direction=>show(sectionOrder[Math.max(0,Math.min(sectionOrder.length-1,sectionOrder.indexOf(active)+direction))])};
}
