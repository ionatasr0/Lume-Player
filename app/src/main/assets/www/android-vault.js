// Onda Vault — "Sua música, seu espaço."
// Cópias privadas e exatas (byte a byte) das músicas escolhidas pelo usuário, guardadas pelo
// app Android em files/vault. Esta camada só pede, mostra e remove cópias; quem copia e toca é o nativo.
// A música continua sendo a mesma entrada da biblioteca: nada é duplicado e não existe outro player.

const MB=1024*1024;
export function formatBytes(bytes){
  const value=Math.max(0,Number(bytes)||0);
  if(value<MB)return `${Math.max(value>0?1:0,Math.round(value/1024))} KB`;
  if(value<1024*MB)return `${new Intl.NumberFormat('pt-BR',{maximumFractionDigits:value<10*MB?1:0}).format(value/MB)} MB`;
  return `${new Intl.NumberFormat('pt-BR',{maximumFractionDigits:2}).format(value/(1024*MB))} GB`;
}
export function cleanReport(value){
  const ids=Array.isArray(value?.ids)?value.ids.filter(id=>typeof id==='string'&&/^[A-Za-z0-9_-]{1,100}$/.test(id)):[];
  return {count:ids.length,bytes:Math.max(0,Number(value?.bytes)||0),files:Math.max(0,Number(value?.files)||0),ids};
}
/** Somente faixas reais da biblioteca podem ir para o Vault (nunca as demonstrações). */
export function vaultCandidates(tracks){return tracks.filter(t=>t&&!t.demo&&t.kind!=='video'&&typeof t.id==='string');}
export function vaultPayload(tracks){return vaultCandidates(tracks).map(t=>({id:t.id,title:String(t.title||'').slice(0,200),artist:String(t.artist||'').slice(0,160),fileName:String(t.fileName||'').slice(0,260),format:String(t.format||'').slice(0,20)}));}
export function vaultSummary(report){
  if(!report.count)return {title:'Nenhuma música guardada',detail:'0 MB ocupados'};
  return {title:`${report.count} ${report.count===1?'música guardada':'músicas guardadas'}`,detail:`${formatBytes(report.bytes)} ocupados`};
}

export function createVaultBridge(bridge=globalThis.OndaAndroid){
  const supported=!!bridge?.vaultReport;
  const pending=new Map();let serial=0;
  globalThis.__ondaVaultEvent=message=>{
    const entry=pending.get(message?.requestId);if(!entry)return;
    if(message.type==='progress')entry.onProgress?.(message);
    if(message.type==='done'){pending.delete(message.requestId);entry.resolve(message);}
  };
  const report=()=>{try{return cleanReport(JSON.parse(bridge.vaultReport()||'{}'));}catch{return cleanReport({});}};
  return {
    supported,report,
    save(tracks,{onProgress}={}){
      const payload=vaultPayload(tracks);if(!supported)return Promise.reject(Error('O Onda Vault está disponível no app Android.'));
      if(!payload.length)return Promise.resolve({saved:0,already:0,failed:0,errors:[],report:report()});
      const requestId=`vault-${Date.now().toString(36)}-${++serial}`;
      return new Promise(resolve=>{pending.set(requestId,{resolve,onProgress});bridge.vaultSave(requestId,JSON.stringify(payload));});
    },
    cancel(){bridge?.vaultCancel?.();},
    remove(ids){if(!supported)return report();try{return cleanReport(JSON.parse(bridge.vaultRemove(JSON.stringify(ids))||'{}'));}catch{return report();}}
  };
}

