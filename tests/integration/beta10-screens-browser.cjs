// Full b2 shell + actual Lab UI/worker. Native bridge and PCM are explicit doubles, not device evidence.
const fs=require('node:fs'),http=require('node:http'),path=require('node:path'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-screens-qa';fs.mkdirSync(out,{recursive:true});
const server=http.createServer((req,res)=>{const url=decodeURIComponent(req.url.split('?')[0]),file=path.resolve(base,'.'+(url==='/'?'/index.html':url));if(!file.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(file,(err,data)=>{if(err){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':{'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'}[path.extname(file)]||'application/octet-stream','Content-Security-Policy':"default-src 'self' blob: data:; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:; media-src 'self' blob:; connect-src 'self' blob:; frame-src 'none'; object-src 'none'"});res.end(data);});});
function init(){
  localStorage.setItem('onda:profile',JSON.stringify({welcomed:true,name:'Jooj'}));localStorage.setItem('onda-launch-seen','1');if(!localStorage.getItem('onda:settings'))localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',themeVersion:2,glass:false,animations:false,launchAnimation:false,iconCascade:false}));
  let frame=0,sequence=0,presets=[],activeSlot='A';const slots={};window.commands=[];window.spectrumPulls=0;window.spectrumStops=0;
  window.labState={version:3,pro:true,mode:'graphic',enabled:false,bandCount:16,gains:Array(16).fill(0),filters:[],effects:{reverb:0,crossfeed:0},bassDb:0,preampDb:0,experimental64:false,status:'OFF',activeSlot,sampleRate:48000,bands:16};
  const publish=()=>window.__ondaAudioLabState?.({...window.labState,activeSlot});
  const emitLibrary=id=>setTimeout(()=>window.__ondaLibraryEvent?.({requestId:id,type:'done',status:{folders:[],automatic:false,recursive:true,count:0,busy:false}}),0);
  window.OndaAndroid={version:()=>'0.200.22.10b2',hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,setAppearance(){},systemTheme:()=>'dark',storageReport:()=>'{}',snapshot:()=>'{}',listeningHistory:()=>'{}',consumeNativeModes:()=>'{}',pendingSleep:()=>'null',playbackSpeed:()=>1,audioExtras:()=>JSON.stringify({boost:1,fade:false,fadeMs:3000}),equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off'}),
    audioLabSettings:()=>JSON.stringify(window.labState),audioLabSpectrum(on){if(!on){window.spectrumStops++;return 'null';}window.spectrumPulls++;return JSON.stringify({rate:48000,frame:frame+=4800,samples:Array.from({length:2048},(_,i)=>Math.round(16384*Math.sin(2*Math.PI*32*Math.floor(i/2)/1024))*(i%2?-1:1))});},
    audioLabPresets(op,raw){const value=JSON.parse(raw);if(op==='save')presets.push({id:String(++sequence),name:value.name,settings:{...value.settings,enabled:false}});if(op==='delete')presets=presets.filter(p=>p.id!==value.id);return JSON.stringify({presets});},
    command(raw){const d=JSON.parse(raw);window.commands.push(d);if(d.action==='audioLab'){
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
 await page.reload();await page.waitForFunction(()=>!!window.__ondaNativeState);await page.waitForTimeout(350);await page.evaluate(()=>{document.querySelectorAll('dialog[open]').forEach(d=>d.close());window.__ondaNativeState({id:'qa-0',playing:true,position:13.2,duration:180,volume:.75});window.audioNode=document.getElementById('audio');window.searchNode=document.getElementById('search');window.sourceNode=document.getElementById('folder-source');});
 const geometry=selector=>page.locator(selector).first().evaluate(e=>{const r=e.getBoundingClientRect();return {x:r.x,y:r.y,w:r.width,h:r.height};});
 const click=async section=>{if(section==='folders'||section==='search'){await page.locator('#section-home').click();await page.locator(section==='folders'?'#home-folders-all':'#home-search').click();}else await page.locator('#onda-navigation [data-section="'+section+'"]').click();};
 for(const size of [{width:390,height:844},{width:844,height:390},{width:320,height:740},{width:740,height:320}])for(const theme of ['dark','classic','light']){
  await page.setViewportSize(size);await page.evaluate(t=>{const s=document.getElementById('settings-theme');s.value=t;s.dispatchEvent(new Event('change'));},theme);await page.waitForTimeout(100);const landscape=size.width>size.height,before=await page.evaluate(()=>JSON.stringify(window.commands));
  for(const section of ['home','files','folders','search']){
   await click(section);await page.waitForTimeout(80);await page.evaluate(()=>window.scrollTo({top:0,behavior:'instant'}));
   const brand=await geometry('.topbar .mobile-brand');assert.equal(brand.y,section==='home'?27:landscape?22:46,'brand '+section+' '+size.width);assert.ok(brand.x>=(landscape?96:20));
   assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true,'no horizontal page overflow '+section+' '+size.width);
   if(section==='home'){
    assert.equal(await page.locator('#home-heading,#home-personal-summary,#home-preferences,#home-sua-onda').count(),0);
    assert.equal(await page.locator('#home-legacy').isHidden(),true);
    assert.equal(await page.locator('#home-folder-total').textContent(),'2');
    assert.deepEqual(await page.locator('#home-folder-items .v2-folder-name').allTextContents(),['Forró','Rock']);
    const a=await geometry('#home-folder-items button'),b=await geometry('#home-folder-items button:nth-child(2)');
    assert.equal(a.h,96);assert.equal(a.y,b.y);assert.equal(Math.round(b.x-a.x-a.w),10);
    assert.equal((await geometry('#home-device')).h,96);assert.equal((await geometry('#home-search')).h,44);
    assert.ok((await geometry('#home-labs')).h<196);assert.equal((await geometry('.v2-labs-flask')).w,76);
    assert.equal(await page.locator('#home-labs').evaluate(e=>getComputedStyle(e.querySelector('button')).backdropFilter),'none');
    assert.deepEqual(await page.locator('#home-labs .labs-card-chips>span').allTextContents(),['Fade de saída · beta','Audio Lab · beta']);
   }
   if(section==='files'){
    assert.equal(await page.locator('.collection-row').count(),7);assert.equal(await page.locator('#library-pins .pin-tile').count(),4);
    const a=await geometry('.collection-row'),b=await geometry('.collection-row:nth-child(2)');assert.equal(a.h,landscape?48:54);assert.equal(landscape?a.y===b.y:a.x===b.x,true);
    if(landscape)assert.equal((await geometry('.library-pins')).w,270);
   }
   if(section==='folders'){
    // 1.0.3: Pastas abre direto no aparelho (sem as abas "Na biblioteca / No aparelho").
    assert.equal(await page.locator('#folder-source').count(),0);assert.equal(await page.locator('#explorer-screen').isVisible(),true);assert.equal(await page.locator('#library-swipe').isVisible(),false);
   }
   if(section==='search'){
    assert.equal(await page.locator('#library-title').textContent(),'Pesquisar');const a=await geometry('#search'),r=await geometry('.search');assert.equal(r.h,48);assert.ok(a.h>=44);
    const first=await geometry('#track-list .track-row'),second=await geometry('#track-list .track-row:nth-child(2)');assert.equal(first.h,landscape?62:66);assert.equal(landscape?first.y===second.y:first.x===second.x,true);
    if(landscape)assert.equal(Math.round(second.x-first.x-first.w),20);
    const badges=await page.locator('#track-list .track-format').allTextContents();for(const f of ['FLAC','MP3','AAC','OGG'])assert.ok(badges.includes(f));assert.equal((await geometry('.track-thumb')).w,46);
   }
   await page.screenshot({path:path.join(out,section+'-'+theme+'-'+size.width+'.png')});
  }
  assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),before,'layout/navigation cannot issue playback commands');assert.equal(await page.evaluate(()=>audioNode===document.getElementById('audio')&&searchNode===document.getElementById('search')),true);results.push({size,theme});
 }

 // Real Labs and Sua Onda entry points remain available after removing the carousel.
 await click('home');await page.locator('#labs-open').click();await page.locator('#onda-labs').waitFor({state:'visible'});
 assert.ok(await page.locator('#labs-grid button').count()>0);await page.locator('#labs-back').click();
 await page.locator('#nav-sua-onda').click();await page.locator('#sua-onda').waitFor({state:'visible'});await page.keyboard.press('Escape');
 assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:profile')).name),'Jooj');
 const beforeControls=await page.evaluate(()=>JSON.stringify(window.commands));
 // Exercise real controls and preserve live search, folder and scroll state across rotation.
 await page.setViewportSize({width:390,height:844});await click('search');await page.locator('#search').fill('Numb');assert.equal(await page.locator('#track-list .track-row').count(),1);
 await page.setViewportSize({width:844,height:390});await page.waitForTimeout(150);assert.equal(await page.locator('#search').inputValue(),'Numb');assert.equal(await page.locator('#track-list .track-row').count(),1);assert.equal(await page.locator('#library-title').textContent(),'Pesquisar');
 await page.locator('#search').fill('');await page.locator('#sort').selectOption('title');await page.evaluate(()=>window.scrollTo({top:400,behavior:'instant'}));await page.waitForTimeout(80);await page.setViewportSize({width:390,height:844});await page.waitForTimeout(160);assert.ok(Math.abs((await page.evaluate(()=>scrollY))-400)<2,'rotation retains actual list scroll');assert.equal(await page.locator('#sort').inputValue(),'title');
 await click('folders');assert.equal(await page.locator('#explorer-screen').isVisible(),true);
 await page.setViewportSize({width:844,height:390});await page.waitForTimeout(150);assert.equal(await page.locator('#explorer-screen').isVisible(),true);assert.equal(await page.locator('#library-swipe').isVisible(),false);
 await page.setViewportSize({width:390,height:844});await page.waitForTimeout(150);assert.equal(await page.locator('#explorer-screen').isVisible(),true);
 await click('files');await page.locator('[data-pin-edit="artist"]').click();await page.locator('[data-pin-choice="The Charlatans UK"]').click();assert.equal(await page.locator('[data-pin-play="artist"]').count(),1);
 await page.locator('[data-collection="all"]').click();assert.equal(await page.locator('#track-list .track-row').count(),51);await page.locator('#library-back').click();assert.equal(await page.locator('#library-collection').isVisible(),true);
 await page.evaluate(()=>{document.documentElement.style.setProperty('--safe-left','36px');document.documentElement.style.setProperty('--safe-right','36px');});await page.setViewportSize({width:844,height:390});await page.waitForTimeout(150);assert.ok((await geometry('.collection-list')).x>=132);assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true);

 assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),beforeControls,'search/sort/pin selection/folder browsing cannot change playback');
 await page.evaluate(()=>{document.documentElement.style.removeProperty('--safe-left');document.documentElement.style.removeProperty('--safe-right');});
 // 1.0.3: tocar uma lista da biblioteca (Artistas) usa só aquela lista; Pastas é o aparelho.
 await click('files');await page.locator('[data-collection="artists"]').click();await page.locator('#group-list [data-open-group]').filter({hasText:'Artista 1'}).click();const rows=await page.locator('#track-list .track-row').count();await page.locator('#group-play').click();await page.waitForFunction(()=>window.commands.some(x=>x.action==='play'&&x.track.id.startsWith('qa-')));const command=await page.evaluate(()=>window.commands.filter(x=>x.action==='play').at(-1));assert.ok(rows>0);assert.equal(command.queue.length,rows,'group play uses only that list');
 await click('files');await page.screenshot({path:path.join(out,'filled-pin-landscape.png')});
 assert.deepEqual(errors,[]);console.log('Main screens:',results.length,'theme/viewport combinations; four screens, geometry, metadata, node identity and transport continuity passed');
 }catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
