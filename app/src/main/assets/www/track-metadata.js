import {BASE_NUMERIC} from './text-compare.js';
import {normalize} from './core.js';

const text=value=>String(value??'').replace(/\0/g,'').trim();
// 0.200 b2: a mesma palavra é normalizada uma vez só (trocar de música redesenhava tudo do zero).
const keyCache=new Map();
const key=value=>{const raw=text(value);let result=keyCache.get(raw);if(result===undefined){result=normalize(raw).replace(/\s+/g,' ');if(keyCache.size>50000)keyCache.clear();keyCache.set(raw,result);}return result;};
const placeholders=new Set(['','seus arquivos','seus videos','album desconhecido','unknown album','sem album']);
export const hasAlbum=track=>!placeholders.has(key(track.album));
const albumKeys=new WeakMap();
export function albumKey(track){
  const cached=albumKeys.get(track);
  if(cached&&cached.album===track.album&&cached.artist===(track.albumArtist||track.artist))return cached.value;
  const value=hasAlbum(track)?JSON.stringify([key(track.album),key(track.albumArtist||track.artist)]):null;
  if(track&&typeof track==='object')albumKeys.set(track,{album:track.album,artist:track.albumArtist||track.artist,value});
  return value;
}
export function groupAlbums(tracks,query=''){
  const groups=new Map(),search=key(query);
  for(const track of tracks){
    if(track.kind==='video')continue;
    const id=albumKey(track);if(!id)continue;
    if(!groups.has(id))groups.set(id,{id,title:track.album,artist:track.albumArtist||track.artist,artwork:track.artwork,tracks:[]});
    groups.get(id).tracks.push(track);
  }
  return filterAlbums([...groups.values()],search).sort((a,b)=>BASE_NUMERIC.compare(a.title,b.title));
}
/** Filtering an already grouped/sorted render snapshot does not regroup every track. */
export function filterAlbums(albums,query=''){
  const search=key(query);
  return search?albums.filter(album=>key(`${album.title} ${album.artist} ${album.tracks.map(t=>`${t.title} ${t.artist}`).join(' ')}`).includes(search)):albums;
}
export function sortAlbumTracks(tracks){
  return [...tracks].sort((a,b)=>(Number(a.discNumber)||1)-(Number(b.discNumber)||1)||(Number(a.trackNumber)||Infinity)-(Number(b.trackNumber)||Infinity)||BASE_NUMERIC.compare(String(a.fileName||a.title),String(b.fileName||b.title)));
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
