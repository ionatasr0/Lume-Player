// Configurações 2.0: the native (Kotlin) settings screen takes the place of #settings-screen.
// The WebView controls stay as the storage of the older preferences: the native screen reads them here and
// writes back by setting the control and firing the same "change" event a tap would.
const CONTROLS={theme:'settings-theme',coverStyle:'settings-cover-style',background:'settings-background',animations:'settings-animations',launch:'settings-launch',
  cascade:'settings-cascade',swipe:'settings-swipe',normalize:'settings-normalize',name:'settings-name',welcome:'settings-welcome',
  autoAdd:'settings-auto-add',scope:'settings-library-scope',libAuto:'library-engine-automatic',recursive:'library-engine-recursive'};
const CLICKS=new Set(['settings-welcome-open','settings-equalizer','pin-widget-compact','pin-widget-large','library-engine-add','library-engine-sync','library-engine-cancel',
  'vault-manage','android-link-originals','settings-removed','settings-about']);
/** Defaults of a fresh install (the name is personal data, so a reset keeps it). */
export const WEB_DEFAULTS={theme:'dark',coverStyle:'cover',background:'dynamic',animations:true,launch:true,cascade:true,swipe:true,normalize:true,welcome:false,autoAdd:false,scope:'folders',libAuto:true,recursive:true};

export function readControl(doc,key){
  const e=doc.getElementById(CONTROLS[key]);if(!e)return undefined;
  return e.type==='checkbox'?!!e.checked:String(e.value??'');
}
export function writeControl(doc,key,value){
  const e=doc.getElementById(CONTROLS[key]);if(!e)return false;
  if(e.type==='checkbox'){const next=!!value;if(e.checked===next)return true;e.checked=next;}
  else{const next=String(value??'');if(e.tagName==='SELECT'&&![...e.options].some(o=>o.value===next))return false;if(e.value===next)return true;e.value=next;}
  const E=doc.defaultView?.Event||Event;
  if(e.tagName==='INPUT'&&e.type==='text')e.dispatchEvent(new E('input',{bubbles:true}));
  e.dispatchEvent(new E('change',{bubbles:true}));return true;
}

