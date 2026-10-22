import {AUDIO_ACCEPT,collectMusic,walkMusicDirectory,nativeDiscoveryAvailable,createNativeDiscovery} from './music-discovery.js';
import {formatTime} from './core.js';

export function setupMusicDiscovery({ready,getTracks,fingerprint,onConfirm,notify}){
  const native=nativeDiscoveryAvailable()?createNativeDiscovery():null;
  const nativeFiles=!!native&&typeof globalThis.OndaAndroid?.pickMusicFiles==='function';
  const nativeFolders=!!native&&typeof globalThis.OndaAndroid?.scanMusicFolder==='function';
  const dialog=document.createElement('dialog');dialog.className='discovery-dialog';dialog.id='music-discovery-dialog';
  dialog.setAttribute('aria-labelledby','discovery-title');
  dialog.innerHTML=`<div class="discovery-header"><div><p class="eyebrow">SEU SOM, EM LOTE</p><h2 id="discovery-title">Identificar músicas</h2></div><button type="button" class="icon-button" id="discovery-close" aria-label="Fechar identificação"><svg><use href="#i-close"/></svg></button></div>
    <p id="discovery-environment"></p><div class="discovery-scope"><svg aria-hidden="true"><use href="#i-library"/></svg><span><strong>Music + Download</strong><small>Inclui subpastas acessíveis. Pastas de mensagens, gravações e temporários ficam de fora.</small></span></div>
    <label class="discovery-filter"><input type="checkbox" id="discovery-flac" checked><span><strong>Filtrar FLAC</strong><small>Identificar somente FLAC. Desmarque para buscar outros formatos de áudio.</small></span></label>
    <div class="discovery-actions"><button type="button" class="primary-button" id="discovery-native">Buscar no aparelho</button><button type="button" class="subtle-button" id="discovery-sd" hidden>Escolher pasta do SD</button><button type="button" class="subtle-button" id="discovery-folder">Escolher pasta</button><button type="button" class="subtle-button" id="discovery-files">Escolher arquivos</button></div>
    <p class="discovery-hint" id="discovery-hint"></p><div id="discovery-status" role="status" aria-live="polite">Escolha onde procurar. Nada será adicionado sem sua confirmação.</div><progress id="discovery-progress" aria-label="Identificando músicas" hidden></progress><button type="button" class="subtle-button" id="discovery-cancel" hidden>Cancelar busca</button>
    <section id="discovery-review" hidden aria-label="Revisar músicas encontradas"><div class="discovery-review-heading"><label><input type="checkbox" id="discovery-all" checked> Selecionar todas</label><span id="discovery-selection"></span></div><div id="discovery-results" class="discovery-results" role="group" aria-label="Músicas para adicionar"></div><button type="button" class="subtle-button" id="discovery-more" hidden>Mostrar mais músicas</button></section>
    <div class="discovery-footer"><p>Os arquivos originais não serão alterados. Você pode repetir a busca para encontrar músicas novas.</p><button type="button" class="primary-button" id="discovery-confirm" disabled>Adicionar à biblioteca</button></div>
    <input id="discovery-folder-input" type="file" webkitdirectory multiple hidden><input id="discovery-file-input" type="file" multiple hidden>`;
  document.body.append(dialog);
  const $=id=>dialog.querySelector('#discovery-'+id);
  $('file-input').accept='.flac,audio/flac,audio/x-flac';
  $('environment').textContent=native?'Músicas ficam no armazenamento interno ou no cartão SD. O Onda salva somente os vínculos, informações e miniaturas. Cópias antigas serão substituídas apenas ao reconhecer e vincular os originais.':'No navegador, escolha Music ou Download para procurar músicas. O acesso automático do Android está disponível somente no APK.';
  $('hint').textContent=nativeFolders?'O SD não apareceu? Toque em Escolher pasta do SD, abra Music no cartão e confirme Usar esta pasta. O Android pode bloquear a seleção da raiz de Download: escolha uma subpasta dela ou use Escolher arquivos. Pastas autorizadas entram nas próximas buscas.':native?'Se o Android não listar algum download, use Escolher arquivos e selecione-o em Music ou Download. A seleção manual usa a importação do Onda.':'Escolha a pasta Music ou Download. Na seleção de arquivos avulsos, o navegador não informa a pasta de origem: selecione músicas dessas pastas. Os arquivos confirmados ficam salvos neste navegador, conforme o espaço disponível.';
  $('native').hidden=!native;
  $('folder').hidden=!!native;
  $('sd').hidden=!nativeFolders;
  if(globalThis.OndaAndroid?.libraryStatus){$('sd').textContent='Adicionar pasta à biblioteca';$('hint').textContent='Para manter suas pastas sincronizadas no aparelho ou no SD, use Adicionar pasta à biblioteca. A busca manual em Music e Download e a seleção de arquivos continuam disponíveis.';}
  let items=[],selected=new Set(),shown=100,controller=null,busy=false,adding=false,provider='web';
  function setBusy(value,{committing=false}={}){
    busy=value;adding=committing;
    for(const key of ['native','sd','folder','files','flac','all'])$(key).disabled=value;
    $('close').disabled=committing;$('progress').hidden=!value;$('cancel').hidden=!value||committing;
    $('confirm').disabled=value||!selected.size;
  }
  function selection(){
    $('selection').textContent=`${selected.size} de ${items.length}`;
    $('all').checked=items.length>0&&selected.size===items.length;$('all').indeterminate=selected.size>0&&selected.size<items.length;
    const linking=[...selected].some(i=>items[i]?.legacyIds?.length);
    $('confirm').textContent=linking?'Vincular originais e adicionar':`Adicionar ${selected.size||''} ${selected.size===1?'música':'músicas'}`;
    $('confirm').disabled=busy||!selected.size;
  }
  function render(){
    const fragment=document.createDocumentFragment();
    for(let index=0;index<Math.min(shown,items.length);index++){
      const item=items[index],label=document.createElement('label');label.className='discovery-result';
      const check=document.createElement('input');check.type='checkbox';check.checked=selected.has(index);check.dataset.index=index;check.setAttribute('aria-label',`Adicionar ${item.title}`);
      const text=document.createElement('span'),title=document.createElement('strong'),details=document.createElement('small'),path=document.createElement('small');title.textContent=item.title;details.textContent=`${item.artist} · ${item.album}`;if(item.legacyIds?.length)details.textContent+=' · Vincular original';path.textContent=(item.storageLabel?item.storageLabel+' · ':'')+(item.path||item.fileName);path.className='discovery-path';text.append(title,details,path);
      const badge=document.createElement('span');badge.className='discovery-format';badge.textContent=`${item.format||'Áudio'}${item.duration?' · '+formatTime(item.duration):''}`;
      label.append(check,text,badge);fragment.append(label);
    }
    $('results').replaceChildren(fragment);$('more').hidden=shown>=items.length;selection();
  }
  function progress(value){$('status').textContent=value.stage==='metadata'?`Preparando metadados e capas: ${value.processed} de ${value.total}…`:`Identificando músicas… ${value.examined??value.processed??0} arquivos conferidos${value.ready!==undefined?' · '+value.ready+' novas músicas':''}. Comparando o conteúdo para evitar cópias.`;}
  async function scan(source,{directory=false,nativeScan=false,sdFolder=false,selectedFiles=false,allowVideos=false}={}){
    if(busy)return;
    controller=new AbortController();const signal=controller.signal;
    items=[];selected.clear();$('review').hidden=true;setBusy(true);progress({processed:0});
    try{
      await ready();signal.throwIfAborted();
      let nativeStats={},locations=[];
      if(nativeScan){const result=await (selectedFiles?native.pickFiles($('flac').checked,allowVideos,{signal,onProgress:progress}):(sdFolder?native.scanFolder:native.scan)($('flac').checked,{signal,onProgress:progress}));source=result.items;nativeStats=result.stats||{};locations=Array.isArray(result.locations)?result.locations:[];}
      const result=await collectMusic(source,{flacOnly:$('flac').checked,directory:directory||nativeScan,allowVideos,linkLegacy:true,existing:getTracks(),fingerprint,signal,onProgress:progress});
      signal.throwIfAborted();items=result.tracks;selected=new Set(items.map((_,i)=>i));shown=100;provider=nativeScan?'native':'web';
      const duplicates=result.stats.duplicates+(nativeStats.duplicates||0),excluded=result.stats.excluded+(nativeStats.excluded||0),unreadable=result.stats.unreadable+(nativeStats.unreadable||0);
      const found=result.stats.found+(nativeStats.duplicates||0);
      $('status').textContent=`${found} ${found===1?'música encontrada':'músicas encontradas'} · ${items.length} para revisar · ${duplicates} repetidas · ${excluded} ignoradas${unreadable?' · '+unreadable+' sem acesso ou ilegíveis':''}.`;
      if(locations.length)$('status').textContent+=' Busca realizada: '+locations.join(' · ')+'.';
      const links=items.reduce((sum,t)=>sum+(t.legacyIds?.length||0),0);
      if(links)$('status').textContent+=` ${links} cópias antigas poderão ser vinculadas aos originais, liberando espaço após confirmar.`;
      if(!items.length)$('status').textContent+=' Nenhuma música nova para adicionar. Verifique o filtro e as pastas selecionadas.';
      if(nativeScan&&nativeStats.sourceErrors)$('status').textContent+=' Algumas fontes ficaram sem acesso. Confira se o cartão está inserido e autorize a pasta do SD novamente.';
      if(nativeFolders&&!items.length)$('status').textContent+=' Para músicas do cartão não listadas, use Escolher pasta do SD.';
      $('review').hidden=!items.length;render();
    }catch(error){$('status').textContent=error.name==='AbortError'?'Busca cancelada. Sua biblioteca foi preservada.':error.message||'Não foi possível identificar músicas. Tente escolher os arquivos manualmente.';}
    finally{controller=null;setBusy(false);selection();}
  }
  $('native').addEventListener('click',()=>scan(null,{nativeScan:true}));
  $('sd').addEventListener('click',()=>{if(globalThis.OndaAndroid?.libraryStatus){dialog.close();globalThis.__ondaOpenLibraryFolders?.();return;}scan(null,{nativeScan:true,sdFolder:true});});
  $('folder').addEventListener('click',async()=>{
    if(busy)return;
    if(typeof globalThis.showDirectoryPicker!=='function'){$('folder-input').value='';$('folder-input').click();return;}
    try{const handle=await globalThis.showDirectoryPicker({id:'onda-music-discovery',mode:'read',startIn:'music'});await scan(walkMusicDirectory(handle));}
    catch(error){if(error.name!=='AbortError'){$('status').textContent=error.message||'Selecione a pasta pelo seletor de arquivos.';}}
  });
  $('files').addEventListener('click',()=>{if(nativeFiles){scan(null,{nativeScan:true,selectedFiles:true});return;}$('file-input').value='';$('file-input').click();});
  for(const key of ['folder-input','file-input'])$(key).addEventListener('change',event=>{
    const files=Array.from(event.target.files||[]);if(!files.length)return;
    scan(files.map(file=>({file,path:file.webkitRelativePath||file.name})),{directory:key==='folder-input'});
  });
  $('flac').addEventListener('change',()=>{items=[];selected.clear();$('review').hidden=true;selection();$('status').textContent='Filtro alterado. Inicie uma nova busca para aplicá-lo durante a identificação.';$('file-input').accept=$('flac').checked?'.flac,audio/flac,audio/x-flac':AUDIO_ACCEPT;});
  $('results').addEventListener('change',event=>{const input=event.target;if(!input.matches('input[data-index]'))return;const index=Number(input.dataset.index);if(input.checked)selected.add(index);else selected.delete(index);selection();});
  $('all').addEventListener('change',()=>{selected=$('all').checked?new Set(items.map((_,i)=>i)):new Set();render();});
  $('more').addEventListener('click',()=>{shown+=100;render();});
  $('cancel').addEventListener('click',()=>controller?.abort());
  $('close').addEventListener('click',()=>dialog.close());
  dialog.addEventListener('cancel',event=>{if(adding)event.preventDefault();});
  dialog.addEventListener('close',()=>{controller?.abort();if(!adding){items=[];selected.clear();$('review').hidden=true;selection();}});
  $('confirm').addEventListener('click',async()=>{
    if(busy||!selected.size)return;const chosen=[...selected].map(i=>items[i]);setBusy(true,{committing:true});
    try{
      let candidates=chosen,unavailable=0;
      if(provider==='native'){const result=await native.resolve(chosen,{onProgress:progress});candidates=result.items;unavailable=result.failed||0;}
      const result=await onConfirm(candidates),failed=(result.failed||0)+unavailable;notify(`${result.added} ${result.added===1?'música adicionada':'músicas adicionadas'}${result.linked?' · '+result.linked+' originais vinculados':''}${result.duplicates?' · '+result.duplicates+' já estavam na biblioteca':''}${failed?' · '+failed+' não puderam ser salvas':''}.`,6500);
      items=[];selected.clear();dialog.close();
    }catch(error){$('status').textContent=error.message||'Não foi possível salvar. Sua biblioteca anterior continua preservada.';}
    finally{setBusy(false);selection();}
  });
  document.querySelector('[data-identify-dismiss]')?.addEventListener('click',()=>{document.documentElement.dataset.identifyDismissed='true';try{localStorage.setItem('onda:identify-dismissed','1');}catch{}});
  document.querySelectorAll('[data-identify-music]').forEach(button=>button.addEventListener('click',()=>{if(!dialog.open)dialog.showModal();}));
  // 0.14 — "Todo o aparelho": busca silenciosa que só acrescenta músicas novas (sem revisão),
  // usada ao abrir o app e ao voltar para ele. Nunca vincula cópias antigas nem remove nada.
  async function autoScan(){
    if(!native||busy||dialog.open)return null;
    try{
      await ready();
      const found=await native.scan(false,{});
      const result=await collectMusic(found.items,{flacOnly:false,directory:true,allowVideos:false,linkLegacy:false,existing:getTracks(),fingerprint});
      const fresh=result.tracks.filter(track=>!track.legacyIds?.length);
      if(!fresh.length)return {added:0};
      const resolved=await native.resolve(fresh,{});
      return await onConfirm(resolved.items,{automatic:true});
    }catch{return null;}
  }
  function openWithDeviceScan(){if(!dialog.open)dialog.showModal();$('flac').checked=false;return scan(null,{nativeScan:true});}
  selection();return {dialog,autoScan,openWithDeviceScan,inspectFormats:ids=>native.inspect(ids),// 0.14.15.2: vídeos voltam pelo seletor do Android (só quando a pessoa escolhe; a busca automática é só de áudio).
    chooseVideos:async()=>{
      if(!nativeFiles)throw Error('Escolher vídeos funciona no app Android.');
      await ready();const picked=await native.pickFiles(false,true,{});
      const videos=(picked.items||[]).filter(t=>t.kind==='video');if(!videos.length)return [];
      const resolved=await native.resolve(videos,{});return (resolved.items||[]).filter(t=>t.kind==='video');
    },
    chooseNativeFiles:({allFormats=false}={})=>{if(!dialog.open)dialog.showModal();if(allFormats)$('flac').checked=false;return scan(null,{nativeScan:true,selectedFiles:true,allowVideos:false});}};
}
