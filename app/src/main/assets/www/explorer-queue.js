// Session-only descriptors. This module never writes music records or audio bytes.
/** 1.0.3: miniatura do Android para uma música do índice (só no app; no navegador não há). */
export function explorerThumb(entry,native=true){const loc=entry?.location;if(!native||loc?.kind!=='media'||!/^\d{1,18}$/.test(String(loc.id??''))||!/^[a-z0-9_-]{1,40}$/.test(String(loc.volume||'')))return '';return `native-audio-thumb/${loc.volume}/${loc.id}.jpg?v=${encodeURIComponent([entry.size||0,entry.modified||0].join('|'))}`;}
export function shuffled(items,random=Math.random){const result=[...items];for(let i=result.length-1;i>0;i--){const j=Math.floor(random()*(i+1));[result[i],result[j]]=[result[j],result[i]];}return result;}
export function createExplorerQueue({preview,native=true,getTracks,onPlay,onError=()=>{},release=()=>{},random=Math.random,yieldTask=()=>new Promise(r=>setTimeout(r,0))}){
  let revision=0;
  const key=e=>e.uri||JSON.stringify(e.location);
  const record=(e,id)=>({id,title:e.title||String(e.name).replace(/\.[^.]+$/,''),artist:e.artist||'Artista desconhecido',album:e.album||'',duration:Number(e.duration)||0,fileName:e.name,format:String(e.name).split('.').pop().toUpperCase(),mime:e.mime,fileSize:e.size,kind:'audio',preview:true,storageLabel:'No aparelho',artwork:native?`native-art/${id}.jpg?v=${encodeURIComponent([e.size||0,e.modified||0].join('|'))}`:undefined});
  return {
    cancel(){revision++;},
    async play({entries,chosen=null,shuffle=false,origin='Pasta',loadEntries=null,trace=null}){
      const mine=++revision,sessionId='folder-'+mine,live=()=>mine===revision;
      let ordered=entries.filter(e=>e.audio&&!e.directory),resolved=new Map(),pendingIds=new Set(),first=chosen||(!loadEntries&&shuffle?shuffled(ordered,random)[0]:ordered[0]);
      const library=new Map(getTracks().filter(t=>!t.demo&&!t.external&&t.nativeSource?.uri&&(!t.availability||t.availability==='available')).map(t=>[t.nativeSource.uri,t]));
      const resolve=async rows=>{
        const missing=rows.filter(e=>!library.has(e.uri)&&!resolved.has(key(e)));
        if(missing.length){if(!preview)throw Error('Atualize o APK para ouvir sem adicionar.');const response=await preview(missing.map(e=>({location:e.location})),trace?.token||'');for(const id of response.ids||[])if(id)pendingIds.add(id);if(!live()){release([...pendingIds]);pendingIds.clear();return;}missing.forEach((e,i)=>{if(response.ids?.[i])resolved.set(key(e),record(e,response.ids[i]));});}
        for(const e of rows)if(library.has(e.uri))resolved.set(key(e),library.get(e.uri));
      };
      const publish=(initial=false)=>{
        if(!live())return false;
        const list=ordered.map(e=>resolved.get(key(e))).filter(Boolean),baseOrder=base.map(e=>resolved.get(key(e))?.id).filter(Boolean);
        if(onPlay(list,resolved.get(key(first))?.id,{sessionId,initial,shuffle,origin,baseOrder,...(initial&&trace?{trace}:{})})===false){revision++;release([...pendingIds]);pendingIds.clear();return false;}pendingIds.clear();return true;
      };
      let base=ordered;
      try{
        // Shuffle needs the complete lightweight set to avoid bias toward the first streamed page.
        if(shuffle&&loadEntries){ordered=await loadEntries();if(!live())return;ordered=ordered.filter(e=>e.audio&&!e.directory);base=[...ordered];ordered=shuffled(ordered,random);first=ordered[0];}
        else if(shuffle){base=[...ordered];ordered=shuffled(ordered,random);first=ordered[0];}
        if(!first){onError('Esta pasta não tem áudios disponíveis.');return;}
        await resolve([first]);if(!live())return;if(!resolved.has(key(first)))throw Error('Não foi possível abrir esta música.');
        if(!ordered.some(e=>key(e)===key(first)))ordered=[first,...ordered];
        if(!publish(true))return;
        if(loadEntries&&!shuffle){ordered=(await loadEntries()).filter(e=>e.audio&&!e.directory);if(!live())return;if(!ordered.some(e=>key(e)===key(first)))ordered.unshift(first);base=[...ordered];}
        // Resolve the upcoming songs before earlier songs, while publishing in the captured order.
        const at=ordered.findIndex(e=>key(e)===key(first)),todo=[...ordered.slice(at+1),...ordered.slice(0,at)];
        for(let i=0;i<todo.length;i+=40){await resolve(todo.slice(i,i+40));if(!live()||!publish())return;await yieldTask();}
        if(live())publish();
      }catch(error){release([...pendingIds]);if(live())onError(error.message||'Não foi possível preparar a fila desta pasta.');}
    }
  };
}
