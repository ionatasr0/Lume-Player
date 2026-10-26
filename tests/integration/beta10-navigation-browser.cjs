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
// Checks the real HTML/CSS/JS. Android playback and insets are explicit doubles.
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox']});
 const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true});await context.addInitScript(init);
 const page=await context.newPage(),errors=[],results=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.OndaLabs?.list().some(x=>x.id==='audio-lab-pro'));
 await page.evaluate(()=>{document.querySelectorAll('dialog[open]').forEach(d=>d.close());window.__ondaNativeState({id:'demo-orbita',playing:true,position:13.2,duration:32,volume:.75});window.navNode=document.getElementById('onda-navigation');window.audioNode=document.getElementById('audio');});
 assert.equal(await page.locator('#onda-navigation button').count(),4);assert.equal(await page.locator('#onda-navigation').count(),1);
 assert.equal(await page.locator('#section-folders,#section-search').count(),0);
 assert.deepEqual(await page.locator('#onda-navigation button').evaluateAll(es=>es.map(e=>e.getAttribute('aria-label'))),['Sua Onda','Início','Biblioteca','Ajustes']);
 for(const size of [{width:390,height:844},{width:844,height:390},{width:320,height:740},{width:740,height:320}]){
  await page.setViewportSize(size);await page.waitForTimeout(120);
  for(const theme of ['dark','classic','light']){
   await page.evaluate(t=>{const s=document.getElementById('settings-theme');s.value=t;s.dispatchEvent(new Event('change'));},theme);
   const before=await page.evaluate(()=>JSON.stringify(window.commands));
   for(const section of ['home','files','settings']){
    await page.locator('#onda-navigation [data-section="'+section+'"]').click();
    assert.equal(await page.locator('#onda-navigation [data-section="'+section+'"]').getAttribute('aria-selected'),'true');
    assert.equal(await page.locator('body').getAttribute('data-section'),section);
   }
   // The former tabs remain reachable through actual Home controls, including an empty library.
   for(const route of ['folders','search']){
    await page.locator('#section-home').click();await page.locator(route==='folders'?'#home-folders-all':'#home-search').click();
    assert.equal(await page.locator('body').getAttribute('data-section'),route);
    assert.equal(await page.locator('#section-home').getAttribute('aria-selected'),'true');
    assert.equal(await page.locator('#files-screen').evaluate(e=>!e.hidden&&!e.inert),true);
    if(route==='search')assert.equal(await page.locator('#search').evaluate(e=>e===document.activeElement),true);
   }
   const dims=await page.locator('#onda-navigation').evaluate(e=>{const r=e.getBoundingClientRect();return {x:r.x,y:r.y,w:r.width,h:r.height,orientation:e.getAttribute('aria-orientation'),buttons:[...e.querySelectorAll('button')].map(b=>{const q=b.getBoundingClientRect();const c=getComputedStyle(b.querySelector('svg'));return {w:q.width,h:q.height,icon:c.width}})};});
   assert.ok(dims.buttons.every(b=>b.w>=43.99&&b.h>=43.99),JSON.stringify(dims));
   assert.equal(dims.buttons[0].icon,'28px');assert.ok(dims.buttons.slice(1).every(b=>b.icon===(size.width>size.height?'20px':'24px')));
   if(size.width>size.height){assert.equal(dims.orientation,'vertical');assert.equal(dims.x,16);assert.equal(dims.y,28);assert.equal(dims.w,46);assert.ok(dims.y+dims.h<=size.height-1);}
   else {assert.equal(dims.orientation,'horizontal');assert.equal(dims.x,12);assert.equal(dims.w,size.width-24);assert.equal(dims.h,68);assert.equal(dims.y+dims.h,size.height-16);}
   assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),before,'navigation cannot issue playback commands');
   assert.equal(await page.locator('#play').getAttribute('aria-label'),'Pausar');
   await page.screenshot({path:path.join(out,`${size.width}-${theme}.png`)});results.push({size,theme,dims});
  }
 }
 // Rotation reuses the same DOM and restores scroll even if the viewport initially clamps it.
 await page.setViewportSize({width:390,height:844});await page.locator('#section-home').click();
 await page.evaluate(()=>{const spacer=document.createElement('div');spacer.id='qa-scroll-space';spacer.style.height='3000px';document.getElementById('home-screen').append(spacer);window.scrollTo({top:480,behavior:"instant"});});await page.waitForTimeout(80);
 const transport=await page.evaluate(()=>JSON.stringify(window.commands));
 await page.setViewportSize({width:844,height:390});await page.waitForTimeout(120);
 assert.equal(await page.evaluate(()=>window.scrollY),480);assert.equal(await page.locator('#section-home').getAttribute('aria-selected'),'true');
 assert.equal(await page.evaluate(()=>window.navNode===document.getElementById('onda-navigation')&&window.audioNode===document.getElementById('audio')),true);
 assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),transport);
 await page.evaluate(()=>window.scrollTo({top:0,behavior:"instant"}));await page.waitForTimeout(50);
 // Synthetic left/right safe areas model both horizontal rotations; native insets still need a phone.
 for(const [left,right] of [[40,0],[0,40]]){
  await page.evaluate(({left,right})=>{document.documentElement.style.setProperty('--safe-left',left+'px');document.documentElement.style.setProperty('--safe-right',right+'px');},{left,right});
  const n=await page.locator('#onda-navigation').boundingBox(),body=await page.locator('.app-shell').boundingBox();
  assert.equal(n.x,16+left);assert.ok(n.x+n.width<=844-right);assert.equal(body.x,96+left);
 }
 await page.evaluate(()=>{document.documentElement.style.removeProperty('--safe-left');document.documentElement.style.removeProperty('--safe-right');});
 // Rail keyboard navigation and global no-blue-tap rule from the authoritative base.
 await page.locator('#section-home').focus();await page.keyboard.press('ArrowDown');assert.equal(await page.locator('#section-files').getAttribute('aria-selected'),'true');
 await page.keyboard.press('End');assert.equal(await page.locator('#section-settings').getAttribute('aria-selected'),'true');
 await page.locator('#nav-sua-onda').focus();await page.keyboard.press('Enter');await page.locator('#sua-onda').waitFor({state:'visible'});
 assert.equal(await page.locator('#nav-sua-onda').getAttribute('aria-expanded'),'true');
 assert.equal(await page.locator('#nav-sua-onda').evaluate(e=>e.classList.contains('is-active')),true);
 await page.keyboard.press('Escape');await page.waitForFunction(()=>document.getElementById('nav-sua-onda').getAttribute('aria-expanded')==='false');
 assert.equal(await page.locator('#track-list').evaluate(e=>getComputedStyle(e).webkitTapHighlightColor),'rgba(0, 0, 0, 0)');
 await page.locator('.player-art-button').click();await page.waitForTimeout(400);assert.equal(await page.locator('#onda-navigation').isVisible(),false);
 await page.locator('#back-to-library').click();await page.waitForTimeout(400);assert.equal(await page.locator('#onda-navigation').isVisible(),true);
 assert.deepEqual(errors,[]);console.log(JSON.stringify({cases:results.length,errors,scrollPreserved:true,safeAreaRotations:2,transportChanges:0,results},null,2));
 await context.close();
 }catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
