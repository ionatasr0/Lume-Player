import {averageColor} from './android-ambient.js';
import {formatTime,formatTechnical} from './core.js';
import {folderOf} from './android-folders.js';
import {showMenuDetails,closeOnBackdrop} from './android-folder-menu.js';
// Onda 0.14.2.4 — tocar e segurar numa faixa abre as opções dela (playlist, fila, editar…).
// Vale para a biblioteca, a fila, as tocadas recentemente e o histórico. No computador, o botão direito faz o mesmo.

export const HOLD_MS=500,HOLD_SLOP=10;
export const TRACK_SELECTOR='[data-track],[data-queue-item],[data-recent-track],[data-history-track]';
/** Não começa a segurar em alças de arrastar, controles deslizantes nem campos de texto. */
const IGNORE='[data-queue-drag],input,textarea,select,[contenteditable=true]';

export function trackIdOf(element){
  const d=element?.dataset||{};
  return d.track||d.queueItem||d.recentTrack||d.historyTrack||null;
}

export function bindLongPress(root,{selector=TRACK_SELECTOR,onHold,enabled=()=>true,delay=HOLD_MS,slop=HOLD_SLOP,idOf=trackIdOf}={}){
  if(!root||typeof onHold!=='function')return null;
  let press=null,suppressUntil=0,held=null;
  const cancel=()=>{if(press){clearTimeout(press.timer);press.target.classList.remove('is-pressing');press=null;}};
  function fire(target){
    const id=idOf(target);if(!id)return;
    suppressUntil=performance.now()+700;held=target;
    target.classList.remove('is-pressing');target.classList.add('is-held');setTimeout(()=>target.classList.remove('is-held'),420);
    try{navigator.vibrate?.(12);}catch{}
    onHold(id,target);
  }
  root.addEventListener('pointerdown',event=>{
    cancel();
    if(event.button>0||event.isPrimary===false||!enabled())return;
    if(event.target.closest?.(IGNORE))return;
    const target=event.target.closest?.(selector);if(!target||!root.contains(target)||!idOf(target))return;
    press={target,x:event.clientX,y:event.clientY,pointer:event.pointerId,timer:setTimeout(()=>{const t=press?.target;press=null;if(t)fire(t);},delay)};
    target.classList.add('is-pressing');
  });
  root.addEventListener('pointermove',event=>{
    if(press&&event.pointerId===press.pointer&&Math.hypot(event.clientX-press.x,event.clientY-press.y)>slop)cancel();
  },{passive:true});
  for(const type of ['pointerup','pointercancel','scroll'])root.addEventListener(type,cancel,{passive:true,capture:type==='scroll'});
  // O toque que terminou o "segurar" não deve também tocar a música.
  root.addEventListener('click',event=>{
    if(performance.now()<suppressUntil&&held?.contains(event.target)){suppressUntil=0;held=null;event.preventDefault();event.stopPropagation();}
  },true);
  // Android dispara contextmenu ao segurar; o computador, no botão direito. Um só menu em qualquer caso.
  root.addEventListener('contextmenu',event=>{
    const target=event.target.closest?.(selector);
    if(!target||!root.contains(target)||!idOf(target)||event.target.closest?.(IGNORE)||!enabled())return;
    event.preventDefault();
    if(press?.target===target){cancel();fire(target);}
    else if(!(performance.now()<suppressUntil&&held===target))fire(target);
  });
  return {cancel};
}


