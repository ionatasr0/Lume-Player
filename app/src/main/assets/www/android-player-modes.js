// Uma única tela de player, três apresentações (0.14):
// - Capa (padrão) ou Vinil: escolha permanente em Configurações > Aparência > Capa no player.
// - Letras: botão nos controles do player (junto dos controles); liga e desliga a qualquer momento.
// Nada aqui toca no áudio: trocar de apresentação não envia play, pause nem seek.
import {setupLyrics} from './android-lyrics.js';
import {setupVinyl} from './android-vinyl.js';

import {setupAmbient} from './android-ambient.js';
import {setupShare} from './android-share.js';
export {averageColor} from './android-ambient.js';

export const COVER_STYLES=['cover','vinyl'];
export const cleanCoverStyle=value=>value==='vinyl'?'vinyl':'cover';
/** Settings antigos da 0.13 guardavam playerMode ('classic' | 'lyrics' | 'vinyl'). */
export function migratePlayerSettings(saved={}){
  const legacy=saved?.playerMode;
  return {coverStyle:cleanCoverStyle(saved?.coverStyle??(legacy==='vinyl'?'vinyl':'cover')),lyricsOpen:typeof saved?.lyricsOpen==='boolean'?saved.lyricsOpen:legacy==='lyrics'};
}
export const presentation=({coverStyle,lyricsOpen})=>lyricsOpen?'lyrics':coverStyle==='vinyl'?'vinyl':'classic';

export function setupPlayerModes({panel,media,getTrack,initial,onChange,seek,motionEnabled,notify,layout,background}){
  const toggles=[...document.querySelectorAll('[data-lyrics-toggle]')],viewport=document.getElementById('lyrics-viewport');
  const lyrics=setupLyrics({panel,viewport,media,getTrack,seek,motionEnabled,notify});
  const vinyl=setupVinyl({disc:document.getElementById('vinyl-disc'),media,motionEnabled});
  let state=migratePlayerSettings(initial);
  const ambient=setupAmbient({panel,getTrack,initial:background,motionEnabled});
  setupShare({getTrack,snapshot:lyrics.snapshot,notify});
  function refresh(){
    const visible=panel.classList.contains('is-expanded')&&panel.dataset.page!=='queue'&&!document.hidden,mode=presentation(state);
    lyrics.refresh(visible&&mode==='lyrics');vinyl.refresh(visible&&mode==='vinyl');
    if(visible)ambient.refresh();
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
    trackChanged(){vinyl.setTrack(getTrack());lyrics.trackChanged();if(panel.classList.contains('is-expanded'))ambient.refresh();},
    setBackground:ambient.setStyle,
    setCoverStyle(value){state={...state,coverStyle:cleanCoverStyle(value)};apply();},
    get state(){return {...state};},
    get mode(){return presentation(state);},
    lyricsSnapshot:lyrics.snapshot
  };
}
