// Preserve the existing interface while Android owns audio and its queue.
/** Forçar volume: 1× a 3×. Fade: 0,5 s a 12 s. */
export function cleanExtras(value={}){
  const boost=Number(value.boost),ms=Number(value.fadeMs);
  return {boost:Number.isFinite(boost)?Math.max(1,Math.min(3,Math.round(boost*100)/100)):1,fade:value.fade===true,fadeMs:Number.isFinite(ms)?Math.max(500,Math.min(12000,Math.round(ms))):3000};
}
export function createNativeMedia(element) {
  const bridge=globalThis.OndaAndroid;
  if(!bridge)return element;
  const media=new EventTarget();
  media.element=element;
  const retiredUrls=new Set();
  const releaseRetired=()=>{for(const url of retiredUrls)URL.revokeObjectURL(url);retiredUrls.clear();};
  let track=null,queue=[],repeat='off',src='',video=false,syncing=false;
  let paused=true,ended=false,duration=NaN,position=0,volume=.75,muted=false,error=null;
  let pendingId=null,serial=0,restoring=true,explorerTrace=null;
  media.beginExplorerTrace=(id,trace)=>{explorerTrace=trace?{id,...trace}:null;};
  // 0.14.2.1: aleatório (com a ordem original) e favoritas vão junto para a notificação; temporizador nativo.
  let modes={shuffle:false,order:[],temporary:false},sleep=null,sleepAt=0;
  let equalizerState=null,audioLabState=null;
  // 0.14.2.4: velocidade da reprodução (0,5×–2×), guardada pelo serviço nativo.
  let speed=1;
  // Operação Labs 29/10: Slowed/Speed Up — 'preserve' (tom mantido) ou 'vary' (tom acompanha a velocidade).
  let speedMode='preserve';
  const cleanSpeedMode=value=>value==='vary'?'vary':'preserve';
  // 0.200: Forçar volume (1×–3×) e fade in/out (Onda Labs), guardados pelo serviço.
  let extras={boost:1,fade:false,fadeMs:3000};
  const emit=type=>media.dispatchEvent(new Event(type));
  const entry=t=>({id:t.id,title:t.title,artist:t.artist,album:t.album,duration:t.duration||0,demo:!!t.demo,asset:t.demo?t.url:'',video:t.kind==='video',favorite:!!media.favoriteOf?.(t.id)});
  const command=data=>bridge.command(JSON.stringify(data));
  const relay=['play','pause','ended','timeupdate','durationchange','loadedmetadata','volumechange','error'];
  try{const saved=Number(bridge.playbackSpeed?.());if(saved>=.5&&saved<=2){speed=saved;element.defaultPlaybackRate=saved;element.playbackRate=saved;}}catch{}
  try{const saved=JSON.parse(bridge.audioExtras?.()||'{}');extras=cleanExtras({...extras,...saved});}catch{}
  try{speedMode=cleanSpeedMode(bridge.speedMode?.());}catch{}
  /** Build nativa ('labs' ou 'standard'); bridges antigas não informam e contam como 'standard'. */
  try{media.buildFlavor=bridge.buildFlavor?.()==='labs'?'labs':'standard';}catch{media.buildFlavor='standard';}
  media.speedMode=()=>speedMode;
  media.setSpeedMode=value=>{speedMode=cleanSpeedMode(value);command({action:'speed',mode:speedMode});emit('ratechange');};
  try{if(bridge.equalizerSettings)equalizerState=JSON.parse(bridge.equalizerSettings());}catch{}
  globalThis.__ondaEqualizerState=value=>{equalizerState=value;emit('equalizerchange');};
  media.equalizerState=()=>equalizerState;
  media.setEqualizer=settings=>command({action:'equalizer',settings});
  try{audioLabState=JSON.parse(bridge.audioLabSettings?.()||'null');}catch{}
  globalThis.__ondaAudioLabState=value=>{audioLabState=value;emit('audiolabchange');};
  media.audioLabState=()=>audioLabState?JSON.parse(JSON.stringify(audioLabState)):null;
  media.setAudioLab=settings=>command({action:'audioLab',settings});
  media.audioLabAB=(operation,slot)=>command({action:'audioLab',operation,slot});
  if(bridge.audioLabPresets)media.audioLabPresets=(operation='list',payload={})=>JSON.parse(bridge.audioLabPresets(operation,JSON.stringify(payload))||'{}');
  if(bridge.audioLabSpectrum)media.audioLabSpectrum=enabled=>JSON.parse(bridge.audioLabSpectrum(!!enabled)||'null');
  for(const name of relay)element.addEventListener(name,()=>{if(video)emit(name);});
  function setVolume(){if(video){element.volume=volume;element.muted=muted;}else if(!restoring)command({action:'volume',volume,muted});emit('volumechange');}
  Object.defineProperties(media,{
    nativeBacked:{get:()=>!video},
    src:{get:()=>src,set:value=>{src=value;}},
    paused:{get:()=>video?element.paused:paused},
    ended:{get:()=>video?element.ended:ended},
    duration:{get:()=>video?element.duration:duration},
    currentTime:{get:()=>video?element.currentTime:position,set:value=>{const time=Math.max(0,Number(value)||0);if(video)element.currentTime=time;else{emit('seeking');position=time;ended=false;command({action:'seek',position:Math.round(time*1000)});emit('timeupdate');emit('seeked');}}},
    volume:{get:()=>volume,set:value=>{volume=Math.max(0,Math.min(1,Number(value)||0));setVolume();}},
    muted:{get:()=>muted,set:value=>{muted=!!value;setVolume();}},
    playbackRate:{get:()=>video?element.playbackRate:speed,set:value=>media.setSpeed(value)},
    error:{get:()=>video?element.error:error},
    videoWidth:{get:()=>video?element.videoWidth:0},
    videoHeight:{get:()=>video?element.videoHeight:0},
    controls:{get:()=>element.controls,set:value=>{element.controls=value;}},
    poster:{get:()=>element.poster,set:value=>{element.poster=value;}},
    webkitDisplayingFullscreen:{get:()=>element.webkitDisplayingFullscreen}
  });
  media.entry=entry;
  media.audioExtras=()=>({...extras});
  media.setBoost=value=>{extras=cleanExtras({...extras,boost:value});command({action:'boost',value:extras.boost});emit('audioextraschange');};
  media.setFade=(enabled,ms=extras.fadeMs)=>{extras=cleanExtras({...extras,fade:!!enabled,fadeMs:ms});command({action:'fade',enabled:extras.fade,ms:extras.fadeMs});emit('audioextraschange');};
  media.setSpeed=value=>{
    const next=Math.max(.5,Math.min(2,Number(value)||1));speed=next;element.defaultPlaybackRate=next;element.playbackRate=next;
    command({action:'speed',value:next});emit('ratechange');
  };
  media.getAttribute=name=>name==='src'?src:element.getAttribute(name);
  media.removeAttribute=name=>element.removeAttribute(name);
  media.canPlayType=type=>video?element.canPlayType(type):type.startsWith('audio/')?'probably':'';
  media.setTrack=next=>{
    const oldVideo=video;track=next;video=next?.kind==='video';
    if(syncing||restoring)return;
    serial++;
    if(oldVideo){element.pause();releaseRetired();}
    if(video){command({action:'video',track:entry(next),queue,repeat,volume,muted});pendingId=null;}
    else {pendingId=track.id;command({action:'pause'});}
  };
  media.adoptTrack=next=>{track=next;video=next?.kind==='video';};
  media.load=()=>{
    if(syncing&&!video)return;
    if(video){element.src=src;element.load();element.volume=volume;element.muted=muted;return;}
    paused=true;ended=false;error=null;position=0;duration=track?.duration||NaN;
    emit('durationchange');emit('pause');
  };
  media.cacheTrack=async t=>{
    if(t.demo||t.kind==='video')return;
    if(['mediastore','document-tree','document'].includes(t.nativeSource?.provider)){
      if(!bridge.hasTrack(t.id))throw Error('O arquivo original está sem acesso. Reconecte o cartão ou localize a música novamente.');
      return;
    }
    if(bridge.hasTrack(t.id))return; // A pre-Alpha-9 private copy may still exist.
    throw Error('Localize o arquivo original para vincular esta faixa. Nenhuma cópia nova será criada.');
  };
  media.relinkTrack=next=>{
    if(track?.id!==next.id)return;
    if(video&&src.startsWith('blob:'))retiredUrls.add(src);
    track=next;src=next.url;queue=queue.map(item=>item.id===next.id?entry(next):item);
    if(!video&&!restoring)command({action:'metadata',track:entry(next)});
  };
  media.removeCachedTrack=id=>bridge.removeTrack(id);
  media.commitLinkedTrack=id=>bridge.commitLinkedTrack?.(id);
  media.updateMetadata=next=>{
    if(track?.id!==next.id)return;
    track=next;queue=queue.map(item=>item.id===next.id?entry(next):item);
    if(!video&&!restoring)command({action:'metadata',track:entry(next)});
  };
  media.setQueue=(tracks,mode,extra={})=>{
    queue=tracks.map(entry);repeat=mode;
    if(typeof extra.shuffle==='boolean')modes={shuffle:extra.shuffle,order:Array.isArray(extra.order)?extra.order.filter(id=>typeof id==='string'):[],temporary:extra.temporary===true};
    if(!restoring&&!syncing)command({action:'queue',queue,repeat,...modes});
  };
  media.setFavorite=(id,favorite)=>{queue=queue.map(item=>item.id===id?{...item,favorite:!!favorite}:item);if(!restoring&&!video)command({action:'favorite',id,favorite:!!favorite});};
  // Temporizador: minutos ou "track" (fim da música); null desliga. O serviço nativo conta e pausa.
  media.setSleep=value=>{
    const data=value?.mode==='track'?{mode:'track'}:value?.mode==='time'?{mode:'time',minutes:Math.round(value.minutes)}:{mode:'off'};
    command({action:'sleep',...data});
    sleep=data.mode==='off'?null:data.mode==='track'?{mode:'track'}:{mode:'time',remaining:data.minutes*60};
    sleepAt=performance.now();emit('sleepchange');
  };
  media.sleepState=()=>sleep?.mode==='time'?{mode:'time',remaining:Math.max(0,sleep.remaining-(performance.now()-sleepAt)/1000)}:sleep;
  function consumeModes(){
    if(!bridge.consumeNativeModes)return;
    let changes={};try{changes=JSON.parse(bridge.consumeNativeModes())||{};}catch{}
    if(typeof changes.shuffle==='boolean')modes={shuffle:changes.shuffle,order:Array.isArray(changes.order)?changes.order:[]};
    if(Object.keys(changes).length)media.onNativeModes?.(changes);
  }
  media.play=async()=>{
    restoring=false;
    if(video)return element.play();
    const selected=track,version=serial;
    if(!selected)throw Error('Escolha uma faixa');
    await media.cacheTrack(selected);
    if(version!==serial||track?.id!==selected.id)throw new DOMException('Faixa alterada','AbortError');
    pendingId=selected.id;paused=false;ended=false;error=null;
    const trace=explorerTrace?.id===selected.id?explorerTrace:null;explorerTrace=null;
    command({action:'play',track:entry(selected),queue,repeat,...modes,volume,muted,position:Math.round(position*1000),...(trace?{explorerTrace:trace.token,webTapToCommandMs:performance.now()-trace.startedAt}:{})});emit('play');
  };
  media.pause=()=>{serial++;if(video)element.pause();else{command({action:'pause'});paused=true;emit('pause');}};
  function receive(state,{restore=false}={}){
    if(!state?.id || (video&&!restore))return;
    if(pendingId&&state.id!==pendingId&&!restore)return;
    media.onNativeTransportState?.(state);
    const changed=track?.id!==state.id;
    if(changed||restore){
      syncing=true;
      try{if(media.onNativeTrack?.(state.id,state,restore)===false)return;}finally{syncing=false;}
    }
    if(video){if(!document.hidden)element.play().catch(()=>{});return;}
    pendingId=null;
    const wasPaused=paused,oldDuration=duration,oldVolume=volume,oldMuted=muted;
    position=Number(state.position)||0;duration=Number(state.duration)||track?.duration||NaN;
    paused=!state.playing&&!state.buffering;ended=paused&&duration>0&&position>=duration-.1;
    if(Number.isFinite(state.volume))volume=state.volume;
    if('boost' in state||'fade' in state){const next=cleanExtras({boost:state.boost??extras.boost,fade:state.fade??extras.fade,fadeMs:state.fadeMs??extras.fadeMs});if(JSON.stringify(next)!==JSON.stringify(extras)){extras=next;emit('audioextraschange');}}
    if(Number.isFinite(state.speed)&&state.speed!==speed){speed=state.speed;element.defaultPlaybackRate=speed;element.playbackRate=speed;emit('ratechange');}
    if(typeof state.pitchMode==='string'&&cleanSpeedMode(state.pitchMode)!==speedMode){speedMode=cleanSpeedMode(state.pitchMode);emit('ratechange');}if(typeof state.muted==='boolean')muted=state.muted;
    error=state.error?{code:4,message:state.error}:null;
    if(oldDuration!==duration||changed||restore){emit('loadedmetadata');emit('durationchange');}
    if(wasPaused!==paused||changed||restore)emit(paused?'pause':'play');
    if(oldVolume!==volume||oldMuted!==muted)emit('volumechange');
    if('sleep' in state){
      const next=state.sleep&&['time','track'].includes(state.sleep.mode)?{mode:state.sleep.mode,remaining:Number(state.sleep.remaining)||0}:null;
      const changedSleep=JSON.stringify(next&&{mode:next.mode})!==JSON.stringify(sleep&&{mode:sleep.mode});
      sleep=next;sleepAt=performance.now();if(changedSleep)emit('sleepchange');
    }
    emit('timeupdate');if(error)emit('error');
    if(state.modesChanged)consumeModes();
  }
  globalThis.__ondaNativeState=receive;
  media.restoreNativeSession=()=>{
    if(!restoring)return;restoring=false;
    try{const state=JSON.parse(bridge.snapshot());if(state.id)receive(state,{restore:true});else command({action:'queue',queue,repeat,...modes});}catch{}
    // Configurações 2.0 › Comportamento › "Tocar ao abrir": toca a música retomada assim que o app abre.
    try{const restored=JSON.parse(bridge.snapshot());const v2=JSON.parse(bridge.settingsV2?.()||'{}');if(v2.autoplay&&restored.id&&!restored.playing)setTimeout(()=>command({action:'play'}),400);}catch{}
    // Mudanças feitas pela notificação com o app fechado; temporizador pedido antes do primeiro play.
    consumeModes();
    if(!sleep&&bridge.pendingSleep){try{const pending=JSON.parse(bridge.pendingSleep());if(pending?.mode){sleep=pending;sleepAt=performance.now();emit('sleepchange');}}catch{}}
  };
  return media;
}

