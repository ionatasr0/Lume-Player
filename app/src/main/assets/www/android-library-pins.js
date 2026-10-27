// Onda 0.14.15 — "Seus fixados" na Minha Biblioteca: artista, álbum, música e playlist preferidos,
// um de cada, para dar play com um toque. Tudo fica no aparelho (localStorage), sem internet.
import {BASE,memoText} from './text-compare.js';
import {groupAlbums,sortAlbumTracks} from './track-metadata.js';

export const PIN_KEY='onda:library-pins';
export const PIN_TYPES=['artist','album','track','playlist'];
export const PIN_TEXT={
  artist:{label:'Artista',empty:'Fixar artista',hint:'Seu artista preferido',title:'Fixar um artista'},
  album:{label:'Álbum',empty:'Fixar álbum',hint:'Seu álbum preferido',title:'Fixar um álbum'},
  track:{label:'Música',empty:'Fixar música',hint:'Sua música preferida',title:'Fixar uma música'},
  playlist:{label:'Playlist',empty:'Fixar playlist',hint:'Sua playlist preferida',title:'Fixar uma playlist'}
};
const UNKNOWN='Artista desconhecido';
const fold=memoText(value=>String(value||'').normalize('NFD').replace(/[̀-ͯ]/g,'').toLowerCase().trim());

export function cleanPins(value){
  const pins={};
  for(const type of PIN_TYPES){const id=value?.[type];pins[type]=typeof id==='string'?id.slice(0,400):'';}
  return pins;
}
export function loadPins(storage=globalThis.localStorage){
  try{return cleanPins(JSON.parse(storage?.getItem(PIN_KEY)||'{}'));}catch{return cleanPins();}
}
export function savePins(pins,storage=globalThis.localStorage){
  try{storage?.setItem(PIN_KEY,JSON.stringify(cleanPins(pins)));}catch{}
  return cleanPins(pins);
}
export function setPin(pins,type,id){
  if(!PIN_TYPES.includes(type))return cleanPins(pins);
  return cleanPins({...pins,[type]:id||''});
}

/** Artistas da biblioteca (sem vídeos e sem "Artista desconhecido"), com as faixas de cada um. */
export function groupArtists(tracks){
  const groups=new Map();
  for(const track of tracks||[]){
    if(track.kind==='video')continue;
    const name=String(track.artist||'').trim();if(!name||name===UNKNOWN)continue;
    if(!groups.has(name))groups.set(name,{id:name,name,artwork:track.artwork,tracks:[]});
    groups.get(name).tracks.push(track);
  }
  return [...groups.values()].sort((a,b)=>BASE.compare(a.name,b.name));
}

/** O que existe para fixar de cada tipo, já filtrado pela busca. */
export function pinChoices(type,{tracks=[],playlists=[]}={},query=''){
  const q=fold(query),match=text=>!q||fold(text).includes(q);
  const audio=tracks.filter(t=>t.kind!=='video');
  if(type==='artist')return groupArtists(audio).filter(a=>match(a.name)).map(a=>({id:a.id,title:a.name,subtitle:`${a.tracks.length} ${a.tracks.length===1?'música':'músicas'}`,artwork:a.artwork}));
  if(type==='album')return groupAlbums(audio).filter(a=>match(`${a.title} ${a.artist}`)).map(a=>({id:a.id,title:a.title,subtitle:a.artist,artwork:a.artwork}));
  if(type==='track')return audio.filter(t=>match(`${t.title} ${t.artist}`)).map(t=>({id:t.id,title:t.title,subtitle:t.artist||UNKNOWN,artwork:t.artwork}));
  if(type==='playlist')return playlists.filter(p=>match(p.name)).map(p=>({id:p.id,title:p.name,subtitle:`${p.trackIds.length} ${p.trackIds.length===1?'música':'músicas'}`,playlist:p}));
  return [];
}

/** O fixado de um tipo, com a lista que o play vai tocar. null se ele saiu da biblioteca. */
export function resolvePin(type,id,{tracks=[],playlists=[]}={}){
  if(!id)return null;
  const audio=tracks.filter(t=>t.kind!=='video');
  if(type==='artist'){
    const artist=groupArtists(audio).find(a=>a.id===id);if(!artist)return null;
    return {type,id,title:artist.name,subtitle:`${artist.tracks.length} ${artist.tracks.length===1?'música':'músicas'}`,artwork:artist.artwork,ids:artist.tracks.map(t=>t.id)};
  }
  if(type==='album'){
    const album=groupAlbums(audio).find(a=>a.id===id);if(!album)return null;
    return {type,id,title:album.title,subtitle:album.artist,artwork:album.artwork,ids:sortAlbumTracks(album.tracks).map(t=>t.id)};
  }
  if(type==='track'){
    const track=audio.find(t=>t.id===id);if(!track)return null;
    return {type,id,title:track.title,subtitle:track.artist||UNKNOWN,artwork:track.artwork,ids:[track.id]};
  }
  if(type==='playlist'){
    const record=playlists.find(p=>p.id===id);if(!record)return null;
    const have=new Set(tracks.map(t=>t.id));
    return {type,id,title:record.name,subtitle:`${record.trackIds.length} ${record.trackIds.length===1?'música':'músicas'}`,playlist:record,ids:record.trackIds.filter(t=>have.has(t))};
  }
  return null;
}

