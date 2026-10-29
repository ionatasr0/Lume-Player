export function cleanQueue(ids,tracks){
  const available=new Set(tracks.map(track=>track.id));
  return [...new Set(Array.isArray(ids)?ids.filter(id=>typeof id==='string'&&available.has(id)):[])];
}
export function restoreQueue(saved,tracks){
  const explicit=Array.isArray(saved.queue);
  const queue=cleanQueue(explicit?saved.queue:tracks.filter(track=>!track.demo).map(track=>track.id),tracks);
  const baseQueue=cleanQueue(Array.isArray(saved.baseQueue)?saved.baseQueue:queue,tracks).filter(id=>queue.includes(id));
  for(const id of queue)if(!baseQueue.includes(id))baseQueue.push(id);
  const selected=tracks.find(track=>track.id===saved.currentId);
  const currentId=selected&&(!selected.demo||explicit)?selected.id:queue[0]||null;
  return {queue,baseQueue,currentId,shuffle:explicit&&saved.shuffle===true};
}
export function removeFromQueue(ids,id){return ids.filter(value=>value!==id);}
export function moveInQueue(ids,id,{direction=0,targetId=null,after=false}={}){
  if(!ids.includes(id))return [...ids];
  const original=ids.indexOf(id),rest=ids.filter(value=>value!==id);
  let to=direction?original+direction:rest.indexOf(targetId)+(after?1:0);
  if(!direction&&(targetId===id||!rest.includes(targetId)))return [...ids];
  to=Math.max(0,Math.min(rest.length,to));rest.splice(to,0,id);return rest;
}
export function addToQueue(ids,id,{currentId=null,next=false}={}){
  const rest=ids.filter(value=>value!==id);
  const position=next?Math.max(0,rest.indexOf(currentId)+1):rest.length;
  rest.splice(position,0,id);return rest;
}
export function playbackContext(ids,tracks,chosenId){
  const byId=new Map(tracks.map(track=>[track.id,track]));
  return cleanQueue(ids,tracks).filter(id=>!byId.get(id).demo||id===chosenId);
}

// Operação Labs 29/10 — aleatório com histórico real.
// A fila embaralhada guarda, antes da faixa atual, o que já tocou nesta sessão; o Anterior anda para trás
// por ali e nunca sorteia de novo nem salta para o fim da fila (o que deixava "nada a seguir").
const shuffled=(items,random)=>{const out=[...items];for(let i=out.length-1;i>0;i--){const j=Math.floor(random()*(i+1));[out[i],out[j]]=[out[j],out[i]];}return out;};
/** Ligar o aleatório: [já tocadas (ordem em que tocaram), atual, resto embaralhado]. Sem atual na fila, só embaralha. */
export function shuffledQueue(ids,currentId,played=[],random=Math.random){
  const pool=[...new Set(Array.isArray(ids)?ids:[])];
  if(!pool.includes(currentId))return shuffled(pool,random);
  const before=[];
  for(const id of Array.isArray(played)?played:[]){
    if(id===currentId||!pool.includes(id))continue;
    const at=before.indexOf(id);if(at>=0)before.splice(at,1);before.push(id);
  }
  return [...before,currentId,...shuffled(pool.filter(id=>id!==currentId&&!before.includes(id)),random)];
}
/**
 * Anterior. Sequencial: igual a nextId(-1) (volta ao fim no começo da fila, como antes).
 * Aleatório: a faixa de trás é o histórico; no começo não há o que voltar (null = recomeçar a atual),
 * exceto com Repetir tudo quando a última da fila foi mesmo a que tocou antes.
 */
export function previousInQueue(queue,currentId,{shuffle=false,repeat='off',lastPlayed=null}={}){
  if(!Array.isArray(queue)||!queue.length)return null;
  const index=queue.indexOf(currentId);
  if(index<0)return queue[0];
  if(index>0)return queue[index-1];
  if(!shuffle)return queue[queue.length-1];
  if(repeat==='all'&&queue.length>1&&lastPlayed===queue[queue.length-1])return queue[queue.length-1];
  return null;
}
/** Pular adiante no aleatório: a escolhida passa a vir logo depois da que tocava (o Anterior volta para ela). */
export function followInShuffle(queue,fromId,toId){
  const from=queue.indexOf(fromId),to=queue.indexOf(toId);
  if(from<0||to<=from+1)return [...queue];
  const rest=queue.filter(id=>id!==toId);rest.splice(rest.indexOf(fromId)+1,0,toId);return rest;
}
/** Histórico da sessão de reprodução (ids, mais recente por último), limitado. */
export function rememberPlayed(played,id,limit=200){
  if(typeof id!=='string'||!id)return [...played];
  const out=played[played.length-1]===id?[...played]:[...played,id];
  return out.length>limit?out.slice(out.length-limit):out;
}
