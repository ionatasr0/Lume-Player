// Etapa 7: videos do aparelho e player de video no shell b2. Ponte nativa simulada; nao e evidencia de aparelho.
const fs=require('node:fs'),http=require('node:http'),path=require('node:path'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-videos-qa';fs.mkdirSync(out,{recursive:true});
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
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true});await context.addInitScript(init);await context.addInitScript(()=>{const add=()=>{if(!window.OndaAndroid){setTimeout(add,0);return;}window.native={calls:[],permission:true};
  const items=[['11','Praia','Câmera',95,1920,1080,3],['12','Aniversário','Câmera',240,1280,720,5],['13','Show','Câmera',40,3840,2160,1],['14','Tutorial','Download',600,1920,1080,4],['15','Clipe','Download',180,640,360,2]];
  const log=(name,...args)=>window.native.calls.push([name,...args]);
  Object.assign(window.OndaAndroid,{deviceVideos:()=>JSON.stringify({permission:window.native.permission,items:window.native.permission?items.map(([mediaId,title,folder,duration,width,height,day])=>({mediaId,title,fileName:title+'.mp4',folder,duration,width,height,fileSize:duration*400000,mime:'video/mp4',addedAt:day*86400000})):[]}),
    openDeviceVideo:id=>{log('openDeviceVideo',id);return 'ext-'+id;},requestVideoPermission:()=>log('requestVideoPermission'),videoPip:(a,w,h)=>log('videoPip',a,w,h),enterPip:()=>log('enterPip'),
    screenBrightness:()=>0.5,setScreenBrightness:v=>log('setScreenBrightness',v),mediaVolume:()=>0.5,setMediaVolume:v=>log('setMediaVolume',v),chooseSubtitle:id=>log('chooseSubtitle',id),videoOrientation:m=>log('videoOrientation',m)});
  const mode=window.OndaAndroid.videoMode;window.OndaAndroid.videoMode=on=>{log('videoMode',on);mode?.(on);};};add();});await context.route('**/native-media/**',route=>route.fulfill({status:200,contentType:'video/webm',body:fs.readFileSync(path.resolve(__dirname,'../fixtures/onda-test-video.webm'))}));const page=await context.newPage(),errors=[],results=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}`);await page.waitForFunction(()=>!!window.__ondaNativeState);
 await page.evaluate(()=>new Promise((resolve,reject)=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,tx=db.transaction('tracks','readwrite');for(let i=0;i<48;i++)tx.objectStore('tracks').put({id:'qa-'+i,title:i===0?'With No Shoes':i===1?"Tellin’ Stories":i===2?'Numb':'Faixa '+String(i).padStart(2,'0'),artist:i<2?'The Charlatans UK':i===2?'Linkin Park':'Artista '+i%5,album:'Álbum '+i%3,format:['FLAC','MP3','AAC','OGG'][i%4],kind:'audio',duration:180+i,fileName:'faixa'+i+'.'+['flac','mp3','aac','ogg'][i%4],nativeSource:{provider:'mediastore',uri:'content://media/external/audio/media/'+i,relativePath:'Music/'+(i<24?'Forró':'Rock')+'/',volume:'external_primary'},addedAt:1000-i,availability:'available'});tx.oncomplete=()=>{db.close();resolve();};tx.onerror=()=>reject(tx.error);};}));
 await page.reload();await page.waitForFunction(()=>!!window.__ondaNativeState);await page.waitForTimeout(350);await page.evaluate(()=>{document.querySelectorAll('dialog[open]').forEach(d=>d.close());window.__ondaNativeState({id:'qa-0',playing:true,position:13.2,duration:180,volume:.75});window.audioNode=document.getElementById('audio');window.searchNode=document.getElementById('search');window.sourceNode=document.getElementById('folder-source');});
 const geometry=selector=>page.locator(selector).first().evaluate(e=>{const r=e.getBoundingClientRect();return {x:r.x,y:r.y,w:r.width,h:r.height};});
 const calls=name=>page.evaluate(n=>window.native.calls.filter(c=>c[0]===n),name);
 const openVideos=async()=>{await page.locator('#onda-navigation [data-section="files"]').click();await page.waitForTimeout(150);await page.locator('[data-collection="videos"]').click();await page.waitForTimeout(200);};
 await page.setViewportSize({width:390,height:844});await page.locator('#onda-navigation [data-section="files"]').click();await page.waitForTimeout(150);
 assert.equal(await page.locator('#collection-videos').textContent(),'5','Vídeos counts device videos');
 await openVideos();
 for(const theme of ['dark','classic','light'])for(const size of [{width:390,height:844},{width:844,height:390}]){
  await page.evaluate(t=>{const s=document.getElementById('settings-theme');s.value=t;s.dispatchEvent(new Event('change'));},theme);await page.setViewportSize(size);await page.waitForTimeout(150);
  const cards=page.locator('.device-videos-grid .device-video');assert.equal(await cards.count(),5);
  const a=await geometry('.device-videos-grid .device-video'),b=await geometry('.device-videos-grid .device-video:nth-child(2)');assert.ok(b.y>a.y,'V2 videos use rows');assert.equal(a.x,b.x);
  assert.equal(await page.locator('.device-videos-grid').evaluate(g=>getComputedStyle(g).display),'flex');assert.equal((await geometry('.device-videos-grid .video-thumb')).w,128);
  assert.equal(await page.locator('.device-videos-grid .video-duration').first().textContent(),'4:00');
  assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true);
  await page.screenshot({path:path.join(out,'gallery-'+theme+'-'+size.width+'.png')});
 }
 await page.setViewportSize({width:390,height:844});await page.waitForTimeout(150);
 await page.locator('[data-device-video-folder]').selectOption('Download');assert.equal(await page.locator('.device-video').count(),2);
 await page.locator('[data-device-video-sort]').selectOption('duration');assert.equal(await page.locator('.device-video strong').first().textContent(),'Tutorial');
 await page.locator('[data-device-video-folder]').selectOption('');await page.locator('[data-device-video-sort]').selectOption('recent');assert.equal(await page.locator('.device-video strong').first().textContent(),'Aniversário');
 // Permission state.
 await page.evaluate(()=>{window.native.permission=false;});await page.locator('#library-back').click();await page.waitForTimeout(100);await page.locator('[data-collection="videos"]').click();await page.waitForTimeout(150);
 assert.equal(await page.locator('.device-video').count(),0);assert.equal(await page.locator('[data-video-permission]').isVisible(),true);
 await page.locator('[data-video-permission]').click();assert.equal((await calls('requestVideoPermission')).length,1);
 await page.evaluate(()=>{window.native.permission=true;window.__ondaVideoPermission(true);});await page.waitForTimeout(150);assert.equal(await page.locator('.device-video').count(),5);assert.equal(await page.locator('[data-video-permission]').isVisible(),false);
 // Open a video: music pauses, portrait layout with details and related.
 const before=await page.evaluate(()=>window.commands.length);
 await page.locator('.device-video[data-device-video="11"]').click();await page.waitForFunction(()=>document.getElementById('video-player').open);await page.waitForTimeout(600);
 assert.deepEqual((await calls('openDeviceVideo')).at(-1),['openDeviceVideo','11']);assert.ok((await calls('videoMode')).some(c=>c[1]===true));assert.ok((await calls('videoPip')).some(c=>c[1]===true));
 assert.ok(await page.evaluate(b=>window.commands.slice(b).some(c=>c.action==='pause'),before),'opening a video pauses the music');
 const stage=await geometry('.vp-stage');assert.equal(Math.round(stage.w),390);assert.ok(Math.abs(stage.h-390*9/16)<2);
 assert.equal(await page.locator('.vp-detail-title').textContent(),'Praia');assert.match(await page.locator('.vp-detail-meta').textContent(),/Câmera · 1080p · MP4/);
 assert.equal(await page.locator('.vp-related-item').count(),2);assert.equal(await page.locator('.vp-related-title').textContent(),'Mais da pasta Câmera');
 assert.equal(await page.evaluate(()=>!document.querySelector('.vp-video').paused),true,'video plays');
 await page.screenshot({path:path.join(out,'player-portrait.png')});
 // Speed and fit.
 await page.locator('.vp-stage').click({position:{x:195,y:40}});await page.waitForTimeout(80);
 await page.evaluate(()=>{document.querySelector('#video-player').classList.add('show-controls');});
 await page.locator('[data-vp=speed]').click();assert.equal(await page.locator('[data-vp=speed]').textContent(),'1,25×');assert.equal(await page.evaluate(()=>document.querySelector('.vp-video').playbackRate),1.25);
 // Landscape: fullscreen, no details, tools visible.
 await page.setViewportSize({width:844,height:390});await page.waitForTimeout(200);await page.evaluate(()=>document.querySelector('#video-player').classList.add('show-controls'));
 const full=await geometry('.vp-stage');assert.equal(Math.round(full.w),844);assert.equal(Math.round(full.h),390);assert.equal(await page.locator('.vp-details').isVisible(),false);assert.equal(await page.locator('.vp-tools').isVisible(),true);
 await page.locator('.vp-tools [data-vp=fit]').click();assert.equal(await page.locator('.vp-tools [data-vp=fit]').textContent(),'Preencher');assert.equal(await page.evaluate(()=>getComputedStyle(document.querySelector('.vp-video')).objectFit),'cover');
 await page.screenshot({path:path.join(out,'player-landscape.png')});
 // Gestures.
 const drag=async(x0,y0,x1,y1)=>{await page.evaluate(([x0,y0,x1,y1])=>{const s=document.querySelector('.vp-stage');const ev=(t,x,y)=>s.dispatchEvent(new PointerEvent(t,{pointerId:7,clientX:x,clientY:y,bubbles:true,pointerType:'touch',isPrimary:true}));ev('pointerdown',x0,y0);for(let i=1;i<=6;i++)ev('pointermove',x0+(x1-x0)*i/6,y0+(y1-y0)*i/6);ev('pointerup',x1,y1);},[x0,y0,x1,y1]);await page.waitForTimeout(80);};
 await drag(150,300,150,150);assert.ok((await calls('setScreenBrightness')).at(-1)[1]>0.5,'left drag up raises brightness');
 await drag(700,150,700,300);assert.ok((await calls('setMediaVolume')).at(-1)[1]<0.5,'right drag down lowers volume');
 await page.evaluate(()=>document.querySelector('.vp-video').pause());await drag(300,200,400,200);assert.match(await page.locator('.vp-gesture-label').textContent(),/^\+0:1\d · 0:1\d$/,'horizontal drag shows the seek target');
 // Lock.
 await page.evaluate(()=>document.querySelector('#video-player').classList.add('show-controls'));await page.locator('[data-vp=lock]').click();
 assert.equal(await page.locator('.vp-controls').isVisible(),false);assert.equal(await page.locator('.vp-unlock').isVisible(),true);
 await page.mouse.click(420,200);await page.waitForTimeout(350);assert.equal(await page.locator('.vp-controls').isVisible(),false,'taps ignored while locked');
 await page.locator('.vp-unlock').click();assert.equal(await page.locator('.vp-unlock').isVisible(),false);
 // Subtitles.
 await page.evaluate(()=>document.querySelector('#video-player').classList.add('show-controls'));await page.locator('.vp-cc').click();const req=(await calls('chooseSubtitle')).at(-1)[1];assert.match(req,/^sub-/);
 await page.evaluate(id=>{const v=document.querySelector('.vp-video');v.pause();window.__ondaSubtitle({requestId:id,name:'praia.srt',text:'1\n00:00:00,000 --> 00:59:00,000\nOlá, <i>mar</i>!\n'});v.currentTime=1;},req);await page.waitForTimeout(250);
 assert.equal(await page.locator('.vp-cue').textContent(),'Olá, mar!');assert.equal(await page.locator('.vp-cue').isVisible(),true);
 // PiP.
 await page.locator('.vp-tools [data-vp=pip]').click();assert.equal((await calls('enterPip')).length,1);await page.evaluate(()=>window.__ondaPip(true));assert.equal(await page.locator('.vp-controls').isVisible(),false);await page.evaluate(()=>window.__ondaPip(false));
 // Ouvir só o áudio: goes to the music player and closes the video.
 await page.setViewportSize({width:390,height:844});await page.waitForTimeout(150);await page.locator('.vp-pills [data-vp=audio]').click();await page.waitForTimeout(200);
 assert.equal(await page.evaluate(()=>document.getElementById('video-player').open),false);
 const play=await page.evaluate(()=>window.commands.filter(c=>c.action==='play').at(-1));assert.equal(play.track.id,'ext-11');assert.equal(play.track.title,'Praia');
 assert.ok((await calls('videoPip')).some(c=>c[1]===false),'PiP auto turned off on close');assert.ok((await calls('videoMode')).some(c=>c[1]===false));
 assert.equal(await page.evaluate(()=>window.__ondaNativeState&&true),true);
 assert.deepEqual(errors,[]);console.log('Videos: gallery in 6 theme/orientation cases, filters, permission, player portrait/landscape, gestures, lock, subtitles, PiP and audio-only passed');
 }catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
