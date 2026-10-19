import {mediaInfo,parseFilename,readTags,normalize} from './core.js';
import {hashBlob} from './content-hash.js';

export const AUDIO_ACCEPT='.flac,.mp3,.m4a,.aac,.wav,.ogg,.oga,.opus,.aif,.aiff,audio/*';
const blockedFolder=/^(?:whatsapp(?:[ -].*)?|telegram(?:[ -].*)?|voice[ _-]?(?:notes|messages)?|recordings?|recorder|gravacoes|gravador|temp|tmp|cache)$/;
export function allowedRoot(name){return /^(music|download|downloads)$/i.test(String(name));}
export function unwantedPath(path){
  const parts=String(path).replace(/\\/g,'/').split('/').filter(Boolean).map(normalize);
  if(parts.some(part=>part.startsWith('.')||part==='..'||blockedFolder.test(part)))return true;
  const name=parts.at(-1)||'';
  return /(?:\.(?:tmp|part|temp|download|crdownload)$|^(?:ptt[-_]|aud[-_]\d{8}[-_].*wa|(?:voice|recording|gravacao)[-_ ]\d))/i.test(name);
}
export function eligibleAudio(file,{flacOnly=true,path=file.webkitRelativePath||file.name||'',directory=false,allowVideos=false,detectedFormat=null}={}){
  if(directory&&!allowedRoot(String(path).replace(/\\/g,'/').split('/')[0]))return false;
  if(unwantedPath(path))return false;
  if(detectedFormat)return !flacOnly||detectedFormat==='FLAC';
  const info=mediaInfo(file);
  return !!info&&(info.kind==='audio'||allowVideos&&info.kind==='video')&&(!flacOnly||info.format==='FLAC'||/^audio\/(?:x-)?flac$/i.test(info.mime));
}
export async function* walkMusicDirectory(handle,{signal,path=handle.name}={}){
  if(!allowedRoot(handle.name)&&path===handle.name)throw Error('Escolha a pasta Music ou Download para identificar suas músicas.');
  for await(const child of handle.values()){
    signal?.throwIfAborted();const next=`${path}/${child.name}`;
    if(unwantedPath(next))continue;
    if(child.kind==='directory')yield* walkMusicDirectory(child,{signal,path:next});
    else if(child.kind==='file')yield {file:await child.getFile(),path:next};
  }
}
const sizeOf=track=>Number(track.fileSize??track.file?.size)||0;
export async function collectMusic(source,{flacOnly=true,directory=false,allowVideos=false,linkLegacy=false,existing=[],fingerprint=async track=>track.contentHash||(track.file instanceof Blob?hashBlob(track.file):''),signal,onProgress=()=>{}}={}){
  const legacyByHash=new Map();
  const rememberLegacy=(track,hash)=>{if(!track.nativeSource&&hash&&!track.demo){const group=legacyByHash.get(hash)||[];if(!group.includes(track.id))group.push(track.id);legacyByHash.set(hash,group);}};
  for(const track of existing)rememberLegacy(track,track.contentHash);
  const tracks=[],hashes=new Set(existing.map(t=>t.contentHash).filter(Boolean)),uris=new Set(existing.map(t=>t.nativeSource?.uri).filter(Boolean));
  const pending=new Map();
  for(const track of existing)if(!track.demo&&!track.contentHash&&sizeOf(track)>0){const list=pending.get(sizeOf(track))||[];list.push(track);pending.set(sizeOf(track),list);}
  const stats={examined:0,found:0,duplicates:0,excluded:0,unreadable:0};
  for await(const item of source){
    signal?.throwIfAborted();stats.examined++;
    const file=item.file||{name:item.fileName,type:item.mime};const path=item.path||file.webkitRelativePath||file.name;
    if(!eligibleAudio(file,{flacOnly,path,directory:directory&&item.nativeSource?.provider!=='document',allowVideos,detectedFormat:item.formatVerified?item.format:null})){stats.excluded++;continue;}
    stats.found++;
    try{
      if(item.nativeSource?.uri&&uris.has(item.nativeSource.uri)&&!(linkLegacy&&existing.some(t=>!t.demo&&!t.nativeSource))){stats.duplicates++;continue;}
      const size=sizeOf(item)||file.size;
      for(const old of pending.get(size)||[]){
        signal?.throwIfAborted();
        try{const hash=await fingerprint(old,{signal});if(hash){hashes.add(hash);rememberLegacy(old,hash);}}catch(error){if(signal?.aborted||error.name==='AbortError')throw error;}
      }
      pending.delete(size);
      const contentHash=item.contentHash||await hashBlob(file,{signal});
      const legacyIds=linkLegacy&&item.nativeSource?(legacyByHash.get(contentHash)||[]):[];
      if(hashes.has(contentHash)&&!legacyIds.length){stats.duplicates++;continue;}
      const tags=item.nativeSource?item:await readTags(file);signal?.throwIfAborted();
      const fallback=parseFilename(file.name);
      const info=mediaInfo(file);if(/^audio\/(?:x-)?flac$/i.test(info.mime)){info.mime='audio/flac';info.format='FLAC';}
      tracks.push({...info,...tags,...item,legacyIds:legacyIds.length?legacyIds:undefined,file:item.file,path,contentHash,fileName:file.name,fileSize:size,title:tags.title||fallback.title,artist:tags.artist||fallback.artist,album:tags.album||'Seus arquivos',duration:Number(tags.duration)||0,cover:tags.cover||null});
      hashes.add(contentHash);if(item.nativeSource?.uri)uris.add(item.nativeSource.uri);
    }catch(error){if(signal?.aborted||error.name==='AbortError')throw error;stats.unreadable++;}
    finally{onProgress({...stats,ready:tracks.length});}
  }
  return {tracks,stats};
}

