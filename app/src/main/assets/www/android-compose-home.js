// One native viewport for the complete V2 Home content. No DOM-positioned native cards.
export function setupComposeHome({doc=document,win=window,bridge=win.OndaAndroid}={}) {
  if(!bridge?.composeHomeAvailable?.())return null;
  const home=doc.getElementById('home-screen'),stage=doc.getElementById('navigation-swipe');if(!home||!stage)return null;
  let enabled=false,last='',revision=0,frame=0,failed=false,ackTimer=0;
  try{enabled=win.localStorage.getItem('onda:compose-home')==='1';}catch{}
  const row=doc.createElement('label');row.className='settings-row';
  row.innerHTML='<span><strong>Home em Compose · experimental</strong><small>Experimente a nova estrutura. Desative para voltar à Home original.</small></span><input type="checkbox" role="switch" id="settings-compose-home">';
  doc.getElementById('settings-swipe')?.closest('.settings-section')?.append(row);
  const toggle=row.querySelector('input');toggle.checked=enabled;
  const restore=()=>{home.style.visibility='';home.inert=home.hidden;doc.body.classList.remove('compose-home-active');};
  toggle.onchange=()=>{failed=false;enabled=toggle.checked;try{win.localStorage.setItem('onda:compose-home',enabled?'1':'0');}catch{}win.scrollTo(0,0);schedule();};
  win.__ondaComposeHomeAck=(id,active)=>{if(id!==revision)return;win.clearTimeout(ackTimer);if(active){home.style.visibility='hidden';home.inert=true;doc.body.classList.add('compose-home-active');}else restore();};
  win.__ondaComposeHomeFailed=()=>{failed=true;restore();toggle.checked=false;};
  win.__ondaComposeHomeAction=(action,key)=>{
    // Actions resolve against current DOM keys, never positions from an old snapshot.
    if(action==='labs')win.OndaLabs?.open();
    else if(action==='files')doc.getElementById('section-files')?.click();
    else if(action==='device')doc.getElementById('home-device')?.click();
    else if(action==='all')doc.getElementById('home-folders-all')?.click();
    else if(action==='folder'||action==='folder-menu'){
      const target=[...home.querySelectorAll('[data-home-folder-key]')].find(e=>e.dataset.homeFolderKey===key);
      if(target){if(action==='folder')target.click();else win.__ondaComposeFolderMenu?.(target);}
    }
    last='';schedule();
  };
  function snapshot(){
    const visible=e=>e&&(win.getComputedStyle(e).visibility!=='hidden'||e.id==='player-bar'&&doc.body.classList.contains('native-player-chrome'))&&win.getComputedStyle(e).display!=='none'&&e.getBoundingClientRect().height>0;
    const active=enabled&&!failed&&doc.body.dataset.section==='home'&&!doc.querySelector('dialog[open],#expanded-player.is-expanded,.queue-panel.open')&&!doc.hidden;
    if(!active)return {version:1,active:false};
    if(!doc.body.classList.contains('compose-home-active'))win.scrollTo(0,0);
    // Navigation animates/translates home itself. Its visual bounding rect is transient.
    // Read layout offsets within the stationary stage, preserving margins during drags/entry.
    if(home.offsetParent!==stage)throw new Error('Unsupported Home layout anchor');
    const anchor=stage.getBoundingClientRect();
    const left=anchor.left+stage.clientLeft+home.offsetLeft-stage.scrollLeft;
    const layoutTop=anchor.top+stage.clientTop+home.offsetTop-stage.scrollTop;
    const top=Math.max(0,layoutTop),right=Math.min(win.innerWidth,left+home.offsetWidth);
    let bottom=win.innerHeight;
    for(const id of ['onda-navigation','player-bar','collapsed-player']){const e=doc.getElementById(id);if(visible(e)){const b=e.getBoundingClientRect();if(b.top>top&&b.width>win.innerWidth*.4)bottom=Math.min(bottom,b.top-12);}}
    const css=win.getComputedStyle(doc.documentElement),color=name=>{const probe=doc.createElement('span');probe.style.color=css.getPropertyValue(name);doc.head.append(probe);const c=win.getComputedStyle(probe).color;probe.remove();return c;};
    return {version:1,active:bottom-top>40,rect:{x:Math.max(0,left),y:top,width:right-Math.max(0,left),height:bottom-top},scale:win.devicePixelRatio||1,
      colors:['--color-bg','--color-text','--color-surface','--color-surface-2','--color-border','--color-brand','--color-on-brand','--color-home-chip','--color-card-potion','--color-text-2','--color-folder-dashed'].map(color),
      swipe:!!doc.getElementById('settings-swipe')?.checked,motion:!!doc.getElementById('settings-animations')?.checked&&!win.matchMedia('(prefers-reduced-motion: reduce)').matches,
      total:doc.getElementById('home-folder-total')?.textContent||'0',
      folders:[...home.querySelectorAll('[data-home-folder-key]')].slice(0,4).map(e=>({key:e.dataset.homeFolderKey,name:e.querySelector('.v2-folder-name')?.textContent||'',count:e.querySelector('.v2-folder-count')?.textContent||'0',favorite:!!e.querySelector('.v2-folder-star')})),
      chips:[...home.querySelectorAll('.labs-card-chips>span')].map(e=>e.textContent).slice(0,4)};
  }
  function publish(){frame=0;try{const value=snapshot(),raw=JSON.stringify(value);if(raw===last)return;last=raw;revision++;win.clearTimeout(ackTimer);ackTimer=win.setTimeout(()=>{failed=true;restore();try{bridge.composeHomeUpdate(JSON.stringify({version:1,active:false,revision:++revision}));}catch{}},1500);bridge.composeHomeUpdate(JSON.stringify({...value,revision}));if(!value.active)restore();}catch{failed=true;restore();try{bridge.composeHomeUpdate(JSON.stringify({version:1,active:false,revision:++revision}));}catch{}}}
  function schedule(){if(!frame)frame=win.requestAnimationFrame(publish);}
  const observer=new MutationObserver(records=>{if(records.some(r=>home.contains(r.target)||r.target===doc.body||r.target===doc.documentElement||r.target.tagName==='DIALOG'||['player-bar','collapsed-player','onda-navigation','expanded-player'].includes(r.target.id)))schedule();});
  observer.observe(doc.body,{subtree:true,childList:true,attributes:true,attributeFilter:['hidden','class','open','style','data-section']});
  observer.observe(doc.documentElement,{attributes:true,attributeFilter:['data-theme']});
  const resize=typeof win.ResizeObserver==='function'?new win.ResizeObserver(schedule):null;resize?.observe(stage);
  win.addEventListener('resize',schedule);win.addEventListener('scroll',schedule,{passive:true});doc.addEventListener('visibilitychange',schedule);doc.addEventListener('change',schedule);
  schedule();return {refresh:schedule,destroy(){observer.disconnect();resize?.disconnect();win.cancelAnimationFrame(frame);restore();}};
}
