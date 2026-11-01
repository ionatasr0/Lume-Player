// Onda Agora: the queues behind the moments and cards of the Agora Home. Pure functions (tested in Node).
export const AGORA_FIXED=['fav','flac','recent','new'];
const NEW_LIMIT=60,QUEUE_LIMIT=300;

const playable=t=>t&&!t.demo&&t.kind!=='video'&&!t.external;

/** Song ids of one source: fav, flac, recent, new, folder:<id> or playlist:<id>. */
export function agoraSourceIds(source,lib){
  const tracks=(lib.tracks||[]).filter(playable),byId=new Set(tracks.map(t=>t.id));
  const only=ids=>ids.filter(id=>byId.has(id));
  if(source==='fav')return tracks.filter(t=>lib.favorites?.has?.(t.id)).map(t=>t.id);
  if(source==='flac')return tracks.filter(t=>t.format==='FLAC').map(t=>t.id);
  if(source==='recent')return only((lib.recent||[]).map(t=>t.id));
  if(source==='new')return [...tracks].sort((a,b)=>(b.addedAt||0)-(a.addedAt||0)).slice(0,NEW_LIMIT).map(t=>t.id);
  if(typeof source!=='string')return [];
  if(source.startsWith('folder:')){const id=source.slice(7);return only((lib.folders||[]).find(f=>String(f.id)===id)?.tracks?.map(t=>t.id)||[]);}
  if(source.startsWith('playlist:')){const id=source.slice(9);return only((lib.playlists||[]).find(p=>String(p.id)===id)?.trackIds||[]);}
  return [];
}

export function shuffled(list,random=Math.random){const a=[...list];for(let i=a.length-1;i>0;i--){const j=Math.floor(random()*(i+1));[a[i],a[j]]=[a[j],a[i]];}return a;}

/** A moment plays every song of its sources once, shuffled. */
export function agoraQueue(sources,lib,{random=Math.random,limit=QUEUE_LIMIT}={}){
  const ids=[...new Set((Array.isArray(sources)?sources:[]).flatMap(s=>agoraSourceIds(s,lib)))];
  return shuffled(ids,random).slice(0,limit);
}

/** Automático: the most played and the favorites, with what is playing now kept first. */
export function agoraAutoQueue(lib,{random=Math.random,currentId=null}={}){
  const tracks=(lib.tracks||[]).filter(playable),byId=new Set(tracks.map(t=>t.id));
  const most=(lib.most||[]).map(t=>t.id).filter(id=>byId.has(id)).slice(0,40);
  const fav=agoraSourceIds('fav',lib).slice(0,80);
  let ids=shuffled([...new Set([...most,...fav,...agoraSourceIds('recent',lib)])],random);
  if(!ids.length)ids=shuffled(tracks.map(t=>t.id),random).slice(0,QUEUE_LIMIT);
  if(currentId&&byId.has(currentId))ids=[currentId,...ids.filter(id=>id!==currentId)];
  return ids.slice(0,QUEUE_LIMIT);
}

/** What the native Agora Home shows: counts for the cards and the choices to build a moment. */
export function agoraSummary(lib){
  const tracks=(lib.tracks||[]).filter(playable);
  const name=v=>String(v||'').replace(/[\u0000-\u001f<>]/g,'').slice(0,60);
  return {
    counts:{folders:(lib.folders||[]).length,playlists:(lib.playlists||[]).length,favorites:tracks.filter(t=>lib.favorites?.has?.(t.id)).length,flac:tracks.filter(t=>t.format==='FLAC').length},
    folders:[...(lib.folders||[])].sort((a,b)=>(b.tracks?.length||0)-(a.tracks?.length||0)).slice(0,16).map(f=>({id:String(f.id),name:name(f.label||f.name||'Pasta'),count:f.tracks?.length||0})),
    playlists:(lib.playlists||[]).slice(0,16).map(p=>({id:String(p.id),name:name(p.name||'Playlist'),count:p.trackIds?.length||0}))
  };
}

// ── Novo Onda: Músicas, Artistas e Álbuns no Início; as listas abrem dentro do próprio Início. ──
const fold=v=>String(v||'').trim().toLocaleLowerCase('pt-BR');
const clean=v=>String(v||'').replace(/[\u0000-\u001f<>]/g,'').slice(0,80);
const byTitle=(a,b)=>String(a.title||'').localeCompare(String(b.title||''),'pt-BR',{numeric:true,sensitivity:'base'});
const UNKNOWN_ARTIST='Artista desconhecido';
let groupMemo={tracks:null,length:-1,value:null};

