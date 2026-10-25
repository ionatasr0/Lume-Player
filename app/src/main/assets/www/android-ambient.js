// Album ambience is rasterized once per artwork revision. No playback timer or live blur.
import {trackArtwork} from './android-vinyl.js';
export const cleanBackground=value=>value===false?'off':['reduced','off'].includes(value)?value:'dynamic';
export function averageColor(pixels){
  let r=0,g=0,b=0,weight=0;
  for(let i=0;i<pixels.length;i+=4){
    const max=Math.max(pixels[i],pixels[i+1],pixels[i+2]),min=Math.min(pixels[i],pixels[i+1],pixels[i+2]);
    const w=(pixels[i+3]/255)*(1+(max-min)/96);r+=pixels[i]*w;g+=pixels[i+1]*w;b+=pixels[i+2]*w;weight+=w;
  }
  return weight?[Math.round(r/weight),Math.round(g/weight),Math.round(b/weight)]:null;
}
export function setupAmbient({panel,getTrack,initial,motionEnabled}){
  const host=document.createElement('div');host.className='player-ambient';host.setAttribute('aria-hidden','true');
  const layers=[0,1].map(()=>{const layer=document.createElement('div');layer.className='ambient-layer';host.append(layer);return layer;});
  panel.prepend(host);
  const native=globalThis.OndaAndroid;
  let style=cleanBackground(initial),key='',serial=0,current=0;
  const cache=new Map();let nativePending=null;
  globalThis.__ondaAmbientResult=result=>{if(result.requestId!==nativePending?.request)return;const {generation,next}=nativePending;nativePending=null;if(generation!==serial)return;const value=result.missing?null:{url:result.url,rgb:result.rgb};cache.set(next,value);if(cache.size>12)cache.delete(cache.keys().next().value);apply(value);};
  document.addEventListener('visibilitychange',()=>{if(document.hidden){native?.cancelAmbient?.();serial++;key='';}});
  function apply(value){
    panel.dataset.hasArt=String(!!value);panel.dataset.background=style;
    if(value)panel.style.setProperty('--art-rgb',value.rgb.join(' '));else panel.style.removeProperty('--art-rgb');
    const next=1-current;
    // Primeira capa (fundo ainda vazio): aparece rápido. Troca de capa: crossfade longo (--dur-ambient).
    host.dataset.swap=layers[current].classList.contains('is-visible')?'crossfade':'first';
    layers[next].style.backgroundImage=value?`url("${value.url}")`:'none';
    // The lower-resolution raster already contains the blur and muted saturation.
    // 0.14.2: duração e easing vêm dos tokens de movimento (--dur-ambient em android-motion.css).
    for(const layer of layers)layer.style.transition=motionEnabled()&&native?.ambientMotionAllowed?.()!==false?'':'none';
    layers[next].classList.toggle('is-visible',!!value);layers[current].classList.remove('is-visible');current=next;
  }
  function refresh(){
    panel.dataset.background=style;
    if(style==='off')return;
    const track=getTrack(),art=trackArtwork(track),next=`${track?.id}|${track?.lastModified||0}|${art}`;
    if(key===next)return;key=next;const generation=++serial;
    if(cache.has(next)){apply(cache.get(next));return;}
    if(!art){apply(null);return;}
    const image=new Image();
    image.onload=()=>{
      if(generation!==serial)return;
      try{
        if(native?.prepareAmbient){
          // Only serialize a bounded artwork sample. Palette, blur and color processing are Kotlin.
          const source=document.createElement('canvas');source.width=source.height=256;
          source.getContext('2d').drawImage(image,0,0,256,256);
          const request='ambient-'+generation+'-'+Date.now().toString(36);nativePending={request,generation,next};native.prepareAmbient(request,source.toDataURL('image/jpeg',.88),'INTENSE');return;
        }
        const sample=document.createElement('canvas');sample.width=sample.height=32;
        const ctx=sample.getContext('2d',{willReadFrequently:true});ctx.drawImage(image,0,0,32,32);
        const rgb=averageColor(ctx.getImageData(0,0,32,32).data);
        const raster=document.createElement('canvas');raster.width=raster.height=128;
        const paint=raster.getContext('2d');paint.fillStyle=`rgb(${(rgb||[32,38,30]).join(',')})`;paint.fillRect(0,0,128,128);
        // 1.0 beta: capa viva, como nos players de referência (antes saturate 70% deixava o fundo barrento).
        paint.filter='blur(16px) saturate(150%)';
        const scale=Math.max(176/image.naturalWidth,176/image.naturalHeight),w=image.naturalWidth*scale,h=image.naturalHeight*scale;
        paint.drawImage(image,(128-w)/2,(128-h)/2,w,h);
        const value=rgb?{rgb,url:raster.toDataURL('image/jpeg',.8)}:null;
        cache.set(next,value);if(cache.size>12)cache.delete(cache.keys().next().value);apply(value);
      }catch{apply(null);}
    };
    image.onerror=()=>{if(generation===serial){cache.set(next,null);apply(null);}};image.src=art;
  }
  globalThis.__ondaAmbientResume=()=>{if(panel.classList.contains('is-expanded')){serial++;key='';refresh();}};
  return {refresh,setStyle(value){style=cleanBackground(value);if(style==='off'){serial++;key='';native?.cancelAmbient?.();apply(null);}refresh();}};
}
