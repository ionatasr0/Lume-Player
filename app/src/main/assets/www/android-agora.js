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
