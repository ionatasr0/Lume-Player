// Objetivo 3 — gerenciador de arquivos. No APK, "Editar" no menu da faixa abre a tela nativa
// (Compose) "Arquivo da música": informações gravadas dentro do arquivo (FLAC e MP3), renomear e
// excluir (lixeira do Android quando existe). O resultado volta por window.__ondaFileManager.
// Sem a ponte (navegador ou APK antigo), continua o editor da biblioteca de sempre.
import {cleanTrackEdit} from './track-metadata.js';

const FILE_FIELDS=['fileName','fileSize','lastModified','contentHash','path'];

/** A tela nativa vale para músicas da biblioteca com arquivo no aparelho (ou cópia do Onda). */
export function musicFileAvailable(track,bridge=globalThis.OndaAndroid){
  return !!track&&!track.demo&&track.kind!=='video'&&!track.external&&!track.preview&&typeof bridge?.openMusicFile==='function';
}

/** O que a tela nativa precisa saber da faixa (o arquivo em si ela lê do aparelho). */
export function filePayload(track){
  return JSON.stringify({id:track.id,title:track.title||'',artist:track.artist||'',album:track.album||'',albumArtist:track.albumArtist||'',
    trackNumber:track.trackNumber?String(track.trackNumber):'',fileName:track.fileName||'',format:track.format||'',demo:!!track.demo,video:track.kind==='video'});
}

/** Faixa atualizada a partir do resultado da tela nativa; null se nada mudou ou se a música foi excluída. */
export function applyFileResult(track,result,now=Date.now()){
  if(!track||!result||result.id!==track.id||result.deleted)return null;
  let next=null;
  if(result.track&&typeof result.track==='object'){
    const t=result.track,edit=cleanTrackEdit({title:t.title,artist:t.artist,album:t.album,albumArtist:t.albumArtist},track);
    if(edit){
      next={...track,...edit,metadataEditedAt:now,tagVersion:2};
      const number=Number.parseInt(String(t.trackNumber||''),10);
      if(number>0&&number<10000)next.trackNumber=number;
      for(const key of ['year','genre'])if(typeof t[key]==='string'&&t[key].trim())next[key]=t[key].trim().slice(0,80);else delete next[key];
    }
  }
  if(result.file&&typeof result.file==='object'){
    next=next||{...track};const f=result.file;
    for(const key of FILE_FIELDS)if(f[key]!==undefined&&f[key]!==null)next[key]=f[key];
    if(f.nativeSource&&typeof f.nativeSource==='object'&&track.nativeSource)next.nativeSource={...track.nativeSource,...f.nativeSource};
  }
  return next;
}

export function setupMusicFile({getTracks,bridge=globalThis.OndaAndroid,doc=globalThis.document}={}){
  const menu=doc?.getElementById('track-menu'),button=doc?.getElementById('track-edit');
  const label=button?.querySelector('span'),original=label?.innerHTML||'';
  function menuTrack(){return getTracks?.().find(t=>t.id===menu?.dataset.trackId);}
  function render(){
    if(!label)return;
    label.innerHTML=musicFileAvailable(menuTrack(),bridge)?'Editar arquivo<small>Informações, nome do arquivo ou excluir do aparelho</small>':original;
  }
  if(menu&&label&&typeof MutationObserver==='function')new MutationObserver(render).observe(menu,{attributes:true,attributeFilter:['open','data-track-id']});
  /** true = a tela nativa vai abrir. */
  function open(track){
    if(!musicFileAvailable(track,bridge))return false;
    const theme=doc.documentElement.dataset.theme;
    try{return !!bridge.openMusicFile(filePayload(track),['dark','classic','light'].includes(theme)?theme:'dark');}catch{return false;}
  }
  return {open,render};
}
