import {mergeNativeFormat} from './android-format.js';
// Android stores references and small metadata. Audio/video Blobs are legacy only.
export const DIRECT_PROVIDERS=new Set(['mediastore','document-tree','document']);
export const isDirectTrack=track=>DIRECT_PROVIDERS.has(track?.nativeSource?.provider);
export function directRecord(entry,old=null){
  if(!isDirectTrack(entry))throw Error('Selecione o arquivo original pelo seletor do Android.');
  const {file,url,artwork,token,path,legacyIds,legacyLink,...details}=entry;
  const next={...details,addedAt:entry.addedAt||Date.now(),storageVersion:3,tagVersion:2,demo:false};
  if(old){
    if(!entry.legacyLink||!old.contentHash||old.contentHash!==entry.contentHash)throw Error('O original não corresponde à cópia antiga.');
    const {file:oldFile,url:oldUrl,artwork:oldArt,...preserved}=old;
    return mergeNativeFormat({...next,...preserved,nativeSource:entry.nativeSource,contentHash:entry.contentHash,fileName:entry.fileName,fileSize:entry.fileSize,lastModified:entry.lastModified,nativeArtwork:entry.nativeArtwork||old.nativeArtwork,storageLabel:entry.storageLabel,storageVersion:3},entry);
  }
  return next;
}
export async function commitDirectTracks(entries,{getTracks,persist,apply,commitLink=()=>{}}){
  let added=0,linked=0,duplicates=0,failed=0;
  for(const entry of entries){
    try{
      if(!isDirectTrack(entry))throw Error('A biblioteca Android aceita referências aos originais.');
      const old=getTracks().find(t=>t.id===entry.id);
      if(old&&!entry.legacyLink){duplicates++;continue;}
      if(entry.legacyLink&&(!old||isDirectTrack(old))){duplicates++;continue;}
      if(!old&&getTracks().some(t=>!t.demo&&(t.nativeSource?.uri===entry.nativeSource.uri||t.contentHash&&t.contentHash===entry.contentHash))){duplicates++;continue;}
      const record=directRecord(entry,old);
      // Never discard the legacy Blob or retire its private file before the transaction completes.
      await persist(record);await apply(record,old);
      if(old){linked++;try{await commitLink(record.id);}catch{ /* A later restore retries cleanup. */ }}else added++;
    }catch{failed++;}
  }
  return {added,linked,duplicates,failed};
}