export function setupLibraryPins({getTracks,getPlaylists,cover,play,escape,icon,notify=()=>{},doc=document}){
  const $=id=>doc.getElementById(id),grid=$('library-pins'),dialog=$('pin-dialog');
  if(!grid||!dialog)return null;
  let pins=loadPins(),picking=null;
  const data=()=>({tracks:getTracks(),playlists:getPlaylists()});
  const artOf=item=>item.playlist?cover(item.playlist):`<img src="${escape(item.artwork||'assets/local-orbita.svg')}" alt="" loading="lazy">`;

  function render(){
    const d=data();
    grid.innerHTML=PIN_TYPES.map(type=>{
      const item=resolvePin(type,pins[type],d),text=PIN_TEXT[type];
      if(!item)return `<button type="button" class="pin-tile is-empty" data-pin-edit="${type}"><span class="pin-art">${icon('plus')}</span><span class="pin-text"><small class="pin-kind">${text.label}</small><strong>${text.empty}</strong><small>${text.hint}</small></span></button>`;
      return `<div class="pin-tile" data-pin-type="${type}"><button type="button" class="pin-play" data-pin-play="${type}" aria-label="Tocar ${escape(text.label.toLowerCase())} ${escape(item.title)}"><span class="pin-art">${artOf(item)}<span class="pin-play-badge">${icon('play')}</span></span><span class="pin-text"><small class="pin-kind">${text.label}</small><strong>${escape(item.title)}</strong><small>${escape(item.subtitle)}</small></span></button><button type="button" class="pin-edit" data-pin-edit="${type}" aria-label="Trocar ${escape(text.label.toLowerCase())} fixado">${icon('more')}</button></div>`;
    }).join('');
  }
  function renderChoices(){
    const list=pinChoices(picking,data(),$('pin-search').value),shown=list.slice(0,150);
    $('pin-options').innerHTML=shown.length?shown.map(item=>`<button type="button" class="pin-option${pins[picking]===item.id?' is-current':''}" data-pin-choice="${escape(item.id)}"><span class="pin-option-art">${artOf(item)}</span><span><strong>${escape(item.title)}</strong><small>${escape(item.subtitle)}</small></span>${pins[picking]===item.id?'<em class="pin-current">Fixado</em>':''}</button>`).join('')
      :`<p class="pin-none">${$('pin-search').value?'Nada com esse nome.':picking==='playlist'?'Crie uma playlist primeiro.':'Nada na biblioteca ainda. Adicione músicas para fixar.'}</p>`;
    if(list.length>shown.length)$('pin-options').insertAdjacentHTML('beforeend',`<p class="pin-none">Mais ${list.length-shown.length}… use a busca.</p>`);
  }
  function open(type){
    picking=type;$('pin-dialog-title').textContent=PIN_TEXT[type].title;$('pin-search').value='';
    $('pin-remove').hidden=!pins[type];renderChoices();dialog.showModal();
  }
  function choose(id){
    const type=picking;pins=savePins(setPin(pins,type,id));dialog.close();render();
    notify(id?`${PIN_TEXT[type].label} fixado na biblioteca.`:`${PIN_TEXT[type].label} desafixado.`);
  }
  grid.addEventListener('click',event=>{
    const edit=event.target.closest('[data-pin-edit]');if(edit){open(edit.dataset.pinEdit);return;}
    const button=event.target.closest('[data-pin-play]');if(!button)return;
    const type=button.dataset.pinPlay,item=resolvePin(type,pins[type],data());
    if(!item?.ids.length){notify(type==='playlist'?'Essa playlist ainda está vazia.':'Nada para tocar aqui.');return;}
    play(item.ids,item);
  });
  $('pin-options').addEventListener('click',event=>{const b=event.target.closest('[data-pin-choice]');if(b)choose(b.dataset.pinChoice);});
  $('pin-search').addEventListener('input',renderChoices);
  $('pin-remove').addEventListener('click',()=>choose(''));
  render();
  return {render,open,pins:()=>({...pins})};
}