export function setupVault({getTracks,notify=()=>{},escape=v=>String(v),icon=()=>'',bridge=globalThis.OndaAndroid,doc=document}){
  const vault=createVaultBridge(bridge);
  const $=id=>doc.getElementById(id);
  const ids=new Set();globalThis.__ondaVaultIds=ids;
  let busy=false,query='',filter='all',shown=150;const selected=new Set();

  function changed(report){
    ids.clear();for(const id of report.ids)ids.add(id);
    const summary=vaultSummary(report);
    if($('vault-count'))$('vault-count').textContent=summary.title;
    if($('vault-size'))$('vault-size').textContent=summary.detail;
    if($('vault-dialog-summary'))$('vault-dialog-summary').textContent=`${summary.title} · ${summary.detail}`;
    doc.dispatchEvent(new CustomEvent('onda:vault-changed',{detail:report}));
    renderTrackMenu();renderList();
  }
  const refresh=()=>changed(vault.report());

  // Diálogo de gerenciamento: salvar várias de uma vez e excluir cópias.
  const dialog=doc.createElement('dialog');dialog.id='vault-dialog';dialog.className='vault-dialog';dialog.setAttribute('aria-labelledby','vault-dialog-title');
  dialog.innerHTML=`<div class="dialog-heading"><h2 id="vault-dialog-title">Onda Vault</h2><button class="icon-button" type="button" data-close-dialog="vault-dialog" aria-label="Fechar Onda Vault">${icon('close')}</button></div>
  <p class="vault-tagline">Sua música, seu espaço.</p><p id="vault-dialog-summary" class="vault-dialog-summary"></p>
  <label class="vault-search"><span class="sr-only">Buscar músicas</span><input id="vault-search" type="search" placeholder="Buscar faixa, artista ou álbum" autocomplete="off"></label>
  <div class="vault-filters" role="radiogroup" aria-label="Mostrar"><button type="button" role="radio" data-vault-filter="all" aria-checked="true">Todas</button><button type="button" role="radio" data-vault-filter="saved" aria-checked="false">No Vault</button><button type="button" role="radio" data-vault-filter="outside" aria-checked="false">Fora do Vault</button></div>
  <label class="vault-select-all"><input id="vault-select-all" type="checkbox"> <span>Selecionar as músicas listadas</span></label>
  <div id="vault-list" class="vault-list" role="list"></div>
  <div id="vault-progress-row" class="vault-progress-row" hidden><progress id="vault-progress" max="1" value="0"></progress><span id="vault-progress-text" role="status" aria-live="polite"></span><button type="button" class="subtle-button" id="vault-cancel">Interromper</button></div>
  <div class="vault-actions"><button type="button" class="primary-button" id="vault-save" disabled>Salvar no Onda</button><button type="button" class="subtle-button danger-link" id="vault-delete" disabled>Excluir cópias</button></div>
  <p class="vault-note">O Onda copia os arquivos exatamente como são, sem converter ou recomprimir. Os originais nunca são alterados ou apagados.</p>`;
  doc.body.append(dialog);
  dialog.querySelector('[data-close-dialog]').addEventListener('click',()=>dialog.close());
  dialog.addEventListener('cancel',event=>{if(busy)event.preventDefault();});

  // Confirmação no visual do app (sem o diálogo genérico do navegador).
  const ask=doc.createElement('dialog');ask.id='vault-confirm';ask.className='vault-confirm';
  ask.innerHTML=`<h2 id="vault-confirm-title">Excluir do Onda Vault?</h2><p id="vault-confirm-text"></p><div class="vault-actions"><button type="button" class="subtle-button" value="cancel" id="vault-confirm-no">Manter</button><button type="button" class="primary-button" value="ok" id="vault-confirm-yes">Excluir cópia</button></div>`;
  ask.setAttribute('aria-labelledby','vault-confirm-title');doc.body.append(ask);
  function confirmDelete(text){
    return new Promise(resolve=>{
      $('vault-confirm-text').textContent=text;
      const done=value=>{ask.removeEventListener('close',onClose);if(ask.open)ask.close();resolve(value);};
      const onClose=()=>done(false);ask.addEventListener('close',onClose);
      $('vault-confirm-yes').onclick=()=>done(true);$('vault-confirm-no').onclick=()=>done(false);
      ask.showModal();
    });
  }

  function listed(){
    const words=query.trim().toLocaleLowerCase('pt-BR');
    return vaultCandidates(getTracks()).filter(t=>(filter==='all'||(filter==='saved')===ids.has(t.id))&&(!words||`${t.title} ${t.artist} ${t.album}`.toLocaleLowerCase('pt-BR').includes(words)))
      .sort((a,b)=>String(a.title).localeCompare(String(b.title),'pt-BR'));
  }
  function renderList(){
    if(!dialog.open)return;
    const tracks=listed(),list=$('vault-list');
    list.innerHTML=tracks.slice(0,shown).map(t=>`<label class="vault-row" role="listitem"><input type="checkbox" data-vault-id="${escape(t.id)}"${selected.has(t.id)?' checked':''}${busy?' disabled':''}><span class="vault-row-text"><strong>${escape(t.title)}</strong><small>${escape(t.artist)}${t.format?' · '+escape(t.format):''}</small></span>${ids.has(t.id)?`<span class="vault-badge">${icon('vault')}No Vault</span>`:''}</label>`).join('')
      +(tracks.length>shown?`<button type="button" class="subtle-button vault-more" id="vault-more">Mostrar mais ${tracks.length-shown}</button>`:'')
      +(!tracks.length?`<p class="vault-empty">${getTracks().some(t=>!t.demo)?'Nada por aqui com esse filtro.':'Adicione músicas à biblioteca para guardá-las no Onda.'}</p>`:'');
    $('vault-more')?.addEventListener('click',()=>{shown+=150;renderList();});
    const visible=tracks.map(t=>t.id);
    $('vault-select-all').checked=visible.length>0&&visible.every(id=>selected.has(id));
    $('vault-select-all').disabled=busy||!visible.length;
    const chosen=[...selected],toSave=chosen.filter(id=>!ids.has(id)).length,toDelete=chosen.filter(id=>ids.has(id)).length;
    $('vault-save').disabled=busy||!toSave;$('vault-save').textContent=toSave?`Salvar no Onda (${toSave})`:'Salvar no Onda';
    $('vault-delete').disabled=busy||!toDelete;$('vault-delete').textContent=toDelete?`Excluir cópias (${toDelete})`:'Excluir cópias';
  }
  $('vault-list').addEventListener('change',event=>{const id=event.target.dataset?.vaultId;if(!id)return;event.target.checked?selected.add(id):selected.delete(id);renderList();});
  $('vault-select-all').addEventListener('change',event=>{for(const t of listed())event.target.checked?selected.add(t.id):selected.delete(t.id);renderList();});
  $('vault-search').addEventListener('input',event=>{query=event.target.value;shown=150;renderList();});
  dialog.querySelectorAll('[data-vault-filter]').forEach(button=>button.addEventListener('click',()=>{filter=button.dataset.vaultFilter;shown=150;dialog.querySelectorAll('[data-vault-filter]').forEach(b=>b.setAttribute('aria-checked',String(b===button)));renderList();}));

  async function save(trackIds,{fromMenu=false}={}){
    if(busy){notify('Aguarde a cópia atual terminar.');return;}
    const tracks=vaultCandidates(getTracks()).filter(t=>trackIds.includes(t.id)&&!ids.has(t.id));
    if(!tracks.length){notify(trackIds.length===1?'Esta música já está protegida no Onda Vault.':'Essas músicas já estão no Onda Vault.');return;}
    busy=true;dialog.classList.add('is-busy');renderList();
    const row=$('vault-progress-row');row.hidden=false;$('vault-progress').max=tracks.length;$('vault-progress').value=0;$('vault-progress-text').textContent='Preparando cópia…';
    if(fromMenu)notify(`Guardando “${tracks[0].title}” no Onda…`,2500);
    try{
      const result=await vault.save(tracks,{onProgress:p=>{$('vault-progress').value=p.done;$('vault-progress-text').textContent=`Copiando ${p.done+1} de ${p.total}${p.title?' · '+p.title:''}`;}});
      selected.clear();changed(cleanReport(result.report||vault.report()));
      const parts=[];
      if(result.saved)parts.push(`${result.saved} ${result.saved===1?'música guardada':'músicas guardadas'} no Onda`);
      if(result.already)parts.push(`${result.already} já ${result.already===1?'estava':'estavam'} no Vault`);
      if(result.failed)parts.push(`${result.failed} não ${result.failed===1?'pôde':'puderam'} ser copiada${result.failed===1?'':'s'}${result.errors?.[0]?.message?' — '+result.errors[0].message:''}`);
      if(result.cancelled)parts.push('cópia interrompida');
      notify((parts.join(' · ')||'Nada foi copiado.')+'.',6500);
    }catch(error){notify(error.message||'Não foi possível guardar no Onda Vault.');}
    finally{busy=false;dialog.classList.remove('is-busy');row.hidden=true;renderList();}
  }
  function remove(trackIds){
    const chosen=trackIds.filter(id=>ids.has(id));if(!chosen.length||busy)return;
    const report=vault.remove(chosen);chosen.forEach(id=>selected.delete(id));changed(report);
    notify(`${chosen.length} ${chosen.length===1?'cópia excluída':'cópias excluídas'} do Onda Vault. As músicas continuam na biblioteca.`,5000);
  }
  $('vault-save').addEventListener('click',()=>save([...selected]));
  $('vault-delete').addEventListener('click',()=>{
    const chosen=[...selected].filter(id=>ids.has(id));if(!chosen.length)return;
    confirmDelete(`${chosen.length===1?'A cópia será excluída':'As '+chosen.length+' cópias serão excluídas'} do Onda Vault. As músicas continuam na biblioteca e os originais não são tocados.`).then(ok=>{if(ok)remove(chosen);});
  });
  $('vault-cancel').addEventListener('click',()=>vault.cancel());

  // Opção "Salvar no Onda" no menu de cada faixa.
  const menu=$('track-menu'),menuButton=$('track-vault');
  function menuTrack(){return getTracks().find(t=>t.id===menu?.dataset.trackId);}
  function renderTrackMenu(){
    if(!menuButton)return;const track=menuTrack();
    const eligible=!!track&&vault.supported&&vaultCandidates([track]).length>0;menuButton.hidden=!eligible;if(!eligible)return;
    const inVault=ids.has(track.id);
    menuButton.querySelector('span').innerHTML=inVault?'Protegida no Onda Vault<small>Tocar a cópia se o original sumir · toque para excluir a cópia</small>':'Salvar no Onda<small>Guardar uma cópia exata dentro do app</small>';
    menuButton.classList.toggle('is-saved',inVault);
  }
  if(menu)new MutationObserver(renderTrackMenu).observe(menu,{attributes:true,attributeFilter:['open','data-track-id']});
  menuButton?.addEventListener('click',()=>{
    const track=menuTrack();if(!track)return;
    if(ids.has(track.id)){menu.close();confirmDelete(`A cópia de “${track.title}” será excluída do Onda Vault. A música continua na biblioteca.`).then(ok=>{if(ok)remove([track.id]);});}
    else{menu.close();save([track.id],{fromMenu:true});}
  });

  // Ao remover uma música da biblioteca, avisar que a cópia do Vault também sai.
  const removeDialog=$('remove-dialog');
  if(removeDialog)new MutationObserver(()=>{
    if(!removeDialog.open)return;const track=menuTrack();
    removeDialog.querySelector('.vault-remove-note')?.remove();
    if(track&&ids.has(track.id)){const note=doc.createElement('p');note.className='vault-remove-note';note.textContent='A cópia guardada no Onda Vault também será excluída.';$('remove-description')?.after(note);}
  }).observe(removeDialog,{attributes:true,attributeFilter:['open']});

  $('vault-manage')?.addEventListener('click',()=>{selected.clear();query='';$('vault-search').value='';filter='all';shown=150;dialog.querySelectorAll('[data-vault-filter]').forEach(b=>b.setAttribute('aria-checked',String(b.dataset.vaultFilter==='all')));dialog.showModal();refresh();});
  const section=$('vault-settings');if(section)section.hidden=!vault.supported;

  refresh();
  return {refresh,has:id=>ids.has(id),save,remove,dialog};
}
