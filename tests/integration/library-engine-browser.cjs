// Browser integration of the APK's bundled UI. The bridge below is a test double;
// decoding and real Android provider permissions still require a device.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/player-layout-qa');fs.mkdirSync(out,{recursive:true});
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg','.woff2':'font/woff2'};
const server=http.createServer((req,res)=>{
 const target=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));
 if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}
 fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(target)]||'application/octet-stream'});res.end(bytes);});
});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox']});
 const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true,deviceScaleFactor:1});
 await context.addInitScript(()=>{if(!localStorage.getItem('onda:profile'))localStorage.setItem('onda:profile',JSON.stringify({welcomed:true}));/* 0.14: recepção já vista */
   window.nativeCommands=[];window.nativeEq=JSON.parse(sessionStorage.getItem('qa-native-eq')||'null')||{version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0};
   window.nativeState={id:'a',playing:false,position:0,duration:223,volume:.65,muted:false,repeat:'off',queue:(JSON.parse(localStorage.getItem('onda:settings')||'{}').queue||['a','b','c']).map(id=>({id}))};
   const deliver=(requestId,items)=>setTimeout(()=>{window.__ondaMusicDiscovery?.({requestId,type:'batch',items});window.__ondaMusicDiscovery?.({requestId,type:'done'});},0);
   window.OndaAndroid={version:()=> '0.10.1-alpha',hasTrack:()=>true,setAppearance:theme=>{window.nativeTheme=theme;},consumeOpenPlayer:()=>false,requestWidget:()=>true,storageReport:()=> '{}',commitLinkedTrack:()=>false,
     snapshot:()=>localStorage.getItem('qa-seeded')?JSON.stringify(window.nativeState):'{}',equalizerSettings:()=>JSON.stringify(window.nativeEq),
     scanMusic:id=>deliver(id,[]),resolveMusic:id=>deliver(id,[]),cancelMusicScan(){},
     inspectMusicFormats:(id,json)=>deliver(id,JSON.parse(json).filter(id=>id==='a').map(id=>({id,kind:'audio',format:'FLAC',mime:'audio/flac',formatVerified:true,nativeFormatVersion:1,sampleRate:44100,channels:2,bitDepth:24}))),
     command:json=>{const data=JSON.parse(json);window.nativeCommands.push(data);
       if(data.action==='play'){window.nativeState={...window.nativeState,id:data.track.id,playing:true,position:(data.position||0)/1000,queue:data.queue||window.nativeState.queue};setTimeout(()=>window.__ondaNativeState?.(window.nativeState),0);}
       if(data.action==='seek'){window.nativeState.position=data.position/1000;setTimeout(()=>window.__ondaNativeState?.(window.nativeState),0);}
       if(data.action==='equalizer'){window.nativeEq={...data.settings,status:data.settings.enabled?'active':'off',bands:data.settings.enabled?10:0,saved:true};sessionStorage.setItem('qa-native-eq',JSON.stringify(window.nativeEq));setTimeout(()=>window.__ondaEqualizerState?.(window.nativeEq),0);}
     }
   };
   if(sessionStorage.getItem('qa-library-enable')){
    window.libraryModel=JSON.parse(sessionStorage.getItem('qa-library-model')||'null')||{folders:[],automatic:true,recursive:true,count:0,lastSync:0,items:[],scans:0};
    const send=(id,message)=>window.__ondaLibraryEvent?.({requestId:id,...message});
    const status=()=>({...libraryModel,items:undefined});
    OndaAndroid.libraryStatus=id=>setTimeout(()=>send(id,{type:'done',status:status()}),0);
    OndaAndroid.addLibraryFolder=id=>{libraryModel.folders.push({uri:'content://sd/tree/'+libraryModel.folders.length,name:libraryModel.folders.length?'Albums':'Music',count:2,state:'available'});send(id,{type:'done',status:status()});};
    OndaAndroid.removeLibraryFolder=(id,uri)=>{libraryModel.folders=libraryModel.folders.filter(f=>f.uri!==uri);send(id,{type:'done',status:status()});};
    OndaAndroid.configureLibrary=(id,automatic,recursive)=>{Object.assign(libraryModel,{automatic,recursive});send(id,{type:'done',status:status()});};
    OndaAndroid.cancelLibrarySync=()=>{libraryModel.cancelled=true;};
    OndaAndroid.syncLibrary=(id,force,launch)=>{libraryModel.scans++;setTimeout(()=>{
      if(libraryModel.cancelled){libraryModel.cancelled=false;send(id,{type:'error',message:'Atualização interrompida.'});return;}
      send(id,{type:'progress',processed:libraryModel.items.length,reused:2,changed:1});
      for(let i=0;i<libraryModel.items.length;i+=50)send(id,{type:'batch',items:libraryModel.items.slice(i,i+50)});
      libraryModel.count=libraryModel.items.length;libraryModel.lastSync=Date.now();sessionStorage.setItem('qa-library-model',JSON.stringify(libraryModel));
      send(id,{type:'done',examined:libraryModel.items.length,reused:2,changed:1,status:status()});
    },80);};
   }
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',error=>{errors.push(error.message);console.error('UI error:',error.stack);});
 const url='http://127.0.0.1:'+server.address().port;
 await page.goto(url);await page.locator('#home-folders-title').waitFor();
 await page.evaluate(async()=>{
   localStorage.setItem('qa-seeded','true');localStorage.setItem('onda:settings',JSON.stringify({currentId:'a',queue:['a','b','c'],baseQueue:['a','b','c'],favorites:['b'],homePlaylistId:'p',volume:.65,theme:'amoled',glass:false,animations:false,equalizer:{enabled:false,gains:[0,0,0,0,0,0,0,0,0,0]},futurePreference:'preserved'}));
   const request=indexedDB.open('onda-music',2),db=await new Promise(resolve=>request.onsuccess=()=>resolve(request.result));
   const tx=db.transaction(['tracks','playlists'],'readwrite');
   const titles=['Razões e emoções','Do lado de cá','Uma faixa com título bem comprido para testar a interface'],artists=['NX Zero','Chimarruts','Artista de teste'];
   for(let i=0;i<3;i++){const id=['a','b','c'][i];tx.objectStore('tracks').put({id,title:titles[i],artist:artists[i],album:'Meu álbum',fileName:id+'.flac',format:'MP3',mime:'audio/mpeg',kind:'audio',nativeSource:{provider:'document',uri:'content://qa/'+id},storageVersion:3,tagVersion:2,fileSize:12345678,contentHash:'qa-'+id,duration:223+i*20,color:i,addedAt:10-i,metadataEditedAt:123});}
   const ids=['a','b','c'];for(let i=1;i<=200;i++){const id='q'+i;ids.push(id);tx.objectStore('tracks').put({id,title:'Faixa '+i,artist:'Artista no cartão',album:'Álbum do cartão',fileName:id+'.flac',format:'FLAC',mime:'audio/flac',kind:'audio',nativeSource:{provider:'document-tree',uri:'content://sd/Music/'+id},storageVersion:3,nativeFormatVersion:1,duration:240,color:i%3});}const settings=JSON.parse(localStorage.getItem('onda:settings'));settings.queue=ids;settings.baseQueue=[...ids];localStorage.setItem('onda:settings',JSON.stringify(settings));
   tx.objectStore('playlists').put({id:'p',name:'Rádio do Jooj — As Melhores',trackIds:['a','b','c'],createdAt:1,updatedAt:1,cover:null});
   await new Promise(resolve=>tx.oncomplete=resolve);db.close();
 });
 await page.reload();await page.locator('#expanded-title').filter({hasText:'Razões e emoções'}).waitFor({state:'attached'});await page.waitForTimeout(200);
 const dbRecords=(store='tracks')=>page.evaluate(async store=>{const r=indexedDB.open('onda-music',2),db=await new Promise(resolve=>r.onsuccess=()=>resolve(r.result)),q=db.transaction(store).objectStore(store).getAll();const rows=await new Promise(resolve=>q.onsuccess=()=>resolve(q.result));db.close();return rows;},store);
 const nativeTransport=()=>page.evaluate(()=>nativeCommands.filter(c=>['play','pause','seek','video'].includes(c.action)).length);
 assert.equal(await page.locator('#player-screen,#section-player,#hero-play').count(),0,'the second full player is removed');
 assert.equal(await page.locator('#audio').count(),1,'one permanent media element');
 assert.equal(await page.locator('#home-screen').isVisible(),true);
 assert.equal(await page.locator('#player-bar').isVisible(),true);
 assert.equal((await dbRecords()).find(t=>t.id==='a').format,'FLAC','verified native format repair still works');
 assert.equal(await page.locator('#home-legacy').isHidden(),true,'V2 hides the old history shelf');
 assert.equal(await page.evaluate(()=>Object.keys(JSON.parse(localStorage.getItem('onda:listening')||'{"entries":{}}').entries).length),0,'do not invent listening history');
 const geometry={};
 const checkDock=async label=>{
   const result=await page.evaluate(()=>{const dock=document.querySelector('.bottom-dock').getBoundingClientRect();return {height:innerHeight,width:innerWidth,scroll:document.documentElement.scrollWidth,dock:dock.toJSON(),gap:innerHeight-dock.bottom,bg:getComputedStyle(document.body).backgroundColor};});
   assert.ok(result.scroll<=result.width,label+': horizontal overflow');
   assert.ok(result.gap>=7&&result.gap<=12,JSON.stringify({label,...result}));
   geometry[label]=result;await page.screenshot({path:path.join(out,label+'.png')});
 };
 const checkPlayer=async label=>{
   await page.waitForTimeout(80);
   const result=await page.evaluate(()=>{
     const rect=selector=>document.querySelector(selector).getBoundingClientRect().toJSON();
     const main=document.getElementById('expanded-main-page'),panel=document.getElementById('expanded-player');
     const buttons=[...main.querySelectorAll('.expanded-actions>button,#expanded-like,.expanded-bottom-tools>button')].map(e=>({rect:e.getBoundingClientRect().toJSON(),radius:getComputedStyle(e).borderRadius,border:getComputedStyle(e).borderTopWidth}));
     return {width:innerWidth,height:innerHeight,scrollWidth:document.documentElement.scrollWidth,main:rect('#expanded-main-page'),art:rect('#media-stage'),title:rect('#expanded-title'),tools:rect('.expanded-bottom-tools'),queixo:rect('#player-queixo'),scroll:main.scrollHeight,client:main.clientHeight,panelScroll:panel.scrollHeight,panelClient:panel.clientHeight,top:main.scrollTop,overflow:getComputedStyle(main).overflowY,logo:getComputedStyle(document.querySelector('.expanded-brand>svg')).display,buttons};
   });
   assert.ok(result.scroll<=result.client+1,JSON.stringify({label,...result}));
   assert.ok(result.panelScroll<=result.panelClient+1,label+': panel cannot scroll');
   assert.equal(result.top,0);assert.equal(result.overflow,'hidden');assert.notEqual(result.logo,'none');
   assert.ok(result.scrollWidth<=result.width,label+': viewport overflow');
   assert.ok(result.art.width>40&&result.art.height>40,label+': artwork remains visible');
   assert.ok(result.art.bottom<=result.title.top+1||result.art.right<=result.title.left,label+': artwork overlaps title');
   for(const b of result.buttons){assert.ok(b.rect.top>=result.main.top-1&&b.rect.bottom<=result.main.bottom+1,label+': clipped control');assert.ok(b.rect.left>=0&&b.rect.right<=result.width+1,label+': horizontal control overflow');}
   assert.equal(result.buttons[0].radius,'50%');assert.equal(result.buttons[0].border,'1px','the old outlined circular transport buttons');
   if(result.width<=680&&result.height>result.width)assert.ok(result.height-result.queixo.bottom<=14,label+': excessive bottom space');
   geometry[label]=result;await page.screenshot({path:path.join(out,label+'.png')});
 };
 // Library synchronization UI, with a bridge double. Native scanner itself has JVM/SQLite tests.
 const getRows=()=>dbRecords();
 const startTransport=await nativeTransport();
 await page.locator('#section-settings').click();
 await page.evaluate(()=>{
  window.libraryModel={folders:[],automatic:true,recursive:true,count:0,lastSync:0,items:[],scans:0};
  const send=(id,message)=>window.__ondaLibraryEvent({requestId:id,...message});
  const status=()=>({...libraryModel,items:undefined});
  OndaAndroid.libraryStatus=id=>setTimeout(()=>send(id,{type:'done',status:status()}),0);
  OndaAndroid.addLibraryFolder=id=>{libraryModel.folders.push({uri:'content://sd/tree/'+libraryModel.folders.length,name:libraryModel.folders.length?'Albums':'Music',count:2,state:'available'});send(id,{type:'done',status:status()});};
  OndaAndroid.removeLibraryFolder=(id,uri)=>{libraryModel.folders=libraryModel.folders.filter(f=>f.uri!==uri);send(id,{type:'done',status:status()});};
  OndaAndroid.configureLibrary=(id,automatic,recursive)=>{Object.assign(libraryModel,{automatic,recursive});send(id,{type:'done',status:status()});};
  OndaAndroid.cancelLibrarySync=()=>{libraryModel.cancelled=true;};
  OndaAndroid.syncLibrary=(id,force,launch)=>{
   libraryModel.scans++;
   setTimeout(()=>{
    if(libraryModel.cancelled){libraryModel.cancelled=false;send(id,{type:'error',message:'Atualização interrompida.'});return;}
    send(id,{type:'progress',processed:libraryModel.items.length,reused:2,changed:1});
    for(let i=0;i<libraryModel.items.length;i+=50)send(id,{type:'batch',items:libraryModel.items.slice(i,i+50)});
    libraryModel.count=libraryModel.items.length;libraryModel.lastSync=Date.now();sessionStorage.setItem('qa-library-model',JSON.stringify(libraryModel));
    send(id,{type:'done',examined:libraryModel.items.length,reused:2,changed:1,status:status()});
   },80);
  };
 });
 // Reinitialize the page's adapter after installing the test bridge, keeping the real UI and DB callbacks.
 // Use a reload so the application follows its ordinary native bootstrap path.
 await page.evaluate(()=>sessionStorage.setItem('qa-library-enable','1'));
 await page.reload();await page.locator('#player-title').filter({hasText:'Razões e emoções'}).waitFor();
 await page.locator('#section-settings').click();await page.waitForTimeout(200);
 await page.evaluate(()=>{
   const base={kind:'audio',album:'From SD',duration:240,fileSize:12345,lastModified:100,storageVersion:3,libraryManaged:true,availability:'available'};
   libraryModel.items=[{...base,id:'found-flac',title:'Encontrada em FLAC',artist:'Banda do SD',format:'FLAC',sampleRate:96000,bitDepth:24,fileName:'first.flac',contentHash:'hash-first',nativeSource:{provider:'document-tree',uri:'content://sd/doc/first',treeUri:'content://sd/tree/0'}},{...base,id:'found-mp3',title:'Encontrada em MP3',artist:'Outra banda',format:'MP3',fileName:'second.mp3',contentHash:'hash-second',nativeSource:{provider:'document-tree',uri:'content://sd/doc/second',treeUri:'content://sd/tree/0'}}];
 });
 await page.locator('#library-engine-add').click();await page.waitForFunction(()=>document.querySelector('#library-engine-message').textContent.includes('concluída'));
 let rows=await getRows();assert.equal(rows.length,205);assert.ok(rows.every(t=>!t.file));assert.equal(await nativeTransport(),startTransport,'scanning cannot play/pause/seek the active session');
 assert.equal((await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')))).currentId,'a');
 await page.locator('#library-engine-add').click();await page.waitForFunction(()=>!document.querySelector('#library-engine-sync').disabled);
 assert.equal(await page.locator('.library-folder').count(),2);assert.equal((await getRows()).length,205,'overlap sync is idempotent');
 // Existing user metadata survives; changed file metadata and missing status update atomically.
 await page.evaluate(async()=>{
  const req=indexedDB.open('onda-music',2),db=await new Promise(resolve=>req.onsuccess=()=>resolve(req.result)),tx=db.transaction('tracks','readwrite'),store=tx.objectStore('tracks'),r=store.get('found-flac');r.onsuccess=()=>store.put({...r.result,title:'Meu nome escolhido',metadataEditedAt:555});await new Promise(resolve=>tx.oncomplete=resolve);db.close();
  libraryModel.items[0]={...libraryModel.items[0],title:'Tag modificada',lastModified:101,fileSize:99999};
  libraryModel.items[1]={...libraryModel.items[1],availability:'missing'};
 });
 await page.reload();await page.locator('#player-title').filter({hasText:'Razões e emoções'}).waitFor();await page.waitForTimeout(250);
 // Model is persisted between renderer sessions. Apply a new native snapshot through the manual action.
 await page.locator('#section-settings').click();
 await page.evaluate(()=>{libraryModel.items[0]={...libraryModel.items[0],title:'Tag modificada',lastModified:101,fileSize:99999};libraryModel.items[1]={...libraryModel.items[1],availability:'missing'};});
 await page.locator('#library-engine-sync').click();await page.waitForFunction(()=>!document.querySelector('#library-engine-sync').disabled);
 rows=await getRows();assert.equal(rows.find(t=>t.id==='found-flac').title,'Meu nome escolhido');assert.equal(rows.find(t=>t.id==='found-flac').fileSize,99999);assert.equal(rows.find(t=>t.id==='found-mp3').availability,'missing');
 await page.locator('#library-engine-automatic').uncheck();await page.locator('#library-engine-recursive').uncheck();
 await page.locator('#section-files').click();await page.evaluate(()=>document.getElementById('tab-all').click());await page.evaluate(()=>document.getElementById('tab-imports').click());
 await page.locator('#library-filter-menu > summary').click();await page.locator('.library-flac-filter').click();assert.equal(await page.locator('#library-engine-flac').isChecked(),true);
 assert.ok(await page.locator('#track-list .track-row').count()>0);assert.equal(await page.locator('#track-list [data-track=found-mp3]').count(),0);assert.equal(await page.locator('#track-list [data-track=found-flac]').count(),1);
 assert.equal((await getRows()).length,205);await page.locator('.library-flac-filter').click();assert.equal(await page.locator('#library-engine-flac').isChecked(),false);
 assert.equal(await page.locator('#track-list [data-track=found-mp3]').count(),0,'missing files stay out of the playable library view');
 assert.equal((await getRows()).find(t=>t.id==='found-mp3').availability,'missing','the unavailable reference remains durable');
 assert.ok(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')).queue.includes('found-mp3')),'temporary absence does not discard queue membership');
 await page.locator('#library-filter-menu > summary').click();
 await page.locator('#section-settings').click();await page.locator('.library-folder button').first().click();await page.waitForTimeout(100);assert.equal(await page.locator('.library-folder').count(),1);assert.equal((await getRows()).length,205);
 // Reappearance must restore the same record before exercising its queue playback/end state.
 await page.evaluate(()=>{libraryModel.items[1]={...libraryModel.items[1],availability:'available'};});
 await page.locator('#library-engine-sync').click();await page.waitForFunction(()=>!document.querySelector('#library-engine-sync').disabled);
 assert.equal((await getRows()).find(t=>t.id==='found-mp3').availability,'available');assert.equal((await getRows()).length,205);
 // Empty next state is always clickable and has no invented title/artwork or transport controls.
 await page.locator('#section-home').click();await page.locator('.now-playing-text').click();
 assert.equal(await page.locator('#player-queixo [data-queixo-label]').textContent(),'PRÓXIMA FAIXA');assert.equal(await page.locator('#player-queixo button,#player-queixo input,audio').count(),0);
 assert.equal(await page.locator('.expanded-page-tabs,#expanded-eq,.expanded-bottom-tools [data-player-page=queue],.player-page-hint,#queue-panel').count(),0);
 assert.equal(await page.locator('#expanded-queue-page').count(),1);assert.equal(await page.locator('#audio').count(),1);
 for(const point of ['edge','cover','text','right']){
  const b=await page.locator('#player-queixo').boundingBox();const p=point==='edge'?{x:b.x+2,y:b.y+b.height/2}:point==='right'?{x:b.x+b.width-3,y:b.y+b.height/2}:point==='cover'?{x:b.x+25,y:b.y+25}:{x:b.x+120,y:b.y+b.height/2};
  const before=await nativeTransport();await page.mouse.click(p.x,p.y);assert.equal(await page.locator('#expanded-player').getAttribute('data-page'),'queue');assert.equal(await page.locator('#queue-return-player').count(),1);assert.equal(await page.locator('[data-queue-clear]').count(),1);await page.locator('#queue-return-player').click();assert.equal(await nativeTransport(),before);
 }
 await page.locator('.expanded-actions [data-next]').click();await page.waitForTimeout(100);assert.equal(await page.locator('#player-queixo [data-queixo-title]').textContent(),'Uma faixa com título bem comprido para testar a interface');
 const seek=page.locator('.sheet-timeline input[data-seek]'),box=await seek.boundingBox();
 await page.mouse.click(box.x+box.width*.5,box.y+box.height/2);await page.waitForTimeout(100);let commands=await page.evaluate(()=>nativeCommands.filter(c=>c.action==='seek'));assert.ok(commands.length>0);assert.ok(commands.at(-1).position>100000&&commands.at(-1).position<140000);
 await page.mouse.move(box.x+box.width*.5,box.y+box.height/2);await page.mouse.down();await page.mouse.move(box.x+box.width*.8,box.y+box.height/2,{steps:10});await page.mouse.up();await page.waitForTimeout(100);commands=await page.evaluate(()=>nativeCommands.filter(c=>c.action==='seek'));assert.ok(commands.at(-1).position>170000);
 const progress=await page.locator('#onda-progress').boundingBox();assert.ok(Math.abs(progress.y+progress.height/2-box.y-box.height/2)<1,'decorative progress and real range align');assert.equal(progress.height,4,'the build-42 themed player uses a 4px progress track');
 await page.locator('#player-queixo').click();
 await page.locator('#next-music-scroll').focus();await page.keyboard.press('End');await page.waitForTimeout(120);
 if(!await page.locator('[data-queue-item=found-mp3] [data-queue-action=play]').isVisible())await page.locator('[data-queue-history]').click();
 await page.locator('[data-queue-item=found-mp3] [data-queue-action=play]').click();await page.waitForTimeout(100);await page.locator('#queue-return-player').click();
 assert.equal(await page.locator('[data-queixo-label]').textContent(),'FIM DA FILA');assert.equal(await page.locator('#player-queixo img').isVisible(),false);assert.equal(await page.locator('[data-queixo-title]').isVisible(),false);
 await page.locator('#player-queixo').click();await page.locator('#queue-return-player').click();
 // Enable animations, verify actual navigation animation and OS reduction preference.
 await page.locator('#back-to-library').click();await page.locator('#section-settings').click();await page.locator('#settings-animations').check();await page.locator('#section-home').click();await page.locator('.now-playing-text').click();await page.waitForTimeout(350);
 await page.locator('#player-queixo').click();assert.ok(await page.locator('#expanded-queue-page').evaluate(e=>e.getAnimations().length)>0);await page.waitForTimeout(240);await page.locator('#queue-return-player').click();assert.ok(await page.locator('#expanded-queue-page').evaluate(e=>e.getAnimations().length)>0);await page.waitForTimeout(240);
 await page.emulateMedia({reducedMotion:'reduce'});await page.locator('#player-queixo').click();assert.equal(await page.locator('#expanded-queue-page').evaluate(e=>e.getAnimations().length),0);await page.locator('#queue-return-player').click();
 assert.equal(await page.locator('.onda-progress-fill').evaluate(e=>getComputedStyle(e,'::after').animationName),'none');
 const settings=await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')));assert.deepEqual(settings.favorites,['b']);assert.deepEqual((await dbRecords('playlists'))[0].trackIds,['a','b','c']);assert.deepEqual(errors,[]);
 console.log('Alpha 11 library/UI integration passed: two selected folders, idempotent batches, automatic/native callbacks, changed and missing links, metadata edits, view-only FLAC, folder removal, reference-only storage, unchanged active playback, full-surface queixo, next/end states, one queue/player, seek click/drag alignment, navigation animation and reduced motion. Native picker, SD and decoders still require Android.');
 await browser.close();server.close();
})().catch(error=>{console.error(error);process.exit(1);});
