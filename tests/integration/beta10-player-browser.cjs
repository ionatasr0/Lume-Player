// Etapa 5: player de musica no shell b2. Ponte nativa simulada; nao e evidencia de aparelho.
const fs=require('node:fs'),http=require('node:http'),path=require('node:path'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-player-qa';fs.mkdirSync(out,{recursive:true});
const server=http.createServer((req,res)=>{const url=decodeURIComponent(req.url.split('?')[0]),file=path.resolve(base,'.'+(url==='/'?'/index.html':url));if(!file.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(file,(err,data)=>{if(err){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':{'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'}[path.extname(file)]||'application/octet-stream','Content-Security-Policy':"default-src 'self' blob: data:; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:; media-src 'self' blob:; connect-src 'self' blob:; frame-src 'none'; object-src 'none'"});res.end(data);});});
function init(){
  localStorage.setItem('onda:profile',JSON.stringify({welcomed:true,name:'Jooj'}));localStorage.setItem('onda-launch-seen','1');if(!localStorage.getItem('onda:settings'))localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',themeVersion:2,queue:['qa-0','qa-1','qa-2','qa-3'],baseQueue:['qa-0','qa-1','qa-2','qa-3'],currentId:'qa-0',queueProvenance:{version:1,queue:['qa-0','qa-1','qa-2','qa-3'],manual:['qa-1']},glass:false,animations:false,launchAnimation:false,iconCascade:false}));
  let frame=0,sequence=0,presets=[],activeSlot='A';const slots={};window.commands=[];window.nativePlayerOpens=0;window.spectrumPulls=0;window.spectrumStops=0;
  window.labState={version:3,pro:true,mode:'graphic',enabled:false,bandCount:16,gains:Array(16).fill(0),filters:[],effects:{reverb:0,crossfeed:0},bassDb:0,preampDb:0,experimental64:false,status:'OFF',activeSlot,sampleRate:48000,bands:16};
  const publish=()=>window.__ondaAudioLabState?.({...window.labState,activeSlot});
  const emitLibrary=id=>setTimeout(()=>window.__ondaLibraryEvent?.({requestId:id,type:'done',status:{folders:[],automatic:false,recursive:true,count:0,busy:false}}),0);
  window.OndaAndroid={version:()=>'0.200.22.10b2',openNativePlayer(){window.nativePlayerOpens++;return true;},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,setAppearance(){},systemTheme:()=>'dark',storageReport:()=>'{}',snapshot:()=>JSON.stringify({id:localStorage.getItem('qa-native-current')||'qa-0',playing:true,position:13.2,duration:180,repeat:'off',volume:.75,queue:JSON.parse(localStorage.getItem('qa-native-queue')||'null')||['qa-0','qa-1','qa-2','qa-3'].map(id=>({id}))}),listeningHistory:()=>'{}',consumeNativeModes:()=>'{}',pendingSleep:()=>'null',playbackSpeed:()=>1,audioExtras:()=>JSON.stringify({boost:1,fade:false,fadeMs:3000}),equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off'}),
    audioLabSettings:()=>JSON.stringify(window.labState),audioLabSpectrum(on){if(!on){window.spectrumStops++;return 'null';}window.spectrumPulls++;return JSON.stringify({rate:48000,frame:frame+=4800,samples:Array.from({length:2048},(_,i)=>Math.round(16384*Math.sin(2*Math.PI*32*Math.floor(i/2)/1024))*(i%2?-1:1))});},
    audioLabPresets(op,raw){const value=JSON.parse(raw);if(op==='save')presets.push({id:String(++sequence),name:value.name,settings:{...value.settings,enabled:false}});if(op==='delete')presets=presets.filter(p=>p.id!==value.id);return JSON.stringify({presets});},
    command(raw){const d=JSON.parse(raw);window.commands.push(d);if(Array.isArray(d.queue))localStorage.setItem('qa-native-queue',JSON.stringify(d.queue));if(d.action==='play'&&d.track?.id)localStorage.setItem('qa-native-current',d.track.id);if(d.action==='audioLab'){
      if(d.operation==='copy'){slots[d.slot]=structuredClone(window.labState);publish();return;}
      if(d.operation==='select'){window.labState={...(slots[d.slot]||window.labState),enabled:window.labState.enabled};activeSlot=d.slot;}
      else if(d.operation==='basic')window.labState={pro:false,enabled:false,gains:Array(10).fill(0),bassDb:0};
      else if(d.settings)window.labState={...window.labState,...d.settings};
      window.labState.status=window.labState.enabled?'PENDING':'OFF';publish();setTimeout(()=>{window.labState.status=window.labState.enabled?'ACTIVE':'OFF';publish();},12);
    }},libraryStatus:emitLibrary,configureLibrary:emitLibrary,syncLibrary:emitLibrary,cancelLibrarySync(){},resolveFolders(){},scanMusic(){},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){},readLyrics(){},saveLyrics(){},chooseLyrics(){},removeTrack(){},
    explorerRoots:id=>setTimeout(()=>window.__ondaExplorerEvent?.({requestId:id,type:'done',volumes:[],trees:[]}),0),explorerCancel(){},explorerValidate:id=>setTimeout(()=>window.__ondaExplorerEvent?.({requestId:id,type:'done',items:[]}),0)};
  window.OndaAndroid.listeningStats=()=>JSON.stringify({period:'month',totalMs:3600000,plays:20,tracks:[],artists:[],albums:[],history:[],series:[]});
}

(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true});await context.addInitScript(init);const page=await context.newPage(),errors=[],results=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}`);await page.waitForFunction(()=>!!window.__ondaNativeState);
 await page.evaluate(()=>new Promise((resolve,reject)=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,tx=db.transaction('tracks','readwrite');for(let i=0;i<48;i++)tx.objectStore('tracks').put({id:'qa-'+i,title:i===0?'With No Shoes':i===1?"Tellin’ Stories":i===2?'Numb':'Faixa '+String(i).padStart(2,'0'),artist:i<2?'The Charlatans UK':i===2?'Linkin Park':'Artista '+i%5,album:'Álbum '+i%3,format:['FLAC','MP3','AAC','OGG'][i%4],kind:'audio',duration:180+i,fileName:'faixa'+i+'.'+['flac','mp3','aac','ogg'][i%4],nativeSource:{provider:'mediastore',uri:'content://media/external/audio/media/'+i,relativePath:'Music/'+(i<24?'Forró':'Rock')+'/',volume:'external_primary'},addedAt:1000-i,availability:'available'});tx.oncomplete=()=>{db.close();resolve();};tx.onerror=()=>reject(tx.error);};}));
 await page.evaluate(()=>{localStorage.removeItem('qa-native-queue');localStorage.removeItem('qa-native-current');const settings=JSON.parse(localStorage.getItem('onda:settings'));settings.queueProvenance={version:1,queue:['qa-0','qa-1','qa-2','qa-3'],manual:['qa-1']};localStorage.setItem('onda:settings',JSON.stringify(settings));});
 await page.reload();await page.waitForFunction(()=>!!window.__ondaNativeState);await page.waitForTimeout(350);await page.evaluate(()=>{document.querySelectorAll('dialog[open]').forEach(d=>d.close());window.__ondaNativeState({id:'qa-0',playing:true,position:13.2,duration:180,volume:.75});window.audioNode=document.getElementById('audio');window.searchNode=document.getElementById('search');window.sourceNode=document.getElementById('folder-source');});
 const geometry=selector=>page.locator(selector).first().evaluate(e=>{const r=e.getBoundingClientRect();return {x:r.x,y:r.y,w:r.width,h:r.height};});
 const queueTouch=await context.newCDPSession(page);
 async function revealRemoval(id,{cancel=false}={}){
   const main=page.locator(`#expanded-queue-list [data-queue-item="${id}"] .queue-edit-main`);await main.scrollIntoViewIfNeeded();
   const r=await main.boundingBox(),x=r.x+Math.min(r.width-10,170),y=r.y+r.height/2;
   await queueTouch.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x,y,id:1}]});
   for(let i=1;i<=8;i++){await queueTouch.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x:x-90*i/8,y,id:1}]});await page.waitForTimeout(16);}
   await queueTouch.send('Input.dispatchTouchEvent',{type:cancel?'touchCancel':'touchEnd',touchPoints:[]});await page.waitForTimeout(400);
 }
 async function removeQueue(id){await revealRemoval(id);assert.equal(await page.locator(`[data-queue-item="${id}"]`).evaluate(e=>e.classList.contains('is-swipe-open')),true);await page.screenshot({path:path.join(out,'queue-swipe-remove.png')});await page.locator(`[data-queue-action="remove"][data-id="${id}"]`).click();}

 const visible=selector=>page.locator(selector).first().isVisible();
 const expand=async()=>{if(!await page.evaluate(()=>document.getElementById('expanded-player').classList.contains('is-expanded'))){await page.locator('#now-playing').click();await page.waitForFunction(()=>document.getElementById('expanded-player').classList.contains('is-expanded'));await page.waitForTimeout(450);}};
 await expand();
 for(const size of [{width:390,height:844},{width:844,height:390},{width:320,height:740},{width:740,height:320}])for(const theme of ['dark','classic','light']){
  await page.evaluate(t=>{const s=document.getElementById('settings-theme');s.value=t;s.dispatchEvent(new Event('change'));},theme);await page.setViewportSize(size);await page.waitForTimeout(200);
  const landscape=size.width>size.height,before=await page.evaluate(()=>JSON.stringify(window.commands));
  assert.equal(await visible('.expanded-brand'),false,'logo leaves the player header');
  const close=await geometry('#back-to-library'),eq=await geometry('.player-eq'),origin=await geometry('.player-origin');
  assert.equal(close.w,44);assert.equal(close.h,44);assert.ok(close.x<origin.x&&origin.x<eq.x,'close · origin · EQ order');
  assert.equal(await page.locator('.player-origin>span').textContent(),'TOCANDO DE');assert.ok((await page.locator('[data-player-origin]').textContent()).length>0);
  assert.equal(await visible('.player-header-more'),landscape,'three dots only in landscape');
  assert.equal(await page.evaluate(()=>getComputedStyle(document.getElementById('expanded-art')).borderTopLeftRadius),'24px');
  const art=await geometry('#expanded-art');assert.ok(art.w<=(landscape?316:300)+.5,'cover cap '+art.w);
  const like=await geometry('#expanded-like');assert.equal(like.w,44);
  const artist=await geometry('#expanded-artist'),badge=await geometry('.quality-summary');assert.ok(Math.abs((artist.y+artist.h/2)-(badge.y+badge.h/2))<4,'artist and quality badge share a line');
  const play=await geometry('#expanded-play');assert.equal(play.w,landscape?58:66);
  assert.equal(await visible('.expanded-bottom-tools'),false,'secondary actions live in Mais');
  assert.equal(await visible('.now-title-row [data-player-more]'),!landscape);
  assert.equal(await page.evaluate(()=>window.nativePlayerOpens),0,'APK audio stays in V2 WebView');
  const fixed=await page.evaluate(()=>{const p=document.getElementById('expanded-main-page'),a=document.getElementById('expanded-artist'),t=document.getElementById('expanded-title'),q=document.getElementById('player-queixo');p.scrollTop=100;return {scroll:p.scrollTop,scrollHeight:p.scrollHeight,height:p.clientHeight,artistX:a.getBoundingClientRect().x,titleX:t.getBoundingClientRect().x,nextBottom:q.getBoundingClientRect().bottom};});
  assert.equal(fixed.scroll,0,'music page cannot scroll');assert.ok(fixed.scrollHeight<=fixed.height+1,'all controls fit');assert.ok(Math.abs(fixed.artistX-fixed.titleX)<2,'artist aligned under title');assert.ok(fixed.nextBottom<=size.height+1,'next card fits viewport');
  assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true);
  assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),before,'layout cannot issue playback commands');
  await page.screenshot({path:path.join(out,'player-'+theme+'-'+size.width+'.png')});results.push({size,theme});
 }
 // Header three dots opens the same tools sheet as Mais.
 await page.setViewportSize({width:844,height:390});await page.waitForTimeout(200);await page.locator('.player-header-more').click();await page.waitForTimeout(200);
 assert.equal(await page.evaluate(()=>document.getElementById('player-tools').open),true,'Mais opens from the header in landscape');await page.evaluate(()=>document.getElementById('player-tools').close());
 // Queixo still opens the queue page from inside the action row.
 await page.locator('#player-queixo').click();await page.waitForTimeout(450);assert.equal(await page.evaluate(()=>document.getElementById('expanded-player').dataset.page),'queue');
 assert.equal(await visible('#expanded-player>.expanded-header'),false,'player header leaves the queue page');assert.equal(await visible('#expanded-grabber'),false,'grabber leaves the queue page');
 // V2 uses the real queue; the fixture explicitly marks qa-1 as manually added.
 assert.equal(await page.locator('#expanded-queue-title').textContent(),'Fila');
 assert.equal(await page.locator('[data-queue-now-title]').textContent(),'With No Shoes');
 assert.match(await page.locator('[data-queue-context]').textContent(),/da pasta Forró/);
 assert.equal(await page.locator('[data-queue-upcoming-title]').textContent(),'Adicionadas por você');assert.equal(await page.locator('[data-queue-upcoming-title]').getAttribute('data-count'),'1');assert.match(await page.locator('.queue-group-heading').textContent(),/A seguir de Forró/);
 assert.deepEqual(await page.locator('#expanded-queue-list [data-queue-item]').evaluateAll(rows=>rows.map(r=>r.dataset.queueItem)),['qa-1','qa-2','qa-3']);
 for(const size of [{width:390,height:844},{width:844,height:390},{width:320,height:740},{width:740,height:320}])for(const theme of ['dark','classic','light']){
   await page.setViewportSize(size);await page.evaluate(t=>{const el=document.getElementById('settings-theme');el.value=t;el.dispatchEvent(new Event('change'));},theme);await page.waitForTimeout(120);
   const bounds=await page.evaluate(()=>{const list=document.getElementById('next-music-scroll'),clear=document.querySelector('[data-queue-clear]');return {scrollWidth:document.documentElement.scrollWidth,width:innerWidth,scrollHeight:document.getElementById('expanded-queue-page').scrollHeight,pageHeight:document.getElementById('expanded-queue-page').clientHeight,clear:clear.getBoundingClientRect().toJSON(),height:innerHeight,listOverflow:getComputedStyle(list).overflowY};});
   assert.ok(bounds.scrollWidth<=bounds.width+1);assert.ok(bounds.scrollHeight<=bounds.pageHeight+1);assert.ok(bounds.clear.right<=bounds.width&&bounds.clear.bottom<=bounds.height);assert.equal(bounds.listOverflow,'auto');
   const footer=await geometry('.queue-fixed-transport'),back=await geometry('#queue-return-player'),heading=await geometry('#expanded-queue-title');
   assert.ok(footer.y+footer.h<=size.height+1);assert.ok(back.x>heading.x,'close button is on the right');
   assert.equal(await page.locator('#expanded-queue-page [data-play-toggle]').count(),1);
   assert.equal(await page.locator('#expanded-queue-page [data-shuffle-toggle]').count(),1);
   assert.equal(await page.locator('#expanded-queue-page').getByRole('button',{name:'Salvar',exact:true}).count(),0);
   const main=await geometry('#expanded-queue-list .queue-edit-main'),handle=await geometry('#expanded-queue-list .queue-drag');assert.ok(handle.x>main.x);assert.ok(handle.w>=44&&handle.h>=44);
   await page.screenshot({path:path.join(out,'queue-v2-'+theme+'-'+size.width+'.png')});
 }
 await page.setViewportSize({width:390,height:844});await page.waitForTimeout(150);
 const playbackCount=()=>page.evaluate(()=>window.commands.filter(c=>['play','pause','seek','stop'].includes(c.action)).length);
 const beforeQueueEdits=await playbackCount();
 await revealRemoval('qa-2',{cancel:true});assert.equal(await page.locator('[data-queue-item="qa-2"]').evaluate(e=>e.classList.contains('is-swipe-open')),false,'cancelled swipe keeps the song');
 await removeQueue('qa-2');
 await page.locator('#expanded-queue-list [data-queue-drag][data-id="qa-3"]').focus();await page.keyboard.press('ArrowUp');
 assert.deepEqual(await page.locator('#expanded-queue-list [data-queue-item]').evaluateAll(rows=>rows.map(r=>r.dataset.queueItem)),['qa-3','qa-1']);
 const first=await geometry('#expanded-queue-list [data-queue-drag][data-id="qa-3"]'),last=await geometry('#expanded-queue-list [data-queue-drag][data-id="qa-1"]');
 await queueTouch.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x:first.x+first.w/2,y:first.y+first.h/2,id:1}]});
 for(let i=1;i<=10;i++){await queueTouch.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x:first.x+first.w/2,y:first.y+first.h/2+(last.y+last.h+16-first.y-first.h/2)*i/10,id:1}]});await page.waitForTimeout(16);}
 assert.equal(await page.locator('.queue-is-dragging').count(),1);assert.match(await page.locator('.queue-is-dragging small').textContent(),/arrastando/);await page.screenshot({path:path.join(out,'queue-dragging.png')});
 await queueTouch.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});await page.waitForTimeout(450);
 assert.deepEqual(await page.locator('#expanded-queue-list [data-queue-item]').evaluateAll(rows=>rows.map(r=>r.dataset.queueItem)),['qa-1','qa-3']);
 await removeQueue('qa-1');await removeQueue('qa-3');
 assert.equal(await page.locator('#expanded-queue-list [data-queue-item]').count(),0);
 assert.equal(await page.locator('[data-queue-now-title]').textContent(),'With No Shoes');
 assert.equal(await page.locator('[data-queue-clear]').isDisabled(),true);
 assert.equal(await playbackCount(),beforeQueueEdits,'queue edits must not interrupt the current song');
 assert.deepEqual(await page.evaluate(()=>window.commands.filter(c=>c.action==='queue').at(-1).queue.map(t=>t.id)),['qa-0']);
 await page.screenshot({path:path.join(out,'queue-v2-cleared.png')});
 const beforeFooter=await playbackCount();await page.locator('.queue-footer-buttons [data-play-toggle]').click();await page.locator('.queue-footer-buttons [data-play-toggle]').click();assert.ok(await playbackCount()>=beforeFooter+2,'footer uses the existing play/pause transport');

 // Vinyl stays black in every theme.
 for(const theme of ['dark','classic','light']){await page.evaluate(t=>{const s=document.getElementById('settings-theme');s.value=t;s.dispatchEvent(new Event('change'));},theme);
  const bg=await page.evaluate(()=>{const d=document.createElement('div');d.className='vinyl-disc';document.body.append(d);const v=getComputedStyle(d).backgroundImage;d.remove();return v;});
  const rgbs=[...bg.matchAll(/rgba?\((\d+), (\d+), (\d+)/g)].map(m=>m.slice(1).map(Number));assert.ok(rgbs.length&&rgbs.every(c=>Math.max(...c)<=40),'vinyl is black in '+theme+': '+bg.slice(0,120));}
 await page.evaluate(()=>{const s=document.getElementById('settings-theme');s.value='dark';s.dispatchEvent(new Event('change'));});
 await page.locator('#queue-return-player').click();await page.waitForTimeout(450);
 // Rotation keeps the same media node and moves the next-track card back.
 await page.setViewportSize({width:390,height:844});await page.waitForTimeout(200);assert.equal(await page.evaluate(()=>audioNode===document.getElementById('audio')),true);
 assert.equal(await page.evaluate(()=>document.getElementById('player-queixo').parentElement.id),'expanded-main-page');
 // Lyrics mode keeps working.
 await page.locator('.now-title-row [data-player-more]').click();await page.locator('[data-player-option=lyrics]').click();await page.waitForTimeout(300);assert.equal(await page.evaluate(()=>document.getElementById('expanded-player').dataset.playerMode),'lyrics');await page.screenshot({path:path.join(out,'player-lyrics-390.png')});
 await page.locator('.now-title-row [data-player-more]').click();await page.locator('[data-player-option=lyrics]').click();await page.waitForTimeout(300);
 // EQ opens the Audio Lab.
 await page.locator('.player-eq').click();await page.waitForTimeout(300);assert.equal(await page.evaluate(()=>document.getElementById('onda-labs').open),true);assert.match(await page.locator('#labs-title').textContent(),/Audio Lab/);await page.evaluate(()=>document.getElementById('onda-labs').close());
 // Real touch streams must dismiss the sheet, not scroll its document or touch audio.
 const cdp=await context.newCDPSession(page);
 async function dragTouch(x,y,dy){
   await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x,y,id:1}]});
   for(let i=1;i<=10;i++){await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x,y:y+dy*i/10,id:1}]});await page.waitForTimeout(16);}
   await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});
 }
 const transportBefore=await page.evaluate(()=>JSON.stringify(window.commands));
 const stageRect=await geometry('#media-stage');
 await dragTouch(stageRect.x+stageRect.w/2,stageRect.y+stageRect.h*.7,-80);
 assert.equal(await page.evaluate(()=>document.getElementById('expanded-main-page').scrollTop),0,'upward swipe cannot page-scroll');
 assert.equal(await page.evaluate(()=>document.getElementById('expanded-player').classList.contains('is-expanded')),true);
 await dragTouch(195,55,220);
 await page.waitForFunction(()=>!document.getElementById('expanded-player').classList.contains('is-expanded'));
 assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),transportBefore,'dismiss cannot pause, seek or reload audio');
 await expand();
 assert.equal(await page.evaluate(()=>audioNode===document.getElementById('audio')),true);
 // Playing a folder names it in TOCANDO DE.
 await page.locator('#back-to-library').click();await page.waitForTimeout(450);
 // 1.0.3: Pastas é só o aparelho; a origem de uma lista da biblioteca vem de Biblioteca › Artistas.
 await page.locator('#onda-navigation [data-section="files"]').click();await page.locator('[data-collection="artists"]').click();await page.locator('#group-list [data-open-group]').filter({hasText:'Linkin Park'}).click();await page.locator('#group-play').click();
 await page.waitForFunction(()=>document.querySelector('[data-player-origin]').textContent==='Linkin Park');
 await page.locator('#onda-navigation [data-section="home"]').click();await page.waitForTimeout(100);
 assert.equal(await page.evaluate(()=>localStorage.getItem('onda:playback-origin')),'Linkin Park');
 // Explicit manual addition, reload, shuffle, removal and new queue provenance.
 async function trackMenuFromArtist(artist,id){
   await page.locator('#onda-navigation [data-section="files"]').click();
   if(await page.locator('#library-back').isVisible())await page.locator('#library-back').click();
   await page.locator('[data-collection="artists"]').click();
   await page.locator('#group-list [data-open-group]').filter({hasText:artist}).click();
   await page.locator(`#track-list [data-track-action="menu"][data-id="${id}"]`).click();
 }
 await trackMenuFromArtist('The Charlatans UK','qa-1');
 const beforeAdd=await page.evaluate(()=>window.commands.filter(c=>['play','pause','seek','stop'].includes(c.action)).length);
 await page.locator('#track-queue-add').click();
 assert.deepEqual(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')).queueProvenance.manual),['qa-1']);
 await expand();await page.locator('#player-queixo').click();
 assert.equal(await page.locator('[data-queue-upcoming-title]').textContent(),'Adicionadas por você');
 assert.equal(await page.locator('[data-queue-item="qa-1"]').getAttribute('data-manual'),'true');
 assert.equal(await page.evaluate(()=>window.commands.filter(c=>['play','pause','seek','stop'].includes(c.action)).length),beforeAdd,'marking provenance does not interrupt playback');
 await page.reload();await page.waitForFunction(()=>!!window.__ondaNativeState);await page.waitForTimeout(400);await expand();await page.locator('#player-queixo').click();
 assert.equal(await page.locator('[data-queue-upcoming-title]').textContent(),'Adicionadas por você','explicit provenance survives restart with matching native bookmark');
 await page.screenshot({path:path.join(out,'queue-manual-restored.png')});
 await page.locator('#queue-return-player').click();await page.locator('#shuffle').click();await page.locator('#player-queixo').click();
 assert.equal(await page.locator('[data-queue-item="qa-1"]').getAttribute('data-manual'),'true','shuffle keeps origin');
 await removeQueue('qa-1');
 assert.deepEqual(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')).queueProvenance.manual),[]);
 await page.locator('#queue-return-player').click();await page.locator('#back-to-library').click();
 await trackMenuFromArtist('The Charlatans UK','qa-1');await page.locator('#track-queue-next').click();await expand();await page.locator('#player-queixo').click();
 assert.equal(await page.locator('[data-queue-upcoming-title]').textContent(),'Adicionadas por você');await page.locator('[data-queue-clear]').click();
 assert.deepEqual(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')).queueProvenance.manual),[]);
 await page.locator('#queue-return-player').click();await page.locator('#back-to-library').click();
 await trackMenuFromArtist('The Charlatans UK','qa-1');await page.locator('#track-queue-add').click();await page.locator('#group-play').click();
 assert.deepEqual(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')).queueProvenance.manual),[],'starting a fresh artist queue resets manual origins');
 assert.deepEqual(errors,[]);console.log('Player:',results.length,'theme/viewport combinations; header, cover, actions, next track, lyrics, rotation and origin passed');
 }catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
