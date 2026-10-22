// Full b2 shell + actual Lab UI/worker. Native bridge and PCM are explicit doubles, not device evidence.
const fs=require('node:fs'),http=require('node:http'),path=require('node:path'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-stage5-qa';fs.mkdirSync(out,{recursive:true});
const server=http.createServer((req,res)=>{const url=decodeURIComponent(req.url.split('?')[0]),file=path.resolve(base,'.'+(url==='/'?'/index.html':url));if(!file.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(file,(err,data)=>{if(err){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':{'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'}[path.extname(file)]||'application/octet-stream','Content-Security-Policy':"default-src 'self' blob: data:; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:; media-src 'self' blob:; connect-src 'self' blob:; frame-src 'none'; object-src 'none'"});res.end(data);});});
function init(){
  localStorage.setItem('onda:profile',JSON.stringify({welcomed:true,name:'Jooj'}));localStorage.setItem('onda-launch-seen','1');localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',themeVersion:2,glass:false,animations:false,launchAnimation:false,iconCascade:false}));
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
  await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox']});const results=[];
  for(const width of [360,390,768]){
    const context=await browser.newContext({viewport:{width,height:844},hasTouch:true,isMobile:true});await context.addInitScript(init);const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.OndaLabs?.list().some(x=>x.id==='audio-lab-pro'));
    await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
    assert.equal(await page.locator('.section-navigation button').count(),5,'Claude five-tab navigation stays intact');
    const beforeTransport=await page.evaluate(()=>window.commands.filter(c=>['play','seek','queue'].includes(c.action)).length);
    await page.locator('#labs-open').click();await page.locator('[data-lab-open="audio-lab-pro"]').click();
    assert.equal(await page.locator('[data-pro-band]').count(),16);await page.locator('[data-pro-enabled]').check();await page.waitForFunction(()=>window.labState.status==='ACTIVE');
    await page.locator('[data-pro-experimental]').check();await page.locator('[data-pro-count]').selectOption('64');assert.equal(await page.locator('[data-pro-band]').count(),64);
    await page.locator('[data-pro-count]').selectOption('31');await page.locator('[data-pro-analyzer]').check();await page.waitForFunction(()=>document.querySelector('[data-spectrum-status]').textContent.includes('FFT 1024'));
    await page.locator('[data-preset-name]').fill('Sala b2');await page.locator('[data-preset-save]').click();assert.equal(await page.locator('[data-preset-list] option').count(),1);
    await page.locator('[data-pro-copy="B"]').click();await page.locator('[data-pro-slot="B"]').click();await page.waitForFunction(()=>document.querySelector('[data-pro-slot="B"]').getAttribute('aria-pressed')==='true');
    for(const theme of ['dark','light','glass']){
      await page.evaluate(theme=>{const color=document.getElementById('settings-theme');color.value=theme==='light'?'light':'dark';color.dispatchEvent(new Event('change'));const style=document.getElementById('settings-style');style.value=theme==='glass'?'glass':'original';style.dispatchEvent(new Event('change'));},theme);
      const overflow=await page.locator('#onda-labs .labs-scroll').evaluate(e=>e.scrollWidth>e.clientWidth+1);assert.equal(overflow,false,`no Lab overflow: ${width}/${theme}`);
      await page.locator('#onda-labs .labs-scroll').evaluate(e=>e.scrollTop=0);await page.screenshot({path:path.join(out,`${width}-${theme}.png`)});
    }
    await page.locator('#labs-back').click();const pulls=await page.evaluate(()=>window.spectrumPulls);await page.waitForTimeout(250);assert.equal(await page.evaluate(()=>window.spectrumPulls),pulls);
    for(let i=0;i<6;i++){await page.evaluate(()=>window.OndaLabs.open('audio-lab-pro'));await page.locator('#labs-back').click();}
    assert.equal(await page.evaluate(()=>window.commands.filter(c=>c.action==='play'||c.action==='seek'||c.action==='queue').length),beforeTransport,'Lab controls do not rebuild or seek the player');assert.deepEqual(errors,[]);
    results.push({width,themes:['dark','light','glass'],errors,fftWorker:true,closeReopen:6,transportCommands:0});await context.close();
  }
  console.log(JSON.stringify({browser:browser.version(),results,screenshots:out}));
}finally{await browser?.close();await new Promise(r=>server.close(r));}})().catch(e=>{console.error(e);process.exitCode=1;});
