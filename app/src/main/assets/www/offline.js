export function setupOffline({notify,getLibrarySummary}) {
  const $=id=>document.getElementById(id);
  let registration=null;
  let installPrompt=null;
  let started=false;
  let reloadingForUpdate=false;
  let operation=false;
  let preparationTimer=null;
  const state={phase:'preparing',ready:false,online:navigator.onLine,protected:false,installed:matchMedia('(display-mode: standalone)').matches || navigator.standalone===true};
  const supported='serviceWorker' in navigator && window.isSecureContext;

  function render() {
    const ready=state.ready;
    const online=state.online;
    let title=ready ? online ? 'Pronto para ouvir offline' : 'Sem internet. Com música.' : 'Preparando o modo offline…';
    let detail=ready ? 'O ONDA já pode abrir sem conexão neste navegador. Seus arquivos salvos ficam disponíveis para ouvir e assistir.' : 'Mantenha a conexão por mais um momento enquanto guardamos o player e os três instrumentais de demonstração.';
    if(state.phase==='unsupported') {title='Abra no navegador do aparelho';detail='Este navegador não permite preparar o modo offline. Abra o endereço do ONDA no Chrome ou Safari e tente novamente.';}
    else if(state.phase==='error') {title='A preparação não foi concluída';detail=online ? 'Confira sua conexão e tente novamente. Seus arquivos pessoais continuam no navegador.' : 'O ONDA precisa de uma primeira preparação com internet. Conecte-se e tente novamente.';}
    $('offline-status-title').textContent=title;
    $('offline-status-detail').textContent=detail;
    $('offline-status-card').dataset.state=state.phase;
    $('offline-button').dataset.state=state.phase;
    $('offline-button').setAttribute('aria-label',title+'. Abrir opções de offline');
    $('offline-button').title=title;
    $('offline-indicator-label').textContent=ready ? online ? 'Pronto para offline' : 'Ouvindo offline' : state.phase==='preparing' ? 'Preparando offline…' : 'Opções de offline';
    for(const id of ['offline-status-icon','offline-indicator-icon']) $(id).setAttribute('href',ready ? '#i-offline-ready' : state.phase==='preparing' ? '#i-download' : '#i-offline');
    $('prepare-offline').disabled=!supported || operation || state.phase==='preparing' || !online;
    $('prepare-offline').textContent=ready ? 'Conferir disponibilidade' : 'Tentar novamente';
    $('offline-update').hidden=!registration?.waiting;
    $('offline-update').disabled=operation || !online;
    $('install-onda').textContent=state.installed ? 'ONDA instalado' : installPrompt ? 'Instalar ONDA' : 'Adicionar à tela inicial';
    $('install-onda').disabled=state.installed;
    $('protect-storage').textContent=state.protected ? 'Armazenamento protegido' : 'Manter arquivos no aparelho';
    $('protect-storage').disabled=state.protected || !navigator.storage?.persist;
    const library=getLibrarySummary();
    const saved=library.saved;
    $('offline-library-summary').textContent=!library.loaded ? 'Conferindo sua biblioteca…' : saved ? `${saved} ${saved===1 ? 'arquivo pessoal salvo' : 'arquivos pessoais salvos'} neste navegador.` : 'Importe seus forrós, suas músicas e seus vídeos para levar com você.';
    $('offline-temporary').hidden=!library.temporary;
    $('offline-temporary').textContent=`${library.temporary} ${library.temporary===1 ? 'arquivo está apenas nesta sessão e ainda não foi salvo' : 'arquivos estão apenas nesta sessão e ainda não foram salvos'} no aparelho. Importe novamente quando houver espaço disponível.`;
    $('offline-demo-summary').textContent=ready ? 'Os 3 instrumentais da Sessão ONDA também estão disponíveis offline.' : 'A Sessão ONDA será guardada junto com o player.';
    if(state.protected) $('storage-description').textContent='O navegador concedeu armazenamento persistente. Limpar os dados do site ainda remove sua biblioteca.';
  }

  function send(worker,type,timeout=8000) {
    return new Promise((resolve,reject)=>{
      if(!worker) return reject(new Error('worker_unavailable'));
      const channel=new MessageChannel();
      const timer=setTimeout(()=>{channel.port1.close();reject(new Error('worker_timeout'));},timeout);
      channel.port1.onmessage=event=>{clearTimeout(timer);channel.port1.close();resolve(event.data);};
      channel.port1.onmessageerror=()=>{clearTimeout(timer);channel.port1.close();reject(new Error('worker_response'));};
      try {worker.postMessage({type},[channel.port2]);} catch(error) {clearTimeout(timer);channel.port1.close();reject(error);}
    });
  }

  async function refresh() {
    const worker=navigator.serviceWorker.controller || registration?.active;
    if(!worker) return false;
    try {
      const result=await send(worker,'OFFLINE_STATUS');
      state.ready=result.ready===true && !!navigator.serviceWorker.controller;
      if(state.ready) {state.phase='ready';clearTimeout(preparationTimer);}
      else if(!operation && !registration?.installing) state.phase='error';
      render();
      return state.ready;
    } catch {state.ready=false;state.phase='error';render();return false;}
  }

  function watch(worker) {
    if(!worker) return;
    worker.addEventListener('statechange',()=>{
      if(worker.state==='activated') refresh();
      if(worker.state==='installed') render();
      if(worker.state==='redundant' && !state.ready) {state.phase='error';render();}
    });
  }

  async function start() {
    if(operation || !supported) return;
    operation=true;
    if(!state.ready) state.phase='preparing';
    render();
    clearTimeout(preparationTimer);
    preparationTimer=setTimeout(()=>{if(!state.ready){state.phase='error';render();}},45000);
    try {
      registration=await navigator.serviceWorker.register('./sw.js',{scope:'./',updateViaCache:'none'});
      watch(registration.installing);
      registration.addEventListener('updatefound',()=>watch(registration.installing));
      if(registration.active) await refresh();
      if(!registration.installing && registration.active && !state.ready && state.online) {
        const result=await send(registration.active,'PREPARE_OFFLINE',45000);
        if(result.error) throw new Error(result.error);
        await refresh();
      }
      navigator.serviceWorker.ready.then(()=>refresh());
    } catch {
      // An existing controller can continue serving cached files even if an update check fails offline.
      const usable=navigator.serviceWorker.controller && await refresh();
      if(!usable) {state.phase='error';state.ready=false;}
    } finally {operation=false;render();}
  }

  async function prepare() {
    if(operation) return;
    if(!registration?.active) {await start();return;}
    operation=true;
    state.phase='preparing';render();
    try {
      if(!(await refresh())) {
        const result=await send(registration.active,'PREPARE_OFFLINE',45000);
        if(result.error) throw new Error(result.error);
      }
      const ready=await refresh();
      if(ready) notify('ONDA pronto para ouvir offline. O forró está garantido. 🎵',4500);
    } catch {state.ready=false;state.phase='error';}
    finally {operation=false;render();}
  }

  $('offline-button').addEventListener('click',()=>{render();$('offline-dialog').showModal();if(supported && started) refresh();});
  $('close-offline').addEventListener('click',()=>$('offline-dialog').close());
  $('prepare-offline').addEventListener('click',prepare);
  $('offline-update').addEventListener('click',()=>{
    if(!registration?.waiting) return;
    reloadingForUpdate=true;
    $('offline-update').disabled=true;
    registration.waiting.postMessage({type:'ACTIVATE_UPDATE'});
  });
  $('install-onda').addEventListener('click',async()=>{
    if(installPrompt) {
      const prompt=installPrompt;installPrompt=null;
      try {await prompt.prompt();await prompt.userChoice;} catch {}
      render();
    } else $('install-instructions').hidden=false;
  });
  $('protect-storage').addEventListener('click',async()=>{
    if(!navigator.storage?.persist) return;
    $('protect-storage').disabled=true;
    try {
      state.protected=await navigator.storage.persist();
      if(!state.protected) $('storage-description').textContent='O navegador manteve o armazenamento padrão. Seus arquivos continuam salvos, mas podem ser removidos se o aparelho ficar sem espaço.';
    } catch {$('storage-description').textContent='Não foi possível solicitar a proteção agora. Seus arquivos salvos continuam disponíveis.';}
    render();
  });
  window.addEventListener('beforeinstallprompt',event=>{event.preventDefault();installPrompt=event;render();});
  window.addEventListener('appinstalled',()=>{state.installed=true;installPrompt=null;render();});
  window.addEventListener('offline',()=>{state.online=false;render();});
  window.addEventListener('online',()=>{state.online=true;render();if(!state.ready)start();else registration?.update().catch(()=>{});});
  if(supported) {
    navigator.serviceWorker.addEventListener('controllerchange',()=>{
      if(reloadingForUpdate) {location.reload();return;}
      refresh();
    });
    const begin=()=>{if(started)return;started=true;start();};
    if(document.readyState==='complete') begin(); else window.addEventListener('load',begin,{once:true});
  } else state.phase='unsupported';
  if(navigator.storage?.persisted) navigator.storage.persisted().then(value=>{state.protected=value;render();}).catch(()=>{});
  render();
  return {refreshLibrary:render};
}
