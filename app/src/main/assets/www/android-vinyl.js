// WAAPI owns every rotation frame. JS only reacts to playback/visibility changes.
// 0.14: uma volta a cada 7 s (a 0.13 levava 12 s e parecia parado).
const TURN_MS=7000;
export function trackArtwork(track){
  const source=typeof track?.artwork==='string'?track.artwork:'';
  return /(?:^|\/)assets\/(?:local-[^/]+\.svg|icon(?:-\d+)?\.(?:png|svg))$/.test(source)?'':source;
}
export function setupVinyl({disc,media,motionEnabled}){
  const label=disc.querySelector('.vinyl-label'),images=[...label.querySelectorAll('img')];
  let rotation=null,deceleration=null,visible=false,playing=false,artworkKey='',generation=0,labelIndex=0;
  function rotationTime(){return Number(rotation?.currentTime)||0;}
  function stopDeceleration(){
    if(!deceleration)return;
    // Sample only when interrupting a transition, never on animation frames.
    const matrix=new DOMMatrixReadOnly(getComputedStyle(disc).transform);
    const angle=(Math.atan2(matrix.b,matrix.a)*180/Math.PI+360)%360;
    rotation.currentTime=angle/360*TURN_MS;deceleration.cancel();deceleration=null;
  }
  function ensureRotation(){
    if(rotation||!disc.animate)return;
    rotation=disc.animate([{transform:'rotate(0deg)'},{transform:'rotate(360deg)'}],{duration:TURN_MS,iterations:Infinity});rotation.pause();
  }
  function stop(){stopDeceleration();rotation?.pause();disc.classList.remove('is-rotating');}
  function slowDown(){
    if(!rotation||rotation.playState==='paused')return;
    stopDeceleration();const time=rotationTime(),angle=time/TURN_MS*360;rotation.pause();
    const animation=disc.animate([{transform:`rotate(${angle}deg)`},{transform:`rotate(${angle+12}deg)`}],{duration:500,easing:'cubic-bezier(.33,.67,.67,1)',fill:'forwards'});
    deceleration=animation;
    animation.finished.then(()=>{if(deceleration!==animation)return;rotation.currentTime=time+TURN_MS*12/360;animation.cancel();deceleration=null;disc.classList.remove('is-rotating');}).catch(()=>{});
  }
  function refresh(value){
    const wasPlaying=playing;visible=!!value;playing=!media.paused&&!media.ended;
    if(!visible||!motionEnabled()){stop();return;}
    ensureRotation();
    if(playing){stopDeceleration();rotation?.play();disc.classList.add('is-rotating');}
    else if(wasPlaying)slowDown();else if(deceleration===null)stop();
  }
  function setTrack(track){
    const next=trackArtwork(track),key=`${track?.id||''}|${track?.lastModified||0}|${next}`;if(key===artworkKey)return;artworkKey=key;const current=++generation;
    if(!next){images.forEach(img=>img.classList.remove('is-visible'));label.dataset.empty='true';return;}
    const image=images[1-labelIndex];image.classList.remove('is-visible');
    image.onload=()=>{if(current!==generation)return;images[labelIndex].classList.remove('is-visible');labelIndex=1-labelIndex;image.classList.add('is-visible');label.dataset.empty='false';};
    image.onerror=()=>{if(current!==generation)return;artworkKey='';images.forEach(img=>img.classList.remove('is-visible'));label.dataset.empty='true';};
    image.src=next;
  }
  for(const event of ['play','pause','ended'])media.addEventListener(event,()=>refresh(visible));
  return {refresh,setTrack,angle:()=>rotationTime()%TURN_MS/TURN_MS*360};
}
