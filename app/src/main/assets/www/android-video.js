// Onda 0.14.15.2 — player de vídeo (MP4 e outros que o Android abre), separado da música:
// tela cheia preta, toque mostra/esconde os controles, toque duplo nas laterais volta/avança 10 s,
// velocidade, preencher a tela, girar e continuar de onde parou. Abrir um vídeo pausa a música.
export const VIDEO_SPEEDS=[1,1.25,1.5,2,0.5,0.75];
export const VIDEO_SKIP=10,VIDEO_HIDE_MS=2800,POSITIONS_KEY='onda:video-positions';

export function formatClock(seconds){
  const s=Math.max(0,Math.floor(Number(seconds)||0)),h=Math.floor(s/3600),m=Math.floor(s%3600/60),r=String(s%60).padStart(2,'0');
  return h?`${h}:${String(m).padStart(2,'0')}:${r}`:`${m}:${r}`;
}
export function nextSpeed(current){const i=VIDEO_SPEEDS.indexOf(Number(current));return VIDEO_SPEEDS[(i+1)%VIDEO_SPEEDS.length];}
export function speedText(speed){return `${String(speed).replace('.',',')}×`;}
/** Lado do toque duplo: -1 esquerda (volta), 1 direita (avança), 0 meio. */
export function sideOf(x,width){if(!(width>0))return 0;const r=x/width;return r<.36?-1:r>.64?1:0;}
/** Onde continuar: só se parou depois de 5 s e antes dos 5 s finais (ou 97%). */
export function resumeAt(saved,duration){
  const t=Number(saved)||0,d=Number(duration)||0;
  if(t<5)return 0;if(d>0&&(t>d-5||t/d>.97))return 0;return t;
}
export function loadPositions(storage=globalThis.localStorage){try{const v=JSON.parse(storage?.getItem(POSITIONS_KEY)||'{}');return v&&typeof v==='object'?v:{};}catch{return {};}}
export function savePosition(id,time,duration,storage=globalThis.localStorage){
  if(!id)return;const all=loadPositions(storage);
  if(resumeAt(time,duration))all[id]={t:Math.round(time),at:Date.now()};else delete all[id];
  const kept=Object.entries(all).sort((a,b)=>b[1].at-a[1].at).slice(0,60);
  try{storage?.setItem(POSITIONS_KEY,JSON.stringify(Object.fromEntries(kept)));}catch{}
}

const svg=(d,extra='')=>`<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"${extra}>${d}</svg>`;
const ICONS={
  back:svg('<path d="M15 18l-6-6 6-6"/>'),
  play:svg('<path d="M8 5.5v13l11-6.5z" fill="currentColor" stroke="none"/>'),
  pause:svg('<rect x="6.5" y="5" width="4" height="14" rx="1.2" fill="currentColor" stroke="none"/><rect x="13.5" y="5" width="4" height="14" rx="1.2" fill="currentColor" stroke="none"/>'),
  replay:svg('<path d="M3 12a9 9 0 1 0 3-6.7L3 8"/><path d="M3 3v5h5"/>'),
  rewind:svg('<path d="M11 6L5 12l6 6"/><path d="M19 6l-6 6 6 6"/>'),
  forward:svg('<path d="M13 6l6 6-6 6"/><path d="M5 6l6 6-6 6"/>'),
  rotate:svg('<rect x="3" y="7" width="18" height="11" rx="2"/><path d="M8 3h4l-2-2M12 3a8 8 0 0 1 7 4"/>'),
  fill:svg('<path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"/>'),
  fit:svg('<rect x="3" y="6" width="18" height="12" rx="2"/>')
};

