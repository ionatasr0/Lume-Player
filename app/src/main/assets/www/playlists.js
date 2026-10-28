import {normalize} from './core.js';

export function cleanPlaylist(record, availableIds = null) {
  const name=String(record?.name || '').trim().slice(0,80);
  if(!record || typeof record.id!=='string' || !name)return null;
  const trackIds=[...new Set(Array.isArray(record.trackIds) ? record.trackIds.filter(id=>typeof id==='string' && (!availableIds || availableIds.has(id))) : [])];
  // 0.200 b3: capa do Onda (arte azul com o nome da playlist). Só entra quando foi escolhida.
  const template=typeof record.coverTemplate==='string'&&/^[a-z][a-z-]{1,29}$/.test(record.coverTemplate)?record.coverTemplate:null;
  return {...(Number.isSafeInteger(record.nativeRevision)?{nativeRevision:record.nativeRevision}:{}),id:record.id,name,trackIds,cover:record.cover instanceof Blob ? record.cover : null,...(template?{coverTemplate:template}:{}),createdAt:Number(record.createdAt)||Date.now(),updatedAt:Number(record.updatedAt)||Date.now()};
}

export function selectPlaylistTracks(playlist,tracks,query='') {
  const byId=new Map(tracks.map(track=>[track.id,track]));
  const search=normalize(query).trim();
  return (playlist?.trackIds || []).map(id=>byId.get(id)).filter(track=>track && (!search || normalize(`${track.title} ${track.artist} ${track.album}`).includes(search)));
}

export function editPlaylistTracks(ids,id,action) {
  const next=[...new Set(ids)];
  const index=next.indexOf(id);
  if(action==='add' && index===-1)next.push(id);
  if(action==='remove' && index!==-1)next.splice(index,1);
  const offset=action==='up' ? -1 : action==='down' ? 1 : 0;
  if(offset && index!==-1 && index+offset>=0 && index+offset<next.length)[next[index],next[index+offset]]=[next[index+offset],next[index]];
  return next;
}

// Store a small, cropped image rather than the original multi-megabyte photo.
export async function preparePlaylistCover(file) {
  if(!file || !/^image\/(jpeg|png|webp|gif|avif)$/i.test(file.type))throw new Error('Escolha uma imagem JPG, PNG, WebP, GIF ou AVIF.');
  if(file.size>12*1024*1024)throw new Error('Escolha uma imagem com até 12 MB.');
  const url=URL.createObjectURL(file);
  try {
    const image=new Image();
    await new Promise((resolve,reject)=>{image.onload=resolve;image.onerror=()=>reject(new Error('Não foi possível abrir essa imagem.'));image.src=url;});
    const side=Math.min(image.naturalWidth,image.naturalHeight);
    if(!side)throw new Error('Essa imagem não tem um tamanho válido.');
    const canvas=document.createElement('canvas');canvas.width=canvas.height=Math.min(640,side);
    const context=canvas.getContext('2d');
    if(!context)throw new Error('Não foi possível preparar a capa neste navegador.');
    context.drawImage(image,(image.naturalWidth-side)/2,(image.naturalHeight-side)/2,side,side,0,0,canvas.width,canvas.height);
    const cover=await new Promise(resolve=>canvas.toBlob(resolve,'image/jpeg',.88));
    if(!cover)throw new Error('Não foi possível preparar essa capa.');
    return cover;
  } finally {URL.revokeObjectURL(url);}
}
