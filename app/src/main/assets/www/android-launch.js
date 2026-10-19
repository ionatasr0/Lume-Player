// A brief visual welcome. It never calls the playback or library bridges.
export function setupLaunchIntro({dialog,button,motionEnabled=()=>true,systemMotion,document:doc=globalThis.document,duration=1600}){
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
  }
  function visibility(){if(doc.hidden)finish();}
  function motionChanged(){if(!motionEnabled())finish();}
  button.addEventListener('click',finish);
  dialog.addEventListener('cancel',()=>finish());
  dialog.addEventListener('close',()=>finish());
  function start(){
    if(started)return false;started=true;
    if(!motionEnabled()||doc.hidden||typeof dialog.showModal!=='function'||doc.querySelector('dialog[open]')){finish();return false;}
    dialog.hidden=false;
    try{dialog.showModal();button.focus({preventScroll:true});}catch{finish();return false;}
    doc.addEventListener('visibilitychange',visibility);
    systemMotion?.addEventListener?.('change',motionChanged);
    leaveTimer=setTimeout(leave,Math.max(0,duration-180));
    // The timeout does not depend on an animationend event from the WebView.
    finishTimer=setTimeout(finish,duration);
    return true;
  }
  start();
  return {finish,get active(){return started&&!finished;}};
}
