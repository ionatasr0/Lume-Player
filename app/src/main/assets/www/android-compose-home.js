// One native viewport for the complete V2 Home content. No DOM-positioned native cards.
export function setupComposeHome({doc=document,win=window,bridge=win.OndaAndroid}={}) {
  if(!bridge?.composeHomeAvailable?.())return null;
  const home=doc.getElementById('home-screen'),stage=doc.getElementById('navigation-swipe');if(!home||!stage)return null;
  let colorKey='',colorCache=[],last='',revision=0,frame=0,ackTimer=0,retryTimer=0,retries=0;
  // Native Android Home is the default presentation; the DOM remains its library-data adapter.
  doc.body.classList.add('native-home-owned');
  const restore=()=>{home.style.visibility='';home.inert=home.hidden;doc.body.classList.remove('compose-home-active');};
  win.__ondaComposeHomeAck=(id,active)=>{if(id!==revision)return;win.clearTimeout(ackTimer);retries=0;if(active){home.style.visibility='hidden';home.inert=true;doc.body.classList.add('compose-home-active');}else restore();};
  win.__ondaComposeHomeFailed=()=>{last='';if(retries<3){win.clearTimeout(retryTimer);retryTimer=win.setTimeout(schedule,500*++retries);}};
  win.__ondaComposeHomeAction=(action,key)=>{
    // Actions resolve against current DOM keys, never positions from an old snapshot.
    if(action==='retry'){retries=0;last='';schedule();}
    else if(action==='labs')win.OndaLabs?.open();
    else if(action==='sua')doc.getElementById('nav-sua-onda')?.click();
    else if(action.startsWith('resumido-'))win.__ondaResumidoAction?.(action.slice(9),key);
    else if(action.startsWith('agora-'))win.__ondaAgoraAction?.(action.slice(6),key);
    else if(action==='search')doc.getElementById('home-search')?.click();
    else if(action==='settings')doc.getElementById('section-settings')?.click();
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
    const visible=e=>e&&(win.getComputedStyle(e).visibility!=='hidden'||e.id==='player-bar'&&doc.body.classList.contains('native-player-chrome')&&doc.body.dataset.homeStyle!=='resumido')&&win.getComputedStyle(e).display!=='none'&&e.getBoundingClientRect().height>0;
    const modal=!!doc.querySelector('dialog[open]');doc.body.classList.toggle('native-home-modal',modal);
    // Configurações 2.0 › Onda Clássico: the WebView Home (big cards, songs, playlists, favorite folders).
    const classic=doc.body.dataset.homeStyle==='classico';doc.body.classList.toggle('native-home-owned',!classic);
    const active=!classic&&doc.body.dataset.section==='home'&&!doc.querySelector('dialog[open],#expanded-player.is-expanded,.queue-panel.open')&&!doc.hidden;
    if(!active)return {version:1,active:false};
    if(!doc.body.classList.contains('compose-home-active'))win.scrollTo(0,0);
    // Navigation animates/translates home itself. Its visual bounding rect is transient.
    // Read layout offsets within the stationary stage, preserving margins during drags/entry.
    if(home.offsetParent!==stage)throw new Error('Unsupported Home layout anchor');
    const anchor=stage.getBoundingClientRect();
    const left=anchor.left+stage.clientLeft+home.offsetLeft-stage.scrollLeft;
    const layoutTop=anchor.top+stage.clientTop+home.offsetTop-stage.scrollTop;
    // V2: the native Home also draws the top bar (logo + search). It starts where the WebView bar starts
    // and keeps the logo and the content exactly where the WebView had them.
    const topbar=doc.querySelector('.app-shell>.topbar'),brand=topbar?.querySelector('.mobile-brand');
    const barRect=topbar&&win.getComputedStyle(topbar).display!=='none'?topbar.getBoundingClientRect():null;
    const native=!!(barRect&&barRect.height>0&&barRect.top<layoutTop&&brand);
    const top=Math.max(0,native?barRect.top:layoutTop),right=Math.min(win.innerWidth,left+home.offsetWidth);
    let header=null;
    if(native){const b=brand.getBoundingClientRect();header={top:Math.max(0,Math.round(b.top+b.height/2-22-top)),content:Math.max(0,Math.round(layoutTop-top)),brandSize:parseFloat(win.getComputedStyle(brand).fontSize)||26};}
    const bottom=win.innerHeight;
    const nav=doc.getElementById('onda-navigation');const navRect=visible(nav)?nav.getBoundingClientRect():null;
    let clearance=navRect&&navRect.width>win.innerWidth*.4&&navRect.top>top?navRect.top:bottom;
    const bar=doc.getElementById('player-bar');
    if(visible(bar)&&!doc.body.classList.contains('native-mini-collapsed')){
      const parent=bar.offsetParent,anchor=parent?.getBoundingClientRect();
      const miniTop=parent?anchor.top+bar.offsetTop:bar.getBoundingClientRect().top;
      if(miniTop>top)clearance=Math.min(clearance,miniTop);
    }
    const css=win.getComputedStyle(doc.documentElement),color=name=>{const probe=doc.createElement('span');probe.style.color=css.getPropertyValue(name);doc.head.append(probe);const c=win.getComputedStyle(probe).color;probe.remove();return c;};
    // Fluidez: the theme colors only change with the theme; probing 11 colors forced a style pass on every publish.
    const themeKey=(doc.documentElement.getAttribute('data-theme')||'')+'|'+doc.documentElement.getAttribute('style');
    // Novo Onda: the native Home spans the full width; rows of cards slide to the screen edges and the text keeps
    // the margins of the page (inset). Without this the rows were cut by an invisible margin on both sides.
    const inset={left:Math.max(0,left),right:Math.max(0,win.innerWidth-right)};
    return {version:1,active:bottom-top>40,rect:{x:0,y:top,width:win.innerWidth,height:bottom-top},inset,bottomInset:Math.max(24,bottom-clearance+12),navigation:navRect?{x:navRect.left,y:navRect.top,width:navRect.width,height:navRect.height,radius:parseFloat(win.getComputedStyle(nav).borderTopLeftRadius)||28}:null,scale:win.devicePixelRatio||1,
      colors:themeKey===colorKey?colorCache:(colorKey=themeKey,colorCache=['--color-bg','--color-text','--color-surface','--color-surface-2','--color-border','--color-brand','--color-on-brand','--color-home-chip','--color-card-potion','--color-text-2','--color-folder-dashed'].map(color)),
      transition:win.__ondaNativeNavigation||null,swipe:!!doc.getElementById('settings-swipe')?.checked,motion:!!doc.getElementById('settings-animations')?.checked&&!win.matchMedia('(prefers-reduced-motion: reduce)').matches,
      total:doc.getElementById('home-folder-total')?.textContent||'0',
      folders:[...home.querySelectorAll('[data-home-folder-key]')].slice(0,4).map(e=>({key:e.dataset.homeFolderKey,name:e.querySelector('.v2-folder-name')?.textContent||'',count:e.querySelector('.v2-folder-count')?.textContent||'0',favorite:!!e.querySelector('.v2-folder-star')})),
      chips:[...home.querySelectorAll('.labs-card-chips>span')].map(e=>e.textContent).slice(0,4),
      header,welcome:header?(win.__ondaWelcomeState?.()||null):null,style:doc.body.dataset.homeStyle||'pastas',suaOnda:doc.body.classList.contains('sua-onda-home'),resumido:doc.body.dataset.homeStyle==='resumido'?(win.__ondaResumidoData?.()||null):null,agora:doc.body.dataset.homeStyle==='agora'?(win.__ondaAgoraData?.()||null):null};
  }
  function publish(){frame=0;try{const value=snapshot(),raw=JSON.stringify(value);if(raw===last)return;last=raw;revision++;win.clearTimeout(ackTimer);if(value.active)ackTimer=win.setTimeout(win.__ondaComposeHomeFailed,1500);bridge.composeHomeUpdate(JSON.stringify({...value,revision}));if(!value.active)restore();}catch{win.__ondaComposeHomeFailed();}}
  function schedule(){if(!frame)frame=win.requestAnimationFrame(publish);}
  const observer=new MutationObserver(records=>{if(records.some(r=>home.contains(r.target)||r.target===doc.body||r.target===doc.documentElement||r.target.tagName==='DIALOG'||['player-bar','collapsed-player','onda-navigation','expanded-player'].includes(r.target.id)))schedule();});
  observer.observe(doc.body,{subtree:true,childList:true,attributes:true,attributeFilter:['hidden','class','open','style','data-section','data-home-style']});
  observer.observe(doc.documentElement,{attributes:true,attributeFilter:['data-theme']});
  const resize=typeof win.ResizeObserver==='function'?new win.ResizeObserver(schedule):null;resize?.observe(stage);
  win.addEventListener('resize',schedule);win.addEventListener('scroll',schedule,{passive:true});doc.addEventListener('visibilitychange',schedule);doc.addEventListener('change',schedule);
  win.__ondaHomeRefresh=()=>{last='';schedule();};
  schedule();return {refresh:schedule,destroy(){observer.disconnect();resize?.disconnect();win.cancelAnimationFrame(frame);win.clearTimeout(ackTimer);win.clearTimeout(retryTimer);doc.body.classList.remove('native-home-owned','native-home-modal');restore();}};
}
