export const clampVolume=value=>Math.max(0,Math.min(1,Number.isFinite(Number(value)) ? Number(value) : 0));
export const stepVolume=(value,delta)=>clampVolume(Math.round((clampVolume(value)+Number(delta || 0))*100)/100);

export function createAudioEngine(media,{volume=.75,muted=false,contextFactory}={}) {
  let level=clampVolume(volume);
  let lastNonzero=level>0 ? level : .75;
  let context=null,source=null,gain=null,analyser=null,starting=null;
  // Some mobile browsers ignore HTMLMediaElement.volume. Detect that before playback.
  let nativeVolume=true;
  try {media.volume=.5;nativeVolume=Math.abs(media.volume-.5)<.01;media.volume=nativeVolume ? level : 1;} catch {nativeVolume=false;}
  media.muted=muted;
  const state=()=>{
    const volume=nativeVolume ? clampVolume(media.volume) : level;
    return {volume,muted:media.muted,effectiveVolume:media.muted ? 0 : volume,nativeVolume,analysing:!!analyser};
  };
  function applyGain(immediate=false) {
    if(!gain || !context) return;
    const target=nativeVolume ? 1 : media.muted ? 0 : level;
    gain.gain.cancelScheduledValues(context.currentTime);
    if(immediate) gain.gain.setValueAtTime(target,context.currentTime);
    else gain.gain.setTargetAtTime(target,context.currentTime,.015);
  }
  function setVolume(value,{unmute=true}={}) {
    level=clampVolume(value);
    if(level>0) lastNonzero=level;
    if(nativeVolume) media.volume=level;
    if(unmute) media.muted=false;
    applyGain();
    return state();
  }
  function toggleMute() {
    const current=state();
    if(current.effectiveVolume===0) {
      if(current.volume===0) setVolume(lastNonzero);
      media.muted=false;
    } else media.muted=true;
    applyGain();
    return state();
  }
  function activate() {
    if(media.nativeBacked) return Promise.resolve(false);
    if(starting) return starting;
    starting=(async()=>{
      try {
        if(!context) {
          const Constructor=globalThis.AudioContext || globalThis.webkitAudioContext;
          if(!contextFactory && !Constructor) return false;
          context=contextFactory ? contextFactory() : new Constructor({latencyHint:'playback'});
        }
        if(context.state!=='running') await context.resume();
        // Leave native playback untouched when the context could not be unlocked.
        if(context.state!=='running') return false;
        if(!source) {
          const nextGain=context.createGain();
          const nextAnalyser=context.createAnalyser();
          nextAnalyser.fftSize=1024;
          nextAnalyser.smoothingTimeConstant=.8;
          nextGain.connect(nextAnalyser);nextAnalyser.connect(context.destination);
          source=context.createMediaElementSource(media.element || media);
          try {source.connect(nextGain);} catch(error) {source.connect(context.destination);throw error;}
          gain=nextGain;analyser=nextAnalyser;
          applyGain(true);
        }
        return true;
      } catch {return false;}
    })().finally(()=>{starting=null;});
    return starting;
  }
  media.addEventListener('volumechange',()=>{
    if(nativeVolume) {level=clampVolume(media.volume);if(level>0)lastNonzero=level;}
    applyGain();
  });
  return {
    state,activate,setVolume,toggleMute,
    changeVolume:delta=>setVolume(stepVolume(state().effectiveVolume,delta)),
    readWaveform:buffer=>{if(!analyser || context?.state!=='running' || state().effectiveVolume===0)return false;analyser.getByteTimeDomainData(buffer);return true;}
  };
}

// A soft travelling ribbon follows the measured audio envelope, including silence.
export function buildWavePath(samples,{width=360,height=28,points=54,phase=0}={}) {
  const middle=height/2;
  if(!samples?.length) return `M0 ${middle}H${width}`;
  const coords=[];
  for(let i=0;i<=points;i++) {
    const start=Math.floor(i/(points+1)*samples.length);
    const end=Math.max(start+1,Math.floor((i+1)/(points+1)*samples.length));
    let squared=0;
    for(let j=start;j<Math.min(end,samples.length);j++) squared+=((samples[j]-128)/128)**2;
    const rms=Math.sqrt(squared/Math.max(1,Math.min(end,samples.length)-start));
    const edge=Math.sin(i/points*Math.PI);
    const amplitude=Math.min(1,rms*3)*height*.43*edge;
    coords.push([i/points*width,middle+Math.sin(i*.55+phase)*amplitude]);
  }
  let path=`M${coords[0][0].toFixed(1)} ${coords[0][1].toFixed(1)}`;
  for(let i=1;i<coords.length;i++) {
    const previous=coords[i-1],point=coords[i];
    path+=`Q${previous[0].toFixed(1)} ${previous[1].toFixed(1)} ${((previous[0]+point[0])/2).toFixed(1)} ${((previous[1]+point[1])/2).toFixed(1)}`;
  }
  path+=`L${width} ${middle}`;
  return path;
}

export function setupWaveform({media,engine,paths,isExpanded,motionEnabled=()=>true}) {
  const samples=new Uint8Array(1024);
  const motion=matchMedia('(prefers-reduced-motion: reduce)');
  let frame=0,last=0;
  const line='M0 14H360';
  const flat=()=>paths.forEach(path=>path.setAttribute('d',line));
  function stop() {cancelAnimationFrame(frame);frame=0;flat();}
  function draw(time) {
    if(media.paused || media.ended || document.hidden || motion.matches || !motionEnabled()) {stop();return;}
    if(time-last>=40) {
      last=time;
      const measured=engine.readWaveform(samples);
      const path=measured ? buildWavePath(samples,{phase:time*.003}) : line;
      for(const element of paths) if(!element.closest('.expanded-player') || isExpanded()) element.setAttribute('d',path);
    }
    frame=requestAnimationFrame(draw);
  }
  function start() {if(!frame && !media.paused && !document.hidden && !motion.matches && motionEnabled())frame=requestAnimationFrame(draw);}
  media.addEventListener('play',start);
  media.addEventListener('pause',stop);
  media.addEventListener('ended',stop);
  document.addEventListener('visibilitychange',()=>{if(document.hidden)stop();else start();});
  motion.addEventListener?.('change',()=>{if(motion.matches)stop();else start();});
  flat();
  return {refresh:()=>{if(!motionEnabled())stop();else{flat();start();}}};
}
