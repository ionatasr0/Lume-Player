import {createExplorerQueue} from './explorer-queue.js';
// Onda Explorer: native read-only browsing, explicit imports, persistent quick access.
import {NUMERIC} from './text-compare.js';
import {mergeLibraryRecord} from './android-library-engine.js';
import {isRemoved,loadRemoved} from './android-removed.js';
const FAVORITES='onda:explorer-favorites',HINT='onda:explorer-hint-dismissed';
export const locationKey=location=>JSON.stringify(Object.fromEntries(Object.entries(location||{}).sort(([a],[b])=>a.localeCompare(b))));
export function createLibraryMutationQueue(){let tail=Promise.resolve();return action=>{const run=tail.then(action);tail=run.catch(()=>{});return run;};}
export function extension(name){return String(name||'').split('.').slice(1).pop()?.toUpperCase()||'';}
export function explorerEntries(entries,{query='',filter='audio',sort='name'}={}){
  const q=String(query).toLocaleLowerCase('pt-BR');
  return entries.filter(e=>[e.name,e.title,e.artist].filter(Boolean).join(' ').toLocaleLowerCase('pt-BR').includes(q)&&(e.directory||filter==='all'||e.audio&&(filter!=='flac'||extension(e.name)==='FLAC'||/flac/i.test(e.mime||''))))
    .sort((a,b)=>Number(!!b.directory)-Number(!!a.directory)||(sort==='date'?Math.max(0,b.modified||0)-Math.max(0,a.modified||0):sort==='size'?Math.max(0,b.size||0)-Math.max(0,a.size||0):0)||NUMERIC.compare(String(a.name),String(b.name)));
}
export function loadExplorerFavorites(storage=globalThis.localStorage){try{const x=JSON.parse(storage.getItem(FAVORITES)||'[]');return Array.isArray(x)?x.filter(f=>f?.location&&typeof f.name==='string').slice(0,200):[];}catch{return [];}}
export function toggleExplorerFavorite(list,item,storage=globalThis.localStorage){const key=locationKey(item.location),exists=list.some(f=>locationKey(f.location)===key);const next=exists?list.filter(f=>locationKey(f.location)!==key):[...list,item].slice(-200);storage.setItem(FAVORITES,JSON.stringify(next));return next;}
export function createExplorerBridge(native=globalThis.OndaAndroid){
  if(typeof native?.explorerRoots!=='function')return null;
  const jobs=new Map();let serial=0;
  globalThis.__ondaExplorerEvent=m=>{const j=jobs.get(m?.requestId);if(!j)return;
    if(m.type==='progress')j.progress?.(m);
    if(m.type==='batch'){j.tail=j.tail.then(()=>j.batch?.(m.items||[],m)).finally(()=>native.explorerAck?.(m.requestId));j.tail.catch(()=>{});}
    if(['done','error'].includes(m.type)){jobs.delete(m.requestId);j.tail.then(()=>m.type==='error'?j.reject(Error(m.message)):j.resolve(m),j.reject);}
  };
  const request=(method,args=[],handlers={})=>{const id='explorer-'+Date.now().toString(36)+'-'+(++serial);const promise=new Promise((resolve,reject)=>{jobs.set(id,{resolve,reject,tail:Promise.resolve(),...handlers});try{native[method](id,...args);}catch(e){jobs.delete(id);reject(e);}});promise.cancel=()=>{native.explorerCancelList?.(id);};return promise;};
  return {roots:()=>request('explorerRoots'),permission:()=>request('explorerPermission'),choose:()=>request('explorerChooseTree'),list:(loc,handlers={})=>request('explorerList',[JSON.stringify(loc)],handlers),saved:typeof native.explorerSavedFolders==='function'?(action='list',item={})=>request('explorerSavedFolders',[action,JSON.stringify(item)]):null,import:(nodes,recursive,flac,handlers)=>request('explorerImport',[JSON.stringify(nodes),recursive,flac],handlers),validate:ids=>request('explorerValidate',[JSON.stringify(ids)]),preview:typeof native.explorerPreview==='function'?nodes=>request('explorerPreview',[JSON.stringify(nodes)]):null,cancel:()=>native.explorerCancel?.()};
}
/** Keep the canonical ID and edited tags so playlists remain linked after URI repair. */
export async function commitExplorerRecords(entries,{getTracks,persist,apply,link=()=>true,storage=globalThis.localStorage}){
  const result={added:0,updated:0,duplicates:0,failed:0};
  for(const entry of entries){try{
    const old=getTracks().find(t=>!t.demo&&(t.id===entry.id||t.nativeSource?.uri===entry.nativeSource?.uri||t.contentHash&&t.contentHash===entry.contentHash));
    if(old&&old.contentHash===entry.contentHash&&old.nativeSource?.uri===entry.nativeSource?.uri&&(!old.availability||old.availability==='available')){result.duplicates++;continue;}
    const record=mergeLibraryRecord(entry,old);if(!record)throw Error('Referência incompatível');
    if(!link(record.id,entry.id,entry.contentHash))throw Error('Não foi possível manter o vínculo do original');
    await persist(record);await apply(record,old);result[old?'updated':'added']++;
    // Only a successful explicit import may undo a removal. Failed/cancelled work never clears tombstones.
    const removed=loadRemoved(storage);if(removed.some(r=>isRemoved([r],entry)))storage.setItem('onda:removed',JSON.stringify(removed.filter(r=>!isRemoved([r],entry))));
  }catch{result.failed++;}}
  return result;
}
const SD_ID=/^[0-9a-f]{4}-[0-9a-f]{4}$/i;
/** Names people read: "Cartão SD" instead of a volume id like "082c-dea0". */
export function humanName(name){const n=String(name||'').trim();if(/^Cartão SD\b/.test(n)||SD_ID.test(n))return 'Cartão SD';if(/^(primary|external_primary)$/i.test(n))return 'Armazenamento interno';return n||'Pasta';}
const sym=(id,cls='')=>`<svg aria-hidden="true"${cls?` class="${cls}"`:''}><use href="#${id}"/></svg>`;
const menu=(label,items)=>`<details class="onda-menu"><summary class="icon-button" aria-label="${label}">${sym('i-more')}</summary><div class="onda-menu-list" role="menu">${items}</div></details>`;
export function createExplorerPanel(doc=globalThis.document){
  const panel=doc.createElement('section');panel.id='explorer-screen';panel.className='explorer-screen';panel.tabIndex=-1;panel.hidden=true;panel.setAttribute('aria-labelledby','explorer-title');
  panel.innerHTML=`<header class="explorer-top"><button type="button" class="icon-button" id="explorer-close" aria-label="Voltar para Pastas" hidden>${sym('i-arrow','is-back')}</button><div class="explorer-title"><h2 id="explorer-title">No aparelho</h2><p id="explorer-subtitle">Toque para ouvir. Marque para pôr na biblioteca.</p></div>
  ${menu('Mais opções do Explorer','<button type="button" role="menuitem" id="explorer-pick">Selecionar arquivos…</button><button type="button" role="menuitem" id="explorer-refresh">Atualizar</button>')}</header>
  <section id="explorer-roots"><button type="button" id="explorer-permission" class="explorer-banner"><span class="folder-row-icon">${sym('i-headphones')}</span><span><strong>Permitir acesso aos áudios</strong><small>Para ver as pastas do armazenamento interno e do cartão SD.</small></span>${sym('i-arrow')}</button>
  <div id="explorer-everything" class="explorer-list"></div>
  <h3 class="explorer-label">Armazenamento</h3><div id="explorer-volumes" class="explorer-list"></div>
  <h3 class="explorer-label">Pastas autorizadas</h3><div id="explorer-trees" class="explorer-list"></div>
  <div class="explorer-actions"><button type="button" id="explorer-authorize" class="subtle-button">${sym('i-plus')} Autorizar outra pasta</button></div>
  <h3 class="explorer-label">Pastas salvas</h3><div id="explorer-favorites" class="explorer-list"></div>
  <details class="explorer-more-info"><summary>Saiba mais</summary><p>Aqui aparece tudo o que o Android indexou no armazenamento interno e no cartão SD. Tocar daqui não muda sua biblioteca: só entra o que você marcar e adicionar. Para ver outros arquivos e pastas vazias, autorize uma pasta. O Onda guarda só a referência: os originais continuam no mesmo lugar e nunca são apagados.</p></details></section>
  <section id="explorer-browser" hidden><div class="explorer-browser-top"><button type="button" id="explorer-back" class="icon-button" aria-label="Voltar uma pasta">${sym('i-arrow','is-back')}</button><nav id="explorer-path" aria-label="Caminho atual"></nav>
  ${menu('Mais opções da pasta','<button type="button" role="menuitem" id="explorer-star" aria-pressed="false">Salvar pasta</button>')}</div>
  <p class="explorer-summary" id="explorer-summary"></p>
  <div class="explorer-actions"><button type="button" id="explorer-play-all" class="primary-button">Reproduzir tudo</button><button type="button" id="explorer-shuffle" class="subtle-button">Aleatório</button></div>
  <div class="explorer-actions explorer-selection"><button type="button" id="explorer-select-all" class="subtle-button">Selecionar tudo</button><button type="button" id="explorer-import-folder" class="primary-button">${sym('i-plus')} <span id="explorer-import-label">Adicionar todas</span></button><button type="button" id="explorer-import-selected" class="primary-button" disabled hidden>Adicionar 0 à biblioteca</button></div>
  <div class="explorer-filters"><label class="explorer-search">${sym('i-search')}<span class="sr-only">Buscar nesta pasta</span><input id="explorer-search" type="search" placeholder="Buscar nesta pasta" autocomplete="off"></label>
  <label class="explorer-select"><span class="sr-only">Mostrar</span><select id="explorer-filter" aria-label="Mostrar"><option value="all">Todos os arquivos</option><option value="audio" selected>Só áudio</option><option value="flac">Só FLAC</option></select></label>
  <label class="explorer-select"><span class="sr-only">Ordenar</span><select id="explorer-sort" aria-label="Ordenar"><option value="name">Nome</option><option value="date">Recentes</option><option value="size">Tamanho</option></select></label></div>
  <div id="explorer-entries" class="explorer-list"></div><button type="button" id="explorer-more" class="subtle-button explorer-more" hidden>Mostrar mais</button></section>
  <div class="explorer-progress"><progress id="explorer-progress" aria-label="Importação em andamento" hidden></progress><button type="button" id="explorer-cancel" class="subtle-button" hidden>Cancelar importação</button><p id="explorer-status" role="status" aria-live="polite"></p></div>`;
  // Lives inside the Pastas screen: Pastas › No aparelho.
  doc.getElementById('files-screen').append(panel);return panel;
}
export function setupExplorer({panel,ready,getTracks,onBatch,onComplete,onAvailability,chooseFiles,notify,onClose=()=>{},onPlay=null,onSavedFolders=()=>{},doc=globalThis.document,native=globalThis.OndaAndroid}){
  const $=id=>doc.getElementById('explorer-'+id),bridge=createExplorerBridge(native);
  let currentList=null;
  let trail=[],entries=[],selected=new Set(),favorites=loadExplorerFavorites(),busy=false,loading=false,revision=0,limit=100,roots={roots:[],folders:[]};
  const size=n=>n>=0?(n/1048576).toLocaleString('pt-BR',{maximumFractionDigits:1})+' MB':'';
  const status=(message,error=false)=>{$('status').textContent=message;$('status').classList.toggle('is-error',error);};
  const trackMap=tracks=>new Map(tracks.filter(t=>!t.demo&&!t.external&&(!t.availability||t.availability==='available')).map(t=>[t.nativeSource?.uri,t]));
  const key=e=>locationKey(e.location),visible=()=>explorerEntries(entries,{query:$('search').value,filter:$('filter').value,sort:$('sort').value});
  // "⋯" menus close after a choice and when tapping elsewhere.
  panel.addEventListener('click',event=>{const item=event.target.closest('.onda-menu-list button');for(const d of panel.querySelectorAll('details.onda-menu[open]'))if(item||!d.contains(event.target))d.open=false;});
  function controls(){
    for(const id of ['authorize','permission','pick','refresh','back','star'])$(id).disabled=!bridge;
    for(const id of ['import-folder','select-all'])$(id).disabled=busy||loading||!bridge;
    for(const id of ['play-all','shuffle'])$(id).disabled=loading||!entries.some(e=>e.audio&&!e.directory)||!onPlay;
    $('import-selected').disabled=busy||loading||!selected.size;$('import-selected').hidden=!selected.size;$('import-folder').hidden=!!selected.size;$('import-selected').textContent=`Adicionar ${selected.size} à biblioteca`;
    const audio=visible().filter(e=>e.audio&&!e.directory);$('select-all').textContent=audio.length&&audio.every(e=>selected.has(key(e)))?'Limpar seleção':'Selecionar tudo';$('select-all').hidden=!audio.length;
    $('progress').hidden=!busy;$('cancel').hidden=!busy;if(!busy)$('cancel').disabled=false;panel.setAttribute('aria-busy',String(busy||loading));
  }
  function button(label,action,className='subtle-button'){const b=doc.createElement('button');b.type='button';b.textContent=label;b.className=className;b.addEventListener('click',action);return b;}
  function iconButton(id,label,action,pressed){const b=button('',action,'icon-button explorer-star');b.innerHTML=sym(id);b.setAttribute('aria-label',label);if(pressed!==undefined){b.setAttribute('aria-pressed',String(pressed));b.classList.toggle('liked',pressed);}return b;}
  /** Folder-style row: icon, name, one muted detail line, chevron. */
  function openRow(item,{iconId='i-folder',detail='',onOpen}){
    const open=doc.createElement('button');open.type='button';open.className='explorer-open';
    const art=doc.createElement('span');art.className='folder-row-icon';art.innerHTML=sym(iconId);
    const text=doc.createElement('span'),name=doc.createElement('strong'),info=doc.createElement('small');name.textContent=item.name;info.textContent=detail;text.append(name,info);
    open.append(art,text);open.insertAdjacentHTML('beforeend',sym('i-arrow','explorer-chevron'));open.addEventListener('click',onOpen);return open;
  }
  function starFor(item,stored){const on=favorites.some(f=>key(f)===key(item));return iconButton('i-heart',on?'Tirar '+item.name+' das favoritas':'Favoritar '+item.name,()=>{saveFavorite(stored)},on);}
  function row(item,target,{favorite=false,error=''}={}){
    const r=doc.createElement('div');r.className='explorer-row';const shown={...item,name:humanName(item.name)};
    const volume=target===$('volumes'),sd=shown.name==='Cartão SD';
    r.append(openRow(shown,{iconId:volume?(sd?'n-sd':'n-phone'):'i-folder',detail:error||(volume?'Pastas com áudio':'tree'===item.location.kind?'Pasta autorizada':'Pasta favorita'),onOpen:()=>{if(loading)return;if(error){status(error,true);return;}openFolder(item);}}));
    if(error)r.classList.add('is-error');
    if(!volume)r.append(starFor(item,item));
    if(favorite)r.lastChild.setAttribute('aria-label','Tirar '+shown.name+' das favoritas');
    target.append(r);
  }
  const empty=(target,text)=>{const p=doc.createElement('p');p.className='explorer-empty';p.textContent=text;target.append(p);};
  function renderRoots(){
    $('favorites').replaceChildren();$('volumes').replaceChildren();$('trees').replaceChildren();$('everything').replaceChildren();
    const media=(roots.roots||[]).filter(r=>r.location?.kind==='media');
    if(media.length){const r=doc.createElement('div');r.className='explorer-row is-everything';r.append(openRow({name:'Todas as músicas do aparelho'},{iconId:'i-music',detail:'Uma lista só, de todas as pastas',onOpen:()=>{if(!loading)navigate([{name:'Todas as músicas',location:{kind:'everything'}}]);}}));$('everything').append(r);}
    for(const f of favorites)row(f,$('favorites'),{favorite:true});
    if(!favorites.length)empty($('favorites'),'Salve uma pasta para encontrá-la aqui e na biblioteca.');
    for(const r of roots.roots||[])row(r,$('volumes'));
    if(!roots.roots?.length)empty($('volumes'),roots.permitted?'Nenhum áudio indexado. Autorize uma pasta.':'Permita o acesso aos áudios ou autorize uma pasta.');
    for(const f of roots.folders||[])row(f,$('trees'),{error:f.error});
    if(!roots.folders?.length)empty($('trees'),'Nenhuma ainda.');
    $('permission').hidden=!!roots.permitted||!bridge;
  }
  function renderEntries(){
    $('roots').hidden=!!trail.length;$('browser').hidden=!trail.length;controls();
    $('title').textContent=trail.length?humanName(trail.at(-1).name):'Adicionar músicas';$('subtitle').hidden=!!trail.length;
    if(!trail.length)return;
    // Compact path: root, "…", and the last two folders.
    // O título já mostra a pasta atual; o caminho mostra só as de cima.
    const crumbs=trail.slice(0,-1).map((item,i)=>({name:humanName(item.name),i})),shown=crumbs.length>2?[null,...crumbs.slice(-2)]:crumbs;
    $('path').replaceChildren(button('Fontes',()=>{if(!loading){trail=[];entries=[];selected.clear();renderEntries();}},'explorer-crumb'));
    for(const c of shown){const sep=doc.createElement('span');sep.className='explorer-sep';sep.textContent='›';$('path').append(sep);
      if(!c){const dots=doc.createElement('span');dots.className='explorer-sep';dots.textContent='…';$('path').append(dots);continue;}
      const b=button(c.name,()=>{if(!loading&&c.i<trail.length-1)navigate(trail.slice(0,c.i+1));},'explorer-crumb');if(c.i===trail.length-1)b.setAttribute('aria-current','location');$('path').append(b);}
    const current=trail.at(-1),starred=favorites.some(f=>key(f)===key(current));$('star').hidden=current.location?.kind==='everything';$('import-label').textContent=current.location?.kind==='everything'?'Adicionar todas':'Adicionar a pasta';$('star').textContent=starred?'Remover das salvas':'Salvar pasta';$('star').setAttribute('aria-pressed',String(starred));
    const list=visible(),dirs=entries.filter(e=>e.directory).length,audio=entries.filter(e=>e.audio&&!e.directory).length;
    $('summary').textContent=[dirs&&`${dirs} ${dirs===1?'pasta':'pastas'}`,`${audio} ${audio===1?'áudio':'áudios'}`].filter(Boolean).join(' · ');
    $('entries').replaceChildren();
    const tracks=trackMap(getTracks()),everything=current.location?.kind==='everything';
    for(const e of list.slice(0,limit)){
      const r=doc.createElement('div');r.className='explorer-row';
      if(e.directory){
        r.append(openRow(e,{detail:'Pasta',onOpen:()=>{openFolder(e);}}));
        r.append(starFor(e,{...e,trail:[...trail,{name:e.name,location:e.location}]}));
      }else{
        const pick=doc.createElement('label');pick.className='explorer-pick';const checkbox=doc.createElement('input');checkbox.type='checkbox';checkbox.disabled=!e.audio||busy;checkbox.checked=selected.has(key(e));checkbox.setAttribute('aria-label','Selecionar '+(e.title||e.name));
        checkbox.addEventListener('change',()=>{if(checkbox.checked)selected.add(key(e));else selected.delete(key(e));controls();});pick.append(checkbox);
        const library=tracks.get(e.uri),imported=!!library;
        const play=doc.createElement('button');play.type='button';play.className='explorer-open explorer-file';play.disabled=!e.audio;
        const info=doc.createElement('span'),name=doc.createElement('strong'),detail=doc.createElement('small');name.textContent=e.title||e.name;
        detail.textContent=[e.artist||(e.title?'':extension(e.name)||e.mime||'Arquivo'),everything&&e.folder&&e.folder.replace(/\/$/,''),!e.title&&size(e.size),imported&&'Na biblioteca',!e.audio&&'Só visualização'].filter(Boolean).join(' · ');
        info.append(name,detail);play.append(info);play.setAttribute('aria-label',`Ouvir ${e.title||e.name}${e.artist?', '+e.artist:''}`);
        play.addEventListener('click',()=>{if(e.audio)playFrom(e);});
        r.append(pick,play);
        if(imported)r.classList.add('is-imported');
        if(e.audio){const add=iconButton(imported?'i-repeat':'i-plus',(imported?'Adicionar novamente ':'Adicionar ')+e.name,()=>{if(!busy&&!loading)importNodes([e],false);});add.classList.remove('explorer-star');r.append(add);}
      }
      $('entries').append(r);
    }
    if(!list.length)empty($('entries'),entries.length?'Nada com essa busca e esse filtro.':'Esta pasta está vazia ou não tem arquivos acessíveis.');
    $('more').hidden=list.length<=limit;
  }
  async function saveFavorite(item){
    try{
      if(bridge?.saved){const exists=favorites.some(f=>key(f)===key(item));const r=await bridge.saved(exists?'remove':'save',item);favorites=r.folders||[];}
      else favorites=toggleExplorerFavorite(favorites,item);
      onSavedFolders(favorites);renderRoots();renderEntries();
    }catch{status('Não foi possível salvar a pasta. Confira sua autorização.',true);}
  }
  const queue=createExplorerQueue({preview:bridge?.preview,release:ids=>native?.explorerReleasePreview?.(JSON.stringify(ids)),getTracks,onPlay:(list,start,options)=>onPlay?.(list,start,options),onError:message=>status(message,true)});
  function playFrom(e=null,shuffle=false){
    if(!onPlay||!trail.length)return;
    const current={...trail.at(-1)},options={query:$('search').value,filter:$('filter').value,sort:$('sort').value};
    const snapshot=explorerEntries(entries,options),wasLoading=loading;
    const full=async()=>{
      const rows=[];const targets=current.location.kind==='everything'?(roots.roots||[]).filter(x=>x.location?.kind==='media').map(x=>({...x.location,all:true})):[current.location];
      for(const loc of targets){const r=await bridge.list(loc,{batch:batch=>rows.push(...batch)});if(r.complete===false)throw Error('A pasta não terminou de carregar. Tente novamente.');rows.push(...(r.items||[]));}
      return explorerEntries(rows,options);
    };
    return queue.play({entries:snapshot,chosen:e,shuffle,origin:current.name,loadEntries:wasLoading?full:null});
  }
  async function navigate(next,force=false){
    if(!bridge)return;const generation=++revision;currentList?.cancel?.();loading=true;trail=next;entries=[];selected.clear();$('search').value='';limit=100;renderEntries();status('Lendo pasta…');
    const accept=batch=>{if(generation!==revision)return;entries.push(...batch);status(`${entries.length} itens encontrados · lendo…`);renderEntries();};
    try{
      const target=next.at(-1).location;
      const targets=target?.kind==='everything'?(roots.roots||[]).filter(x=>x.location?.kind==='media').map(x=>({...x.location,all:true})):[target];
      for(const location of targets){if(generation!==revision)return;currentList=bridge.list({...location,_refresh:force},{batch:accept});const result=await currentList;if(generation!==revision)return;if(result.complete===false)throw Error('Leitura interrompida. Atualize para tentar novamente.');accept(result.items||[]);}
      if(generation===revision)status('');
    }catch(e){if(generation===revision)status(e.message+' Use Autorizar pasta para selecioná-la novamente.',true);}
    finally{if(generation===revision){loading=false;currentList=null;renderEntries();}}
  }
  function openFolder(item){const next=item.trail||[...trail,{name:item.name,location:item.location}];return navigate(next);}
  async function refresh(force=false){
    if(!bridge)return;const generation=++revision;currentList?.cancel?.();loading=true;controls();
    try{const result=await bridge.roots();if(generation!==revision)return;roots=result;renderRoots();if(trail.length){loading=false;await navigate(trail,force);}else status('');}
    catch(e){if(generation===revision)status(e.message,true);}
    finally{if(generation===revision){loading=false;controls();}}
  }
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
  async function authorize(){if(!bridge||busy)return;loading=true;controls();try{const r=await bridge.choose();loading=false;roots=await bridge.roots();renderRoots();await navigate([{name:r.name,location:r.location}]);}catch(e){status(e.message,true);}finally{loading=false;controls();}}
  async function permission(){if(!bridge)return false;loading=true;controls();try{roots=await bridge.permission();renderRoots();status(roots.permitted?'':'Acesso não autorizado. Você ainda pode autorizar uma pasta pelo Android.');return !!roots.permitted;}catch(e){status(e.message,true);return false;}finally{loading=false;controls();}}
  $('close').addEventListener('click',()=>{if(!back())onClose();});
  $('back').addEventListener('click',()=>back());
  $('refresh').addEventListener('click',async()=>{await refresh(true);try{await validate();}catch(e){status(e.message,true);}});
  $('authorize').addEventListener('click',authorize);
  $('permission').addEventListener('click',permission);
  $('pick').addEventListener('click',()=>{if(!busy)chooseFiles();});
  $('star').addEventListener('click',()=>{if(trail.length)saveFavorite({...trail.at(-1),trail:[...trail]});});
  $('play-all').addEventListener('click',()=>playFrom());$('shuffle').addEventListener('click',()=>playFrom(null,true));
  for(const id of ['search','filter','sort'])$(id).addEventListener(id==='search'?'input':'change',()=>{limit=100;selected.clear();renderEntries();});
  $('more').addEventListener('click',()=>{limit+=100;renderEntries();});
  $('select-all').addEventListener('click',()=>{const audio=visible().filter(e=>e.audio&&!e.directory);const all=audio.every(e=>selected.has(key(e)));for(const e of audio)all?selected.delete(key(e)):selected.add(key(e));renderEntries();});
  $('import-selected').addEventListener('click',()=>importNodes(entries.filter(e=>selected.has(key(e))&&!e.directory),false));
  const confirm=doc.createElement('dialog');confirm.className='explorer-confirm';confirm.innerHTML='<h2>Adicionar pasta</h2><p>Os arquivos originais continuam no mesmo lugar.</p><label><input type="checkbox" id="explorer-recursive"> Incluir subpastas</label><div class="explorer-actions"><button type="button" id="explorer-confirm-no" class="subtle-button">Cancelar</button><button type="button" id="explorer-confirm-yes" class="primary-button">Adicionar músicas</button></div>';(doc.body||panel).append(confirm);
  $('import-folder').addEventListener('click',()=>{if(!trail.length||busy)return;if(trail.at(-1).location?.kind==='everything'){importNodes(visible().filter(e=>e.audio&&!e.directory),false);return;}$('recursive').checked=false;confirm.showModal();});
  $('confirm-no').addEventListener('click',()=>confirm.close());$('confirm-yes').addEventListener('click',()=>{confirm.close();importNodes([{...trail.at(-1),directory:true}],$('recursive').checked);});
  $('cancel').addEventListener('click',()=>{bridge?.cancel();$('cancel').disabled=true;status('Cancelando… Os lotes concluídos serão mantidos.');});
  function back(){if(!trail.length)return false;if(loading){revision++;currentList?.cancel?.();loading=false;}if(trail.length===1){trail=[];entries=[];selected.clear();renderEntries();}else navigate(trail.slice(0,-1));return true;}
  // Suggestion card for a small library (the app decides when it shows).
  const hint=doc.createElement('aside');hint.className='explorer-hint';hint.innerHTML='<span class="folder-row-icon"><svg aria-hidden="true"><use href="#i-folder"/></svg></span><div><strong>Faltou alguma música?</strong><p>Veja tudo o que está no aparelho.</p></div><button type="button" class="primary-button" data-explore>Ver</button><button type="button" class="icon-button" data-dismiss aria-label="Dispensar esta sugestão"><svg aria-hidden="true"><use href="#i-close"/></svg></button>';
  let dismissed=false;try{dismissed=localStorage.getItem(HINT)==='true';}catch{}hint.hidden=dismissed;doc.getElementById('files-screen').prepend(hint);
  hint.querySelector('[data-explore]').addEventListener('click',()=>globalThis.__ondaOpenExplorer?.());hint.querySelector('[data-dismiss]').addEventListener('click',()=>{dismissed=true;hint.hidden=true;try{localStorage.setItem(HINT,'true');}catch{}});
  renderRoots();controls();if(!bridge)status('O Explorer precisa do APK Android para acessar arquivos reais.',true);
  let validation=null,lastValidation=0;
  const checkLinks=()=>{if(validation||Date.now()-lastValidation<30000)return;validation=validate().then(()=>{lastValidation=Date.now();}).catch(e=>status(e.message,true)).finally(()=>{validation=null;});};
  doc.addEventListener('visibilitychange',()=>{if(!doc.hidden){checkLinks();if(!panel.hidden)refresh();}});
  ready().then(checkLinks);
  if(bridge?.saved)ready().then(async()=>{
    let r=await bridge.saved();const existing=new Set((r.folders||[]).map(key));let migrated=true;
    if(localStorage.getItem('onda:explorer-saved-migrated')!=='true')for(const item of favorites)if(!existing.has(key(item))){try{r=await bridge.saved('save',item);existing.add(key(item));}catch{migrated=false;}}
    if(migrated)localStorage.setItem('onda:explorer-saved-migrated','true');
    favorites=r.folders||[];onSavedFolders(favorites);renderRoots();
  }).catch(()=>status('Não foi possível carregar as pastas salvas.',true));
  return {open:item=>openFolder(item),cancelQueue:()=>queue.cancel(),saved:()=>favorites,changeSaved:async(action,item)=>{if(!bridge?.saved)throw Error('Atualize o APK.');const r=await bridge.saved(action,item);favorites=r.folders||[];onSavedFolders(favorites);renderRoots();renderEntries();},activate:()=>{refresh();checkLinks();},back,refresh,authorize,permission,hint,showHint:show=>{hint.hidden=dismissed||!show;},get busy(){return busy;},get depth(){return trail.length;}};
}

