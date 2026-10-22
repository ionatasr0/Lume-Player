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
       if(data.action==='equalizer'){window.nativeEq={...data.settings,status:data.settings.enabled?'active':'off',bands:data.settings.enabled?10:0,saved:true};sessionStorage.setItem('qa-native-eq',JSON.stringify(window.nativeEq));setTimeout(()=>window.__ondaEqualizerState?.(window.nativeEq),0);}
     }
   };
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',error=>{errors.push(error.message);console.error('UI error:',error.stack);});
 const url='http://127.0.0.1:'+server.address().port;
 await page.goto(url);await page.locator('#home-personal-summary').waitFor();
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
 assert.equal(await page.locator('#home-history-empty').isVisible(),true,'do not invent listening history');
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
   assert.equal(result.buttons[0].radius,'50%');assert.equal(result.buttons[0].border,'0px','0.14.1: bare transport controls');
   if(result.width<=680&&result.height>result.width)assert.ok(result.height-result.queixo.bottom<=14,label+': excessive bottom space');
   geometry[label]=result;await page.screenshot({path:path.join(out,label+'.png')});
 };
 await checkDock('home-amoled');assert.equal(geometry['home-amoled'].bg,'rgb(0, 0, 0)');
 const baseline=await nativeTransport();
 await page.locator('#section-settings').click();assert.equal(await page.locator('#settings-screen').isVisible(),true);
 assert.equal(await page.locator('#settings-dialog').count(),0);assert.equal(await page.locator('#player-bar').isVisible(),true);
 await page.locator('#settings-equalizer').click();await page.locator('#equalizer-preset').selectOption('warm');await page.waitForTimeout(50);
 assert.equal(await page.locator('#equalizer-enabled').isChecked(),true);assert.equal(await page.locator('#equalizer-bands input:not([disabled])').count(),10);await page.locator('[data-close-dialog=equalizer-dialog]').click();
 await page.locator('#section-home').click();await page.locator('#section-settings').click();assert.equal(await page.locator('#settings-screen').isVisible(),true);
 await page.locator('#settings-theme').selectOption('light');await page.locator('#settings-style').selectOption('glass');
 await page.locator('#section-home').click();await checkDock('home-light-glass');
 // 0.200 b3: o Escuro é o preto profundo (AMOLED saiu da lista).
 await page.locator('#section-settings').click();await page.locator('#settings-theme').selectOption('dark');await page.locator('#settings-style').selectOption('original');await page.locator('#section-home').click();
 assert.equal(await nativeTransport(),baseline,'settings and navigation cannot restart playback');

 // Genuine touch scrolling in the one shared queue page.
 const cdp=await context.newCDPSession(page);
 const touch=async(x,from,to)=>{
   await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x,y:from}]});
   for(let step=1;step<=12;step++){await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x,y:from+(to-from)*step/12}]});await page.waitForTimeout(18);}
   await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});await page.waitForTimeout(220);
 };
 await page.locator('#toggle-queue').evaluate(e=>e.click());
 const queueStats=await page.locator('#next-music-scroll').evaluate(e=>({height:e.clientHeight,scroll:e.scrollHeight}));assert.ok(queueStats.scroll>queueStats.height*10);
 await touch(160,680,240);assert.ok(await page.locator('#next-music-scroll').evaluate(e=>e.scrollTop)>100);
 const firstScroll=await page.locator('#next-music-scroll').evaluate(e=>e.scrollTop);await touch(160,680,240);
 assert.ok(await page.locator('#next-music-scroll').evaluate(e=>e.scrollTop)>firstScroll+100);
 assert.equal(await page.locator('.queue-is-dragging').count(),0);
 await page.locator('#next-music-scroll').focus();await page.keyboard.press('End');
 await page.waitForFunction(()=>{const e=document.getElementById('next-music-scroll');return e.scrollTop>=e.scrollHeight-e.clientHeight-2;});
 await page.setViewportSize({width:390,height:774});await page.waitForTimeout(100);
 assert.equal(await page.locator('#expanded-player').getAttribute('data-page'),'queue');
 assert.ok(await page.locator('#next-music-scroll').evaluate(e=>e.scrollTop)>100);
 await page.screenshot({path:path.join(out,'queue-last-track.png')});await page.locator('#queue-return-player').click();await page.locator('#back-to-library').click();
 assert.equal(await nativeTransport(),baseline);
 await page.locator('.now-playing-text').click();await page.locator('#expanded-player.is-expanded').waitFor();
 assert.equal(await page.locator('#player-greeting-text').textContent(),'O mundo pode esperar um pouco.','disabled motion shows the whole greeting');
 await page.locator('.expanded-details [data-track-info]').click();assert.match(await page.locator('#track-info-fields').innerText(),/FLAC/);await page.locator('[data-close-dialog=track-info-dialog]').click();
 // A long title must be bounded without shrinking or hiding the transport.
 await page.evaluate(()=>window.__ondaNativeState({id:'c',playing:true,position:42,duration:263,volume:.65}));
 for(const size of [{width:390,height:844},{width:390,height:774},{width:360,height:640},{width:320,height:568},{width:320,height:480},{width:844,height:390},{width:640,height:360},{width:568,height:320},{width:1280,height:900}]){
   await page.setViewportSize(size);await checkPlayer('player-'+size.width+'x'+size.height);
 }
 await page.setViewportSize({width:390,height:774});await page.waitForTimeout(100);
 await touch(130,400,200);assert.equal(await page.locator('#expanded-main-page').evaluate(e=>e.scrollTop),0);assert.equal(await page.locator('#expanded-player').evaluate(e=>e.classList.contains('is-expanded')),true);
 await page.mouse.move(280,400);await page.mouse.wheel(0,1000);await page.waitForTimeout(80);assert.equal(await page.locator('#expanded-main-page').evaluate(e=>e.scrollTop),0);
 await page.locator('#player-queixo').click();await page.waitForTimeout(80);
 assert.equal(await page.locator('#expanded-player').getAttribute('data-page'),'queue');
 await touch(160,650,250);assert.ok(await page.locator('#next-music-scroll').evaluate(e=>e.scrollTop)>100,'upcoming tracks scroll with touch');
 assert.equal(await page.locator('#expanded-player').evaluate(e=>e.classList.contains('is-expanded')),true,'queue scroll never dismisses the player');
 await page.locator('#next-music-scroll').focus();await page.keyboard.press('End');
 await page.waitForFunction(()=>{const e=document.getElementById('next-music-scroll');return e.scrollTop>=e.scrollHeight-e.clientHeight-2;});
 assert.ok(await page.locator('#expanded-queue-list [data-queue-item=q200]').evaluate(e=>{const a=e.getBoundingClientRect(),p=document.getElementById('next-music-scroll').getBoundingClientRect();return a.top>=p.top&&a.bottom<=p.bottom;}));
 // Arrow keys still reorder, remove only a queue entry, and preserve the library.
 // 0.14.2.4: no toque, as setas saem da linha (fica a alça maior); o teclado continua movendo pela alça.
 assert.equal(await page.locator('#expanded-queue-list [data-queue-item=q200] [data-queue-action=up]').evaluate(e=>getComputedStyle(e).display),'none');
 await page.locator('#expanded-queue-list [data-queue-item=q200] [data-queue-drag]').focus();await page.keyboard.press('ArrowUp');
 assert.equal(await page.locator('#expanded-queue-list [data-queue-item]').nth(201).getAttribute('data-queue-item'),'q200');
 await page.locator('#expanded-queue-list [data-queue-item=q200] [data-queue-action=remove]').click();assert.equal((await dbRecords()).length,203);
 await page.locator('#queue-return-player').click();await page.waitForTimeout(80);await checkPlayer('player-after-queue');
 const beforeEq=await nativeTransport();assert.equal(await page.locator('#expanded-player [data-volume-popup]').count(),0);await page.locator('.player-header-actions [data-open-equalizer]').click();await page.locator('#equalizer-dialog[open]').waitFor();await page.locator('[data-close-dialog=equalizer-dialog]').click();assert.equal(await nativeTransport(),beforeEq);
 await page.locator('#back-to-library').click();

 // Keep the dedicated playlist page, search and favorites from Alpha 10.
 await page.locator('[data-home-playlist=p]').click();assert.equal(await page.locator('#files-screen').evaluate(e=>e.classList.contains('is-playlist-page')),true);
 await page.locator('#playlist-search-toggle').click();await page.locator('#playlist-search').fill('lado de ca');assert.equal(await page.locator('#track-list .track-row').count(),1);await page.locator('#playlist-search-close').click();
 assert.equal(await page.locator('#track-list .track-row').count(),3);await page.locator('#section-home').click();
 await page.locator('#section-settings').click();await page.locator('#settings-animations').check();await page.locator('#section-home').click();
 await page.locator('.now-playing-text').click();await page.waitForTimeout(400);
 const partial=await page.locator('#player-greeting-text').textContent();assert.ok(partial.length>0&&partial.length<29,'the greeting types progressively');
 await page.waitForTimeout(1300);assert.equal(await page.locator('#player-greeting-text').textContent(),'O mundo pode esperar um pouco.');
 await page.locator('#back-to-library').click();await page.waitForTimeout(350);await page.emulateMedia({reducedMotion:'reduce'});await page.locator('.now-playing-text').click();
 assert.equal(await page.locator('#player-greeting-text').textContent(),'O mundo pode esperar um pouco.','OS reduced motion disables typing');
 await page.locator('#back-to-library').click();await page.emulateMedia({reducedMotion:'no-preference'});
 await page.locator('#section-settings').click();await page.locator('#settings-animations').uncheck();await page.locator('#section-home').click();
 await page.reload();await page.locator('#player-title').filter({hasText:'Razões e emoções'}).waitFor();
 const settings=await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')));
 assert.deepEqual(settings.favorites,['b']);assert.equal(settings.futurePreference,'preserved');assert.equal(settings.equalizer.enabled,true);assert.equal(settings.queue.includes('q200'),false);
 assert.deepEqual((await dbRecords('playlists'))[0].trackIds,['a','b','c']);assert.ok((await dbRecords()).every(t=>!t.file));assert.equal((await dbRecords()).length,203);
 assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'geometry.json'),JSON.stringify({geometry,queueStats,errors},null,2));
 console.log('Alpha 11 player layout browser QA passed: one full player and permanent media element, settings page, 203-entry queues with repeated touch scrolling and keyboard access to the final track, rotation, reorder/removal without file deletion, no player scrolling/overlap at nine viewport sizes, bounded dock, bare transport controls, typing/reduced motion, native EQ; no expanded volume option, truthful FLAC, playlist search and preserved original references/preferences.');
 await browser.close();server.close();
})().catch(error=>{console.error(error);process.exit(1);});
