import {normalize} from './core.js';

const text=value=>String(value??'').replace(/\0/g,'').trim();
const key=value=>normalize(text(value)).replace(/\s+/g,' ');
const placeholders=new Set(['','seus arquivos','seus videos','album desconhecido','unknown album','sem album']);
export const hasAlbum=track=>!placeholders.has(key(track.album));
export function albumKey(track){
  return hasAlbum(track)?JSON.stringify([key(track.album),key(track.albumArtist||track.artist)]):null;
}
export function groupAlbums(tracks,query=''){
  const groups=new Map(),search=key(query);
  for(const track of tracks){
    if(track.kind==='video')continue;
    const id=albumKey(track);if(!id)continue;
    if(!groups.has(id))groups.set(id,{id,title:track.album,artist:track.albumArtist||track.artist,artwork:track.artwork,tracks:[]});
    groups.get(id).tracks.push(track);
  }
  return [...groups.values()].filter(album=>!search||key(`${album.title} ${album.artist} ${album.tracks.map(t=>`${t.title} ${t.artist}`).join(' ')}`).includes(search)).sort((a,b)=>a.title.localeCompare(b.title,'pt-BR',{sensitivity:'base',numeric:true}));
}
export function sortAlbumTracks(tracks){
  return [...tracks].sort((a,b)=>(Number(a.discNumber)||1)-(Number(b.discNumber)||1)||(Number(a.trackNumber)||Infinity)-(Number(b.trackNumber)||Infinity)||String(a.fileName||a.title).localeCompare(String(b.fileName||b.title),'pt-BR',{sensitivity:'base',numeric:true}));
}
export function cleanTrackEdit(values,track){
  const title=text(values.title).slice(0,200);
  if(!title)return null;
  return {title,artist:text(values.artist).slice(0,160)||(track.kind==='video'?'Vídeo local':'Artista desconhecido'),album:text(values.album).slice(0,200)||(track.kind==='video'?'Seus vídeos':'Seus arquivos'),albumArtist:text(values.albumArtist).slice(0,160)};
}
// Existing titles, artwork, blobs and user edits always win over a metadata refresh.
export function supplementTags(record,tags){
  const next={...record,tagVersion:2};
  for(const field of ['sampleRate','bitDepth','channels','duration','format','mime','kind'])if(!record[field]&&tags[field])next[field]=tags[field];
  if(!record.metadataEditedAt){
    for(const field of ['albumArtist','trackNumber','discNumber'])if(!record[field]&&tags[field])next[field]=tags[field];
    if(!hasAlbum(record)&&hasAlbum(tags))next.album=tags.album;
  }
  return next;
}
