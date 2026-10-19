// Technical values from the native, read-only signature probe.
const technical=['format','mime','kind','sampleRate','channels','bitDepth','formatVerified','nativeFormatVersion'];
export function mergeNativeFormat(track,metadata){
  if(!metadata?.formatVerified||!['FLAC','MP3'].includes(metadata.format))return track;
  const next={...track};
  for(const key of technical)delete next[key];
  for(const key of technical)if(metadata[key]!==undefined)next[key]=metadata[key];
  return next;
}
