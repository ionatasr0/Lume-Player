// Onda 0.14.2.4 — músicas removidas não voltam sozinhas.
// Antes: ao remover, a próxima atualização da biblioteca (pastas ou "Todo o aparelho") achava o arquivo
// de novo e ele voltava sem capa (a capa guardada já tinha sido apagada). Agora o Onda lembra o que você
// removeu (id, conteúdo e endereço do arquivo) e as buscas pulam essas músicas. Dá para trazer de volta
// em Configurações → Músicas removidas. O arquivo original nunca é apagado.

const KEY='onda:removed',LIMIT=5000;

export function loadRemoved(storage=globalThis.localStorage){
  try{const value=JSON.parse(storage?.getItem(KEY)||'[]');return Array.isArray(value)?value.filter(x=>x&&typeof x.id==='string'):[];}catch{return [];}
}
function save(list,storage){try{storage?.setItem(KEY,JSON.stringify(list.slice(-LIMIT)));return true;}catch{return false;}}

/** Guarda o que identifica a música mesmo se o id mudar: hash do conteúdo e endereço do original. */
export function rememberRemoved(track,storage=globalThis.localStorage){
  if(!track?.id||track.demo)return loadRemoved(storage);
  const list=loadRemoved(storage).filter(x=>x.id!==track.id);
  list.push({id:track.id,contentHash:track.contentHash||'',uri:track.nativeSource?.uri||'',title:String(track.title||'').slice(0,120),artist:String(track.artist||'').slice(0,120),at:Date.now()});
  save(list,storage);return list;
}
export function isRemoved(list,entry){
  if(!entry||!list?.length)return false;
  const hash=entry.contentHash||'',uri=entry.nativeSource?.uri||'';
  return list.some(x=>x.id===entry.id||(hash&&x.contentHash===hash)||(uri&&x.uri===uri));
}
export const withoutRemoved=(entries,list)=>list?.length?entries.filter(entry=>!isRemoved(list,entry)):entries;
/** Traz tudo de volta (as próximas buscas voltam a encontrar). */
export function clearRemoved(storage=globalThis.localStorage){try{storage?.removeItem(KEY);}catch{}return [];}
