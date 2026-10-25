import {isDirectTrack} from './android-library.js';

const tagFields=['title','artist','album','albumArtist','trackNumber','discNumber','genre'];
export function mergePreservedRecord(entry,old=null){
  if(!isDirectTrack(entry)||old&&!isDirectTrack(old))return null;
  const {file,url,artwork,token,...incoming}=entry;
  const tags=Object.fromEntries(tagFields.map(key=>[key,incoming[key]]));
  const record={...incoming,id:old?.id||incoming.id,demo:false,kind:incoming.kind||'audio',addedAt:old?.addedAt||Date.now(),tagVersion:2,storageVersion:3,color:old?.color||0,_libraryTags:tags};
  if(old){
    const {file:discard,url:oldURL,artwork:oldArtwork,...preserved}=old;
    Object.assign(record,{...preserved,...record});
    for(const field of tagFields)if(old.metadataEditedAt||old._libraryTags&&old[field]!==old._libraryTags[field])record[field]=old[field];
    record.metadataEditedAt=old.metadataEditedAt;
    for(const key of ['bitDepth','sampleRate','channels'])if(incoming[key]===undefined)delete record[key];
    if(old.cover)record.cover=old.cover;
  }
  return record;
}
export const availableMedia=(tracks,flacOnly)=>!flacOnly&&tracks.every(track=>!track.availability||track.availability==='available')?tracks:tracks.filter(track=>(!track.availability||track.availability==='available')&&(!flacOnly||track.format==='FLAC'));

