// Storage adapter for the existing web library. Player tools themselves run in Kotlin.
const bridge=()=>globalThis.OndaAndroid;
function call(operation,data={}){const result=JSON.parse(bridge().playerLibrary(operation,JSON.stringify(data)));if(!result.ok)throw Error(result.message||'Não foi possível guardar as playlists.');return result;}
export const nativePlaylists=()=>typeof bridge()?.playerLibrary==='function';
async function encode(record){
 const {cover,...value}=record;
 if(cover instanceof Blob){const bytes=new Uint8Array(await cover.arrayBuffer());let binary='';for(let i=0;i<bytes.length;i+=8192)binary+=String.fromCharCode(...bytes.subarray(i,i+8192));value.coverData=`data:${cover.type||'image/jpeg'};base64,${btoa(binary)}`;}
 return value;
}
function decode(record){const {coverData,...value}=record;if(coverData){const [header,body]=coverData.split(',');const binary=atob(body);value.cover=new Blob([Uint8Array.from(binary,c=>c.charCodeAt(0))],{type:header.slice(5,-7)});}else value.cover=null;return value;}
export function readNativePlaylists(){let offset=0,records=[],more=true;while(more){const result=call('list',{offset,limit:20});records.push(...result.records.map(decode));more=result.more;offset+=20;}return records;}
// UI projection of tracks already committed by Kotlin. This never performs the native save.
export function readNativePlaylistTracks(){let offset=0,records=[],more=true;while(more){const result=call('native-tracks',{offset,limit:100});records.push(...result.records);more=result.more;offset+=100;}return records;}
export async function migrateNativePlaylists(records){
 if(!nativePlaylists())return records;
 let shifts={};try{shifts=JSON.parse(globalThis.localStorage?.getItem('onda:lyrics-shift')||'{}');}catch{}call('lyrics-import',{shifts});
 if(!call('status').ready){const token=crypto.randomUUID();call('begin',{token,count:records.length});for(const record of records)call('import',{token,record:await encode(record)});call('commit',{token});}
 return readNativePlaylists();
}
export async function persistNativePlaylist(record){return decode(call('put',{record:await encode(record)}).record);}
export const deleteNativePlaylist=id=>call('delete',{id});
export const forgetNativePlaylistTrack=id=>{if(nativePlaylists())call('remove-track',{id});};
let pending=0,lastCatalog='';
export function syncPlayerCatalog(tracks){
 if(!nativePlaylists())return;clearTimeout(pending);
 pending=setTimeout(()=>{const records=tracks.filter(t=>t.kind!=='video').map(t=>Object.fromEntries(['id','title','artist','album','duration','format','mime','sampleRate','bitDepth','channels','fileName','fileSize','lastModified','path','nativeSource','contentHash','favorite','demo','external','preview','asset'].map(k=>[k,k==='asset'&&t.demo?t.url:t[k]]).filter(([,v])=>v!==undefined)));try{const raw=JSON.stringify(records);if(raw===lastCatalog)return;call('catalog',{records});lastCatalog=raw;}catch(error){console.warn(error.message);}},250);
}

export function syncPlayerSelection(track){if(!track||!bridge()?.nativePlayerSelection)return;const fields=['id','title','artist','album','duration','format','sampleRate','bitDepth','channels','fileName','fileSize','lastModified','nativeSource','path','demo'];const value=Object.fromEntries(fields.map(k=>[k,track[k]]).filter(([,v])=>v!==undefined));if(track.demo)value.asset=track.url;bridge().nativePlayerSelection(JSON.stringify(value));}

export function readNativePlaylistsWithoutLegacy(){if(!call('status').ready)throw Error('Não foi possível ler as playlists antigas. A importação foi adiada e os dados foram mantidos.');return readNativePlaylists();}

