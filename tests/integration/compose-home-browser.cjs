// Full b2 shell + actual Lab UI/worker. Native bridge and PCM are explicit doubles, not device evidence.
const fs=require('node:fs'),http=require('node:http'),path=require('node:path'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-navigation-qa';fs.mkdirSync(out,{recursive:true});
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
    listeningStats:period=>JSON.stringify({period,totalMs:0,plays:0,tracks:[],totals:{},series:[]}),
    explorerRoots:id=>setTimeout(()=>window.__ondaExplorerEvent?.({requestId:id,type:'done',volumes:[],trees:[]}),0),explorerCancel(){},explorerValidate:id=>setTimeout(()=>window.__ondaExplorerEvent?.({requestId:id,type:'done',items:[]}),0)};
}

(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox']});
 const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true});await context.addInitScript(init);
 await context.addInitScript(()=>{window.nativeHomes=[];window.OndaAndroid.composeHomeAvailable=()=>true;window.OndaAndroid.composeHomeUpdate=raw=>{const v=JSON.parse(raw);window.nativeHomes.push(v);setTimeout(()=>window.__ondaComposeHomeAck(v.revision,v.active),0);};});
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.OndaLabs?.list().some(x=>x.id==='audio-lab-pro'));
 await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 assert.equal(await page.locator('#settings-compose-home').isChecked(),false);
 assert.equal(await page.locator('#home-screen').evaluate(e=>getComputedStyle(e).visibility),'visible');
 await page.locator('#section-settings').click();await page.locator('#settings-compose-home').check();await page.locator('#section-home').click();
 await page.waitForFunction(()=>document.body.classList.contains('compose-home-active'));
 for(const size of [{width:320,height:740},{width:390,height:844},{width:844,height:390}]){
 await page.setViewportSize(size);
 for(const theme of ['dark','classic','light']){
 await page.evaluate(t=>{const s=document.getElementById('settings-theme');s.value=t;s.dispatchEvent(new Event('change'));},theme);
 await page.waitForTimeout(100);
 const v=await page.evaluate(()=>window.nativeHomes.at(-1));assert.equal(v.active,true);assert.ok(v.rect.height>40);assert.equal(v.colors.length,11);assert.ok(v.folders.length<=4);assert.equal(v.chips.length,2);
 await page.evaluate(()=>window.__ondaComposeHomeAction('labs',''));await page.waitForFunction(()=>!window.nativeHomes.at(-1).active);
 assert.equal(await page.locator('#onda-labs').evaluate(e=>e.open),true);
 await page.locator('#labs-back').click();await page.waitForFunction(()=>window.nativeHomes.at(-1).active);
 }}
 // Geometry must describe layout, not the translated/scaled visual box of a web transition.
 await page.setViewportSize({width:390,height:844});await page.waitForTimeout(100);
 const stableRect=await page.evaluate(()=>window.nativeHomes.at(-1).rect);
 for(const transform of ['translateX(-34px)','translateX(56px)','translateY(12px) scale(.97)']){
   await page.locator('#home-screen').evaluate((e,t)=>{e.style.transform=t;},transform);
   await page.waitForTimeout(80);
   const actual=await page.evaluate(()=>window.nativeHomes.at(-1).rect);
   assert.deepEqual(actual,stableRect,'native viewport must ignore web transition: '+transform);
 }
 await page.locator('#home-screen').evaluate(e=>{e.style.transform='';});
 // Exercise real navigation with animations enabled, repeatedly in both orientations.
 await page.evaluate(()=>{const e=document.getElementById('settings-animations');e.checked=true;e.dispatchEvent(new Event('change'));});
 for(const size of [{width:390,height:844},{width:844,height:390}]){
   await page.setViewportSize(size);await page.waitForTimeout(100);
   const expected=await page.evaluate(()=>window.nativeHomes.at(-1).rect);
   for(let i=0;i<3;i++){
     await page.locator('#section-files').click();await page.locator('#section-home').click();
     await page.waitForTimeout(400);
     assert.deepEqual(await page.evaluate(()=>window.nativeHomes.at(-1).rect),expected,'stable after animated return');
   }
 }
 const transport=await page.evaluate(()=>JSON.stringify(window.commands));
 await page.evaluate(()=>window.__ondaComposeHomeAction('files',''));await page.waitForFunction(()=>!window.nativeHomes.at(-1).active);
 assert.equal(await page.locator('body').getAttribute('data-section'),'files');
 await page.locator('#section-home').click();await page.waitForFunction(()=>window.nativeHomes.at(-1).active);
 await page.evaluate(()=>window.__ondaComposeHomeAck(-1,false));assert.equal(await page.locator('body').evaluate(e=>e.classList.contains('compose-home-active')),true);
 await page.locator('#section-settings').click();await page.locator('#settings-compose-home').uncheck();await page.locator('#section-home').click();
 await page.waitForFunction(()=>!document.body.classList.contains('compose-home-active'));
 assert.equal(await page.locator('#home-screen').evaluate(e=>getComputedStyle(e).visibility),'visible');
 assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),transport);
 assert.deepEqual(errors,[]);console.log(JSON.stringify({cases:9,transformCases:3,animatedReturns:6,defaultOff:true,acknowledgedHandoff:true,staleAckIgnored:true,labsReturn:true,htmlFallback:true,transportChanges:0,errors}));
 }finally{await browser?.close();await new Promise(r=>server.close(r));}})().catch(e=>{console.error(e);process.exitCode=1;});
