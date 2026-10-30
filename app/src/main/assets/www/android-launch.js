// A brief visual welcome. It never calls the playback or library bridges.
export function setupLaunchIntro({dialog,button,motionEnabled=()=>true,systemMotion,document:doc=globalThis.document,duration=2400,reveal=null,startedAt=globalThis.__ondaLaunchStartedAt,nativeSettings=null}){
  // The DOM reference remains available for the browser; Android has exactly one native owner.
  const bridge=globalThis.OndaAndroid;
  if(bridge?.nativeLaunchAvailable?.()){
    let active=true;
    if(dialog.open)dialog.close();
    dialog.hidden=true;
    const configure=()=>{const value=nativeSettings?.()||{animations:motionEnabled(),launch:true};bridge.nativeLaunchConfigure(value.animations,value.launch,!!systemMotion?.matches);};
    const complete=()=>{if(!active)return;active=false;systemMotion?.removeEventListener?.('change',configure);dialog.dispatchEvent(new Event('close'));};
    globalThis.__ondaNativeLaunchFinished=complete;
    systemMotion?.addEventListener?.('change',configure);
    configure();
    return {finish:()=>bridge.nativeLaunchSkip(),get active(){return active;}};
  }
  let started=false,finished=false,leaving=false,leaveTimer=null,finishTimer=null;
  function clear(){clearTimeout(leaveTimer);clearTimeout(finishTimer);leaveTimer=finishTimer=null;}
  function finish(){
    if(finished)return;finished=true;clear();
    dialog.classList.remove('is-leaving');
    if(dialog.open)dialog.close();
    dialog.hidden=true;
    doc.removeEventListener('visibilitychange',visibility);
    systemMotion?.removeEventListener?.('change',motionChanged);
  }
  function leave(){
    if(leaving||finished)return;leaving=true;
    if(!motionEnabled()){finish();return;}
    dialog.classList.add('is-leaving');
    try{reveal?.();}catch{}
  }
  function visibility(){if(doc.hidden)finish();}
  function motionChanged(){if(!motionEnabled())finish();}
  button.addEventListener('click',finish);
  dialog.addEventListener('cancel',()=>finish());
  dialog.addEventListener('close',()=>finish());
  function start(){
    if(started)return false;started=true;
    // 0.14.15.2: android-launch-early.js já abriu no primeiro quadro; aqui só conta o tempo que falta.
    const early=dialog.open&&Number.isFinite(startedAt);
    if(!motionEnabled()||doc.hidden||typeof dialog.showModal!=='function'||(!early&&doc.querySelector('dialog[open]'))){finish();return false;}
    dialog.hidden=false;
    try{if(!early)dialog.showModal();button.focus({preventScroll:true});}catch{finish();return false;}
    doc.addEventListener('visibilitychange',visibility);
    systemMotion?.addEventListener?.('change',motionChanged);
    const elapsed=early?Math.max(0,performance.now()-startedAt):0;
    leaveTimer=setTimeout(leave,Math.max(0,duration-340-elapsed));
    // The timeout does not depend on an animationend event from the WebView.
    finishTimer=setTimeout(finish,Math.max(120,duration-elapsed));
    return true;
  }
  start();
  return {finish,get active(){return started&&!finished;}};
}

