// Full b2 shell + actual Lab UI/worker. Native bridge and PCM are explicit doubles, not device evidence.
const fs=require('node:fs'),http=require('node:http'),path=require('node:path'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-miniplayer-qa';fs.mkdirSync(out,{recursive:true});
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
}

(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox']});const context=await browser.newContext({viewport:{width:390,height:844}});await context.addInitScript(init);const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(String(e)));
 await page.goto(`http://127.0.0.1:${server.address().port}`);await page.waitForFunction(()=>!!window.__ondaNativeState);await page.waitForTimeout(500);
 await page.evaluate(()=>{document.querySelectorAll('dialog[open]').forEach(d=>d.close());window.__ondaNativeState({id:'demo-orbita',playing:true,position:13.2,duration:32,volume:.75});window.audioNode=document.getElementById('audio');});
 async function drag(locator,dx,dy=0){const b=await locator.boundingBox();const x=b.x+b.width/2,y=b.y+b.height/2;await page.mouse.move(x,y);await page.mouse.down();await page.mouse.move(x+dx,y+dy,{steps:10});await page.waitForTimeout(140);await page.mouse.up();await page.waitForTimeout(360);}
 for(const theme of ['dark','classic','light'])for(const size of [{width:390,height:844},{width:844,height:390}]){
  await page.setViewportSize(size);await page.evaluate(t=>{const s=document.getElementById('settings-theme');s.value=t;s.dispatchEvent(new Event('change'));},theme);await page.waitForTimeout(150);
  const before=await page.evaluate(()=>JSON.stringify(window.commands));
  const b=await page.locator('#player-bar').boundingBox();assert.equal(b.height,size.width>size.height?66:64);assert.equal(b.width,size.width>size.height?470:366);
  if(size.width<size.height)assert.equal(size.height-b.y-b.height,96);
  const cover=await page.locator('#player-art').boundingBox();assert.equal(cover.width,size.width>size.height?50:46);
  for(const id of ['play','next','toggle-queue']){const control=await page.locator('#'+id).boundingBox();assert.ok(control.width>=44&&control.height>=44,id);}
  const surface=await page.locator('#player-bar').evaluate(e=>({filter:getComputedStyle(e).filter,blur:getComputedStyle(e).backdropFilter,shadow:getComputedStyle(e).boxShadow}));
  assert.deepEqual(surface,{filter:'none',blur:'none',shadow:'none'});
  assert.equal(await page.locator('#player-bar').evaluate(e=>getComputedStyle(e).transitionDuration),'0s','app animation preference is respected');
  assert.equal(await page.locator('#play').getAttribute('aria-label'),'Pausar');
  await drag(page.locator('.now-playing-text'),-50);assert.equal(await page.locator('body').evaluate(e=>e.classList.contains('mini-stored')),false);
  await drag(page.locator('.now-playing-text'),60);assert.equal(await page.locator('body').evaluate(e=>e.classList.contains('mini-stored')),false,'short drag returns');
  await drag(page.locator('.now-playing-text'),b.width*.45);assert.equal(await page.locator('body').evaluate(e=>e.classList.contains('mini-stored')),true);await page.locator('#restore-player').waitFor({state:'visible'});
  assert.equal(await page.locator('#player-bar').evaluate(e=>e.inert),true);
  for(const section of ['files','settings','home'])await page.locator('#onda-navigation [data-section="'+section+'"]').click();
  await page.setViewportSize({width:size.height,height:size.width});await page.waitForTimeout(120);assert.equal(await page.locator('#restore-player').isVisible(),true);
  await page.setViewportSize(size);await page.waitForTimeout(120);const tab=await page.locator('#collapsed-player').boundingBox();assert.equal(tab.width,44);assert.equal(tab.height,64);assert.equal(tab.x+tab.width,size.width);
  await page.screenshot({path:path.join(out,theme+'-'+size.width+'-stored.png')});
  await drag(page.locator('#restore-player'),-60);assert.equal(await page.locator('body').evaluate(e=>e.classList.contains('mini-stored')),false);assert.equal(await page.locator('#player-bar').evaluate(e=>e.inert),false);
  await page.locator('#section-settings').click();await page.locator('#settings-bar').focus();await page.keyboard.press('Space');await page.waitForTimeout(350);await page.locator('#restore-player').focus();await page.keyboard.press('Enter');await page.waitForTimeout(350);await page.locator('#section-home').click();
  assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),before,'gestures/navigation do not issue playback commands');assert.equal(await page.evaluate(()=>audioNode===document.getElementById('audio')),true);
  await page.screenshot({path:path.join(out,theme+'-'+size.width+'.png')});
 }
 // Queue opens the existing web queue even when the Android native-player route is available.
 await page.evaluate(()=>{window.nativePlayerOpens=0;window.OndaAndroid.openNativePlayer=()=>{window.nativePlayerOpens++;return true;};});
 const beforeQueue=await page.evaluate(()=>JSON.stringify(window.commands));await page.locator('#toggle-queue').click();
 assert.equal(await page.locator('#expanded-player').getAttribute('data-page'),'queue');assert.equal(await page.evaluate(()=>window.nativePlayerOpens),0);
 assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),beforeQueue,'opening a queue does not play, pause or seek');
 await page.locator('#queue-return-player').click();await page.locator('#back-to-library').click();
 await page.locator('.now-playing-text').click();assert.equal(await page.evaluate(()=>window.nativePlayerOpens),1,'body keeps the existing native player route');
 await page.evaluate(()=>delete window.OndaAndroid.openNativePlayer);
 await page.emulateMedia({reducedMotion:'reduce'});await page.evaluate(()=>{const toggle=document.getElementById('settings-animations');toggle.checked=true;toggle.dispatchEvent(new Event('change'));});
 assert.equal(await page.locator('#player-bar').evaluate(e=>getComputedStyle(e).transitionDuration),'0s','Android reduced motion is respected even when app animations are enabled');
 await page.locator('.now-playing-text').click();await page.waitForTimeout(400);assert.equal(await page.locator('#expanded-player').evaluate(e=>e.classList.contains('is-expanded')),true);
 assert.deepEqual(errors,[]);console.log('Miniplayer: 6 theme/orientation cases; gestures, keyboard, global state, audio identity and command continuity passed');
 }catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
