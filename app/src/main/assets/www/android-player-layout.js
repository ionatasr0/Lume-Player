// The native container already excludes Android's system bars and keyboard.
// Measure the remaining WebView viewport and fit artwork into its grid cell.
export const PLAYER_GREETING='O mundo pode esperar um pouco.';

export function fitArtwork(width,height,video=false){
  const ratio=video?16/9:1,limit=video?640:460;
  const fitted=Math.max(0,Math.min(Number(width)||0,(Number(height)||0)*ratio,limit));
  return {width:Math.floor(fitted),height:Math.floor(fitted/ratio)};
}

export function setupPlayerLayout({panel,space,stage,greeting,motionEnabled,viewport=globalThis.visualViewport}){
  let open=false,timer=null,frame=null,typed=0;
  function fit(){
    frame=null;
    const height=viewport?.height||window.innerHeight;
    document.documentElement.style.setProperty('--app-height',`${Math.round(height)}px`);
    if(!open)return;
    const box=space.getBoundingClientRect(),size=fitArtwork(box.width,box.height,panel.dataset.kind==='video');
    stage.style.setProperty('--player-art-width',`${size.width}px`);
    stage.style.setProperty('--player-art-height',`${size.height}px`);
    space.style.setProperty('--player-art-width',`${size.width}px`);
    space.style.setProperty('--player-art-height',`${size.height}px`);
  }
  function refresh(){if(frame===null)frame=requestAnimationFrame(fit);}
  function stop(){clearTimeout(timer);timer=null;greeting.parentElement.classList.remove('is-typing');}
  function finishGreeting(){stop();typed=PLAYER_GREETING.length;greeting.textContent=PLAYER_GREETING;}
  function type(){
    if(!open||!motionEnabled()){finishGreeting();return;}
    greeting.textContent=PLAYER_GREETING.slice(0,++typed);
    if(typed<PLAYER_GREETING.length)timer=setTimeout(type,45);else stop();
  }
  function setOpen(value){
    const changed=open!==!!value;open=!!value;
    if(!open){finishGreeting();return;}
    refresh();
    if(changed&&motionEnabled()){
      stop();typed=0;greeting.textContent='';greeting.parentElement.classList.add('is-typing');timer=setTimeout(type,160);
    }else if(!motionEnabled())finishGreeting();
  }
  const observer=typeof ResizeObserver==='function'?new ResizeObserver(refresh):null;
  observer?.observe(space);
  window.addEventListener('resize',refresh,{passive:true});
  viewport?.addEventListener('resize',refresh,{passive:true});
  refresh();
  return {setOpen,refresh,refreshMotion:()=>{if(!motionEnabled())finishGreeting();},destroy(){stop();if(frame!==null)cancelAnimationFrame(frame);observer?.disconnect();window.removeEventListener('resize',refresh);viewport?.removeEventListener('resize',refresh);}};
}
