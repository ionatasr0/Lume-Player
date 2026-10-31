// Onda 0.14 — recepção, nome do usuário, saudação por horário e "Todo o aparelho".
// O perfil fica em localStorage "onda:profile" (separado de "onda:settings", que é regravado inteiro pelo app).

const PROFILE_KEY='onda:profile';
const RESCAN_MS=5*60*1000;

export function cleanName(value){
  return String(value??'').replace(/[\u0000-\u001f\u007f<>]/g,'').replace(/\s+/g,' ').trim().slice(0,24);
}
export function cleanProfile(value){
  const v=value&&typeof value==='object'?value:{};
  // 2026: boas-vindas opcionais (Configurações › Você). Desligadas por padrão: sem saudação e sem recepção automática.
  return {name:cleanName(v.name),welcomed:v.welcomed===true,enabled:v.enabled===true,scope:v.scope==='device'?'device':'folders',lastScan:Number.isFinite(v.lastScan)?v.lastScan:0};
}
export function dayPeriod(date=new Date()){
  const h=date.getHours();
  return h<5?'madrugada':h<12?'manha':h<18?'tarde':'noite';
}
const SALUTE={madrugada:'Boa madrugada',manha:'Bom dia',tarde:'Boa tarde',noite:'Boa noite'};
const EYEBROW={madrugada:'O SOM BAIXINHO É TODO SEU',manha:'O DIA COMEÇA NO SEU RITMO',tarde:'SUA FREQUÊNCIA',noite:'A NOITE PEDE TRILHA SONORA'};
/** "Boa tarde, Jooj" (sem nome: "Boa tarde"). O ponto de exclamação é desenhado em destaque pela tela. */
export function greeting(name,date=new Date()){const base=SALUTE[dayPeriod(date)],n=cleanName(name);return n?`${base}, ${n}`:base;}
export const greetingEyebrow=(date=new Date())=>EYEBROW[dayPeriod(date)];