// V2 presentation. Existing queue / playlist / removal handlers retain their original IDs.
export function setupTrackMenuV2({doc=globalThis.document,getTrack,isFavorite,toggleFavorite,onAlbum,onArtist,onFolder,onDelete,canDelete,notify=()=>{}}){
 const d=doc.getElementById('track-menu'),$=id=>doc.getElementById(id);
 const artwork=$('track-menu-art');artwork.addEventListener('load',()=>{try{const canvas=doc.createElement('canvas');canvas.width=canvas.height=12;const ctx=canvas.getContext('2d',{willReadFrequently:true});ctx.drawImage(artwork,0,0,12,12);const rgb=averageColor(ctx.getImageData(0,0,12,12).data);if(rgb)d.style.setProperty('--menu-art-rgb',rgb.join(' '));}catch{d.style.removeProperty('--menu-art-rgb');}});
 const refresh=()=>{
  const t=getTrack(d.dataset.trackId);if(!t)return;
  const src=t.artwork||'assets/local-orbita.svg';if(artwork.getAttribute('src')!==src){d.style.removeProperty('--menu-art-rgb');artwork.src=src;}
  $('track-menu-album').textContent=[t.album,t.duration?formatTime(t.duration):''].filter(Boolean).join(' · ');
  $('track-menu-format').textContent=[t.format,formatTechnical(t)].filter(Boolean).join(' · ');$('track-menu-lossless').hidden=!/^(FLAC|ALAC|WAV|AIFF|APE)$/i.test(t.format||'');
  const fav=isFavorite(t.id);$('track-menu-favorite').setAttribute('aria-pressed',String(fav));$('track-menu-favorite').classList.toggle('is-favorite',fav);$('track-menu-favorite').querySelector('span').textContent=fav?'Favoritada':'Favoritar';
  $('track-delete-device').disabled=!canDelete(t);$('track-delete-device').hidden=!!t.demo;
  $('track-menu-folder-name').textContent=folderOf(t)?.name||'';
  $('track-menu-album-open').disabled=!t.album;$('track-menu-artist-open').disabled=!t.artist;
 };
 new MutationObserver(refresh).observe(d,{attributes:true,attributeFilter:['open','data-track-id']});
 const run=(id,fn,close=true)=>$(id).addEventListener('click',()=>{const t=getTrack(d.dataset.trackId);if(!t)return;if(close)d.close();fn(t);});
 run('track-menu-favorite',t=>{toggleFavorite(t.id);refresh();},false);
 run('track-menu-album-open',onAlbum);run('track-menu-artist-open',onArtist);run('track-menu-folder-open',onFolder);
 run('track-menu-info',t=>showMenuDetails('Detalhes do arquivo',[['Nome',t.fileName||t.title],['Artista',t.artist],['Álbum',t.album],['Formato',[t.format,formatTechnical(t)].filter(Boolean).join(' · ')],['Duração',formatTime(t.duration)],['Tamanho',Number(t.fileSize)>0?(t.fileSize/1048576).toLocaleString('pt-BR',{maximumFractionDigits:2})+' MB':''],['Pasta',folderOf(t)?.path||t.path]],doc));
 $('track-playlist-toggle').addEventListener('click',()=>{const pane=$('track-playlist-picker');pane.hidden=!pane.hidden;$('track-playlist-toggle').setAttribute('aria-expanded',String(!pane.hidden));if(!pane.hidden)pane.querySelector('button')?.focus();});
 const confirm=$('delete-device-dialog');closeOnBackdrop(d);closeOnBackdrop(confirm);
 let deleting=null;
 run('track-delete-device',t=>{deleting=t;const name=t.fileName||t.title;$('delete-device-description').textContent=`A música “${name}” será excluída do armazenamento do dispositivo, e não apenas da biblioteca.`;$('delete-device-confirm').disabled=false;confirm.showModal();$('delete-device-cancel').focus();},false);
 confirm.addEventListener('close',()=>{deleting=null;d.classList.remove('v2-under-confirm');});
 $('track-delete-device').addEventListener('click',()=>{if(confirm.open)d.classList.add('v2-under-confirm');});
 $('delete-device-cancel').addEventListener('click',()=>confirm.close());
 $('delete-device-confirm').addEventListener('click',async()=>{
  if(!deleting)return;const t=deleting;$('delete-device-confirm').disabled=true;
  try{if(!await onDelete(t))throw Error('Não foi possível iniciar a exclusão. Confira o acesso ao arquivo.');confirm.close();d.close();}
  catch(e){notify(e.message);$('delete-device-confirm').disabled=false;}
 });
 d.addEventListener('close',()=>{$('track-playlist-picker').hidden=true;$('track-playlist-toggle').setAttribute('aria-expanded','false');});
 return {refresh};
}