/** Artists and albums of the library, computed once per library change. */
export function agoraGroups(tracks){
  if(groupMemo.tracks===tracks&&groupMemo.length===tracks?.length)return groupMemo.value;
  const artists=new Map(),albums=new Map();
  for(const t of (tracks||[]).filter(playable)){
    const name=clean(t.artist)||UNKNOWN_ARTIST,ak=fold(name);
    if(!artists.has(ak))artists.set(ak,{key:ak,name,ids:[],art:t.id});
    const a=artists.get(ak);a.ids.push(t.id);if(t.artwork&&!/assets\//.test(t.artwork))a.art=a.artFixed?a.art:(a.artFixed=true,t.id);
    const album=clean(t.album);if(!album)continue;
    const owner=clean(t.albumArtist)||name,bk=fold(album)+'\u0000'+fold(owner);
    if(!albums.has(bk))albums.set(bk,{key:bk,name:album,artist:owner,ids:[],art:t.id,added:0});
    const b=albums.get(bk);b.ids.push(t.id);b.added=Math.max(b.added,t.addedAt||0);
  }
  const value={artists:[...artists.values()].sort((a,b)=>b.ids.length-a.ids.length||a.name.localeCompare(b.name,'pt-BR')),
    albums:[...albums.values()].sort((a,b)=>b.added-a.added||a.name.localeCompare(b.name,'pt-BR'))};
  groupMemo={tracks,length:tracks?.length,value};return value;
}
const songItem=t=>({kind:'song',id:t.id,title:clean(t.title)||'Sem título',artist:clean(t.artist)||UNKNOWN_ARTIST});
const artistItem=a=>({kind:'artist',key:a.key,name:a.name,count:a.ids.length,art:a.art});
const albumItem=a=>({kind:'album',key:a.key,name:a.name,artist:a.artist,count:a.ids.length,art:a.art});

/** The rows of the Início: songs you play, your artists and your albums (20 each). */
export function agoraCollections(lib){
  const tracks=(lib.tracks||[]).filter(playable),byId=new Map(tracks.map(t=>[t.id,t]));
  const order=[...(lib.most||[]),...(lib.recent||[])].map(t=>t.id).filter(id=>byId.has(id));
  const newest=[...tracks].sort((a,b)=>(b.addedAt||0)-(a.addedAt||0)).map(t=>t.id);
  const songs=[...new Set([...order,...newest])].slice(0,20).map(id=>songItem(byId.get(id)));
  const g=agoraGroups(lib.tracks||[]);
  return {songs,artists:g.artists.slice(0,20).map(artistItem),albums:g.albums.slice(0,20).map(albumItem),all:tracks.length};
}

/** Song ids behind one list, in the order shown. */
export function agoraListIds(kind,key,lib){
  const tracks=(lib.tracks||[]).filter(playable),byId=new Map(tracks.map(t=>[t.id,t]));
  if(kind==='all')return [...tracks].sort(byTitle).map(t=>t.id);
  if(kind==='songs')return agoraCollections(lib).songs.map(s=>s.id);
  if(kind==='artist')return (agoraGroups(lib.tracks||[]).artists.find(a=>a.key===key)?.ids||[]).map(id=>byId.get(id)).sort(byTitle).map(t=>t.id);
  if(kind==='album')return agoraGroups(lib.tracks||[]).albums.find(a=>a.key===key)?.ids||[];
  if(kind==='playlist')return agoraSourceIds('playlist:'+key,lib);
  if(kind==='search')return agoraSearch(key,lib).filter(i=>i.kind==='song').map(i=>i.id);
  if(['fav','flac','recent','new'].includes(kind))return agoraSourceIds(kind,lib);
  return [];
}

/** Search across songs, artists and albums (songs first, at most 200 results). */
export function agoraSearch(query,lib){
  const q=fold(query);if(!q)return [];
  const g=agoraGroups(lib.tracks||[]);
  const artists=g.artists.filter(a=>fold(a.name).includes(q)).slice(0,8).map(artistItem);
  const albums=g.albums.filter(a=>fold(a.name).includes(q)||fold(a.artist).includes(q)).slice(0,8).map(albumItem);
  const songs=(lib.tracks||[]).filter(playable).filter(t=>fold(`${t.title} ${t.artist} ${t.album}`).includes(q)).sort(byTitle).slice(0,200).map(songItem);
  return [...artists,...albums,...songs];
}

const TITLES={all:'Todas as músicas',songs:'Suas músicas',fav:'Favoritas',flac:'Só FLAC',recent:'Recentes',new:'Adicionadas',artists:'Artistas',albums:'Álbuns',playlists:'Playlists',search:'Pesquisar'};
/** One page of a list opened inside the Início. Lists of songs can be played; the others open further lists. */
export function agoraList(kind,key,lib,{offset=0,limit=60}={}){
  let items,title=TITLES[kind]||'',subtitle='',playable=true;
  const g=()=>agoraGroups(lib.tracks||[]);
  if(kind==='artists'){items=g().artists.map(artistItem);playable=false;}
  else if(kind==='albums'){items=g().albums.map(albumItem);playable=false;}
  else if(kind==='playlists'){items=(lib.playlists||[]).map(p=>({kind:'playlist',key:String(p.id),name:clean(p.name)||'Playlist',count:p.trackIds?.length||0,art:p.trackIds?.[0]||''}));playable=false;}
  else if(kind==='search'){items=agoraSearch(key,lib);title=key?`“${clean(key)}”`:'Pesquisar';}
  else{
    const byId=new Map((lib.tracks||[]).map(t=>[t.id,t]));
    items=agoraListIds(kind,key,lib).map(id=>songItem(byId.get(id)));
    if(kind==='artist'){const a=g().artists.find(x=>x.key===key);title=a?.name||'Artista';}
    if(kind==='album'){const a=g().albums.find(x=>x.key===key);title=a?.name||'Álbum';subtitle=a?.artist||'';}
    if(kind==='playlist'){const p=(lib.playlists||[]).find(x=>String(x.id)===key);title=clean(p?.name)||'Playlist';}
  }
  const count=items.length,noun=playable?(count===1?'música':'músicas'):kind==='artists'?(count===1?'artista':'artistas'):kind==='albums'?(count===1?'álbum':'álbuns'):(count===1?'playlist':'playlists');
  return {kind,key:String(key||''),title,subtitle:subtitle||`${count} ${noun}`,total:count,offset,playable:playable&&kind!=='search'?true:kind==='search'&&items.some(i=>i.kind==='song'),items:items.slice(offset,offset+limit)};
}
