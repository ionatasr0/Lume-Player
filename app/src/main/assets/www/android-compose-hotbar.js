// Compose hotbar: the WebView bar stays in place (its geometry is what Home, Pastas, Settings and the miniplayer
// measure) but is drawn by Android. This only describes the bar; a native tap clicks the same WebView button,
// so every navigation rule keeps living in one place.
const COLORS=['--color-bg','--color-text','--color-surface','--color-surface-2','--color-border','--color-brand','--color-on-brand','--color-home-chip','--color-card-potion','--color-text-2','--color-folder-dashed'];

export function hotbarItems(nav,win){
  return [...nav.children].filter(e=>e.tagName==='BUTTON'&&!e.hidden&&win.getComputedStyle(e).display!=='none'&&e.id)
    .map(e=>({id:e.id,label:e.getAttribute('aria-label')||e.title||'',active:e.classList.contains('active')||e.classList.contains('is-active')||e.getAttribute('aria-current')==='page'}));
}

export function setupComposeHotbar({doc=document,win=window,bridge=win.OndaAndroid}={}){
  if(!bridge?.composeHotbarAvailable?.())return null;
  const nav=doc.getElementById('onda-navigation');if(!nav)return null;
  let frame=0,last='',colorKey='',colorCache=[];
  doc.body.classList.add('native-hotbar');
  win.__ondaHotbarTap=id=>{const target=doc.getElementById(id);if(target&&nav.contains(target)&&target.tagName==='BUTTON')target.click();schedule();};
  function colors(){
    const key=(doc.documentElement.getAttribute('data-theme')||'')+'|'+doc.documentElement.getAttribute('style');
    if(key===colorKey)return colorCache;
    const css=win.getComputedStyle(doc.documentElement);
    colorCache=COLORS.map(name=>{const probe=doc.createElement('span');probe.style.color=css.getPropertyValue(name);doc.head.append(probe);const c=win.getComputedStyle(probe).color;probe.remove();return c;});
    colorKey=key;return colorCache;
  }
  function snapshot(){
    const style=win.getComputedStyle(nav),rect=nav.getBoundingClientRect();
    const shown=style.display!=='none'&&style.visibility!=='hidden'&&rect.width>0&&rect.height>0;
    const covered=!!doc.querySelector('dialog[open],#expanded-player.is-expanded')||doc.body.classList.contains('expanded-view')||doc.hidden;
    if(!shown||covered)return {active:false};
    return {active:true,rect:{x:rect.left,y:rect.top,width:rect.width,height:rect.height},scale:win.devicePixelRatio||1,
      radius:parseFloat(style.borderTopLeftRadius)||28,vertical:rect.height>rect.width,colors:colors(),
      motion:!!doc.getElementById('settings-animations')?.checked&&!win.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches,
      items:hotbarItems(nav,win)};
  }
  function publish(){frame=0;try{const raw=JSON.stringify(snapshot());if(raw===last)return;last=raw;bridge.composeHotbarUpdate(raw);}catch{}}
  function schedule(){if(!frame)frame=win.requestAnimationFrame(publish);}
  // Only what can move or change the bar: its own buttons, the section, dialogs, the expanded player and the theme.
  const observer=new win.MutationObserver(records=>{if(records.some(r=>nav.contains(r.target)||r.target===doc.body||r.target.tagName==='DIALOG'||r.target.id==='expanded-player'))schedule();});
  observer.observe(doc.body,{subtree:true,childList:true,attributes:true,attributeFilter:['class','hidden','open','aria-current','data-section','aria-label']});
  observer.observe(doc.documentElement,{attributes:true,attributeFilter:['data-theme','style']});
  const resize=typeof win.ResizeObserver==='function'?new win.ResizeObserver(schedule):null;resize?.observe(nav);
  win.addEventListener('resize',schedule);doc.addEventListener('visibilitychange',schedule);
  schedule();
  return {refresh:schedule,destroy(){observer.disconnect();resize?.disconnect();win.cancelAnimationFrame(frame);doc.body.classList.remove('native-hotbar');delete win.__ondaHotbarTap;}};
}
