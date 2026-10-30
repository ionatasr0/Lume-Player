import {isDirectTrack} from './android-library.js';

const tagFields=['title','artist','album','albumArtist','trackNumber','discNumber','genre'];
export function mergeLibraryRecord(entry,old=null){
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
export const visibleLibraryTracks=(tracks,flacOnly)=>!flacOnly&&tracks.every(track=>!track.availability||track.availability==='available')?tracks:tracks.filter(track=>(!track.availability||track.availability==='available')&&(!flacOnly||track.format==='FLAC'));

/** One pass, indexing only this batch's keys; memory follows batch size, not collection size. */
export function planLibraryBatch(entries,tracks,toRecord){
  if(!entries.length)return [];
  const byId=new Map(),byHash=new Map(),seen=new Set(),updates=[];
  const requestedIds=new Set(entries.map(entry=>entry.id)),requestedHashes=new Set(entries.map(entry=>entry.contentHash).filter(Boolean));
  for(const track of tracks){
    if(requestedIds.has(track.id)&&!byId.has(track.id))byId.set(track.id,track);
    if(!track.demo&&track.contentHash&&requestedHashes.has(track.contentHash)&&!byHash.has(track.contentHash))byHash.set(track.contentHash,track);
  }
  for(const entry of entries){
    if(seen.has(entry.id))continue;seen.add(entry.id);
    const old=byId.get(entry.id)||byHash.get(entry.contentHash);
    const record=mergeLibraryRecord(entry,old);if(!record)continue;
    if(old&&JSON.stringify(toRecord(old))===JSON.stringify(record))continue;
    updates.push({record,old});
  }
  return updates;
}

export function createLibraryBridge(native=globalThis.OndaAndroid,automatic={}){
  if(!native||typeof native.libraryStatus!=='function'||typeof native.syncLibrary!=='function')return null;
  const jobs=new Map();let serial=0,tail=Promise.resolve(),autoTail=Promise.resolve();
  globalThis.__ondaLibraryEvent=message=>{
    const job=jobs.get(message?.requestId);
    const unsolicited=message?.requestId==='catalog-auto';
    if(!job&&!unsolicited)return;
    if(message.type==='progress')(job?.progress||automatic.progress)?.(message);
    if(message.type==='batch'){
      const apply=async()=>{
        const consume=job?.batch||automatic.batch;
        if(!consume)throw Error('Biblioteca ainda não preparada para receber atualizações.');
        await consume(message.items||[]);
        if(message.sequence)native.acknowledgeLibraryChanges?.(message.startSequence?`${message.startSequence}:${message.sequence}`:String(message.sequence));
      };
      const next=tail.catch(()=>{}).then(apply);next.catch(()=>{});tail=next;
      if(job){job.received=true;job.tail=job.tail.then(()=>next);job.tail.catch(()=>{});}
      else {autoTail=autoTail.then(()=>next);autoTail.catch(()=>{});}
    }
    if(message.type==='done'||message.type==='error'){
      if(job){
        jobs.delete(message.requestId);
        job.tail.then(()=>message.type==='done'?job.resolve({...message,received:job.received}):job.reject(Error(message.message||'Não foi possível atualizar a biblioteca.')),job.reject);
      }else{
        autoTail.then(()=>message.type==='done'?automatic.complete?.(message):automatic.error?.(Error(message.message)),error=>automatic.error?.(error));
        autoTail=Promise.resolve();
      }
    }
  };
  function request(method,args=[],{batch,progress}={}){
    return new Promise((resolve,reject)=>{
      const id='library-'+Date.now().toString(36)+'-'+(++serial);
      jobs.set(id,{resolve,reject,batch,progress,tail:Promise.resolve()});
      try{native[method](id,...args);}catch(error){jobs.delete(id);reject(error);}
    });
  }
  return {status:()=>request('libraryStatus'),add:()=>request('addLibraryFolder'),remove:uri=>request('removeLibraryFolder',[uri]),restore:uri=>request('restoreLibraryFolder',[uri]),configure:(automatic,recursive)=>request('configureLibrary',[automatic,recursive]),sync:(force,launch,handlers)=>request('syncLibrary',[force,launch],handlers),cancel:()=>native.cancelLibrarySync?.()};
}

export function setupLibraryEngine({ready,onBatch,onComplete,onFilter,notify,document:doc=globalThis.document}){
  const $=id=>doc.getElementById('library-engine-'+id),bridge=createLibraryBridge(globalThis.OndaAndroid,{batch:async items=>{await ready();await onBatch(items);},complete:()=>{if(!closed)onComplete?.();},error:e=>{if(!closed)message(e.message,true);}});
  let status=null,busy=false,closed=false,flacOnly=false;
  try{flacOnly=localStorage.getItem('onda:library-flac')==='true';}catch{}
  $('flac').checked=flacOnly;
  $('flac').addEventListener('change',()=>{flacOnly=$('flac').checked;try{localStorage.setItem('onda:library-flac',String(flacOnly));}catch{}onFilter(flacOnly);});
  const message=(text,error=false)=>{$('message').textContent=text;$('message').classList.toggle('is-error',error);};
  function render(){
    $('add').disabled=busy||!bridge;$('sync').disabled=busy||!bridge;
    $('automatic').disabled=busy||!bridge;$('recursive').disabled=busy||!bridge;
    $('cancel').hidden=!busy;$('progress').hidden=!busy;
    $('folders').replaceChildren();
    if(!status?.folders?.length){const p=doc.createElement('p');p.className='library-folder-empty';p.textContent='Adicione as pastas onde você guarda suas músicas, no aparelho ou no cartão SD.';$('folders').append(p);}
    for(const folder of status?.folders||[]){
      const row=doc.createElement('div');row.className='library-folder';
      const info=doc.createElement('span'),name=doc.createElement('strong'),detail=doc.createElement('small');
      name.textContent=folder.name||'Pasta de músicas';detail.textContent=folder.error||`${folder.count||0} músicas identificadas`;
      if(folder.state!=='available'&&folder.state!=='pending')detail.className='is-error';info.append(name,detail);
      const remove=doc.createElement('button');remove.type='button';remove.textContent='Remover';remove.disabled=busy;remove.setAttribute('aria-label',`Remover ${folder.name} da sincronização`);
      remove.addEventListener('click',async()=>{try{const result=await bridge.remove(folder.uri);setStatus(result.status);message('Pasta removida da sincronização. As músicas cadastradas, playlists e favoritos foram mantidos.');}catch(e){message(e.message,true);}});
      row.append(info,remove);$('folders').append(row);
    }
    if(status){$('automatic').checked=status.automatic;$('recursive').checked=status.recursive;$('summary').textContent=`${status.count||0} músicas identificadas · ${status.folders?.length||0} pastas`;$('last').textContent=status.lastSync?'Última atualização: '+new Date(status.lastSync).toLocaleString('pt-BR'):'Biblioteca ainda não atualizada.';}
  }
  function setStatus(value){if(value)status=value;render();}
  async function refresh(){if(!bridge)return;const r=await bridge.status();setStatus(r.status);}
  async function sync(force=false,launch=false){
    await ready();if(!bridge||busy||closed)return;busy=true;render();message('Conferindo músicas e pastas autorizadas…');
    try{
      const r=await bridge.sync(force,launch,{batch:onBatch,progress:p=>{message(`${p.processed||0} arquivos verificados · ${p.reused||0} sem alterações · ${p.changed||0} novos ou atualizados`);}});
      setStatus(r.status);
      if(!r.skipped||r.received){onComplete?.();message(`Atualização concluída: ${r.examined||0} arquivos verificados; ${r.reused||0} sem reprocessar.${r.errors?' '+r.errors+' erros de leitura. Confira as pastas e as permissões.':''}`,!!r.errors);}
      else if(!force)message(!status?.automatic?'Atualização automática desativada. Use Atualizar biblioteca quando desejar.':status?.folders?.length?'Atualização automática ativa. Nova conferência ao retornar após cinco minutos.':'Escolha uma pasta para começar.');
    }catch(e){message(e.message,true);try{await refresh();}catch{}}
    finally{busy=false;render();}
  }
  $('add').addEventListener('click',async()=>{if(!bridge||busy)return;busy=true;render();message('Escolha e autorize uma pasta no seletor do Android.');try{const r=await bridge.add();setStatus(r.status);busy=false;await sync(true);}catch(e){message(e.message,true);}finally{busy=false;render();}});
  $('sync').addEventListener('click',()=>sync(true));
  $('cancel').addEventListener('click',()=>{bridge?.cancel();message('Interrompendo a atualização…');});
  for(const id of ['automatic','recursive'])$(id).addEventListener('change',async()=>{try{const r=await bridge.configure($('automatic').checked,$('recursive').checked);setStatus(r.status);message(id==='recursive'?'Preferência salva. Atualize a biblioteca para conferir as subpastas.':'Preferência de atualização automática salva.');}catch(e){message(e.message,true);}});
  globalThis.__ondaLibraryResume=()=>sync(false,false);
  // Configurações 2.0 (Kotlin) reads the same status and drives the same actions.
  globalThis.__ondaLibraryEngine={get status(){return status;},get busy(){return busy;},message:()=>$('message').textContent||'',
    remove:async uri=>{if(!bridge)return;try{const r=await bridge.remove(uri);setStatus(r.status);message('Pasta excluída da biblioteca. As músicas cadastradas, playlists e favoritos foram mantidos.');}catch(e){message(e.message,true);}},
    restore:async uris=>{if(!bridge)return;for(const uri of uris){try{const r=await bridge.restore(uri);setStatus(r.status);}catch(e){message(e.message,true);}}await sync(true);}};
  doc.addEventListener('visibilitychange',()=>{if(!doc.hidden)sync(false,false);});
  render();onFilter(flacOnly);
  if(bridge)ready().then(refresh).then(()=>sync(false,true)).catch(e=>message(e.message,true));
  else message('A biblioteca por pastas exige a integração nativa do APK Android. A seleção manual existente continua disponível.',true);
  return {sync,refresh,get flacOnly(){return flacOnly;},get busy(){return busy;},destroy(){closed=true;bridge?.cancel();}};
}
