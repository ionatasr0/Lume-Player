// Onda — player de vídeo (MP4 e outros que o Android abre), separado da música.
// 1.0 beta: modo vertical com detalhes e "Mais da pasta", tela cheia na horizontal, gestos de brilho, volume,
// busca e pinça, travar tela, PiP, legendas .srt/.vtt e "Ouvir só o áudio". Abrir um vídeo pausa a música.
export const VIDEO_SPEEDS=[1,1.25,1.5,2,0.5,0.75];
export const VIDEO_SKIP=10,VIDEO_HIDE_MS=3000,POSITIONS_KEY='onda:video-positions';
export const FIT_MODES=[{mode:'contain',label:'Ajustar'},{mode:'cover',label:'Preencher'},{mode:'none',label:'Original'}];
export const SEEK_SPAN=90; // segundos percorridos ao arrastar a largura toda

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

/** Gesto: decide pela primeira direção clara (12px). Vertical: brilho (metade esquerda) ou volume (direita). */
export function gestureKind(dx,dy,x,width){
  if(Math.max(Math.abs(dx),Math.abs(dy))<12)return null;
  if(Math.abs(dy)>Math.abs(dx))return x<width/2?'brightness':'volume';
  return 'seek';
}
export function clampLevel(value){return Math.max(0,Math.min(1,Number(value)||0));}
export function seekTarget(start,dx,width,duration){
  const d=Number(duration)||0,delta=width>0?dx/width*SEEK_SPAN:0;
  return Math.max(0,Math.min(d||Infinity,(Number(start)||0)+delta));
}
export function nextFit(mode){const i=FIT_MODES.findIndex(f=>f.mode===mode);return FIT_MODES[(i+1)%FIT_MODES.length];}

// Legendas SubRip (.srt) e WebVTT (.vtt).
function stamp(text){
  const m=String(text).trim().match(/^(?:(\d+):)?(\d{1,2}):(\d{2})[,.](\d{1,3})$/);
  if(!m)return NaN;return (Number(m[1]||0)*3600)+(Number(m[2])*60)+Number(m[3])+Number(m[4].padEnd(3,'0'))/1000;
}
export function parseSubtitles(raw){
  const text=String(raw||'').replace(/^﻿/,'').replace(/\r\n?/g,'\n');const cues=[];
  for(const block of text.split(/\n{2,}/)){
    const lines=block.split('\n').filter(line=>line.trim()!=='');const at=lines.findIndex(line=>line.includes('-->'));
    if(at<0)continue;const [a,b]=lines[at].split('-->');const start=stamp(a),end=stamp(String(b).trim().split(/\s+/)[0]);
    const body=lines.slice(at+1).join('\n').replace(/<[^>]+>/g,'').replace(/\{\\[^}]*\}/g,'').trim();
    if(Number.isFinite(start)&&Number.isFinite(end)&&end>start&&body)cues.push({start,end,text:body});
  }
  return cues.sort((x,y)=>x.start-y.start);
}
export function cueAt(cues,time){for(const cue of cues||[]){if(cue.start>time)break;if(time<cue.end)return cue;}return null;}

const svg=(d,extra='')=>`<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"${extra}>${d}</svg>`;
const ICONS={
  back:svg('<path d="M15 18l-6-6 6-6"/>'),
  down:svg('<path d="m6 9 6 6 6-6"/>'),
  play:svg('<path d="M8 5.5v13l11-6.5z" fill="currentColor" stroke="none"/>'),
  pause:svg('<rect x="6.5" y="5" width="4" height="14" rx="1.2" fill="currentColor" stroke="none"/><rect x="13.5" y="5" width="4" height="14" rx="1.2" fill="currentColor" stroke="none"/>'),
  replay:svg('<path d="M3 12a9 9 0 1 0 3-6.7L3 8"/><path d="M3 3v5h5"/>'),
  more:svg('<circle cx="12" cy="5" r="1.6" fill="currentColor"/><circle cx="12" cy="12" r="1.6" fill="currentColor"/><circle cx="12" cy="19" r="1.6" fill="currentColor"/>'),
  lock:svg('<rect x="5" y="11" width="14" height="10" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/>'),
  music:svg('<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>'),
  pip:svg('<rect x="2" y="4" width="20" height="16" rx="2"/><rect x="12" y="11" width="7" height="6" rx="1" fill="currentColor"/>'),
  rotate:svg('<rect x="7" y="3" width="10" height="18" rx="2"/><path d="M3 8a9 9 0 0 1 4-4M21 16a9 9 0 0 1-4 4"/>'),
  fullscreen:svg('<path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"/>')
};

