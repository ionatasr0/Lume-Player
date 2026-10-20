// Apresentação da capa no player (0.14.1): Capa do álbum ou Vinil, escolhida em
// Configurações > Aparência > Capa no player. Também calcula a cor da capa para o fundo dinâmico.
// Nada aqui toca no áudio: trocar a apresentação não envia play, pause nem seek.
// (Onda Letras foi removido na 0.14.1.)
import {setupVinyl,trackArtwork} from './android-vinyl.js';

export const COVER_STYLES=['cover','vinyl'];
export const cleanCoverStyle=value=>value==='vinyl'?'vinyl':'cover';
/** A 0.13 guardava playerMode ('classic' | 'lyrics' | 'vinyl'); a 0.14 guardava coverStyle e lyricsOpen. */
export function migratePlayerSettings(saved={}){
  return {coverStyle:cleanCoverStyle(saved?.coverStyle??(saved?.playerMode==='vinyl'?'vinyl':'cover'))};
}
export const presentation=({coverStyle})=>coverStyle==='vinyl'?'vinyl':'classic';

/** Cor média da capa, pesada pela saturação, e uma versão mais escura para o fim do degradê. */
export function averageColor(pixels){
  let r=0,g=0,b=0,weight=0;
  for(let i=0;i<pixels.length;i+=4){
    const max=Math.max(pixels[i],pixels[i+1],pixels[i+2]),min=Math.min(pixels[i],pixels[i+1],pixels[i+2]);
    const w=(pixels[i+3]/255)*(1+(max-min)/96);r+=pixels[i]*w;g+=pixels[i+1]*w;b+=pixels[i+2]*w;weight+=w;
  }
  return weight?[Math.round(r/weight),Math.round(g/weight),Math.round(b/weight)]:null;
}
/** Evita neon: limita saturação e brilho da cor usada no fundo. */
export function calmColor(rgb){
  if(!rgb)return null;
  const [r,g,b]=rgb.map(v=>v/255),max=Math.max(r,g,b),min=Math.min(r,g,b),l=(max+min)/2;
  let h=0,s=0;
  if(max!==min){const d=max-min;s=l>.5?d/(2-max-min):d/(max+min);h=max===r?(g-b)/d+(g<b?6:0):max===g?(b-r)/d+2:(r-g)/d+4;h/=6;}
  s=Math.min(s,.62);const L=Math.min(Math.max(l,.22),.58);
  const q=L<.5?L*(1+s):L+s-L*s,p=2*L-q,hue=t=>{t=(t+1)%1;return t<1/6?p+(q-p)*6*t:t<1/2?q:t<2/3?p+(q-p)*(2/3-t)*6:p;};
  return s===0?[L,L,L].map(v=>Math.round(v*255)):[hue(h+1/3),hue(h),hue(h-1/3)].map(v=>Math.round(v*255));
}

export function setupPlayerModes({panel,media,getTrack,initial,onChange,motionEnabled,layout}){
  const vinyl=setupVinyl({disc:document.getElementById('vinyl-disc'),media,motionEnabled});
  let state=migratePlayerSettings(initial),paletteKey='',paletteGeneration=0;
  const palettes=new Map();

  // A cor da capa é calculada uma vez por faixa (32×32), nunca durante a reprodução.
  function palette(){
    const track=getTrack(),art=trackArtwork(track),key=`${track?.id}|${track?.lastModified||0}|${art}`;if(paletteKey===key)return;paletteKey=key;
    const serial=++paletteGeneration,apply=rgb=>{
      // Três números separados: o CSS transita a cor suavemente ao trocar de faixa.
      ['r','g','b'].forEach((c,i)=>{if(rgb)panel.style.setProperty('--art-'+c,String(rgb[i]));});
      panel.dataset.hasArt=String(!!rgb);
    };
    if(palettes.has(key)){apply(palettes.get(key));return;}
    if(!art){apply(null);return;}
    const image=new Image();
    image.onload=()=>{
      if(serial!==paletteGeneration)return;
      try{
        const canvas=document.createElement('canvas');canvas.width=canvas.height=32;
        const ctx=canvas.getContext('2d',{willReadFrequently:true});ctx.drawImage(image,0,0,32,32);
        const rgb=calmColor(averageColor(ctx.getImageData(0,0,32,32).data));
        palettes.set(key,rgb);if(palettes.size>24)palettes.delete(palettes.keys().next().value);apply(rgb);
      }catch{apply(null);}
    };
    image.onerror=()=>{if(serial===paletteGeneration)apply(null);};
    image.src=art;
  }
  function refresh(){
    const visible=panel.classList.contains('is-expanded')&&panel.dataset.page!=='queue'&&!document.hidden;
    vinyl.refresh(visible&&state.coverStyle==='vinyl');
    if(visible)palette();
  }
  function apply({persist=true}={}){
    panel.dataset.playerMode=presentation(state);
    document.getElementById('vinyl-scene').hidden=state.coverStyle!=='vinyl';
    if(persist)onChange({...state});layout?.refresh();refresh();
  }
  document.addEventListener('visibilitychange',refresh);
  apply({persist:false});
  return {
    refresh,
    trackChanged(){vinyl.setTrack(getTrack());if(panel.classList.contains('is-expanded'))palette();},
    setCoverStyle(value){state={...state,coverStyle:cleanCoverStyle(value)};apply();},
    get state(){return {...state};},
    get mode(){return presentation(state);}
  };
}
