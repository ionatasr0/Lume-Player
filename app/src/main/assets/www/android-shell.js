import {formatTime,formatTechnical} from './core.js';
import {cleanHistory,recordListen,homeHighlights,mostPlayed,createListeningObserver,mergeListeningHistory} from './listening-history.js';
import {starredScope,starredKey,deviceLocationOf} from './starred-folders.js';
import {BASE_NUMERIC} from './text-compare.js';

/** Presentation of known folders only: no scan, import, file mutation or invented storage totals. */
export function homeFolderCards({folders=[],favorites=[],pinned=[]}={}){
  const key=scope=>scope.storage+'\u0000'+String(scope.path||'').replace(/^\/+|\/+$/g,'');
  const all=new Map();
  for(const folder of folders){
    all.set(key(folder),{key:key(folder),name:folder.label||folder.name||'Pasta',count:folder.tracks?.length||0,favorite:false,pinned:pinned.includes(folder.id)||pinned.includes('saved:'+starredKey(deviceLocationOf(folder))),folderId:folder.id,item:null});
  }
  for(const group of favorites){
    const scope=starredScope(group.item),id=scope?key(scope):'saved:'+group.id,previous=all.get(id);
    all.set(id,{...previous,key:id,name:previous?.name||group.name||'Pasta',count:group.tracks?.length||0,favorite:true,pinned:!!previous?.pinned||pinned.includes('saved:'+group.id),item:group.item});
  }
  const ordered=[...all.values()].sort((a,b)=>Number(b.pinned)-Number(a.pinned)||Number(b.favorite)-Number(a.favorite)||BASE_NUMERIC.compare(a.name,b.name));
  return {total:ordered.length,cards:ordered.slice(0,4)};
}

/** Bounded rendering; playback ticks keep existing cards and their keyboard focus intact. */
export function renderHomeFolderCards({grid,counter,folders=[],favorites=[],pinned=[],onOpen=()=>{},icon=()=>''}){
  const view=homeFolderCards({folders,favorites,pinned});
  if(counter&&counter.textContent!==String(view.total))counter.textContent=String(view.total);
  if(!grid)return view;
  const signature=JSON.stringify(view.cards.map(c=>[c.key,c.name,c.count,c.favorite,c.pinned,c.folderId,c.item?.location]));
  if(grid.dataset.signature===signature)return view;
  grid.dataset.signature=signature;const doc=grid.ownerDocument;
  grid.replaceChildren(...view.cards.map(card=>{
    const button=doc.createElement('button');button.type='button';button.className='v2-folder-card';button.dataset.homeFolderKey=card.key;button.dataset.menuFolder=JSON.stringify({name:card.name,folderId:card.folderId,item:card.item});
    button.setAttribute('aria-label',`Abrir pasta ${card.name}, ${card.count} faixas${card.favorite?', na biblioteca':''}`);
    const top=doc.createElement('span');top.className='v2-folder-top';
    const count=doc.createElement('strong');count.className='v2-folder-count';count.textContent=String(card.count);top.append(count);
    if(card.favorite){const star=doc.createElement('span');star.className='v2-folder-star';star.setAttribute('aria-hidden','true');star.innerHTML=icon('star');top.append(star);}
    const name=doc.createElement('span');name.className='v2-folder-name';name.textContent=card.name;button.append(top,name);
    button.addEventListener('click',()=>onOpen(card));return button;
  }));return view;
}

