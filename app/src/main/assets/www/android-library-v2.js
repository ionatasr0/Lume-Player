// V2 Library presentation. No media, scans, database writes or replacement library engine.
import {formatLength} from './android-player-tools.js';
export const PLAYLIST_STARS='onda:library-playlist-stars';
export const PLAYING_SOURCE='onda:library-playing-source';
export function coverTiles(tracks=[]){
 const seen=new Set(),result=[];
 for(const t of tracks){const art=t.artwork;if(!art||/^assets\/(?:local-|icon|cover-)/.test(art))continue;const key=t.album?`${t.albumArtist||t.artist||''}\0${t.album}`:art;if(seen.has(key))continue;seen.add(key);result.push(art);if(result.length===4)break;}
 return result;
}
export function collectionMeta(tracks=[]){
 const parts=[];
 if(tracks.length&&tracks.every(t=>Number.isFinite(Number(t.fileSize))&&Number(t.fileSize)>0)){const size=tracks.reduce((n,t)=>n+Number(t.fileSize),0),unit=size>=1073741824?'GB':'MB',value=size/(unit==='GB'?1073741824:1048576);parts.push(new Intl.NumberFormat('pt-BR',{maximumFractionDigits:1}).format(value)+' '+unit);}
 parts.push(`${tracks.length} ${tracks.length===1?'faixa':'faixas'}`);return parts.join(' · ');
}
export function sameQueue(a=[],b=[]){const other=new Set(b);return new Set(a).size===a.length&&a.length===b.length&&a.length===other.size&&a.every(id=>other.has(id));}
export function setupLibraryV2({doc=document,storage=globalThis.localStorage,getData,getPlayback,cover,escape,icon,onOpenFolder,onPlayFolder,onDeviceFolder,onUnstarFolder,onOpenPlaylist,onPlayPlaylist,onEditPlaylist,onFavorites,onCreate,onRefresh,notify=()=>{}}){
 const read=(key,fallback)=>{try{return JSON.parse(storage.getItem(key))??fallback;}catch{return fallback;}};
 let imported=read(PLAYLIST_STARS,null)!==null;let stars=read(PLAYLIST_STARS,[]);stars=new Set(Array.isArray(stars)?stars.filter(id=>typeof id==='string').slice(0,500):[]);
 let source=read(PLAYING_SOURCE,null),pending=true,data=null,signature='',menuFolder=null;
 const root=doc.getElementById('library-collection'),folders=doc.getElementById('library-v2-folders'),lists=doc.getElementById('library-v2-playlists');
 if(source&&(!Array.isArray(source.queue)||!Array.isArray(source.ids)||typeof source.id!=='string'||!['folder','playlist','favorites'].includes(source.kind)))source=null;
 const write=(key,value)=>{try{storage.setItem(key,JSON.stringify(value));}catch{}};
 const mosaic=tracks=>{const art=coverTiles(tracks);return art.length?`<span class="v2-cover-mosaic${art.length===1?' single':''}">${Array.from({length:art.length===1?1:4},(_,i)=>`<img src="${escape(art[i%art.length])}" alt="" loading="lazy" decoding="async">`).join('')}</span>`:`<span class="v2-cover-empty" aria-hidden="true">${icon('music')}</span>`;};
 const starIcon=()=>icon('star');
 function isStarred(id){return stars.has(id);}
 function updatePlaying(){
  const p=getPlayback();if(!data)return;
  if(pending&&p.currentId){pending=false;if(source&&!sameQueue(source.queue,p.queue))source=null;}
  const members=source?.kind==='folder'?data.folders.find(g=>g.id===source.id)?.tracks.map(t=>t.id):source?.kind==='playlist'?data.playlists.find(record=>record.id===source.id)?.trackIds:source?.kind==='favorites'?data.favorites.map(t=>t.id):[];
  const valid=source&&Array.isArray(source.ids)&&source.ids.includes(p.currentId)&&members?.includes(p.currentId)&&p.queue.includes(p.currentId);
  for(const card of root.querySelectorAll('[data-source-kind]')){const active=!!(p.playing&&valid&&card.dataset.sourceKind===source.kind&&card.dataset.sourceId===source.id);card.classList.toggle('is-playing-source',active);if(active)card.setAttribute('aria-current','true');else card.removeAttribute('aria-current');}
  if(source&&!pending&&!sameQueue(source.queue,p.queue)){source={...source,queue:[...p.queue]};write(PLAYING_SOURCE,source);}
 }
 function setSource(kind,id,ids){source=kind&&id?{kind,id,ids:[...ids],queue:[...getPlayback().queue]}:null;pending=false;write(PLAYING_SOURCE,source);updatePlaying();}
 function render(){
  data=getData();if(!imported){for(const id of [data.preferredPlaylist,data.pinnedPlaylist])if(id)stars.add(id);imported=true;write(PLAYLIST_STARS,[...stars]);}
  const favoritePlaylists=data.playlists.filter(p=>isStarred(p.id)).sort((a,b)=>(b.id===data.preferredPlaylist)-(a.id===data.preferredPlaylist)||(b.updatedAt||0)-(a.updatedAt||0));
  const next=JSON.stringify([data.folders.map(g=>[g.id,g.name,g.tracks.map(t=>[t.id,t.title,t.artwork,t.album,t.fileSize,t.duration])]),favoritePlaylists.map(p=>[p.id,p.name,p.trackIds,cover(p)]),data.favorites.map(t=>[t.id,t.artwork,t.duration]),[...stars],data.preferredPlaylist,data.pinnedPlaylist]);
  if(next!==signature){signature=next;
   folders.innerHTML=data.folders.length?data.folders.slice(0,4).map(g=>`<article class="v2-library-folder" data-source-kind="folder" data-source-id="${escape(g.id)}"><button type="button" class="v2-folder-open" data-v2-folder="${escape(g.id)}" aria-label="Abrir pasta ${escape(g.name)}, ${g.tracks.length} faixas">${mosaic(g.tracks)}<span class="v2-folder-copy"><strong>${g.tracks.length}</strong><span>${escape(g.name)}</span><small>${escape(collectionMeta(g.tracks))}</small></span></button><div class="v2-folder-actions"><button type="button" data-v2-unstar-folder="${escape(g.id)}" aria-label="Tirar ${escape(g.name)} das pastas favoritadas. As faixas ficam na biblioteca." aria-pressed="true">${starIcon()}</button><button type="button" data-v2-folder-menu="${escape(g.id)}" aria-label="Opções da pasta ${escape(g.name)}">${icon('more')}</button></div></article>`).join(''):'<p class="v2-library-empty">Suas pastas com estrela aparecem aqui.</p>';
   const favorites={id:'@favorites',name:'Favoritas',tracks:data.favorites};
   function row(record,kind,tracks){const favorite=kind==='favorites',art=favorite?mosaic(tracks):record.cover||record.coverTemplate?cover(record):mosaic(tracks),duration=tracks.reduce((n,t)=>n+(Number(t.duration)||0),0);return `<article class="v2-library-playlist" data-source-kind="${kind}" data-source-id="${escape(record.id)}"><button type="button" class="v2-playlist-open" data-v2-${favorite?'favorites':'playlist'}="${escape(record.id)}" aria-label="Abrir ${escape(record.name)}"><span class="v2-playlist-cover">${art}</span><span><strong>${favorite?`<span class="v2-playlist-star" aria-hidden="true">${starIcon()}</span>`:''}${escape(record.name)}</strong><small>${tracks.length} faixas${duration?' · '+escape(formatLength(duration)):''}</small></span></button><button type="button" class="v2-playlist-play" data-v2-play="${escape(record.id)}" aria-label="Tocar ${escape(record.name)}"${tracks.length?'':' disabled'}>${icon('play')}</button>${favorite?'':`<button type="button" class="v2-playlist-more" data-v2-edit="${escape(record.id)}" aria-label="Editar playlist ${escape(record.name)}">${icon('more')}</button>`}</article>`;}
   lists.innerHTML=row(favorites,'favorites',data.favorites)+favoritePlaylists.slice(0,4).map(p=>row(p,'playlist',p.trackIds.map(id=>data.byId.get(id)).filter(Boolean))).join('');
  }
  for(const card of doc.querySelectorAll('#playlist-grid .playlist-card')){const id=card.querySelector('[data-open-playlist]')?.dataset.openPlaylist;if(!id)continue;let button=card.querySelector('[data-v2-playlist-star]');if(!button){button=doc.createElement('button');button.type='button';button.className='v2-playlist-favorite-toggle';button.dataset.v2PlaylistStar=id;button.innerHTML=starIcon();card.append(button);}const on=isStarred(id);button.setAttribute('aria-pressed',String(on));button.setAttribute('aria-label',`${on?'Desfavoritar':'Favoritar'} playlist ${data.playlists.find(p=>p.id===id)?.name||''}`);}
  updatePlaying();
 }
 const sheet=doc.createElement('dialog');sheet.className='v2-folder-sheet';sheet.setAttribute('aria-labelledby','v2-folder-sheet-title');sheet.innerHTML='<h2 id="v2-folder-sheet-title"></h2><p>As músicas continuam nos arquivos originais.</p><button type="button" data-v2-folder-action="play">Tocar</button><button type="button" data-v2-folder-action="shuffle">Aleatório</button><button type="button" data-v2-folder-action="device">Abrir no aparelho</button><button type="button" data-v2-folder-action="remove">Tirar das favoritadas — as faixas ficam</button><button type="button" data-v2-folder-action="close">Fechar</button>';doc.body.append(sheet);
 sheet.addEventListener('click',e=>{const action=e.target.closest('[data-v2-folder-action]')?.dataset.v2FolderAction;if(!action)return;sheet.close();if(action==='play'||action==='shuffle')onPlayFolder(menuFolder,action==='shuffle');if(action==='device')onDeviceFolder(menuFolder);if(action==='remove')onUnstarFolder(menuFolder);});
 doc.addEventListener('click',e=>{const b=e.target.closest('[data-v2-folder],[data-v2-unstar-folder],[data-v2-folder-menu],[data-v2-playlist],[data-v2-favorites],[data-v2-play],[data-v2-edit],[data-v2-playlist-star],[data-v2-create],[data-v2-playlists-all]');if(!b)return;
  const d=b.dataset,folder=data?.folders.find(g=>g.id===(d.v2Folder||d.v2UnstarFolder||d.v2FolderMenu));
  if(d.v2Folder!==undefined&&folder)onOpenFolder(folder);
  if(d.v2UnstarFolder!==undefined&&folder)onUnstarFolder(folder);
  if(d.v2FolderMenu!==undefined&&folder){menuFolder=folder;sheet.querySelector('h2').textContent=folder.name;sheet.showModal();}
  if(d.v2PlaylistsAll!==undefined)onOpenPlaylist(null);
  if(d.v2Playlist!==undefined)onOpenPlaylist(d.v2Playlist);
  if(d.v2Favorites!==undefined)onFavorites(false);
  if(d.v2Play!==undefined){if(d.v2Play==='@favorites')onFavorites(true);else onPlayPlaylist(d.v2Play);}
  if(d.v2Edit!==undefined)onEditPlaylist(d.v2Edit);
  if(d.v2Create!==undefined)onCreate();
  if(d.v2PlaylistStar!==undefined){const id=d.v2PlaylistStar;if(isStarred(id))stars.delete(id);else stars.add(id);write(PLAYLIST_STARS,[...stars]);onRefresh();[...doc.querySelectorAll('[data-v2-playlist-star]')].find(el=>el.dataset.v2PlaylistStar===id)?.focus({preventScroll:true});}
 });
 return {render,updatePlaying,setSource,clearSource:()=>setSource(null),setFolderFromQueue(origin,ids){const matches=data?.folders.filter(g=>g.name===origin&&ids.length&&ids.every(id=>g.tracks.some(t=>t.id===id)))||[];if(matches.length===1)setSource('folder',matches[0].id,matches[0].tracks.map(t=>t.id));}};
}
