// Navigation only: this module never owns media, playback state or a transport.
export function setupQueuePages({viewport,pages,buttons,motionEnabled=()=>true,onChange=()=>{}}){
  let active='player',animation=null,serial=0;
  function render(){
    for(const id of ['player','queue']){pages[id].inert=id!==active;pages[id].setAttribute('aria-hidden',String(id!==active));}
    onChange(active);
  }
  function settle(){animation?.cancel();animation=null;pages.queue.removeAttribute('data-transitioning');}
  function show(id,{animate=true,focus=false}={}){
    if(!['player','queue'].includes(id))return false;
    const changed=active!==id,shouldFocus=focus||changed&&pages[active].contains?.(globalThis.document?.activeElement);
    const token=++serial;settle();active=id;render();
    if(changed&&animate&&motionEnabled()&&pages.queue.animate){
      pages.queue.setAttribute('data-transitioning','true');
      animation=pages.queue.animate(id==='queue'?[{transform:'translateY(100%)',opacity:.85},{transform:'translateY(0)',opacity:1}]:[{transform:'translateY(0)',opacity:1},{transform:'translateY(100%)',opacity:.85}],{duration:200,easing:'cubic-bezier(.2,.7,.2,1)'});
      animation.finished.then(()=>{if(token===serial)settle();}).catch(()=>{});
    }
    if(shouldFocus)(id==='queue'?buttons.find(b=>b.dataset.playerPage==='player'):buttons.find(b=>b.id==='player-queixo'))?.focus({preventScroll:true});
    return changed;
  }
  for(const button of buttons)button.addEventListener('click',()=>show(button.dataset.playerPage,{focus:true}));
  render();
  return {get active(){return active;},show,refresh(){++serial;settle();render();}};
}

export function nextQueueTrack(queue,currentId,repeat,tracks){
  const index=queue.indexOf(currentId);
  // Match automatic advancement in the existing engine, including repeat-one.
  const id=repeat==='one'&&index>=0?currentId:index<0?queue[0]:queue[index+1]||(repeat==='all'?queue[0]:null);
  return id?tracks.find(track=>track.id===id)||null:null;
}
export function renderQueixo(root,track){
  const label=root.querySelector('[data-queixo-label]'),title=root.querySelector('[data-queixo-title]'),artist=root.querySelector('[data-queixo-artist]'),cover=root.querySelector('img');
  label.textContent=track?'PRÓXIMA FAIXA':'FIM DA FILA';title.textContent=track?.title||'';artist.textContent=track?.artist||'';
  cover.hidden=!track;title.hidden=!track;artist.hidden=!track;
  if(track){cover.src=track.artwork||'assets/icon-512.png';}else cover.removeAttribute('src');
  root.dataset.empty=String(!track);root.setAttribute('aria-label',track?`PRÓXIMA FAIXA: ${track.title}, ${track.artist}. Abrir Próximas músicas.`:'FIM DA FILA. Abrir Próximas músicas.');
}

/** Read-only view of the queue. Order and provenance are never inferred or rewritten. */
export function queuePresentation(ids,tracks,currentId,manualIds=[]){
  const byId=new Map(tracks.map(t=>[t.id,t])),valid=ids.filter(id=>byId.has(id));
  const index=valid.indexOf(currentId),next=index<0?valid:valid.slice(index+1);
  const marked=new Set(manualIds),manual=next.filter(id=>marked.has(id)),automatic=next.filter(id=>!marked.has(id));
  const folders=automatic.map(id=>{
    const source=byId.get(id)?.nativeSource;
    if(source?.provider==='mediastore'&&typeof source.relativePath==='string')return `${source.volume||''}|${source.relativePath.replace(/\/+$/,'')}`;
    if(source?.provider==='document-tree'&&source.documentId?.includes('/'))return `${source.treeUri||''}|${source.documentId.slice(0,source.documentId.lastIndexOf('/'))}`;
    return null;
  });
  const common=folders.length&&folders[0]&&folders.every(f=>f===folders[0])?folders[0]:null;
  const path=common?.slice(common.indexOf('|')+1),folder=path?.split('/').filter(Boolean).at(-1)?.split(':').at(-1)||null;
  return {current:byId.get(currentId)||null,next,manual,automatic,previous:index>0?valid.slice(0,index):[],folder};
}

/** Sidecar for web presentation only. No track/source objects or transport data. */
export function manualQueueSnapshot(ids,manualIds){
  const queue=[...new Set(ids.filter(id=>typeof id==='string'))],known=new Set(queue);
  return {version:1,queue,manual:[...new Set(manualIds.filter(id=>typeof id==='string'&&known.has(id)))]};
}
export function restoreManualQueue(record,ids){
  if(record?.version!==1||!Array.isArray(record.queue)||!Array.isArray(record.manual))return [];
  if(record.queue.some(id=>typeof id!=='string')||record.manual.some(id=>typeof id!=='string'))return [];
  const current=new Set(ids),stored=new Set(record.queue);
  if(stored.size!==record.queue.length||current.size!==stored.size||[...current].some(id=>!stored.has(id)))return [];
  return manualQueueSnapshot(ids,record.manual).manual;
}