export function setupVideoPlayer({notify=()=>{},pauseMusic=()=>{},bridge=()=>globalThis.OndaAndroid,doc=globalThis.document,storage=globalThis.localStorage}={}){
  const dialog=doc.createElement('dialog');dialog.id='video-player';dialog.className='video-player';dialog.setAttribute('aria-label','Player de vídeo');
  dialog.innerHTML=`<div class="vp-stage" data-vp-stage>
      <video class="vp-video" playsinline preload="metadata"></video>
      <div class="vp-spinner" aria-hidden="true"></div>
      <div class="vp-ripple vp-ripple-left" aria-hidden="true">${ICONS.rewind}<span>10 s</span></div>
      <div class="vp-ripple vp-ripple-right" aria-hidden="true">${ICONS.forward}<span>10 s</span></div>
      <p class="vp-error" role="alert" hidden></p>
    </div>
    <div class="vp-controls">
      <header class="vp-top"><button type="button" class="vp-icon" data-vp="close" aria-label="Fechar vídeo">${ICONS.back}</button>
        <div class="vp-titles"><strong class="vp-title"></strong><small class="vp-sub"></small></div>
        <button type="button" class="vp-icon" data-vp="fit" aria-label="Preencher a tela" aria-pressed="false">${ICONS.fill}</button>
        <button type="button" class="vp-icon" data-vp="rotate" aria-label="Girar a tela">${ICONS.rotate}</button></header>
      <div class="vp-center"><button type="button" class="vp-skip" data-vp="back10" aria-label="Voltar 10 segundos">${ICONS.rewind}<span>10</span></button>
        <button type="button" class="vp-play" data-vp="play" aria-label="Tocar">${ICONS.play}</button>
        <button type="button" class="vp-skip" data-vp="fwd10" aria-label="Avançar 10 segundos">${ICONS.forward}<span>10</span></button></div>
      <footer class="vp-bottom"><div class="vp-times"><span class="vp-now">0:00</span><span class="vp-total">0:00</span></div>
        <input class="vp-seek" type="range" min="0" max="1000" step="1" value="0" aria-label="Posição do vídeo">
        <div class="vp-tools"><button type="button" class="vp-chip" data-vp="speed" aria-label="Velocidade">1×</button></div></footer>
    </div>`;
  doc.body.append(dialog);
  const $=s=>dialog.querySelector(s),video=$('.vp-video'),seek=$('.vp-seek');
  let item=null,hideTimer=null,seeking=false,landscape=false,fill=false,lastTap=0,tapTimer=null,saveTimer=0;
  const native=()=>bridge?.()||null;

  const playing=()=>!video.paused&&!video.ended;
  function paintPlay(){
    const btn=$('.vp-play');btn.innerHTML=video.ended?ICONS.replay:playing()?ICONS.pause:ICONS.play;
    btn.setAttribute('aria-label',video.ended?'Ver de novo':playing()?'Pausar':'Tocar');dialog.classList.toggle('is-paused',!playing());
  }
  function paintTime(){
    const d=video.duration||item?.duration||0,t=video.currentTime||0;
    $('.vp-now').textContent=formatClock(t);$('.vp-total').textContent=formatClock(d);
    if(!seeking){seek.value=String(d?Math.round(t/d*1000):0);seek.style.setProperty('--p',`${d?t/d*100:0}%`);}
    const buffered=video.buffered?.length?video.buffered.end(video.buffered.length-1):0;seek.style.setProperty('--b',`${d?Math.min(100,buffered/d*100):0}%`);
  }
  function show(){dialog.classList.add('show-controls');clearTimeout(hideTimer);if(playing())hideTimer=setTimeout(hide,VIDEO_HIDE_MS);}
  function hide(){if(seeking||!playing())return;dialog.classList.remove('show-controls');}
  function toggleControls(){dialog.classList.contains('show-controls')?(clearTimeout(hideTimer),dialog.classList.remove('show-controls')):show();}
  function skip(seconds){
    const d=video.duration||0;video.currentTime=Math.max(0,Math.min(d||Infinity,(video.currentTime||0)+seconds));paintTime();
    const ripple=$(seconds<0?'.vp-ripple-left':'.vp-ripple-right');ripple.classList.remove('is-on');void ripple.offsetWidth;ripple.classList.add('is-on');
  }
  function togglePlay(){if(video.ended){video.currentTime=0;}if(playing())video.pause();else video.play().catch(()=>{});show();}
  function persist(force=false){if(!item)return;const now=Date.now();if(!force&&now-saveTimer<4000)return;saveTimer=now;savePosition(item.id,video.currentTime,video.duration,storage);}

  function open(next){
    if(!next?.url)return false;
    if(item)close({keepMode:true});
    item=next;pauseMusic();
    $('.vp-title').textContent=next.title||'Vídeo';$('.vp-sub').textContent=next.subtitle||'';
    $('.vp-error').hidden=true;dialog.classList.remove('has-error');dialog.classList.add('is-loading');
    video.poster=next.poster||'';video.playbackRate=1;$('[data-vp=speed]').textContent='1×';
    video.src=next.url;video.load();
    const saved=loadPositions(storage)[next.id]?.t||0;
    video.addEventListener('loadedmetadata',()=>{const at=resumeAt(saved,video.duration);if(at){video.currentTime=at;notify(`Continuando de ${formatClock(at)}.`);}paintTime();},{once:true});
    if(!dialog.open)dialog.showModal();
    try{native()?.videoMode?.(true);}catch{}
    video.play().catch(()=>{});show();paintPlay();
    return true;
  }
  function close({keepMode=false}={}){
    if(!item&&!dialog.open)return;
    persist(true);video.pause();video.removeAttribute('src');video.load();item=null;
    clearTimeout(hideTimer);landscape=false;
    if(!keepMode){try{native()?.videoMode?.(false);}catch{}if(dialog.open)dialog.close();}
  }

  video.addEventListener('play',()=>{paintPlay();show();});
  video.addEventListener('pause',()=>{paintPlay();show();persist(true);});
  video.addEventListener('ended',()=>{paintPlay();show();if(item)savePosition(item.id,0,video.duration,storage);});
  video.addEventListener('timeupdate',()=>{paintTime();persist();});
  video.addEventListener('durationchange',paintTime);video.addEventListener('progress',paintTime);
  video.addEventListener('waiting',()=>dialog.classList.add('is-loading'));
  for(const type of ['playing','canplay','seeked'])video.addEventListener(type,()=>dialog.classList.remove('is-loading'));
  video.addEventListener('error',()=>{if(!item)return;dialog.classList.remove('is-loading');dialog.classList.add('has-error');const e=$('.vp-error');e.hidden=false;
    e.textContent='Este vídeo não pôde ser reproduzido. O formato pode não ser compatível com o aparelho; MP4 (H.264) funciona em todos.';show();});
  seek.addEventListener('input',()=>{seeking=true;const d=video.duration||0;const t=Number(seek.value)/1000*d;$('.vp-now').textContent=formatClock(t);seek.style.setProperty('--p',`${Number(seek.value)/10}%`);show();});
  seek.addEventListener('change',()=>{const d=video.duration||0;if(d)video.currentTime=Number(seek.value)/1000*d;seeking=false;show();});
  dialog.addEventListener('click',event=>{
    const button=event.target.closest('[data-vp]');
    if(button){event.stopPropagation();const a=button.dataset.vp;
      if(a==='close')close();
      else if(a==='play')togglePlay();
      else if(a==='back10')skip(-VIDEO_SKIP);
      else if(a==='fwd10')skip(VIDEO_SKIP);
      else if(a==='speed'){const s=nextSpeed(video.playbackRate);video.playbackRate=s;button.textContent=speedText(s);notify(`Velocidade ${speedText(s)}`);}
      else if(a==='fit'){fill=!fill;dialog.classList.toggle('is-fill',fill);button.setAttribute('aria-pressed',String(fill));button.innerHTML=fill?ICONS.fit:ICONS.fill;button.setAttribute('aria-label',fill?'Mostrar o vídeo inteiro':'Preencher a tela');}
      else if(a==='rotate'){landscape=!landscape;const n=native();if(n?.videoOrientation)n.videoOrientation(landscape?'landscape':'auto');else if(landscape)doc.documentElement.requestFullscreen?.().then(()=>screen.orientation?.lock?.('landscape')).catch(()=>{});else{screen.orientation?.unlock?.();doc.fullscreenElement&&doc.exitFullscreen?.();}}
      if(a!=='close')show();
      return;
    }
    if(event.target.closest('.vp-seek,.vp-top,.vp-bottom'))return;
    // Toque simples: mostra/esconde. Toque duplo nas laterais: ±10 s.
    const now=performance.now(),rect=dialog.getBoundingClientRect(),side=sideOf(event.clientX-rect.left,rect.width);
    if(now-lastTap<300&&side){clearTimeout(tapTimer);lastTap=0;skip(side*VIDEO_SKIP);show();return;}
    lastTap=now;clearTimeout(tapTimer);tapTimer=setTimeout(toggleControls,side?260:0);
  });
  dialog.addEventListener('keydown',event=>{
    if(event.key===' '||event.key==='k'){event.preventDefault();togglePlay();}
    else if(event.key==='ArrowLeft'){event.preventDefault();skip(-VIDEO_SKIP);show();}
    else if(event.key==='ArrowRight'){event.preventDefault();skip(VIDEO_SKIP);show();}
  });
  dialog.addEventListener('close',()=>{if(item)close();});
  doc.addEventListener('visibilitychange',()=>{if(doc.hidden&&item)video.pause();});
  return {open,close,get isOpen(){return !!item;},get video(){return video;},get element(){return dialog;}};
}