export function setupAndroidShell({getTracks,getPlaylists,getPreferredPlaylist,setPreferredPlaylist,cover,play,openPlaylist,openArtist,current,media,escape,icon,notify}){
  const $=id=>document.getElementById(id);
  let history;try{history=cleanHistory(JSON.parse(localStorage.getItem('onda:listening')||'{}'));}catch{history=cleanHistory();}
  const save=()=>{try{localStorage.setItem('onda:listening',JSON.stringify(history));}catch{}};
  function readNativeHistory(){
    if(typeof globalThis.OndaAndroid?.listeningHistory!=='function')return false;
    try{history=mergeListeningHistory(history,JSON.parse(globalThis.OndaAndroid.listeningHistory()));save();return true;}catch{return false;}
  }
  readNativeHistory();
  // Sua Onda > Apagar histórico: esquece também as Últimas tocadas (mantém o artista preferido escolhido).
  globalThis.__ondaClearListening=()=>{history=cleanHistory({preferredArtist:history.preferredArtist});save();render();};
  const observe=createListeningObserver(id=>{if(!readNativeHistory())history=recordListen(history,id);save();render();});
  document.addEventListener('visibilitychange',()=>{if(!document.hidden){readNativeHistory();render();}});
  media.addEventListener('timeupdate',()=>observe({trackId:current()?.id,time:media.currentTime,playing:!media.paused&&!media.ended}));
  // Onda Resumido: the last songs played, most recent first (same history as Mais tocadas).
  // Onda Agora: the most played songs feed the Automático moment.
  globalThis.__ondaMostPlayed=n=>mostPlayed(getTracks(),history,n);
  globalThis.__ondaRecentTracks=n=>{const byId=new Map(getTracks().map(t=>[t.id,t]));return Object.entries(history.entries).filter(([id])=>byId.has(id)).sort((a,b)=>b[1].lastPlayed-a[1].lastPlayed).slice(0,n).map(([id])=>byId.get(id));};
  const art=(track,classes='')=>`<img class="${classes}" src="${escape(track?.artwork||'assets/icon-512.png')}" alt="" loading="lazy">`;
  const countLabel=n=>`${n} ${n===1?'faixa':'faixas'}`;
  const playsLabel=n=>`${n} ${n===1?'vez':'vezes'}`;
  function render(){
    if($('home-screen')?.classList.contains('home-v2'))return;
    const tracks=getTracks(),records=getPlaylists(),top=mostPlayed(tracks,history,6);
    // 0.14.15: Mais tocadas (as que você mais repete), no máximo 3 linhas de 2.
    $('home-recent').innerHTML=top.map(t=>`<button class="recent-card" data-recent-track="${escape(t.id)}">${art(t)}<span><strong>${escape(t.title)}</strong><small>${escape(t.artist)}</small></span><span class="recent-plays" aria-label="Tocou ${playsLabel(t.plays)}">${t.plays}×</span>${icon('play')}</button>`).join('');
    $('home-history-empty').hidden=top.length>0;
    $('home-history-more').hidden=Object.keys(history.entries).length<=top.length;
    $('home-history-summary').textContent=top.length?'As que você mais repete.':'Seus próximos favoritos começam com um play.';
    // 0.14.2.4: "Suas playlists favoritas" — fileira de capas (a preferida primeiro), no lugar dos cartões grandes.
    const preferred=getPreferredPlaylist(),ordered=[...records].sort((a,b)=>(b.id===preferred)-(a.id===preferred)||(b.updatedAt||0)-(a.updatedAt||0));
    $('home-playlists').innerHTML=ordered.map(p=>`<button class="home-playlist-tile" type="button" data-home-playlist="${escape(p.id)}"><span class="home-playlist-cover playlist-cover">${cover(p)}</span><strong>${escape(p.name)}</strong><small>${countLabel(p.trackIds.length)}</small></button>`).join('')
      +`<button class="home-playlist-tile home-playlist-new" type="button" data-home-library="playlists"><span class="home-playlist-cover">${icon('plus')}</span><strong>${records.length?'Nova playlist':'Crie sua primeira'}</strong><small>Sua seleção</small></button>`;
    $('home-personal-summary').textContent=`${countLabel(tracks.filter(t=>!t.demo).length)} na sua biblioteca. Um mundo para ouvir.`;
    $('home-playlist-select').innerHTML='<option value="@queue">Escolher automaticamente</option>'+records.map(p=>`<option value="${escape(p.id)}">${escape(p.name)}</option>`).join('');
    $('home-playlist-select').value=records.some(p=>p.id===getPreferredPlaylist())?getPreferredPlaylist():'@queue';
    $('home-artist-select').innerHTML='<option value="">Mais ouvido</option>'+homeHighlights(tracks,records,history,getPreferredPlaylist()).artists.map(a=>`<option value="${escape(a.name)}">${escape(a.name)}</option>`).join('');
    $('home-artist-select').value=history.preferredArtist;
  }
  function preferences(){$('home-preferences-dialog').showModal();}
  $('home-preferences')?.addEventListener('click',preferences);
  $('home-preferences-save').addEventListener('click',()=>{setPreferredPlaylist($('home-playlist-select').value);history.preferredArtist=$('home-artist-select').value;save();$('home-preferences-dialog').close();render();});
  $('home-screen').addEventListener('click',event=>{
    const button=event.target.closest('button');if(!button)return;
    if(button.dataset.recentTrack){const ids=mostPlayed(getTracks(),history,50).map(t=>t.id),i=ids.indexOf(button.dataset.recentTrack);play(i<0?[button.dataset.recentTrack]:[...ids.slice(i),...ids.slice(0,i)]);}
    if(button.dataset.homePlaylist)openPlaylist(button.dataset.homePlaylist);
    if(button.dataset.homeArtist)openArtist(button.dataset.homeArtist);
    if(button.id==='home-pick-artist')preferences();
    if(button.dataset.homeLibrary)openPlaylist(null);
  });
  $('home-history-more').addEventListener('click',()=>{
    const top=mostPlayed(getTracks(),history,50);
    $('history-list').innerHTML=top.map(t=>`<button data-history-track="${escape(t.id)}">${art(t)}<span><strong>${escape(t.title)}</strong><small>${escape(t.artist)}</small></span><span>${playsLabel(t.plays)}</span></button>`).join('');
    $('history-dialog').showModal();
  });
  $('history-list').addEventListener('click',event=>{const button=event.target.closest('[data-history-track]');if(button){play([button.dataset.historyTrack]);$('history-dialog').close();}});
  /** "primary:Music/Artista/x.mp3" → "Armazenamento interno › Music/Artista" (cartão SD: "Cartão SD › …"). */
  function sourceFolder(t){
    const id=t?.nativeSource?.documentId||decodeURIComponent(String(t?.nativeSource?.uri||'').split('/document/')[1]||'');
    const match=/^([^:]+):(.*)$/.exec(id);if(!match)return '';
    const parts=match[2].split('/').filter(Boolean);parts.pop();
    return `${match[1]==='primary'?'Armazenamento interno':'Cartão SD'}${parts.length?' › '+parts.join('/'):''}`;
  }
  function showInfo(){
    const t=current();if(!t){notify('Escolha uma música primeiro.');return;}
    $('track-info-title').textContent=t.title;
    const rows=[['Artista',t.artist||'Artista desconhecido'],['Álbum',t.album||'—'],['Duração',t.duration?formatTime(t.duration):'—'],['Formato',t.format||'Não identificado'],['Qualidade',formatTechnical(t)||'Não informada pelo arquivo'],['Arquivo',t.fileName||'Instrumental ONDA'],['Origem',t.demo?'Sessão ONDA':t.storageLabel||'Arquivo no aparelho'],...(sourceFolder(t)?[['Pasta',sourceFolder(t)]]:[]),['Identificação',t.formatVerified?'Cabeçalho do arquivo verificado':t.demo?'Demonstração incluída no app':'Dados disponíveis do arquivo']];
    $('track-info-fields').innerHTML=rows.map(([key,value])=>`<div><dt>${escape(key)}</dt><dd>${escape(value)}</dd></div>`).join('');
    $('track-info-dialog').showModal();
  }
  document.querySelectorAll('[data-track-info]').forEach(button=>button.addEventListener('click',showInfo));
  render();return {render,preferences,renderFolders:options=>renderHomeFolderCards({grid:$('home-folder-items'),counter:$('home-folder-total'),icon,...options}),recent:()=>homeHighlights(getTracks(),getPlaylists(),history,getPreferredPlaylist()).recent};
}
