// Presentation adapter only. Every command resolves against the current library controller.
export const LIBRARY_PAGE_SIZE=80;
export function libraryPage(rows,offset){
  const start=Number(offset);if(!Number.isInteger(start)||start<0||start%LIBRARY_PAGE_SIZE)return null;
  return {offset:start,total:rows.length,items:rows.slice(start,start+LIBRARY_PAGE_SIZE)};
}
export function setupComposeLibrary({doc=document,win=window,bridge=win.OndaAndroid,getTracks,trackAction,getVideos,openVideo,removeVideo}={}){
  if(!bridge?.composeLibraryAvailable?.())return null;
  const library=doc.getElementById('library'),screen=doc.getElementById('files-screen'),stage=doc.getElementById('navigation-swipe');
  if(!library||!screen||!stage)return null;
  const session=String(Date.now())+'-'+String(Math.random()).slice(2);
  let revision=0,generation=0,last='',frame=0,timer=0,dirty=true,rows=[],hub=null,actions=new Map(),artworks=new Map(),actionBoundary=0,enabled=true;
  try{enabled=win.localStorage.getItem('onda:library-compose')!=='off';}catch{}
  const text=(node,selector)=>node?.querySelector(selector)?.textContent?.trim()||'';
  const shown=node=>!!node&&!node.hidden&&!node.closest('[hidden]');
  const add=(node,kind='click')=>{if(!node)return '';const key=String(actions.size);actions.set(key,{node,kind});return key;};
  function art(node){
    if(!node)return [];
    const images=[...node.querySelectorAll('img')].slice(0,4).map(i=>i.getAttribute('src')).filter(Boolean);
    if(images.length)return images;
    const svg=node.querySelector('svg:not(:has(use))');if(!svg)return [];
    return ['data:image/svg+xml;charset=utf-8,'+encodeURIComponent(new win.XMLSerializer().serializeToString(svg))];
  }
  function item(node,key,kind,open,menu){return {key,kind,title:text(node,'strong'),subtitle:text(node,'small'),art:art(node),open:add(open),menu:add(menu),playing:node.classList.contains('is-playing-source')};}
  function rebuild(){
    generation++;actions=new Map();artworks=new Map();
    hub=library.classList.contains('is-collection');
    if(hub){
      rows=[];
      for(const node of library.querySelectorAll('.v2-library-folder')){
        const row=item(node,'folder:'+node.dataset.sourceId,'folder',node.querySelector('[data-v2-folder]'),node.querySelector('[data-v2-folder-menu]'));
        row.title=text(node,'.v2-folder-copy>span');row.subtitle=text(node,'.v2-folder-copy>small');row.count=text(node,'.v2-folder-copy>strong');row.star=add(node.querySelector('[data-v2-unstar-folder]'));rows.push(row);
      }
      for(const node of library.querySelectorAll('.v2-library-playlist')){
        const row=item(node,node.dataset.sourceKind+':'+node.dataset.sourceId,'playlist',node.querySelector('.v2-playlist-open'),node.querySelector('.v2-playlist-more'));
        row.favorite=node.dataset.sourceKind==='favorites';row.play=add(node.querySelector('[data-v2-play]'));row.disabled=!!node.querySelector('[data-v2-play]')?.disabled;rows.push(row);
      }
      for(const node of library.querySelectorAll('#library-pins>.pin-tile')){
        const open=node.matches('button')?node:node.querySelector('[data-pin-play]'),edit=node.matches('button')?node:node.querySelector('[data-pin-edit]');
        const row=item(node,'pin:'+(open?.dataset.pinPlay||edit?.dataset.pinEdit),'pin',open,edit);row.label=text(node,'.pin-kind');row.empty=node.classList.contains('is-empty');row.art=art(node.querySelector('.pin-art'));rows.push(row);
      }
    }else if(shown(doc.getElementById('track-table'))){
      // Do not read the DOM's progressively rendered prefix: use the complete current selection.
      rows=getTracks().map(t=>({key:'track:'+t.id,id:t.id,kind:'track',title:t.title||'',subtitle:[t.format,t.artist,t.album].filter(Boolean).join(' · '),duration:t.duration||0,art:[t.artwork].filter(Boolean),favorite:!!t.favorite,playing:!!t.playing}));
    }else if(shown(doc.getElementById('album-grid'))){
      rows=[...doc.querySelectorAll('#album-grid>[data-open-album]')].map(n=>item(n,'album:'+n.dataset.openAlbum,'album',n));
    }else if(shown(doc.getElementById('group-browser'))){
      rows=[...doc.querySelectorAll('#group-list>[data-open-group]')].map(n=>item(n,'group:'+n.dataset.openGroup,library.dataset.filter==='starred'?'folder':'artist',n,null));
      if(library.dataset.filter==='starred')for(let i=0;i<rows.length;i++){rows[i].menu=add(doc.querySelectorAll('#group-list>[data-open-group]')[i],'folder-menu');}
    }else if(shown(doc.getElementById('playlist-grid'))){
      rows=[...doc.querySelectorAll('#playlist-grid>.playlist-card')].map(n=>{const b=n.querySelector('[data-open-playlist]'),r=item(n,'playlist:'+b.dataset.openPlaylist,'playlist',b,n.querySelector('[data-edit-playlist]'));r.star=add(n.querySelector('[data-v2-playlist-star]'));r.favorite=n.querySelector('[data-v2-playlist-star]')?.getAttribute('aria-pressed')==='true';return r;});
    }else if(library.dataset.filter==='videos'){
      rows=getVideos().map(v=>({key:'video:'+v.id,id:v.id,kind:'video',title:v.title,subtitle:v.subtitle||v.folder||'',art:[v.poster||v.artwork].filter(Boolean),duration:v.duration||0,menu:v.mediaId?'':'video-remove'}));
    }else rows=[];
    for(const row of rows)for(const uri of row.art)artworks.set(uri,uri);
    actionBoundary=actions.size;dirty=false;
  }
  function control(id,label){const n=doc.getElementById(id);return shown(n)?{label:label||n.textContent.trim(),action:add(n)}:null;}
  function metadata(){
    const css=win.getComputedStyle(doc.documentElement),color=name=>{const p=doc.createElement('span');p.style.color=css.getPropertyValue(name);doc.head.append(p);const value=win.getComputedStyle(p).color;p.remove();return value;};
    const filters=[...library.querySelectorAll('#library-tabs>[data-filter]')].map(n=>({key:n.dataset.filter,label:n.childNodes[0]?.textContent?.trim()||n.textContent.trim(),action:add(n)}));
    const categories=[...library.querySelectorAll('.collection-row')].filter(n=>['all','albums','artists','playlists','favorites','videos'].includes(n.dataset.collection)).map(n=>({key:n.dataset.collection,label:text(n,'span'),count:text(n,'small'),action:add(n)}));
    const controls=hub?[]:[control('album-back'),control('group-back'),control('playlist-back','Voltar às playlists'),control('album-play','Tocar álbum'),control('group-play','Tocar seleção'),control('playlist-play','Tocar playlist'),control('album-shuffle','Aleatório'),control('group-shuffle','Aleatório'),control('playlist-shuffle','Aleatório'),control('edit-playlist','Editar playlist'),control('playlist-pin'),control('empty-action'),control('empty-create'),control('video-add'),control('playlist-create','Criar playlist')].filter(Boolean);
    if(!hub&&['all','favorites'].includes(library.dataset.filter))for(const n of library.querySelectorAll('[data-v2-library-play]'))controls.push({label:n.dataset.v2LibraryPlay==='shuffle'?'Aleatório':'Tocar',action:add(n)});
    for(const n of library.querySelectorAll('[data-video-permission]'))if(shown(n))controls.push({label:'Permitir acesso aos vídeos',action:add(n)});
    if(!hub){const imported=control('drop-zone','Adicionar músicas');if(imported)controls.push(imported);}
    return {hub,searching:doc.body.dataset.section==='search',title:doc.getElementById('library-title').textContent,summary:doc.getElementById('library-summary').textContent,filter:library.dataset.filter,query:doc.getElementById('search').value,sort:doc.getElementById('sort').value,flac:doc.getElementById('library-engine-flac').checked,
      colors:['--color-bg','--color-text','--color-surface','--color-surface-2','--color-border','--color-brand','--color-text-2','--color-active','--color-library-playing'].map(color),categories,filters,controls,
      selects:hub?[]:[...library.querySelectorAll('.device-videos-select select')].filter(shown).map(n=>({label:n.getAttribute('aria-label')||n.previousElementSibling?.textContent||'Selecionar',action:add(n,'select'),value:n.value,options:[...n.options].map(o=>({value:o.value,label:o.textContent}))})),
      detail:hub?null:shown(doc.getElementById('playlist-detail'))?{title:doc.getElementById('playlist-detail-name').textContent,subtitle:doc.getElementById('playlist-detail-count').textContent+' · '+doc.getElementById('playlist-duration').textContent,art:art(doc.getElementById('playlist-detail-cover'))}:null,
      search:add(doc.getElementById('library-v2-search')),back:control('library-back')?.action||'',create:add(doc.querySelector('[data-v2-create]')),folders:add(doc.querySelector('[data-collection=starred]')),playlists:add(doc.querySelector('[data-v2-playlists-all]')),
      empty:hub?'':shown(doc.getElementById('empty-state'))?text(doc.getElementById('empty-state'),'p'):text(doc.getElementById('group-browser'),'#group-note')||text(doc.getElementById('video-browser'),'.device-videos-state:not([hidden]) p')};
  }
  const restore=()=>{library.style.visibility='';library.inert=false;doc.body.classList.remove('compose-library-active');};
  win.__ondaComposeLibraryAck=(id,active,source)=>{if(id!==revision||source&&source!==session)return;win.clearTimeout(timer);if(active){library.style.visibility='hidden';library.inert=true;doc.body.classList.add('compose-library-active');}else restore();};
  win.__ondaComposeLibraryFailed=()=>{win.clearTimeout(timer);restore();enabled=false;last='';bridge.composeLibraryUpdate(JSON.stringify({version:1,revision:++revision,active:false,session}));};
  win.__ondaComposeLibraryAction=async(raw)=>{
    let a;try{a=JSON.parse(raw);}catch{return;}
    if(a.session&&a.session!==session||a.type!=='image'&&a.generation!==generation)return;
    if(a.type==='page'){const page=libraryPage(rows,a.offset);if(page)bridge.composeLibraryPage(JSON.stringify({...page,generation,session}));return;}
    if(a.type==='image'){
      const uri=artworks.get(a.key);if(!uri)return;
      try{const img=new win.Image();img.src=uri;await img.decode();const canvas=doc.createElement('canvas');canvas.width=192;canvas.height=192;canvas.getContext('2d').drawImage(img,0,0,192,192);bridge.composeLibraryImage(JSON.stringify({key:a.key,data:canvas.toDataURL('image/png')}));}catch{bridge.composeLibraryImage(JSON.stringify({key:a.key,data:''}));}return;
    }
    if(a.type==='query'){const input=doc.getElementById('search');input.value=String(a.key||'').slice(0,500);input.dispatchEvent(new win.Event('input',{bubbles:true}));}
    else if(a.type==='select'){try{const v=JSON.parse(a.key),target=actions.get(v.action);if(target?.kind==='select'&&[...target.node.options].some(o=>o.value===v.value)){target.node.value=v.value;target.node.dispatchEvent(new win.Event('change',{bubbles:true}));}}catch{}}
    else if(a.type==='sort'){const select=doc.getElementById('sort');if([...select.options].some(o=>o.value===a.key)){select.value=a.key;select.dispatchEvent(new win.Event('change',{bubbles:true}));}}
    else if(a.type==='flac')doc.getElementById('library-engine-flac').click();
    else if(a.type==='track'||a.type==='track-menu'||a.type==='favorite'){if(rows.some(r=>r.id===a.key&&r.kind==='track'))trackAction(a.type,a.key);}
    else if(a.type==='video'){if(rows.some(r=>r.id===a.key&&r.kind==='video'))openVideo(a.key);}
    else if(a.type==='video-remove'){if(rows.some(r=>r.id===a.key&&r.menu==='video-remove'))await removeVideo(a.key);}
    else if(a.type==='home')doc.getElementById('section-home')?.click();
    else if(a.type==='settings')doc.getElementById('section-settings')?.click();
    else {const target=actions.get(a.key);if(target?.node?.isConnected){if(target.kind==='folder-menu')win.__ondaComposeFolderMenu?.(target.node);else target.node.click();}}
    dirty=true;last='';schedule();
  };
  function publish(){frame=0;try{
    const active=enabled&&['files','search'].includes(doc.body.dataset.section)&&!doc.hidden&&!doc.querySelector('dialog[open],#expanded-player.is-expanded,.queue-panel.open');
    let value={version:1,active,session};
    if(active){
      if(dirty)rebuild();
      if(screen.offsetParent!==stage)throw Error('Unsupported Library layout anchor');
      const anchor=stage.getBoundingClientRect(),left=anchor.left+stage.clientLeft+screen.offsetLeft-stage.scrollLeft,top=Math.max(0,anchor.top+stage.clientTop+screen.offsetTop-stage.scrollTop),bottom=win.innerHeight;
      // Compose owns the content inset. Include the web padding in the viewport, once.
      const contentInset=parseFloat(win.getComputedStyle(stage.parentElement).paddingRight)||20;
      const viewportLeft=Math.max(0,left-contentInset),viewportRight=Math.min(win.innerWidth,left+screen.offsetWidth+contentInset);
      const nav=doc.getElementById('onda-navigation'),nr=nav?.getBoundingClientRect(),mini=doc.getElementById('player-bar'),mr=mini?.getBoundingClientRect();
      let clearance=nr?.width>win.innerWidth*.4&&nr.top>top?nr.top:bottom;
      const miniParent=mini?.offsetParent,miniTop=miniParent?miniParent.getBoundingClientRect().top+mini.offsetTop:mr?.top;
      if(mr?.height>0&&miniTop>top&&!doc.body.classList.contains('native-mini-collapsed'))clearance=Math.min(clearance,miniTop);
      // Rebuild action indices deterministically; metadata does not mutate the data generation.
      const rowActions=actions;actions=new Map([...rowActions].filter(([k])=>Number(k)<actionBoundary));
      const meta=metadata();for(const uri of meta.detail?.art||[])artworks.set(uri,uri);
      value={...value,...meta,generation,contentInset,motion:!!doc.getElementById('settings-animations')?.checked&&!win.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches,transition:win.__ondaNativeNavigation||null,rect:{x:viewportLeft,y:top,width:viewportRight-viewportLeft,height:bottom-top},scale:win.devicePixelRatio||1,bottomInset:Math.max(24,bottom-clearance+12),navigation:nr?{x:nr.x,y:nr.y,width:nr.width,height:nr.height}:null,
        swipe:!!doc.getElementById('settings-swipe')?.checked,...libraryPage(rows,0)};
    }
    const raw=JSON.stringify(value);if(raw===last)return;last=raw;win.clearTimeout(timer);if(active)timer=win.setTimeout(win.__ondaComposeLibraryFailed,1500);
    bridge.composeLibraryUpdate(JSON.stringify({...value,revision:++revision}));if(!active)restore();
  }catch{win.__ondaComposeLibraryFailed();}}
  function schedule(){if(!frame)frame=win.requestAnimationFrame(publish);}
  const refresh=()=>{dirty=true;schedule();};
  const observer=new win.MutationObserver(records=>{if(records.some(r=>r.target===doc.body||r.target===doc.documentElement||r.target.tagName==='DIALOG'||['player-bar','onda-navigation','expanded-player'].includes(r.target.id)))schedule();if(records.some(r=>library.contains(r.target)&&r.target!==library)){dirty=true;schedule();}});
  observer.observe(doc.body,{subtree:true,childList:true,characterData:true,attributes:true,attributeFilter:['hidden','class','open','data-section','data-filter']});
  observer.observe(doc.documentElement,{attributes:true,attributeFilter:['data-theme']});
  const resize=typeof win.ResizeObserver==='function'?new win.ResizeObserver(schedule):null;resize?.observe(stage);
  win.addEventListener('resize',schedule);doc.addEventListener('visibilitychange',schedule);doc.addEventListener('onda-library-rendered',refresh);
  const toggle=doc.createElement('label');toggle.className='settings-row';toggle.innerHTML='<span><strong>Biblioteca Compose · experimental</strong><small>Desative para usar a Biblioteca anterior.</small></span><input type="checkbox" role="switch" id="settings-compose-library">';
  const checkbox=toggle.querySelector('input');checkbox.checked=enabled;checkbox.addEventListener('change',()=>{enabled=checkbox.checked;try{win.localStorage.setItem('onda:library-compose',enabled?'on':'off');}catch{}refresh();});doc.getElementById('settings-swipe')?.closest('.settings-section')?.append(toggle);
  schedule();return {refresh,destroy(){observer.disconnect();resize?.disconnect();win.cancelAnimationFrame(frame);win.clearTimeout(timer);win.removeEventListener('resize',schedule);doc.removeEventListener('visibilitychange',schedule);doc.removeEventListener('onda-library-rendered',refresh);toggle.remove();restore();}};
}
