// Onda Explorer: native read-only browsing, explicit imports, persistent quick access.
import {mergeLibraryRecord} from './android-library-engine.js';
import {isRemoved,loadRemoved} from './android-removed.js';
const FAVORITES='onda:explorer-favorites',HINT='onda:explorer-hint-dismissed';
export const locationKey=location=>JSON.stringify(Object.fromEntries(Object.entries(location||{}).sort(([a],[b])=>a.localeCompare(b))));
export function createLibraryMutationQueue(){let tail=Promise.resolve();return action=>{const run=tail.then(action);tail=run.catch(()=>{});return run;};}
export function extension(name){return String(name||'').split('.').slice(1).pop()?.toUpperCase()||'';}
export function explorerEntries(entries,{query='',filter='audio',sort='name'}={}){
  const q=String(query).toLocaleLowerCase('pt-BR');
  return entries.filter(e=>String(e.name||'').toLocaleLowerCase('pt-BR').includes(q)&&(e.directory||filter==='all'||e.audio&&(filter!=='flac'||extension(e.name)==='FLAC'||/flac/i.test(e.mime||''))))
    .sort((a,b)=>Number(!!b.directory)-Number(!!a.directory)||(sort==='date'?Math.max(0,b.modified||0)-Math.max(0,a.modified||0):sort==='size'?Math.max(0,b.size||0)-Math.max(0,a.size||0):0)||String(a.name).localeCompare(String(b.name),'pt-BR',{numeric:true}));
}
export function loadExplorerFavorites(storage=globalThis.localStorage){try{const x=JSON.parse(storage.getItem(FAVORITES)||'[]');return Array.isArray(x)?x.filter(f=>f?.location&&typeof f.name==='string').slice(0,200):[];}catch{return [];}}
export function toggleExplorerFavorite(list,item,storage=globalThis.localStorage){const key=locationKey(item.location),exists=list.some(f=>locationKey(f.location)===key);const next=exists?list.filter(f=>locationKey(f.location)!==key):[...list,item].slice(-200);storage.setItem(FAVORITES,JSON.stringify(next));return next;}
export function createExplorerBridge(native=globalThis.OndaAndroid){
  if(typeof native?.explorerRoots!=='function')return null;
  const jobs=new Map();let serial=0;
  globalThis.__ondaExplorerEvent=m=>{const j=jobs.get(m?.requestId);if(!j)return;
    if(m.type==='progress')j.progress?.(m);
    if(m.type==='batch')j.tail=j.tail.then(()=>j.batch?.(m.items||[]));
    if(['done','error'].includes(m.type)){jobs.delete(m.requestId);j.tail.then(()=>m.type==='error'?j.reject(Error(m.message)):j.resolve(m),j.reject);}
  };
  const request=(method,args=[],handlers={})=>new Promise((resolve,reject)=>{const id='explorer-'+Date.now().toString(36)+'-'+(++serial);jobs.set(id,{resolve,reject,tail:Promise.resolve(),...handlers});try{native[method](id,...args);}catch(e){jobs.delete(id);reject(e);}});
  return {roots:()=>request('explorerRoots'),permission:()=>request('explorerPermission'),choose:()=>request('explorerChooseTree'),list:loc=>request('explorerList',[JSON.stringify(loc)]),import:(nodes,recursive,flac,handlers)=>request('explorerImport',[JSON.stringify(nodes),recursive,flac],handlers),validate:ids=>request('explorerValidate',[JSON.stringify(ids)]),cancel:()=>native.explorerCancel?.()};
}
/** Keep the canonical ID and edited tags so playlists remain linked after URI repair. */
export async function commitExplorerRecords(entries,{getTracks,persist,apply,link=()=>true,storage=globalThis.localStorage}){
  const result={added:0,updated:0,duplicates:0,failed:0};
  for(const entry of entries){try{
    const old=getTracks().find(t=>!t.demo&&(t.id===entry.id||t.nativeSource?.uri===entry.nativeSource?.uri||t.contentHash&&t.contentHash===entry.contentHash));
    if(old&&old.contentHash===entry.contentHash&&old.nativeSource?.uri===entry.nativeSource?.uri&&old.availability!=='unavailable'&&old.availability!=='missing'&&old.availability!=='permission'){result.duplicates++;continue;}
    const record=mergeLibraryRecord(entry,old);if(!record)throw Error('Referência incompatível');
    if(!link(record.id,entry.id,entry.contentHash))throw Error('Não foi possível manter o vínculo do original');
    await persist(record);await apply(record,old);result[old?'updated':'added']++;
    // Only a successful explicit import may undo a removal. Failed/cancelled work never clears tombstones.
    const removed=loadRemoved(storage);if(removed.some(r=>isRemoved([r],entry)))storage.setItem('onda:removed',JSON.stringify(removed.filter(r=>!isRemoved([r],entry))));
  }catch{result.failed++;}}
  return result;
}
export function createExplorerPanel(doc=globalThis.document){
  const panel=doc.createElement('section');panel.id='explorer-screen';panel.className='explorer-screen';panel.tabIndex=-1;panel.hidden=true;
  panel.innerHTML=`<header class="explorer-heading"><p class="eyebrow">ONDA LABS · BETA</p><h1>Onda Explorer<span>.</span></h1><p>Encontre suas pastas. Traga suas músicas.</p></header>
  <div class="explorer-actions"><button type="button" id="explorer-permission" class="subtle-button">Permitir acesso aos áudios</button><button type="button" id="explorer-authorize" class="primary-button">Autorizar pasta</button><button type="button" id="explorer-pick" class="subtle-button">Selecionar arquivos</button><button type="button" id="explorer-refresh" class="subtle-button">Atualizar</button></div>
  <p class="explorer-note">No armazenamento interno e SD aparecem as pastas com áudios indexados pelo Android. Para ver outros arquivos e pastas vazias, autorize uma pasta. Nenhum arquivo é copiado.</p>
  <section id="explorer-roots"><h2>Acesso rápido</h2><div id="explorer-favorites" class="explorer-list"></div><h2>Armazenamento</h2><div id="explorer-volumes" class="explorer-list"></div><h2>Pastas autorizadas</h2><div id="explorer-trees" class="explorer-list"></div></section>
  <section id="explorer-browser" hidden><nav id="explorer-path" aria-label="Caminho atual"></nav><div class="explorer-actions"><button type="button" id="explorer-back" class="subtle-button">Voltar</button><button type="button" id="explorer-star" class="subtle-button">Favoritar pasta</button><button type="button" id="explorer-import-folder" class="primary-button">Adicionar esta pasta</button></div>
  <div class="explorer-filters"><label>Buscar nesta pasta<input id="explorer-search" type="search" placeholder="Nome do arquivo ou da pasta"></label><label>Mostrar<select id="explorer-filter"><option value="all">Todos os arquivos acessíveis</option><option value="audio" selected>Somente áudio</option><option value="flac">Somente FLAC</option></select></label><label>Ordenar<select id="explorer-sort"><option value="name">Nome · A–Z</option><option value="date">Data · recentes primeiro</option><option value="size">Tamanho · maiores primeiro</option></select></label></div>
  <div class="explorer-actions"><button type="button" id="explorer-select-all" class="subtle-button">Selecionar áudios visíveis</button><button type="button" id="explorer-import-selected" class="primary-button" disabled>Adicionar selecionados (0)</button></div><div id="explorer-entries" class="explorer-list"></div><button type="button" id="explorer-more" class="subtle-button" hidden>Mostrar mais</button></section>
  <div class="explorer-progress"><progress id="explorer-progress" aria-label="Importação em andamento" hidden></progress><button type="button" id="explorer-cancel" class="subtle-button" hidden>Cancelar importação</button><p id="explorer-status" role="status" aria-live="polite"></p></div>`;
  doc.getElementById('files-screen').after(panel);return panel;
}
export function setupExplorer({panel,ready,getTracks,onBatch,onComplete,onAvailability,chooseFiles,notify,doc=globalThis.document,native=globalThis.OndaAndroid}){
  const $=id=>doc.getElementById('explorer-'+id),bridge=createExplorerBridge(native);
  let trail=[],entries=[],selected=new Set(),favorites=loadExplorerFavorites(),busy=false,loading=false,revision=0,limit=100,roots={roots:[],folders:[]};
  const size=n=>n>=0?(n/1048576).toLocaleString('pt-BR',{maximumFractionDigits:1})+' MB':'Tamanho indisponível';
  const status=(message,error=false)=>{$('status').textContent=message;$('status').classList.toggle('is-error',error);};
  const key=e=>locationKey(e.location),visible=()=>explorerEntries(entries,{query:$('search').value,filter:$('filter').value,sort:$('sort').value});
  function controls(){
    for(const id of ['authorize','permission','pick','refresh','import-folder','select-all','back','star'])$(id).disabled=busy||loading||!bridge;
    $('import-selected').disabled=busy||loading||!selected.size;$('import-selected').textContent=`Adicionar selecionados (${selected.size})`;
    $('progress').hidden=!busy;$('cancel').hidden=!busy;if(!busy)$('cancel').disabled=false;panel.setAttribute('aria-busy',String(busy||loading));
  }
  function button(label,action,className='subtle-button'){const b=doc.createElement('button');b.type='button';b.textContent=label;b.className=className;b.addEventListener('click',action);return b;}
  function row(item,target,{favorite=false,error=''}={}){
    const r=doc.createElement('div');r.className='explorer-row';
    const open=button(item.name,()=>{if(busy||loading)return;if(error){status(error,true);return;}openFolder(item);},'explorer-open');
    const info=doc.createElement('small');info.textContent=error||('tree'===item.location.kind?'Pasta autorizada':'Áudios indexados');open.append(info);r.append(open);
    r.append(button(favorite?'Desfavoritar':'☆',()=>{if(busy)return;try{favorites=toggleExplorerFavorite(favorites,item);renderRoots();renderEntries();}catch{status('Não foi possível salvar o favorito.',true);}}));target.append(r);
  }
  function renderRoots(){
    $('favorites').replaceChildren();$('volumes').replaceChildren();$('trees').replaceChildren();
    for(const f of favorites)row(f,$('favorites'),{favorite:true});
    if(!favorites.length)$('favorites').textContent='Suas pastas favoritas ficam aqui.';
    for(const r of roots.roots||[])row(r,$('volumes'));
    if(!roots.roots?.length)$('volumes').textContent=roots.permitted?'Nenhum volume de áudio acessível. Autorize uma pasta.':'Permita o acesso aos áudios ou autorize uma pasta para começar.';
    for(const f of roots.folders||[])row(f,$('trees'),{error:f.error});
    if(!roots.folders?.length)$('trees').textContent='Toque em Autorizar pasta e escolha pelo Android.';
    $('permission').hidden=!!roots.permitted;
  }
  function renderEntries(){
    $('roots').hidden=!!trail.length;$('browser').hidden=!trail.length;controls();if(!trail.length)return;
    $('path').replaceChildren(button('Fontes',()=>{if(!busy&&!loading){trail=[];entries=[];selected.clear();renderEntries();}}));
    trail.forEach((item,i)=>$('path').append(button(item.name,()=>{if(!busy&&!loading)navigate(trail.slice(0,i+1));})));
    const current=trail.at(-1),starred=favorites.some(f=>key(f)===key(current));$('star').textContent=starred?'★ Pasta favorita':'☆ Favoritar pasta';$('star').setAttribute('aria-pressed',String(starred));
    const list=visible();$('entries').replaceChildren();
    for(const e of list.slice(0,limit)){
      const r=doc.createElement('div');r.className='explorer-row';
      if(e.directory){
        const b=button('▱ '+e.name,()=>{if(!busy&&!loading)openFolder(e);},'explorer-open');r.append(b);
        r.append(button(favorites.some(f=>key(f)===key(e))?'★':'☆',()=>{if(busy)return;try{favorites=toggleExplorerFavorite(favorites,{...e,trail:[...trail,{name:e.name,location:e.location}]});renderRoots();renderEntries();}catch{status('Não foi possível salvar o favorito.',true);}}));
      }else{
        const label=doc.createElement('label');label.className='explorer-open';const checkbox=doc.createElement('input');checkbox.type='checkbox';checkbox.disabled=!e.audio||busy;checkbox.checked=selected.has(key(e));checkbox.setAttribute('aria-label','Selecionar '+e.name);
        checkbox.addEventListener('change',()=>{if(checkbox.checked)selected.add(key(e));else selected.delete(key(e));controls();});
        const info=doc.createElement('span'),name=doc.createElement('strong'),detail=doc.createElement('small');name.textContent=e.name;
        const imported=getTracks().some(t=>!t.demo&&t.nativeSource?.uri===e.uri&&(!t.availability||t.availability==='available'));
        detail.textContent=`${extension(e.name)||e.mime||'Arquivo'} · ${size(e.size)}${e.modified>0?' · '+new Date(e.modified).toLocaleDateString('pt-BR'):''}${imported?' · Na biblioteca':''}${!e.audio?' · Apenas visualização':''}`;
        info.append(name,detail);label.append(checkbox,info);r.append(label);
        if(e.audio)r.append(button(imported?'Adicionar novamente':'Adicionar',()=>{if(!busy&&!loading)importNodes([e],false);},'subtle-button'));
      }
      $('entries').append(r);
    }
    if(!list.length)$('entries').textContent=entries.length?'Nenhum resultado com esta busca e filtro.':'Esta pasta está vazia ou não contém arquivos acessíveis.';
    $('more').hidden=list.length<=limit;
  }
  async function navigate(next){
    if(!bridge||busy)return;const generation=++revision;loading=true;controls();status('Lendo pasta…');
    try{const r=await bridge.list(next.at(-1).location);if(generation!==revision)return;trail=next;entries=r.items||[];selected.clear();$('search').value='';limit=100;status(`${entries.length} itens acessíveis nesta pasta.`);}
    catch(e){status(e.message+' Use Autorizar pasta para selecioná-la novamente.',true);}
    finally{if(generation===revision){loading=false;renderEntries();}}
  }
  function openFolder(item){const next=item.trail||[...trail,{name:item.name,location:item.location}];return navigate(next);}
  async function refresh(){if(!bridge||busy)return;loading=true;controls();try{roots=await bridge.roots();renderRoots();if(trail.length){loading=false;await navigate(trail);}else status('Escolha uma fonte ou autorize uma pasta.');}catch(e){status(e.message,true);}finally{loading=false;controls();}}
  async function validate(){
    if(!bridge||busy)return;await ready();const tracks=getTracks().filter(t=>!t.demo&&t.nativeSource);
    // Bound each bridge payload and yield between chunks. Missing links stay in playlists for relinking.
    for(let i=0;i<tracks.length;i+=200){const r=await bridge.validate(tracks.slice(i,i+200).map(t=>t.id));await onAvailability?.(r.items||[]);}
  }
  async function importNodes(nodes,recursive){
    if(!bridge||busy||!nodes.length)return;await ready();busy=true;controls();status('Verificando os originais…');
    const totals={added:0,updated:0,duplicates:0,failed:0};
    try{
      const result=await bridge.import(nodes,recursive,$('filter').value==='flac',{batch:async batch=>{const r=await onBatch(batch);for(const k of Object.keys(totals))totals[k]+=r[k]||0;},progress:p=>status(`${p.processed||0} arquivos verificados · ${p.file||''}`)});
      await onComplete();selected.clear();
      status(`${result.cancelled?'Importação cancelada. Lotes concluídos mantidos':'Importação concluída'}: ${totals.added} adicionadas, ${totals.updated} atualizadas, ${totals.duplicates+(result.skipped||0)} já presentes ou filtradas, ${totals.failed+(result.errors||0)} falhas. Nenhum original foi alterado.`,!!(totals.failed+result.errors));
      notify(result.cancelled?'Importação cancelada com segurança.':`${totals.added} músicas adicionadas à biblioteca.`);
    }catch(e){await onComplete();status(e.message+' Os lotes já adicionados foram mantidos.',true);}
    finally{busy=false;controls();renderEntries();}
  }
  $('back').addEventListener('click',()=>back());
  $('refresh').addEventListener('click',async()=>{await refresh();try{await validate();}catch(e){status(e.message,true);}});
  $('authorize').addEventListener('click',async()=>{if(!bridge||busy)return;loading=true;controls();try{const r=await bridge.choose();loading=false;roots=await bridge.roots();renderRoots();await navigate([{name:r.name,location:r.location}]);}catch(e){status(e.message,true);}finally{loading=false;controls();}});
  $('permission').addEventListener('click',async()=>{if(!bridge)return;loading=true;controls();try{roots=await bridge.permission();renderRoots();status(roots.permitted?'Acesso aos áudios autorizado.':'Acesso não autorizado. Você ainda pode selecionar uma pasta pelo Android.');}catch(e){status(e.message,true);}finally{loading=false;controls();}});
  $('pick').addEventListener('click',()=>{if(!busy)chooseFiles();});
  $('star').addEventListener('click',()=>{if(busy||!trail.length)return;try{favorites=toggleExplorerFavorite(favorites,{...trail.at(-1),trail:[...trail]});renderRoots();renderEntries();}catch{status('Não foi possível salvar o favorito.',true);}});
  for(const id of ['search','filter','sort'])$(id).addEventListener(id==='search'?'input':'change',()=>{limit=100;selected.clear();renderEntries();});
  $('more').addEventListener('click',()=>{limit+=100;renderEntries();});
  $('select-all').addEventListener('click',()=>{const audio=visible().filter(e=>e.audio&&!e.directory);const all=audio.every(e=>selected.has(key(e)));for(const e of audio)all?selected.delete(key(e)):selected.add(key(e));renderEntries();});
  $('import-selected').addEventListener('click',()=>importNodes(entries.filter(e=>selected.has(key(e))&&!e.directory),false));
  const confirm=doc.createElement('dialog');confirm.className='explorer-confirm';confirm.innerHTML='<h2>Adicionar pasta</h2><p>Os arquivos originais continuam no mesmo lugar.</p><label><input type="checkbox" id="explorer-recursive"> Incluir subpastas acessíveis</label><div class="explorer-actions"><button type="button" id="explorer-confirm-no" class="subtle-button">Cancelar</button><button type="button" id="explorer-confirm-yes" class="primary-button">Adicionar músicas</button></div>';doc.body.append(confirm);
  $('import-folder').addEventListener('click',()=>{if(trail.length&&!busy){$('recursive').checked=false;confirm.showModal();}});
  $('confirm-no').addEventListener('click',()=>confirm.close());$('confirm-yes').addEventListener('click',()=>{confirm.close();importNodes([{...trail.at(-1),directory:true}],$('recursive').checked);});
  $('cancel').addEventListener('click',()=>{bridge?.cancel();$('cancel').disabled=true;status('Cancelando… Os lotes concluídos serão mantidos.');});
  function back(){if(!trail.length)return false;if(busy||loading){status('Conclua ou cancele a operação antes de voltar.');return true;}if(trail.length===1){trail=[];entries=[];selected.clear();renderEntries();}else navigate(trail.slice(0,-1));return true;}
  const hint=doc.createElement('aside');hint.className='explorer-hint';hint.innerHTML='<strong>Não encontrou suas músicas?</strong><p>Explore as pastas do seu celular e adicione suas faixas à biblioteca do Onda.</p><button type="button" class="primary-button" data-explore>Explorar arquivos</button><button type="button" class="subtle-button" data-dismiss>Dispensar</button>';
  try{hint.hidden=localStorage.getItem(HINT)==='true';}catch{}doc.getElementById('files-screen').prepend(hint);
  hint.querySelector('[data-explore]').addEventListener('click',()=>globalThis.__ondaOpenExplorer?.());hint.querySelector('[data-dismiss]').addEventListener('click',()=>{hint.hidden=true;try{localStorage.setItem(HINT,'true');}catch{}});
  renderRoots();controls();if(!bridge)status('O Explorer precisa do APK Android para acessar arquivos reais.',true);
  let validation=null,lastValidation=0;
  const checkLinks=()=>{if(validation||Date.now()-lastValidation<30000)return;validation=validate().then(()=>{lastValidation=Date.now();}).catch(e=>status(e.message,true)).finally(()=>{validation=null;});};
  doc.addEventListener('visibilitychange',()=>{if(!doc.hidden){checkLinks();if(!panel.hidden)refresh();}});
  ready().then(checkLinks);
  return {activate:()=>{refresh();checkLinks();},back,refresh,get busy(){return busy;}};
}
