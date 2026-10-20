// Uma única tela de player, três apresentações (0.14):
// - Capa (padrão) ou Vinil: escolha permanente em Configurações > Aparência > Capa no player.
// - Letras: botão nos controles do player (junto de Volume e Equalizador); liga e desliga a qualquer momento.
// Nada aqui toca no áudio: trocar de apresentação não envia play, pause nem seek.
import {setupLyrics} from './android-lyrics.js';
import {setupVinyl,trackArtwork} from './android-vinyl.js';

export const COVER_STYLES=['cover','vinyl'];
export const cleanCoverStyle=value=>value==='vinyl'?'vinyl':'cover';
/** Settings antigos da 0.13 guardavam playerMode ('classic' | 'lyrics' | 'vinyl'). */
export function migratePlayerSettings(saved={}){
  const legacy=saved?.playerMode;
  return {coverStyle:cleanCoverStyle(saved?.coverStyle??(legacy==='vinyl'?'vinyl':'cover')),lyricsOpen:typeof saved?.lyricsOpen==='boolean'?saved.lyricsOpen:legacy==='lyrics'};
}
export const presentation=({coverStyle,lyricsOpen})=>lyricsOpen?'lyrics':coverStyle==='vinyl'?'vinyl':'classic';

/** Cor média da capa, pesada pela saturação, para tingir o fundo do player. */
export function averageColor(pixels){
  let r=0,g=0,b=0,weight=0;
  for(let i=0;i<pixels.length;i+=4){
    const max=Math.max(pixels[i],pixels[i+1],pixels[i+2]),min=Math.min(pixels[i],pixels[i+1],pixels[i+2]);
    const w=(pixels[i+3]/255)*(1+(max-min)/96);r+=pixels[i]*w;g+=pixels[i+1]*w;b+=pixels[i+2]*w;weight+=w;
  }
  return weight?[Math.round(r/weight),Math.round(g/weight),Math.round(b/weight)]:null;
}

export function setupPlayerModes({panel,media,getTrack,initial,onChange,seek,motionEnabled,notify,layout}){
  const toggles=[...document.querySelectorAll('[data-lyrics-toggle]')],viewport=document.getElementById('lyrics-viewport');
  const lyrics=setupLyrics({panel,viewport,media,getTrack,seek,motionEnabled,notify});
  const vinyl=setupVinyl({disc:document.getElementById('vinyl-disc'),media,motionEnabled});
  let state=migratePlayerSettings(initial),paletteKey='',paletteGeneration=0;
  const palettes=new Map();

  // A cor da capa é calculada uma vez por faixa (32×32) e vale para todas as apresentações.
  function palette(){
    const track=getTrack(),art=trackArtwork(track),key=`${track?.id}|${track?.lastModified||0}|${art}`;if(paletteKey===key)return;paletteKey=key;
    const serial=++paletteGeneration,apply=rgb=>{if(rgb)panel.style.setProperty('--art-rgb',rgb.join(' '));else panel.style.removeProperty('--art-rgb');panel.dataset.hasArt=String(!!rgb);};
    if(palettes.has(key)){apply(palettes.get(key));return;}
    if(!art){apply(null);return;}
    const image=new Image();
    image.onload=()=>{
      if(serial!==paletteGeneration)return;
      try{
        const canvas=document.createElement('canvas');canvas.width=canvas.height=32;
        const ctx=canvas.getContext('2d',{willReadFrequently:true});ctx.drawImage(image,0,0,32,32);
        const rgb=averageColor(ctx.getImageData(0,0,32,32).data);
        palettes.set(key,rgb);if(palettes.size>24)palettes.delete(palettes.keys().next().value);apply(rgb);
      }catch{apply(null);}
    };
    image.onerror=()=>{if(serial===paletteGeneration)apply(null);};
    image.src=art;
  }
  function refresh(){
    const visible=panel.classList.contains('is-expanded')&&panel.dataset.page!=='queue'&&!document.hidden,mode=presentation(state);
    lyrics.refresh(visible&&mode==='lyrics');vinyl.refresh(visible&&mode==='vinyl');
    if(visible)palette();
  }
  function apply({persist=true}={}){
    const mode=presentation(state);panel.dataset.playerMode=mode;
    for(const button of toggles){button.setAttribute('aria-pressed',String(state.lyricsOpen));button.setAttribute('aria-label',state.lyricsOpen?'Fechar letras':'Mostrar letras');}
    viewport.hidden=mode!=='lyrics';document.getElementById('vinyl-scene').hidden=mode!=='vinyl';
    if(persist)onChange({...state});layout?.refresh();refresh();
  }
  for(const button of toggles)button.addEventListener('click',()=>{state={...state,lyricsOpen:!state.lyricsOpen};apply();});
  document.addEventListener('visibilitychange',refresh);
  apply({persist:false});
  return {
    refresh,
    trackChanged(){vinyl.setTrack(getTrack());lyrics.trackChanged();if(panel.classList.contains('is-expanded'))palette();},
    setCoverStyle(value){state={...state,coverStyle:cleanCoverStyle(value)};apply();},
    get state(){return {...state};},
    get mode(){return presentation(state);},
    lyricsSnapshot:lyrics.snapshot
  };
}