export function nativeDiscoveryAvailable(bridge=globalThis.OndaAndroid){return typeof bridge?.scanMusic==='function'&&typeof bridge?.resolveMusic==='function';}
export function createNativeDiscovery(bridge=globalThis.OndaAndroid){
  const jobs=new Map();
  globalThis.__ondaMusicDiscovery=event=>{
    const job=jobs.get(event.requestId);if(!job)return;
    if(event.type==='batch')job.items.push(...(event.items||[]));
    else if(event.type==='progress')job.onProgress(event);
    else {jobs.delete(event.requestId);job.cleanup();if(event.type==='error'){const error=Error(event.message||'Não foi possível ler suas músicas.');error.code=event.code;job.reject(error);}else job.resolve({items:job.items,...event});}
  };
  function request(action,args,{signal,onProgress=()=>{}}={}){
    return new Promise((resolve,reject)=>{
      const id=crypto.randomUUID();
      const abort=()=>{jobs.delete(id);bridge.cancelMusicScan(id);cleanup();reject(new DOMException('Identificação cancelada','AbortError'));};
      const cleanup=()=>signal?.removeEventListener('abort',abort);
      if(signal?.aborted){reject(new DOMException('Identificação cancelada','AbortError'));return;}
      jobs.set(id,{resolve,reject,items:[],onProgress,cleanup});signal?.addEventListener('abort',abort,{once:true});
      try{bridge[action](id,...args);}catch(error){jobs.delete(id);cleanup();reject(error);}
    });
  }
  return {inspect:(ids,options)=>request('inspectMusicFormats',[JSON.stringify(ids)],options),scan:(flacOnly,options)=>request('scanMusic',[flacOnly],options),scanFolder:(flacOnly,options)=>request('scanMusicFolder',[flacOnly],options),pickFiles:(flacOnly,videos,options)=>request('pickMusicFiles',[flacOnly,videos],options),resolve:(tracks,options)=>request('resolveMusic',[JSON.stringify(tracks.flatMap(t=>t.legacyIds?.length?t.legacyIds.map(id=>({token:t.token,id,expectedHash:t.contentHash})):t.token))],options)};
}