export function setupVideoPlayer({notify=()=>{},pauseMusic=()=>{},listenAudio=null,resolve=item=>item,bridge=()=>globalThis.OndaAndroid,doc=globalThis.document,storage=globalThis.localStorage}={}){
  const win=doc.defaultView||globalThis;
  const dialog=doc.createElement('dialog');dialog.id='video-player';dialog.className='video-player';dialog.setAttribute('aria-label','Player de vídeo');
  dialog.innerHTML=`<div class="vp-stage" data-vp-stage>
      <video class="vp-video" playsinline preload="metadata"></video>
      <p class="vp-cue" hidden></p>
      <div class="vp-spinner" aria-hidden="true"></div>
      <div class="vp-ripple vp-ripple-left" aria-hidden="true"><b>−10 s</b></div>
      <div class="vp-ripple vp-ripple-right" aria-hidden="true"><b>+10 s</b></div>
      <div class="vp-gesture" aria-hidden="true" hidden><span class="vp-gesture-label"></span><span class="vp-gesture-bar"><i></i></span></div>
      <p class="vp-error" role="alert" hidden></p>
      <div class="vp-line" aria-hidden="true"><i></i></div>
      <div class="vp-controls">
        <header class="vp-top"><button type="button" class="vp-icon" data-vp="close" aria-label="Fechar vídeo">${ICONS.down}</button>
          <div class="vp-titles"><strong class="vp-title"></strong><small class="vp-sub"></small></div>
          <button type="button" class="vp-chip vp-cc" data-vp="subtitles" aria-label="Legendas" aria-pressed="false">CC</button>
          <button type="button" class="vp-chip" data-vp="speed" aria-label="Velocidade">1×</button>
          <button type="button" class="vp-icon" data-vp="menu" aria-label="Mais opções" aria-haspopup="menu" aria-expanded="false">${ICONS.more}</button></header>
        <div class="vp-center"><button type="button" class="vp-skip" data-vp="back10" aria-label="Voltar 10 segundos">−10</button>
          <button type="button" class="vp-play" data-vp="play" aria-label="Tocar">${ICONS.play}</button>
          <button type="button" class="vp-skip" data-vp="fwd10" aria-label="Avançar 10 segundos">+10</button></div>
        <footer class="vp-bottom"><div class="vp-timeline"><span class="vp-now">0:00</span>
          <input class="vp-seek" type="range" min="0" max="1000" step="1" value="0" aria-label="Posição do vídeo"><span class="vp-total">0:00</span>
          <button type="button" class="vp-icon vp-fullscreen" data-vp="rotate" aria-label="Tela cheia">${ICONS.fullscreen}</button></div>
          <div class="vp-tools"><button type="button" class="vp-icon" data-vp="lock" aria-label="Travar tela">${ICONS.lock}</button>
            <button type="button" class="vp-chip vp-audio" data-vp="audio">${ICONS.music}<span>Ouvir só o áudio</span></button>
            <span class="vp-spacer"></span>
            <button type="button" class="vp-chip" data-vp="fit" aria-label="Proporção: Ajustar">Ajustar</button>
            <button type="button" class="vp-icon" data-vp="pip" aria-label="Miniatura (picture-in-picture)">${ICONS.pip}</button>
            <button type="button" class="vp-icon" data-vp="rotate" aria-label="Girar a tela">${ICONS.rotate}</button></div></footer>
      </div>
      <div class="vp-menu" role="menu" hidden>
        <button type="button" role="menuitem" data-vp="choose-subtitles">Escolher arquivo de legenda</button>
        <button type="button" role="menuitem" data-vp="audio">Ouvir só o áudio</button>
        <button type="button" role="menuitem" data-vp="pip">Miniatura (PiP)</button>
      </div>
      <button type="button" class="vp-unlock" data-vp="unlock" aria-label="Destravar tela" hidden>${ICONS.lock}</button>
    </div>
    <section class="vp-details" aria-label="Sobre o vídeo">
      <h2 class="vp-detail-title"></h2><p class="vp-detail-meta"></p>
      <div class="vp-pills"><button type="button" class="vp-pill is-primary" data-vp="audio">${ICONS.music}<span>Ouvir só o áudio</span></button>
        <button type="button" class="vp-pill" data-vp="choose-subtitles">Legendas</button>
        <button type="button" class="vp-pill" data-vp="pip">Miniatura (PiP)</button></div>
      <div class="vp-related" hidden><h3 class="vp-related-title"></h3><div class="vp-related-list"></div></div>
    </section>`;
  doc.body.append(dialog);
  const $=s=>dialog.querySelector(s),video=$('.vp-video'),seek=$('.vp-seek'),stage=$('.vp-stage'),menu=$('.vp-menu');
  let item=null,hideTimer=null,seeking=false,landscape=false,fit=FIT_MODES[0],lastTap=0,tapTimer=null,saveTimer=0;
  let locked=false,pip=false,cues=[],cuesOn=false,related=[],gesture=null,suppressClick=0,subtitleRequest=null;
  const native=()=>bridge?.()||null;
  const call=(name,...args)=>{try{const n=native();return typeof n?.[name]==='function'?n[name](...args):undefined;}catch{return undefined;}};

  const playing=()=>!video.paused&&!video.ended;
  function paintPlay(){
    const btn=$('.vp-play');btn.innerHTML=video.ended?ICONS.replay:playing()?ICONS.pause:ICONS.play;
    btn.setAttribute('aria-label',video.ended?'Ver de novo':playing()?'Pausar':'Tocar');dialog.classList.toggle('is-paused',!playing());
  }
  function paintCue(){
    const node=$('.vp-cue'),cue=cuesOn?cueAt(cues,video.currentTime||0):null;
    if(cue){if(node.textContent!==cue.text)node.textContent=cue.text;node.hidden=false;}else node.hidden=true;
  }
  function paintTime(){
    const d=video.duration||item?.duration||0,t=video.currentTime||0,p=d?t/d*100:0;
    $('.vp-now').textContent=formatClock(t);$('.vp-total').textContent=formatClock(d);
    if(!seeking){seek.value=String(d?Math.round(t/d*1000):0);seek.style.setProperty('--p',`${p}%`);}
    stage.style.setProperty('--vp-progress',`${p}%`);
    const buffered=video.buffered?.length?video.buffered.end(video.buffered.length-1):0;seek.style.setProperty('--b',`${d?Math.min(100,buffered/d*100):0}%`);
    paintCue();
  }
  function closeMenu(){if(menu.hidden)return;menu.hidden=true;$('[data-vp=menu]').setAttribute('aria-expanded','false');}
  function show(){if(locked||pip)return;dialog.classList.add('show-controls');clearTimeout(hideTimer);if(playing())hideTimer=setTimeout(hide,VIDEO_HIDE_MS);}
  function hide(){if(seeking||!playing()||!menu.hidden)return;dialog.classList.remove('show-controls');}
  function toggleControls(){dialog.classList.contains('show-controls')?(clearTimeout(hideTimer),closeMenu(),dialog.classList.remove('show-controls')):show();}
  function ripple(side){const node=$(side<0?'.vp-ripple-left':'.vp-ripple-right');node.classList.remove('is-on');void node.offsetWidth;node.classList.add('is-on');}
  function skip(seconds){
    const d=video.duration||0;video.currentTime=Math.max(0,Math.min(d||Infinity,(video.currentTime||0)+seconds));paintTime();ripple(seconds);
  }
  function togglePlay(){if(video.ended){video.currentTime=0;}if(playing())video.pause();else video.play().catch(()=>{});show();}
  function persist(force=false){if(!item)return;const now=Date.now();if(!force&&now-saveTimer<4000)return;saveTimer=now;savePosition(item.id,video.currentTime,video.duration,storage);}
  function setFit(next){fit=next;dialog.dataset.fit=fit.mode;const b=$('[data-vp=fit]');b.textContent=fit.label;b.setAttribute('aria-label','Proporção: '+fit.label);}
  function setLocked(on){
    locked=on;dialog.classList.toggle('is-locked',on);$('.vp-unlock').hidden=!on;closeMenu();
    if(on){clearTimeout(hideTimer);dialog.classList.remove('show-controls');$('.vp-unlock').focus({preventScroll:true});}else show();
  }
  function setCues(list,name=''){
    cues=list;cuesOn=list.length>0;const cc=$('.vp-cc');cc.setAttribute('aria-pressed',String(cuesOn));cc.classList.toggle('is-on',cuesOn);
    if(list.length)notify(`Legendas carregadas${name?`: ${name}`:''}.`);paintCue();
  }
  function chooseSubtitles(){
    const n=native();if(typeof n?.chooseSubtitle!=='function'){notify('Escolher legendas funciona no app Android.');return;}
    subtitleRequest='sub-'+Date.now().toString(36);try{n.chooseSubtitle(subtitleRequest);}catch{subtitleRequest=null;notify('Não foi possível abrir o seletor de arquivos.');}
  }
  function toggleSubtitles(){if(!cues.length){chooseSubtitles();return;}cuesOn=!cuesOn;const cc=$('.vp-cc');cc.setAttribute('aria-pressed',String(cuesOn));cc.classList.toggle('is-on',cuesOn);paintCue();}
  function enterPip(){
    if(call('enterPip')!==undefined)return;
    if(doc.pictureInPictureEnabled&&video.requestPictureInPicture)video.requestPictureInPicture().catch(()=>notify('A miniatura não está disponível neste aparelho.'));
    else notify('A miniatura não está disponível neste aparelho.');
  }
  function audioOnly(){
    if(!item)return;
    const ok=listenAudio?.(item);
    if(ok){close();notify('Tocando só o áudio no player de música.');}
    else notify('Não foi possível tocar só o áudio deste vídeo.');
  }
  function rotate(){
    landscape=!landscape;const n=native();
    if(n?.videoOrientation)n.videoOrientation(landscape?'landscape':'auto');
    else if(landscape)doc.documentElement.requestFullscreen?.().then(()=>win.screen?.orientation?.lock?.('landscape')).catch(()=>{});
    else{win.screen?.orientation?.unlock?.();doc.fullscreenElement&&doc.exitFullscreen?.();}
  }
  function renderRelated(){
    const box=$('.vp-related'),list=$('.vp-related-list');
    const others=related.filter(entry=>entry&&entry.id!==item?.id).slice(0,8);
    box.hidden=!others.length;list.replaceChildren();if(!others.length)return;
    $('.vp-related-title').textContent=item?.folder?`Mais da pasta ${item.folder}`:'Mais vídeos';
    for(const entry of others){
      const button=doc.createElement('button');button.type='button';button.className='vp-related-item';button.setAttribute('aria-label','Assistir '+(entry.title||'vídeo'));
      const thumb=doc.createElement('span');thumb.className='vp-related-thumb';
      if(entry.poster){const img=doc.createElement('img');img.src=entry.poster;img.alt='';img.loading='lazy';thumb.append(img);}
      if(entry.duration){const time=doc.createElement('span');time.className='vp-related-time';time.textContent=formatClock(entry.duration);thumb.append(time);}
      const text=doc.createElement('span');text.className='vp-related-text';const strong=doc.createElement('strong');strong.textContent=entry.title||'Vídeo';const small=doc.createElement('small');small.textContent=entry.subtitle||'';
      text.append(strong,small);button.append(thumb,text);button.addEventListener('click',()=>open(entry,{related}));list.append(button);
    }
  }

  function open(next,{related:list=null}={}){
    const playable=next?resolve(next):null;
    if(!playable?.url){if(next)notify('Este vídeo não está disponível agora.');return false;}
    if(item)close({keepMode:true});
    item=playable;related=Array.isArray(list)?list:Array.isArray(next.related)?next.related:related;pauseMusic();
    $('.vp-title').textContent=$('.vp-detail-title').textContent=playable.title||'Vídeo';
    $('.vp-sub').textContent=$('.vp-detail-meta').textContent=playable.subtitle||'';
    $('.vp-error').hidden=true;dialog.classList.remove('has-error');dialog.classList.add('is-loading');
    setCues([]);setLocked(false);setFit(FIT_MODES[0]);
    video.poster=playable.poster||'';video.playbackRate=1;$('[data-vp=speed]').textContent='1×';
    video.src=playable.url;video.load();renderRelated();
    const saved=loadPositions(storage)[playable.id]?.t||0;
    video.addEventListener('loadedmetadata',()=>{
      const at=resumeAt(saved,video.duration);if(at){video.currentTime=at;notify(`Continuando de ${formatClock(at)}.`);}
      call('videoPip',true,video.videoWidth||16,video.videoHeight||9);paintTime();
    },{once:true});
    if(!dialog.open)dialog.showModal();
    call('videoMode',true);call('videoPip',true,playable.width||16,playable.height||9);
    video.play().catch(()=>{});show();paintPlay();
    return true;
  }
  function close({keepMode=false}={}){
    if(!item&&!dialog.open)return;
    persist(true);video.pause();video.removeAttribute('src');video.load();item=null;
    clearTimeout(hideTimer);closeMenu();setLocked(false);landscape=false;$('.vp-gesture').hidden=true;
    if(!keepMode){call('videoPip',false,0,0);call('videoMode',false);if(dialog.open)dialog.close();}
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

  // Gestos na área do vídeo: arrastar (brilho, volume, busca) e pinça (Ajustar/Preencher).
  const pointers=new Map();
  const gestureTarget=event=>event.target.closest('button,input,.vp-menu,.vp-details');
  function paintGesture(label,level){const box=$('.vp-gesture');box.hidden=false;$('.vp-gesture-label').textContent=label;box.style.setProperty('--level',`${Math.round(clampLevel(level)*100)}%`);box.classList.toggle('has-bar',level!=null);}
  stage.addEventListener('pointerdown',event=>{
    if(!item||locked||pip||gestureTarget(event))return;
    pointers.set(event.pointerId,{x:event.clientX,y:event.clientY});
    if(pointers.size===2){const [a,b]=[...pointers.values()];gesture={kind:'pinch',distance:Math.hypot(a.x-b.x,a.y-b.y),done:false};return;}
    const rect=stage.getBoundingClientRect();
    gesture={kind:null,id:event.pointerId,x:event.clientX,y:event.clientY,relX:event.clientX-rect.left,width:rect.width,height:rect.height,start:0};
  });
  stage.addEventListener('pointermove',event=>{
    if(!gesture||!pointers.has(event.pointerId))return;
    pointers.set(event.pointerId,{x:event.clientX,y:event.clientY});
    if(gesture.kind==='pinch'){
      if(gesture.done||pointers.size<2)return;const [a,b]=[...pointers.values()],distance=Math.hypot(a.x-b.x,a.y-b.y);
      if(Math.abs(distance-gesture.distance)>40){gesture.done=true;setFit(distance>gesture.distance?FIT_MODES[1]:FIT_MODES[0]);paintGesture(fit.label,null);suppressClick=performance.now()+400;}
      return;
    }
    if(event.pointerId!==gesture.id)return;
    const dx=event.clientX-gesture.x,dy=event.clientY-gesture.y;
    if(!gesture.kind){
      gesture.kind=gestureKind(dx,dy,gesture.relX,gesture.width);if(!gesture.kind)return;
      try{stage.setPointerCapture(event.pointerId);}catch{}
      if(gesture.kind==='brightness')gesture.start=Number(call('screenBrightness'))||0.5;
      else if(gesture.kind==='volume'){const v=call('mediaVolume');gesture.start=v===undefined?video.volume:Number(v)||0;}
      else gesture.start=video.currentTime||0;
    }
    if(gesture.kind==='seek'){gesture.value=seekTarget(gesture.start,dx,gesture.width,video.duration);const diff=gesture.value-gesture.start;paintGesture(`${diff<0?'−':'+'}${formatClock(Math.abs(diff))} · ${formatClock(gesture.value)}`,null);}
    else{
      gesture.value=clampLevel(gesture.start-dy/(gesture.height*0.8));
      if(gesture.kind==='brightness'){if(call('setScreenBrightness',gesture.value)===undefined)stage.style.setProperty('--vp-dim',String(0.35+gesture.value*0.65));paintGesture(`Brilho ${Math.round(gesture.value*100)}%`,gesture.value);}
      else{if(call('setMediaVolume',gesture.value)===undefined)video.volume=gesture.value;paintGesture(`Volume ${Math.round(gesture.value*100)}%`,gesture.value);}
    }
  });
  function endGesture(event){
    if(!pointers.has(event.pointerId))return;pointers.delete(event.pointerId);
    if(!gesture)return;
    if(gesture.kind==='pinch'){if(!pointers.size){gesture=null;setTimeout(()=>{$('.vp-gesture').hidden=true;},500);}return;}
    if(event.pointerId!==gesture.id)return;
    if(gesture.kind){suppressClick=performance.now()+400;if(gesture.kind==='seek'&&Number.isFinite(gesture.value)){video.currentTime=gesture.value;paintTime();}setTimeout(()=>{$('.vp-gesture').hidden=true;},500);}
    try{stage.releasePointerCapture(event.pointerId);}catch{}
    gesture=null;
  }
  stage.addEventListener('pointerup',endGesture);stage.addEventListener('pointercancel',endGesture);

  dialog.addEventListener('click',event=>{
    const button=event.target.closest('[data-vp]');
    if(button){event.stopPropagation();const a=button.dataset.vp;
      if(a!=='menu')closeMenu();
      if(a==='unlock'){setLocked(false);return;}
      if(locked)return;
      if(a==='close'){if(landscape)rotate();else close();}
      else if(a==='play')togglePlay();
      else if(a==='back10')skip(-VIDEO_SKIP);
      else if(a==='fwd10')skip(VIDEO_SKIP);
      else if(a==='speed'){const s=nextSpeed(video.playbackRate);video.playbackRate=s;button.textContent=speedText(s);notify(`Velocidade ${speedText(s)}`);}
      else if(a==='fit')setFit(nextFit(fit.mode));
      else if(a==='rotate')rotate();
      else if(a==='lock'){setLocked(true);return;}
      else if(a==='pip')enterPip();
      else if(a==='audio'){audioOnly();return;}
      else if(a==='subtitles')toggleSubtitles();
      else if(a==='choose-subtitles')chooseSubtitles();
      else if(a==='menu'){const opening=menu.hidden;menu.hidden=!opening;button.setAttribute('aria-expanded',String(opening));if(opening)menu.querySelector('button')?.focus({preventScroll:true});}
      if(a!=='close')show();
      return;
    }
    if(locked||performance.now()<suppressClick)return;
    if(!event.target.closest('.vp-stage')||event.target.closest('.vp-seek,.vp-top,.vp-bottom,.vp-menu'))return;
    closeMenu();
    // Toque simples: mostra/esconde. Toque duplo nas laterais: ±10 s.
    const now=performance.now(),rect=stage.getBoundingClientRect(),side=sideOf(event.clientX-rect.left,rect.width);
    if(now-lastTap<300&&side){clearTimeout(tapTimer);lastTap=0;skip(side*VIDEO_SKIP);show();return;}
    lastTap=now;clearTimeout(tapTimer);tapTimer=setTimeout(toggleControls,side?260:0);
  });
  dialog.addEventListener('keydown',event=>{
    if(event.key==='Escape'&&!menu.hidden){event.preventDefault();closeMenu();$('[data-vp=menu]').focus();return;}
    if(locked)return;
    if(event.key===' '||event.key==='k'){event.preventDefault();togglePlay();}
    else if(event.key==='ArrowLeft'){event.preventDefault();skip(-VIDEO_SKIP);show();}
    else if(event.key==='ArrowRight'){event.preventDefault();skip(VIDEO_SKIP);show();}
  });
  dialog.addEventListener('cancel',event=>{if(locked){event.preventDefault();return;}if(landscape){event.preventDefault();rotate();}});
  dialog.addEventListener('close',()=>{if(item)close();});
  doc.addEventListener('visibilitychange',()=>{if(doc.hidden&&item&&!pip)video.pause();});
  globalThis.__ondaPip=on=>{pip=!!on;dialog.classList.toggle('is-pip',pip);if(pip){closeMenu();clearTimeout(hideTimer);dialog.classList.remove('show-controls');}else show();};
  globalThis.__ondaSubtitle=message=>{
    if(!message||message.requestId!==subtitleRequest)return;subtitleRequest=null;
    if(message.cancelled)return;if(message.error){notify('Não foi possível ler esse arquivo de legenda.');return;}
    const list=parseSubtitles(message.text);if(!list.length){notify('Não encontrei legendas nesse arquivo. Use .srt ou .vtt.');return;}setCues(list,message.name||'');
  };
  return {open,close,get isOpen(){return !!item;},get video(){return video;},get element(){return dialog;},get cues(){return cues;}};
}