export function setupComposeSettings({doc=document,win=window,bridge=win.OndaAndroid}={}){
  if(!bridge?.composeSettingsAvailable?.())return null;
  const screen=doc.getElementById('settings-screen');if(!screen)return null;
  let last='',frame=0,wasActive=false,wasSettings=false,colorKey='',colorCache=[];
  doc.body.classList.add('native-settings-owned');
  const restore=()=>{screen.style.visibility='';doc.body.classList.remove('compose-settings-active');};
  win.__ondaSettingsNative={
    set(key,value){if(key in CONTROLS)writeControl(doc,key,value);schedule();},
    click(id){if(CLICKS.has(id))doc.getElementById(id)?.click();schedule();},
    reset(){for(const [key,value] of Object.entries(WEB_DEFAULTS))writeControl(doc,key,value);schedule();},
    removeFolder(uri){win.__ondaLibraryEngine?.remove(uri)?.finally?.(schedule);},
    restoreFolders(uris){win.__ondaLibraryEngine?.restore(Array.isArray(uris)?uris:[])?.finally?.(schedule);},
  };
  function snapshot(){
    const modal=!!doc.querySelector('dialog[open]'),inSettings=doc.body.dataset.section==='settings';
    // "entered" (back to the hub) only when coming from another tab, not after a dialog opened from here.
    const entered=inSettings&&!wasSettings;wasSettings=inSettings;
    const active=doc.body.dataset.section==='settings'&&!modal&&!doc.querySelector('#expanded-player.is-expanded,.queue-panel.open')&&!doc.hidden;
    if(!active)return {active:false};
    const css=win.getComputedStyle(doc.documentElement),color=name=>{const probe=doc.createElement('span');probe.style.color=css.getPropertyValue(name);doc.head.append(probe);const c=win.getComputedStyle(probe).color;probe.remove();return c;};
    const themeKey=(doc.documentElement.getAttribute('data-theme')||'')+'|'+doc.documentElement.getAttribute('style');
    // The native miniplayer draws over the WebView bar: its space counts even though the bar itself is hidden.
    const nativeMini=e=>e?.id==='player-bar'&&doc.body.classList.contains('native-player-chrome')&&doc.body.dataset.homeStyle!=='resumido';
    const visible=e=>e&&win.getComputedStyle(e).display!=='none'&&(win.getComputedStyle(e).visibility!=='hidden'||nativeMini(e))&&e.getBoundingClientRect().height>0;
    const topbar=doc.querySelector('.app-shell>.topbar');const bar=topbar&&win.getComputedStyle(topbar).display!=='none'?topbar.getBoundingClientRect():null;
    const top=Math.max(0,bar&&bar.height>0?bar.top:screen.getBoundingClientRect().top);
    const nav=doc.getElementById('onda-navigation');const navRect=visible(nav)?nav.getBoundingClientRect():null;
    let clearance=navRect&&navRect.top>top?navRect.top:win.innerHeight;
    const mini=doc.getElementById('player-bar');
    if(visible(mini)&&!doc.body.classList.contains('native-mini-collapsed')){const r=mini.getBoundingClientRect();if(r.top>top)clearance=Math.min(clearance,r.top);}
    const values={};for(const key of Object.keys(CONTROLS))values[key]=readControl(doc,key);
    values.systemMotion=!doc.getElementById('settings-system-note')?.hidden;
    values.eq=doc.getElementById('equalizer-summary')?.textContent?.trim()||'';
    const engine=win.__ondaLibraryEngine,status=engine?.status;
    const library={busy:!!engine?.busy,message:engine?.message?.()||'',summary:doc.getElementById('library-engine-summary')?.textContent?.trim()||'',last:doc.getElementById('library-engine-last')?.textContent?.trim()||'',
      folders:(status?.folders||[]).map(f=>({uri:f.uri,name:f.name||'',detail:f.error||`${f.count||0} músicas`})),
      removedVisible:!doc.getElementById('settings-removed')?.hidden,removedSummary:doc.getElementById('settings-removed-summary')?.textContent?.trim()||''};
    return {active:true,entered,rect:{x:0,y:top,width:win.innerWidth,height:Math.max(40,clearance-top)},bottomInset:24,scale:win.devicePixelRatio||1,
      colors:themeKey===colorKey?colorCache:(colorKey=themeKey,colorCache=['--color-bg','--color-text','--color-surface','--color-surface-2','--color-border','--color-brand','--color-on-brand','--color-home-chip','--color-card-potion','--color-text-2','--color-folder-dashed'].map(color)),
      motion:!!values.animations&&!win.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches,values,library,
      vault:{count:doc.getElementById('vault-count')?.textContent?.trim()||'',size:doc.getElementById('vault-size')?.textContent?.trim()||''},
      trackCount:Number.parseInt(doc.getElementById('all-count')?.textContent||'0',10)||0};
  }
  function publish(){
    frame=0;
    try{
      const value=snapshot(),raw=JSON.stringify({...value,entered:false});
      if(raw===last&&!value.entered)return;last=raw;
      bridge.composeSettingsUpdate(JSON.stringify(value));
      wasActive=value.active;
      if(value.active){screen.style.visibility='hidden';doc.body.classList.add('compose-settings-active');}else restore();
    }catch{restore();}
  }
  function schedule(){if(!frame)frame=win.requestAnimationFrame(publish);}
  const observer=new MutationObserver(()=>{if(doc.body.dataset.section==='settings'||wasActive)schedule();});
  observer.observe(doc.body,{subtree:true,childList:true,attributes:true,attributeFilter:['hidden','class','open','style','data-section']});
  observer.observe(doc.documentElement,{attributes:true,attributeFilter:['data-theme']});
  win.addEventListener('resize',schedule);doc.addEventListener('visibilitychange',schedule);doc.addEventListener('change',schedule);
  // Library progress arrives as text updates; a light poll keeps the scan card live while it runs.
  let pollAfterBusy=0;
  const poll=win.setInterval(()=>{if(doc.body.dataset.section==='settings'&&(win.__ondaLibraryEngine?.busy||pollAfterBusy-->0))schedule();if(win.__ondaLibraryEngine?.busy)pollAfterBusy=2;},700);
  schedule();
  return {refresh:schedule,destroy(){observer.disconnect();win.clearInterval(poll);win.cancelAnimationFrame(frame);doc.body.classList.remove('native-settings-owned');restore();}};
}

// ── Options that change the WebView itself: hotbar, Home style, Sua Onda card, Labs ↔ Sua Onda gesture ──
const HOTBAR_NATIVE={sua:'nav-sua-onda',home:'section-home',files:'section-files',settings:'section-settings'};
const SHORTCUTS={
  pastas:{label:'Pastas',path:'M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z'},
  player:{label:'Player',path:'M8 5v14l11-7z'},
  labs:{label:'Labs',path:'M9 3h6M10 3v6L4 19a1.5 1.5 0 0 0 1.3 2h13.4a1.5 1.5 0 0 0 1.3-2L14 9V3M7 15h10'}};
export function cleanHotbar(items){
  const known=['sua','home','pastas','files','player','labs','settings'];
  const list=[...new Set((Array.isArray(items)?items:[]).filter(i=>known.includes(i)&&i!=='settings'))].slice(0,4);
  return [...list,'settings'];
}
export function applyHotbar(doc,items,actions){
  const nav=doc.getElementById('onda-navigation');if(!nav)return;
  const order=cleanHotbar(items);
  for(const [id,meta] of Object.entries(SHORTCUTS)){
    if(doc.getElementById('nav-shortcut-'+id))continue;
    const b=doc.createElement('button');b.type='button';b.id='nav-shortcut-'+id;b.className='nav-tab nav-shortcut';b.setAttribute('aria-label',meta.label);b.title=meta.label;b.hidden=true;
    b.innerHTML=`<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="${meta.path}"/></svg><span class="nav-label">${meta.label}</span>`;
    b.addEventListener('click',()=>actions?.[id]?.());nav.append(b);
  }
  const element=id=>doc.getElementById(HOTBAR_NATIVE[id]||'nav-shortcut-'+id);
  for(const id of Object.keys(HOTBAR_NATIVE).concat(Object.keys(SHORTCUTS))){const e=element(id);if(e)e.hidden=!order.includes(id);}
  for(const id of order){const e=element(id);if(e)nav.append(e);}
  nav.dataset.count=String(order.length);
}

