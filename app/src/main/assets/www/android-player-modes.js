import {setupLyrics} from './android-lyrics.js';
import {setupVinyl,trackArtwork} from './android-vinyl.js';
export const PLAYER_MODES=['classic','lyrics','vinyl'];
export const cleanPlayerMode=value=>PLAYER_MODES.includes(value)?value:'classic';

export function setupPlayerModes({panel,media,getTrack,initial,onChange,seek,motionEnabled,notify,layout}){
  const buttons=[...panel.querySelectorAll('[data-player-mode]')],viewport=document.getElementById('lyrics-viewport');
  const lyrics=setupLyrics({panel,viewport,media,getTrack,seek,motionEnabled,notify});
  const vinyl=setupVinyl({disc:document.getElementById('vinyl-disc'),media,motionEnabled});
  let mode=cleanPlayerMode(initial),paletteKey='',paletteGeneration=0;
  const palettes=new Map();
  function palette(){
    const track=getTrack(),key=track?.id+'|'+(track?.lastModified||0)+'|'+(track?.artwork||'');if(paletteKey===key)return;paletteKey=key;
    const serial=++paletteGeneration;
    panel.style.removeProperty('--lyrics-color');
    if(palettes.has(key)){panel.style.setProperty('--lyrics-color',palettes.get(key));return;}
    if(!trackArtwork(track))return;
    const image=new Image();image.onload=()=>{
      if(serial!==paletteGeneration)return;
      try{
        const canvas=document.createElement('canvas');canvas.width=canvas.height=32;
        const ctx=canvas.getContext('2d',{willReadFrequently:true});ctx.drawImage(image,0,0,32,32);const pixels=ctx.getImageData(0,0,32,32).data;
        let r=0,g=0,b=0,weight=0;
        for(let i=0;i<pixels.length;i+=4){const w=(pixels[i+3]/255)*(1+(Math.max(pixels[i],pixels[i+1],pixels[i+2])-Math.min(pixels[i],pixels[i+1],pixels[i+2]))/128);r+=pixels[i]*w;g+=pixels[i+1]*w;b+=pixels[i+2]*w;weight+=w;}
        const color=weight?`rgb(${Math.round(r/weight)},${Math.round(g/weight)},${Math.round(b/weight)})`:'var(--bg)';
        palettes.set(key,color);if(palettes.size>20)palettes.delete(palettes.keys().next().value);panel.style.setProperty('--lyrics-color',color);
      }catch{/* A cross-origin cover may taint canvas in browser builds: neutral fallback. */}
    };image.src=track.artwork;
  }
  function refresh(){
    const visible=panel.classList.contains('is-expanded')&&panel.dataset.page!=='queue'&&!document.hidden;
    lyrics.refresh(visible&&mode==='lyrics');vinyl.refresh(visible&&mode==='vinyl');
    if(visible&&mode==='lyrics')palette();
  }
  function select(value,{persist=true}={}){
    mode=cleanPlayerMode(value);panel.dataset.playerMode=mode;
    for(const button of buttons)button.setAttribute('aria-pressed',String(button.dataset.playerMode===mode));
    viewport.hidden=mode!=='lyrics';document.getElementById('vinyl-scene').hidden=mode!=='vinyl';
    if(persist)onChange(mode);layout?.refresh();refresh();
  }
  for(const button of buttons)button.addEventListener('click',()=>select(button.dataset.playerMode));
  document.addEventListener('visibilitychange',refresh);
  select(mode,{persist:false});
  return {refresh,trackChanged(){vinyl.setTrack(getTrack());lyrics.trackChanged();if(mode==='lyrics')palette();},get mode(){return mode;},lyricsSnapshot:lyrics.snapshot};
}
