// Full b2 shell + actual Lab UI/worker. Native bridge and PCM are explicit doubles, not device evidence.
const fs=require('node:fs'),http=require('node:http'),path=require('node:path'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-navigation-qa';fs.mkdirSync(out,{recursive:true});
const server=http.createServer((req,res)=>{const url=decodeURIComponent(req.url.split('?')[0]),file=path.resolve(base,'.'+(url==='/'?'/index.html':url));if(req.url.startsWith('/native-art/')){res.writeHead(200,{'Content-Type':'image/svg+xml'});res.end('<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64"><rect width="64" height="64" fill="blue"/></svg>');return;}if(!file.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(file,(err,data)=>{if(err){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':{'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'}[path.extname(file)]||'application/octet-stream','Content-Security-Policy':"default-src 'self' blob: data:; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:; media-src 'self' blob:; connect-src 'self' blob:; frame-src 'none'; object-src 'none'"});res.end(data);});});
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
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({args:['--no-sandbox']});
 const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true});await context.addInitScript(init);
 await context.addInitScript(()=>{
  OndaAndroid.nativePlayerChromeAvailable=()=>true;OndaAndroid.nativePlayerChrome=()=>{};window.pastas=[];OndaAndroid.composePastasAvailable=()=>true;OndaAndroid.composePastasUpdate=raw=>{const v=JSON.parse(raw);pastas.push(v);setTimeout(()=>__ondaPastasAck(v.revision,v.active),0);};
  OndaAndroid.composePastasMembership=()=>{};OndaAndroid.composePastasOpen=()=>{};
 });
 const page=await context.newPage(),errors=[],cases=[];page.on('pageerror',e=>errors.push(e.message));await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.OndaLabs?.list().length>0&&window.__ondaOpenExplorer);await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 await page.evaluate(()=>__ondaNativeState({id:'demo-orbita',playing:true,position:10,duration:180,queue:[{id:'demo-orbita'}]}));await page.waitForTimeout(100);
 const baseline=process.argv.includes('--baseline');
 const measure=()=>page.evaluate(()=>{const r=document.querySelector('.app-shell>.topbar').getBoundingClientRect(),main=document.getElementById('main-content'),v=pastas.filter(v=>v.active).at(-1);return {logoHeight:r.height,logoDisplay:getComputedStyle(document.querySelector('.app-shell>.topbar')).display,viewport:v?.rect,inset:v?.contentInset,bottomInset:v?.bottomInset,mainPadding:getComputedStyle(main).paddingTop,mini:(()=>{const r=document.getElementById('player-bar').getBoundingClientRect();return {top:r.top,height:r.height,width:r.width};})(),nav:(()=>{const r=document.getElementById('onda-navigation').getBoundingClientRect();return {top:r.top,height:r.height,width:r.width};})()};});
 for(const size of [{width:360,height:740},{width:390,height:844},{width:412,height:915},{width:844,height:390}]){
  await page.setViewportSize(size);
  for(const theme of ['dark','classic','light']){
   await page.evaluate(t=>{const s=document.getElementById('settings-theme');s.value=t;s.dispatchEvent(new Event('change'));},theme);
   await page.locator('#section-home').click();await page.waitForTimeout(80);const homeBefore=await measure();assert.ok(homeBefore.logoHeight>0);
   await page.evaluate(()=>__ondaOpenExplorer());await page.waitForFunction(()=>document.body.classList.contains('compose-pastas-active'));await page.waitForTimeout(80);
   const folders=await measure();cases.push({size,theme,...folders});
   if(!baseline){assert.equal(await page.locator('a.brand:visible,a.mobile-brand:visible').count(),0);assert.equal(folders.logoHeight,0);assert.equal(folders.logoDisplay,'none');assert.equal(folders.viewport.y,0);assert.equal(folders.mainPadding,'0px');assert.ok(folders.bottomInset>=24);assert.deepEqual(folders.mini,homeBefore.mini);assert.deepEqual(folders.nav,homeBefore.nav);}
   await page.evaluate(()=>__ondaNavigateBack());await page.waitForFunction(()=>document.body.dataset.section==='home');const homeAfter=await measure();assert.equal(homeAfter.logoHeight,homeBefore.logoHeight,'Home logo and reserved space must remain unchanged');
  }
 }
 await page.setViewportSize({width:390,height:844});await page.evaluate(()=>__ondaOpenExplorer());await page.waitForTimeout(100);
 // A nonzero CSS safe-top must not reserve a second status-bar band in this route.
 await page.evaluate(()=>document.documentElement.style.setProperty('--safe-top','24px'));await page.evaluate(()=>window.dispatchEvent(new Event('resize')));await page.waitForTimeout(100);const safe=await measure();if(!baseline){assert.equal(safe.viewport.y,0);assert.equal(safe.logoHeight,0);}
 const report={baseline,cases,safe,errors};const output=path.resolve(process.env.ONDA_QA_OUTPUT?path.join(process.env.ONDA_QA_OUTPUT,'pastas-compact'):'app/build/reports/pastas-compact');fs.mkdirSync(output,{recursive:true});fs.writeFileSync(path.join(output,baseline?'before-shell.json':'after-shell.json'),JSON.stringify(report,null,2));await page.screenshot({path:path.join(output,baseline?'before-shell.png':'after-shell.png')});
 assert.deepEqual(errors,[]);console.log(JSON.stringify({baseline,cases:cases.length,first:cases[0],safe,errors}));
 }finally{await browser?.close();await new Promise(r=>server.close(r));}})().catch(e=>{console.error(e);process.exitCode=1;});
