// Browser integration of the APK's bundled UI. The bridge below is a test double;
// decoding and real Android provider permissions still require a device.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/player-layout-qa');fs.mkdirSync(out,{recursive:true});
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg','.woff2':'font/woff2'};
const server=http.createServer((req,res)=>{
 if(req.url.startsWith('/native-art/')){res.writeHead(200,{'Content-Type':'image/svg+xml'});res.end('<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64"><rect width="64" height="64" fill="blue"/></svg>');return;}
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
   {
    window.catalogAcks=[];OndaAndroid.configureCatalogDiscovery=enabled=>{window.catalogEnabled=enabled;};OndaAndroid.acknowledgeLibraryChanges=seq=>catalogAcks.push(seq);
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
 const page=await context.newPage(),errors=[];page.on('pageerror',error=>errors.push(error.message));
 const url='http://127.0.0.1:'+server.address().port;await page.goto(url);await page.locator('#home-personal-summary').waitFor();
 const records=()=>page.evaluate(async()=>{const r=indexedDB.open('onda-music',2);const db=await new Promise(resolve=>r.onsuccess=()=>resolve(r.result));const q=db.transaction('tracks').objectStore('tracks').getAll();const rows=await new Promise(resolve=>q.onsuccess=()=>resolve(q.result));db.close();return rows;});
 await page.waitForFunction(()=>typeof window.__ondaLibraryEvent==='function'&&window.catalogEnabled===true);
 const deliver=async(items,start,end)=>page.evaluate(({items,start,end})=>{
   __ondaLibraryEvent({requestId:'catalog-auto',type:'batch',items,startSequence:start,sequence:end});__ondaLibraryEvent({requestId:'catalog-auto',type:'done',examined:items.length});
 },{items,start,end});
 const track=(id,extra={})=>({id,title:'Música '+id,artist:'Artista',album:'Álbum',fileName:id+'.mp3',fileSize:1000,lastModified:2000,contentHash:'content-'+id,kind:'audio',format:'MP3',mime:'audio/mpeg',nativeSource:{provider:'mediastore',uri:'content://media/external_primary/audio/media/'+id,volume:'external_primary'},storageVersion:3,availability:'available',...extra});
 await deliver([track('one'),track('two',{format:'FLAC',fileName:'two.flac',mime:'audio/flac'})],1,2);
 await page.waitForFunction(()=>catalogAcks.includes('1:2'));assert.equal((await records()).length,2);
 // Store personal edits and an orphan reference. Refresh must preserve both across restart.
 await page.evaluate(async()=>{
  const r=indexedDB.open('onda-music',2);const db=await new Promise(resolve=>r.onsuccess=()=>resolve(r.result));
  const tx=db.transaction(['tracks','playlists'],'readwrite'),store=tx.objectStore('tracks');const q=store.get('one');q.onsuccess=()=>store.put({...q.result,title:'Meu título',metadataEditedAt:7});
  tx.objectStore('playlists').put({id:'keep',name:'Minha playlist',trackIds:['two','not-indexed-yet','one'],createdAt:1,updatedAt:1});await new Promise(resolve=>tx.oncomplete=resolve);db.close();
 });
 await page.reload();await page.waitForFunction(()=>window.catalogEnabled===true);
 await deliver([track('one',{title:'Nova tag',availability:'missing'}),track('three')],3,4);
 await page.waitForFunction(()=>catalogAcks.includes('3:4'));let rows=await records();assert.equal(rows.length,3);assert.equal(rows.find(t=>t.id==='one').availability,'missing');assert.equal(rows.find(t=>t.id==='one').title,'Meu título');
 await deliver([track('one',{title:'Nova tag',availability:'available'}),track('three')],5,6);await page.waitForFunction(()=>catalogAcks.includes('5:6'));assert.equal((await records()).length,3);
 await page.reload();await page.waitForFunction(()=>window.catalogEnabled===true);rows=await records();assert.equal(rows.length,3);assert.equal(rows.find(t=>t.id==='one').title,'Meu título');
 // Two aliases may update one canonical record in a batch. UI and durable storage must agree.
 await deliver([track('alias-first',{contentHash:'content-three',title:'Primeira atualização'}),track('alias-last',{contentHash:'content-three',title:'Última atualização'})],7,8);
 await page.waitForFunction(()=>catalogAcks.includes('7:8'));rows=await records();assert.equal(rows.length,3);assert.equal(rows.find(t=>t.id==='three').title,'Última atualização');
 await page.locator('#section-files').click();await page.evaluate(()=>document.getElementById('tab-all').click());
 assert.equal(await page.locator('[data-track="three"] .track-details strong').textContent(),'Última atualização');
 const cover=await page.locator('[data-track="three"] img').getAttribute('src');assert.match(cover,/native-art\/three\.jpg\?v=/);assert.match(cover,/size=192/,'list requests bounded artwork even without nativeArtwork/quickImport flags');
 await page.reload();await page.waitForFunction(()=>window.catalogEnabled===true);assert.equal((await records()).find(t=>t.id==='three').title,'Última atualização');
 const playlist=await page.evaluate(async()=>{const r=indexedDB.open('onda-music',2),db=await new Promise(resolve=>r.onsuccess=()=>resolve(r.result)),q=db.transaction('playlists').objectStore('playlists').get('keep');return new Promise(resolve=>q.onsuccess=()=>resolve(q.result));});
 assert.deepEqual(playlist.trackIds,['two','not-indexed-yet','one']);
 assert.equal(await page.evaluate(()=>nativeCommands.filter(c=>['play','pause','seek'].includes(c.action)).length),0,'discovery must not change playback transport');
 assert.deepEqual(errors,[]);console.log('Catalog browser passed: unsolicited deltas, acknowledged IDB commits, restart/replay, personal edits, missing/reappearing files, playlist references, no transport changes. Native providers are doubles.');
 await browser.close();server.close();
})().catch(error=>{console.error(error);server.close();process.exit(1);});
