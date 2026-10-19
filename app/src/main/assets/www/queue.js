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