/** Onda Resumido: fixed hotbar (Início, Biblioteca, player, Labs, Configurações). The player lives in the bar. */
export const RESUMIDO_HOTBAR=['home','files','player','labs','settings'];
const PLAY_ICON='<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M7 4.5v15l12-7.5z"/></svg>';
const PAUSE_ICON='<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><rect x="6" y="5" width="4" height="14" rx="1.2"/><rect x="14" y="5" width="4" height="14" rx="1.2"/></svg>';
export function renderPlayerPill(doc,data,actions){
  let pill=doc.getElementById('nav-player-pill');
  if(!pill){
    pill=doc.createElement('div');pill.id='nav-player-pill';pill.className='nav-player-pill';
    pill.innerHTML='<button type="button" class="nav-player-open"><img alt="" class="nav-player-cover"><span class="nav-player-text"><strong></strong><small></small></span></button><button type="button" class="nav-player-toggle"></button><span class="nav-player-progress" aria-hidden="true"><span></span></span>';
    pill.querySelector('.nav-player-open').addEventListener('click',()=>actions?.player?.());
    pill.querySelector('.nav-player-toggle').addEventListener('click',()=>actions?.toggle?.());
  }
  const now=data?.current;
  const open=pill.querySelector('.nav-player-open'),toggle=pill.querySelector('.nav-player-toggle'),cover=pill.querySelector('.nav-player-cover');
  const title=now?.title||'Escolha uma música',artist=now?.artist||'Onda';
  if(pill.querySelector('strong').textContent!==title)pill.querySelector('strong').textContent=title;
  if(pill.querySelector('small').textContent!==artist)pill.querySelector('small').textContent=artist;
  const art=now?.artwork||'assets/icon-512.png';if(cover.getAttribute('src')!==art)cover.setAttribute('src',art);
  open.setAttribute('aria-label',now?`Abrir o player: ${title}, ${artist}`:'Abrir o player');
  const playing=!!now?.playing;
  if(toggle.dataset.playing!==String(playing)){toggle.dataset.playing=String(playing);toggle.innerHTML=playing?PAUSE_ICON:PLAY_ICON;toggle.setAttribute('aria-label',playing?'Pausar':'Reproduzir');}
  const fraction=Number.isFinite(data?.progress)?Math.max(0,Math.min(1,data.progress)):0;
  // Valor canônico ("50%", "12.3%"): é o que o CSS devolve, então a comparação e a leitura batem.
  const width=`${+(fraction*100).toFixed(1)}%`,bar=pill.querySelector('.nav-player-progress>span');
  if(bar.style.width!==width)bar.style.width=width;
  return pill;
}

export function setupSettingsV2({doc=document,win=window,bridge=win.OndaAndroid,actions={}}={}){
  const read=()=>{try{return JSON.parse(bridge?.settingsV2?.()||'{}');}catch{return {};}};
  let value=read();
  // The pill follows the music with a light refresh (cheaper than wiring every player event). The timer exists only
  // while Onda Resumido is on: an always-on interval kept test runners (and idle WebViews) awake for nothing.
  let pillTimer=0;
  function follow(on){
    if(on&&!pillTimer)pillTimer=win.setInterval(()=>{if(!doc.hidden)renderPlayerPill(doc,win.__ondaResumidoData?.(),actions);},700);
    else if(!on&&pillTimer){win.clearInterval(pillTimer);pillTimer=0;}
  }
  function apply(next){
    value=next||read();
    const style=['pastas','classico','resumido'].includes(value.homeStyle)?value.homeStyle:'pastas';
    const resumido=style==='resumido',nav=doc.getElementById('onda-navigation');
    applyHotbar(doc,resumido?RESUMIDO_HOTBAR:(value.hotbar||['sua','home','files','settings']),actions);
    nav?.classList.toggle('nav-resumido',resumido);
    // Resumido: the player shortcut becomes the player itself (cover, title and play), in the hotbar's middle.
    const shortcut=doc.getElementById('nav-shortcut-player');
    if(resumido&&nav){const pill=renderPlayerPill(doc,win.__ondaResumidoData?.(),actions);if(shortcut){shortcut.hidden=true;shortcut.after(pill);}else nav.append(pill);pill.hidden=false;}
    else doc.getElementById('nav-player-pill')?.setAttribute('hidden','');
    follow(resumido&&!!nav);
    doc.body.dataset.homeStyle=style;
    doc.body.classList.toggle('sua-onda-home',value.suaOndaHome!==false&&!(value.hotbar||[]).includes('sua'));
    win.__ondaHomeRefresh?.();
  }
  win.__ondaSettingsV2=()=>value;
  win.__ondaSettingsChanged=next=>{
    apply(next);
  };
  apply(value);
  return {apply,get value(){return value;},destroy(){follow(false);}};
}
