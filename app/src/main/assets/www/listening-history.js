// Only metadata about actual playback is stored here. No files or artwork bytes.
export function cleanHistory(value={}){
  const entries={};
  for(const [id,item] of Object.entries(value?.entries||{}).slice(-5000)){
    if(id&&item&&Number.isFinite(item.lastPlayed)&&item.lastPlayed>0)entries[id]={lastPlayed:item.lastPlayed,count:Math.max(1,Math.min(1000000,Math.trunc(Number(item.count)||1)))};
  }
  return {version:1,entries,preferredArtist:typeof value?.preferredArtist==='string'?value.preferredArtist.slice(0,160):''};
}
export function recordListen(history,id,now=Date.now()){
  if(!id)return history;
  return cleanHistory({...history,entries:{...history.entries,[id]:{lastPlayed:now,count:(history.entries[id]?.count||0)+1}}});
}
export function mergeListeningHistory(local,native){
  const entries={...local.entries};
  for(const [id,value] of Object.entries(cleanHistory(native).entries))entries[id]={lastPlayed:Math.max(value.lastPlayed,entries[id]?.lastPlayed||0),count:Math.max(value.count,entries[id]?.count||0)};
  return cleanHistory({...local,entries});
}
export function homeHighlights(tracks,records,history,preferredPlaylistId){
  const byId=new Map(tracks.map(t=>[t.id,t]));
  const recent=Object.entries(history.entries).filter(([id])=>byId.has(id)).sort((a,b)=>b[1].lastPlayed-a[1].lastPlayed).slice(0,12).map(([id])=>byId.get(id));
  const playlist=records.find(p=>p.id===preferredPlaylistId)||records.map(record=>({record,count:record.trackIds.reduce((n,id)=>n+(history.entries[id]?.count||0),0)})).sort((a,b)=>b.count-a.count)[0]?.record||null;
  const groups=new Map();
  for(const track of tracks.filter(t=>!t.demo&&t.kind!=='video'&&t.artist&&t.artist!=='Artista desconhecido')){
    const group=groups.get(track.artist)||{name:track.artist,tracks:[],count:0};group.tracks.push(track);group.count+=history.entries[track.id]?.count||0;groups.set(track.artist,group);
  }
  const artists=[...groups.values()].sort((a,b)=>b.count-a.count||a.name.localeCompare(b.name,'pt-BR'));
  const artist=groups.get(history.preferredArtist)||artists.find(item=>item.count>0)||null;
  return {recent,playlist,artist,artists,top:mostPlayed(tracks,history)};
}
/** 0.14.15: Mais tocadas — o que o usuário mais repete (empate: a mais recente primeiro). */
export function mostPlayed(tracks,history,limit=6){
  const byId=new Map(tracks.map(t=>[t.id,t]));
  return Object.entries(history?.entries||{}).filter(([id])=>byId.has(id))
    .sort((a,b)=>b[1].count-a[1].count||b[1].lastPlayed-a[1].lastPlayed).slice(0,Math.max(0,limit))
    .map(([id,item])=>({...byId.get(id),plays:item.count}));
}
// Accumulate forward playback before counting a listen. Failed opens and scrubbing
// don't become fake recent plays; pause/resume of one listen counts just once.
export function createListeningObserver(onListen){
  let id=null,last=0,heard=0,counted=false;
  return ({trackId,time,playing})=>{
    if(trackId!==id){id=trackId;last=Number(time)||0;heard=0;counted=false;return;}
    const next=Number(time)||0,delta=next-last;
    if(next<1&&last>4){heard=0;counted=false;}
    if(playing&&delta>0&&delta<=3)heard+=delta;
    last=next;
    if(id&&!counted&&heard>=1){counted=true;onListen(id);}
  };
}