export function setupWelcome({getTracks,discovery,explorer={},autoAdd=()=>false,notify=()=>{},doc=document,bridge=globalThis.OndaAndroid,storage=globalThis.localStorage}){
  const $=id=>doc.getElementById(id);
  let profile;try{profile=cleanProfile(JSON.parse(storage.getItem(PROFILE_KEY)||'{}'));}catch{profile=cleanProfile();}
  const save=()=>{try{storage.setItem(PROFILE_KEY,JSON.stringify(profile));}catch{}};
  const nativeScope=typeof bridge?.setLibraryScope==='function';
  if(nativeScope){try{profile.scope=bridge.libraryScope()==='device'?'device':'folders';}catch{}}

  // Saudação no Início
  const heading=doc.querySelector('#home-screen .home-heading');
  function renderGreeting(){
    if(!heading)return;
    const h1=heading.querySelector('h1'),eyebrow=heading.querySelector('.eyebrow');
    h1.replaceChildren(doc.createTextNode(greeting(profile.name)));const mark=doc.createElement('span');mark.textContent='!';h1.append(mark);
    h1.classList.toggle('is-long',h1.textContent.length>17);
    eyebrow.textContent=greetingEyebrow();
  }
  // O Início nativo lê a saudação daqui (só aparece com as boas-vindas ligadas).
  const refreshHome=()=>{try{globalThis.__ondaHomeRefresh?.();}catch{}};
  globalThis.__ondaWelcomeState=()=>({enabled:profile.enabled,name:profile.name});
  // Nome nas Configurações
  const nameInput=$('settings-name');
  if(nameInput){
    nameInput.value=profile.name;
    nameInput.addEventListener('input',()=>{profile.name=cleanName(nameInput.value);save();renderGreeting();refreshHome();});
    nameInput.addEventListener('change',()=>{nameInput.value=profile.name;});
  }
  // Onde procurar músicas (Configurações > Biblioteca de músicas)
  const scopeSelect=$('settings-library-scope');
  function setScope(scope,{scanNow=false}={}){
    profile.scope=scope==='device'?'device':'folders';save();
    if(nativeScope){try{bridge.setLibraryScope(profile.scope);}catch{}}
    if(scopeSelect)scopeSelect.value=profile.scope;
    const label=doc.querySelector('#music-discovery-dialog .discovery-scope strong');if(label)label.textContent=profile.scope==='device'?'Todo o aparelho':'Music + Download';
    if(scanNow&&profile.scope==='device')explorer.device?.();
  }
  if(scopeSelect){
    scopeSelect.closest('.settings-row').hidden=!nativeScope;
    scopeSelect.value=profile.scope;
    scopeSelect.addEventListener('change',()=>setScope(scopeSelect.value,{scanNow:true}));
  }
  setScope(profile.scope);

  // "Todo o aparelho": acompanha músicas novas ao abrir e ao voltar ao app (no máximo a cada 5 minutos).
  let scanning=false;
  async function autoScan(force=false){
    // 2026: só adiciona sozinho se a pessoa ligar "Adicionar músicas novas sozinho" nas Configurações.
    if(typeof bridge?.configureCatalogDiscovery==='function'){bridge.configureCatalogDiscovery(autoAdd());return;}
    if(profile.scope!=='device'||!autoAdd()||scanning||!discovery?.autoScan)return;
    if(!force&&Date.now()-profile.lastScan<RESCAN_MS)return;
    if(typeof bridge?.musicPermitted==='function'&&!bridge.musicPermitted())return; // nunca pede permissão sozinho
    scanning=true;
    try{const result=await discovery.autoScan();if(result){profile.lastScan=Date.now();save();if(result.added)notify(`${result.added} ${result.added===1?'música nova encontrada':'músicas novas encontradas'} no aparelho.`,5000);}}
    finally{scanning=false;}
  }
  doc.addEventListener('visibilitychange',()=>{if(!doc.hidden){renderGreeting();autoScan();}});
  // A single visible-page timer; background playback never wakes this greeting clock.
  let greetingTimer=null;
  function scheduleGreeting(){
    clearTimeout(greetingTimer);greetingTimer=null;
    if(!doc.hidden&&profile.enabled)greetingTimer=setTimeout(()=>{renderGreeting();scheduleGreeting();},60000);
  }
  doc.addEventListener('visibilitychange',scheduleGreeting);

  // Recepção: aparece uma vez (também para quem atualiza, para escolher o nome e a biblioteca).
  const dialog=doc.createElement('dialog');dialog.id='welcome';dialog.className='welcome';dialog.setAttribute('aria-labelledby','welcome-title');
  const libraryStep=nativeScope?`
    <section class="welcome-step" data-step="library" hidden>
      <p class="welcome-eyebrow">SUA BIBLIOTECA</p><h2>Onde estão suas músicas?</h2>
      <p class="welcome-text">Você pode mudar isso depois em Configurações.</p>
      <div class="welcome-choices" role="radiogroup" aria-label="Onde procurar músicas">
        <button type="button" class="welcome-choice" role="radio" aria-checked="true" data-scope="device"><span class="welcome-choice-icon"><svg><use href="#i-headphones"/></svg></span><span><strong>Todo o aparelho</strong><small>O Onda encontra suas músicas no armazenamento interno e no cartão SD, e acompanha as novas sozinho. Mensagens de voz, gravações e toques ficam de fora.</small></span></button>
        <button type="button" class="welcome-choice" role="radio" aria-checked="false" data-scope="folders"><span class="welcome-choice-icon"><svg><use href="#i-library"/></svg></span><span><strong>Pastas que eu escolher</strong><small>Você escolhe as pastas e o Onda olha só nelas. Ideal para quem guarda tudo numa pasta de música.</small></span></button>
      </div>
      <p class="welcome-note" id="welcome-library-note" hidden></p>
      <div class="welcome-actions"><button type="button" class="primary-button" data-next>Continuar</button><button type="button" class="subtle-button" data-keep-library hidden>Manter como está</button></div>
    </section>`:'';
  dialog.innerHTML=`<div class="welcome-shell">
    <div class="welcome-progress" aria-hidden="true"></div>
    <section class="welcome-step" data-step="hello">
      <svg class="welcome-logo" viewBox="0 0 32 32" aria-hidden="true"><path d="M3 17c3-13 7-13 10 0s7 13 10 0 5-13 6-4"/></svg>
      <h2 id="welcome-title">Bem-vindo ao Onda<span>.</span></h2>
      <p class="welcome-text">Um player offline, do seu jeito. Vamos deixar tudo pronto em menos de um minuto.</p>
      <div class="welcome-actions"><button type="button" class="primary-button" data-next>Começar</button></div>
    </section>
    <section class="welcome-step" data-step="name" hidden>
      <p class="welcome-eyebrow">PRAZER</p><h2>Como você quer ser chamado?</h2>
      <label class="welcome-field"><span class="sr-only">Seu nome</span><input id="welcome-name" type="text" maxlength="24" autocomplete="given-name" autocapitalize="words" enterkeyhint="next" placeholder="Seu nome ou apelido"></label>
      <p class="welcome-preview" id="welcome-preview"></p>
      <div class="welcome-actions"><button type="button" class="primary-button" data-next>Continuar</button><button type="button" class="subtle-button" data-skip-name>Agora não</button></div>
    </section>
    ${libraryStep}
    <section class="welcome-step" data-step="look" hidden>
      <p class="welcome-eyebrow">SEU VISUAL</p><h2>Escolha o clima do Onda</h2>
      <div class="welcome-chips" role="radiogroup" aria-label="Tema"><button type="button" role="radio" data-theme-choice="dark">Escuro</button><button type="button" role="radio" data-theme-choice="amoled">AMOLED</button><button type="button" role="radio" data-theme-choice="light">Branco</button></div>
      <p class="welcome-text">O tema e o vinil no player também ficam em Configurações &gt; Aparência.</p>
      <div class="welcome-actions"><button type="button" class="primary-button" data-next>Continuar</button></div>
    </section>
    <section class="welcome-step" data-step="done" hidden>
      <svg class="welcome-logo" viewBox="0 0 32 32" aria-hidden="true"><path d="M3 17c3-13 7-13 10 0s7 13 10 0 5-13 6-4"/></svg>
      <h2 id="welcome-done-title"></h2>
      <p class="welcome-text">Tudo pronto. Aperte o play. Desligue o resto.</p>
      <div class="welcome-actions"><button type="button" class="primary-button" data-finish>Entrar no Onda</button></div>
    </section>
  </div>`;
  doc.body.append(dialog);
  const steps=[...dialog.querySelectorAll('.welcome-step')],progress=dialog.querySelector('.welcome-progress');
  progress.innerHTML=steps.map(()=>'<i></i>').join('');
  let index=0,choice=profile.scope==='device'?'device':nativeScope?'device':'folders',keepLibrary=false;
  const nameField=dialog.querySelector('#welcome-name');
  function show(i){
    index=Math.max(0,Math.min(steps.length-1,i));
    steps.forEach((step,n)=>{step.hidden=n!==index;});
    [...progress.children].forEach((dot,n)=>dot.classList.toggle('is-done',n<=index));
    const step=steps[index].dataset.step;
    if(step==='name'){nameField.value=profile.name;preview();setTimeout(()=>nameField.focus({preventScroll:true}),60);}
    if(step==='library')renderLibrary();
    if(step==='look')renderLook();
    if(step==='done')$('welcome-done-title').innerHTML=`${greeting(profile.name).replace(/[&<>]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;'}[c]))}<span>!</span>`;
    steps[index].querySelector('h2')?.setAttribute('tabindex','-1');
  }
  function preview(){$('welcome-preview').textContent=`${greeting(nameField.value)}!`;}
  nameField.addEventListener('input',preview);
  nameField.addEventListener('keydown',event=>{if(event.key==='Enter'){event.preventDefault();commitName();show(index+1);}});
  function commitName(){profile.name=cleanName(nameField.value);save();if(nameInput)nameInput.value=profile.name;renderGreeting();refreshHome();}
  function renderLibrary(){
    const songs=getTracks().filter(t=>!t.demo).length,note=$('welcome-library-note'),keep=dialog.querySelector('[data-keep-library]');
    note.hidden=!songs;keep.hidden=!songs;
    if(songs)note.textContent=`Sua biblioteca já tem ${songs} ${songs===1?'música':'músicas'}. Nada do que está nela será apagado.`;
    dialog.querySelectorAll('[data-scope]').forEach(b=>b.setAttribute('aria-checked',String(b.dataset.scope===choice)));
  }
  dialog.querySelectorAll('[data-scope]').forEach(b=>b.addEventListener('click',()=>{choice=b.dataset.scope;keepLibrary=false;renderLibrary();}));
  dialog.querySelector('[data-keep-library]')?.addEventListener('click',()=>{keepLibrary=true;show(index+1);});
  function renderLook(){
    const theme=$('settings-theme')?.value;
    dialog.querySelectorAll('[data-theme-choice]').forEach(b=>b.setAttribute('aria-checked',String(b.dataset.themeChoice===theme)));
  }
  const pick=(id,value)=>{const select=$(id);if(!select||select.value===value)return;select.value=value;select.dispatchEvent(new Event('change',{bubbles:true}));renderLook();};
  dialog.querySelectorAll('[data-theme-choice]').forEach(b=>b.addEventListener('click',()=>pick('settings-theme',b.dataset.themeChoice)));
  dialog.querySelectorAll('[data-next]').forEach(b=>b.addEventListener('click',()=>{if(steps[index].dataset.step==='name')commitName();show(index+1);}));
  dialog.querySelector('[data-skip-name]').addEventListener('click',()=>show(index+1));
  function finish({skipped=false}={}){
    if(profile.welcomed&&!dialog.open)return;
    profile.welcomed=true;save();renderGreeting();
    if(dialog.open)dialog.close();
    if(skipped||!nativeScope||keepLibrary)return;
    setScope(choice);
    // A ação só começa depois de fechar a recepção: o Android pode pedir permissão.
    // 2026: as duas escolhas abrem o Onda Explorer (Pastas › Adicionar músicas), não o diálogo antigo.
    setTimeout(()=>{if(choice==='device')explorer.device?.();else explorer.folders?.();},250);
  }
  dialog.querySelector('[data-finish]').addEventListener('click',()=>finish());
  // O Voltar do Android fecha o diálogo direto: conta como "pular" para não insistir a cada abertura.
  dialog.addEventListener('close',()=>{if(!profile.welcomed){profile.welcomed=true;save();renderGreeting();}});
  dialog.addEventListener('cancel',event=>{event.preventDefault();if(index===0)finish({skipped:true});else show(index-1);});
  function open(){if(dialog.open)return;index=0;show(0);dialog.showModal();}
  // Chave "Boas-vindas": ligar mostra a saudação e, na primeira vez, a recepção; o botão reabre quando quiser.
  const welcomeSwitch=$('settings-welcome'),welcomeOpen=$('settings-welcome-open');
  function renderSwitch(){if(welcomeSwitch)welcomeSwitch.checked=profile.enabled;if(welcomeOpen)welcomeOpen.hidden=!profile.enabled;}
  welcomeSwitch?.addEventListener('change',()=>{profile.enabled=welcomeSwitch.checked;save();renderSwitch();renderGreeting();refreshHome();scheduleGreeting();if(profile.enabled&&!profile.welcomed)setTimeout(open,200);});
  welcomeOpen?.addEventListener('click',()=>open());
  renderSwitch();
  // Reception remains an explicit Settings action. Startup goes directly to Home.
  scheduleGreeting();

  renderGreeting();
  setTimeout(()=>autoScan(true),1500);
  return {open,get profile(){return {...profile};},renderGreeting,autoScan,setScope,setEnabled(value){profile.enabled=!!value;save();renderSwitch();refreshHome();scheduleGreeting();}};
}
