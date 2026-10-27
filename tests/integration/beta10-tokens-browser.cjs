// Full b2 shell + actual Lab UI/worker. Native bridge and PCM are explicit doubles, not device evidence.
const fs=require('node:fs'),http=require('node:http'),path=require('node:path'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-theme-qa';fs.mkdirSync(out,{recursive:true});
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
// Native bridge is a double: checks DOM continuity and emitted transport commands, not Android audio.
function inspectTextContrast(){
  const rgb=s=>(s.match(/[\d.]+/g)||[]).map(Number);
  const lum=c=>c.slice(0,3).map(v=>{v/=255;return v<=.04045?v/12.92:((v+.055)/1.055)**2.4}).reduce((s,v,i)=>s+v*[.2126,.7152,.0722][i],0);
  const issues=[];
  for(const el of document.querySelectorAll('body *')){
    if(![...el.childNodes].some(n=>n.nodeType===3&&n.textContent.trim())||['SCRIPT','STYLE','OPTION'].includes(el.tagName))continue;
    const box=el.getBoundingClientRect(),style=getComputedStyle(el);if(!box.width||!box.height||style.visibility==='hidden'||style.display==='none'||el.closest('[hidden]'))continue;
    if(box.bottom<0||box.top>innerHeight||el.closest('[inert]')||document.querySelector('dialog[open]')&&!el.closest('dialog[open]'))continue;
    let bg=[0,0,0],node=el;
    while(node){const c=rgb(getComputedStyle(node).backgroundColor);if(c.length>=3&&(c[3]??1)>.99){bg=c;break;}node=node.parentElement;}
    const fg=rgb(style.color);if(fg.length<3)continue;
    const a=lum(fg),b=lum(bg),ratio=(Math.max(a,b)+.05)/(Math.min(a,b)+.05),large=parseFloat(style.fontSize)>=24||(parseFloat(style.fontSize)>=18.66&&parseFloat(style.fontWeight)>=700);
    if(ratio<(large?3:4.5))issues.push({text:el.textContent.trim().slice(0,50),selector:el.id||el.className,fg:style.color,bg,ratio:Number(ratio.toFixed(2))});
  }
  return issues;
}
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox']});
 const context=await browser.newContext({viewport:{width:390,height:844},isMobile:true,hasTouch:true});await context.addInitScript(init);
 const page=await context.newPage(),errors=[],results=[];page.on('pageerror',e=>errors.push(e.message));await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.OndaLabs?.list().some(x=>x.id==='audio-lab-pro'));
 await page.evaluate(()=>{document.querySelectorAll('dialog[open]').forEach(d=>d.close());window.__ondaNativeState({id:'demo-orbita',playing:true,position:13.2,duration:32,volume:.75});});
 const expected={dark:'rgb(0, 0, 0)',classic:'rgb(16, 27, 22)',light:'rgb(255, 255, 255)'};
 for(const size of [{width:390,height:844},{width:844,height:390}]){
  await page.setViewportSize(size);
  for(const theme of ['dark','classic','light']){
   await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
   const before=await page.evaluate(()=>JSON.stringify(window.commands));
   await page.evaluate(theme=>{const s=document.getElementById('settings-theme');s.value=theme;s.dispatchEvent(new Event('change'));},theme);
   const typography=await page.evaluate(async()=>{
    await Promise.all([400,500,600].map(w=>document.fonts.load(w+' 15px Inter','Ação, músicas, João')));
    await Promise.all([700,800].map(w=>document.fonts.load(w+' 30px "Inter Tight"','Álbuns, reprodução')));
    await document.fonts.ready;
    return {loaded:[...document.fonts].map(f=>({family:f.family,status:f.status})),
     body:getComputedStyle(document.body).fontFamily,title:getComputedStyle(document.querySelector('h2')).fontFamily,
     resources:performance.getEntriesByType('resource').filter(r=>/\.woff2(?:$|\?)/.test(r.name)).map(r=>r.name)};
   });
   assert.ok(typography.body.startsWith('Inter'),'body uses Inter');
   assert.ok(typography.title.startsWith('"Inter Tight"'),'headings use Inter Tight');
   assert.ok(typography.loaded.some(f=>f.family==='Inter'&&f.status==='loaded'));
   assert.ok(typography.loaded.some(f=>f.family==='Inter Tight'&&f.status==='loaded'));
   assert.ok(typography.resources.length>=2,'both fonts are loaded from packaged files');
   assert.ok(typography.resources.every(url=>url.startsWith(`http://127.0.0.1:${server.address().port}/assets/fonts/`)),'fonts need no external connection');
   assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),before,'theme changes must not emit audio commands');
   assert.equal(await page.evaluate(()=>getComputedStyle(document.body).backgroundColor),expected[theme]);
   assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')).theme),theme);
   assert.equal(await page.evaluate(()=>document.querySelector('#play').getAttribute('aria-label')),'Pausar');
   const contrast=[];
   for(const section of ['home','folders','files','settings','search']){
    await page.evaluate(section=>{if(section==='folders'||section==='search'){document.getElementById('section-home').click();document.getElementById(section==='folders'?'home-folders-all':'home-search').click();}else document.querySelector('.section-navigation [data-section="'+section+'"]').click();},section);
    await page.waitForTimeout(400);contrast.push(...(await page.evaluate(inspectTextContrast)).map(x=>({...x,section})));
    if(section==='home')await page.screenshot({path:path.join(out,`${size.width}-${theme}.png`)});
   }
   await page.evaluate(()=>document.querySelector('.player-art-button').click());
   // The expanded player can also be opened from its existing artwork button.
   await page.waitForTimeout(400);if(await page.locator('#expanded-player.is-expanded').count()){
    contrast.push(...(await page.evaluate(inspectTextContrast)).map(x=>({...x,section:'player'})));
    assert.equal(await page.locator('#expanded-player').evaluate(e=>getComputedStyle(e).backgroundColor),theme==='dark'?'rgb(11, 11, 12)':expected[theme]);
    assert.equal(await page.locator('#expanded-play').evaluate(e=>getComputedStyle(e).backgroundColor),theme==='dark'?'rgb(255, 255, 255)':theme==='classic'?'rgb(243, 247, 239)':'rgb(17, 17, 17)');
    assert.equal(await page.locator('#expanded-play>svg').evaluate(e=>getComputedStyle(e).color),theme==='light'?'rgb(255, 255, 255)':theme==='classic'?'rgb(16, 27, 22)':'rgb(10, 10, 10)');
    await page.screenshot({path:path.join(out,`${size.width}-${theme}-player.png`)});
    await page.evaluate(()=>document.getElementById('back-to-library').click());
   }
   await page.evaluate(()=>window.OndaLabs.open('audio-lab-pro'));await page.waitForTimeout(400);
   contrast.push(...(await page.evaluate(inspectTextContrast)).map(x=>({...x,section:'labs'})));
   await page.screenshot({path:path.join(out,`${size.width}-${theme}-labs.png`)});
   await page.evaluate(()=>document.getElementById('labs-back').click());
   assert.equal(await page.locator('#settings-style').count(),0,'Glass selector removed');
   await page.evaluate(()=>document.querySelector('.section-navigation [data-section="home"]').click());
   results.push({width:size.width,theme,contrast});
   await page.reload();await page.waitForFunction(()=>window.OndaLabs?.list().some(x=>x.id==='audio-lab-pro'));
   assert.equal(await page.evaluate(()=>document.documentElement.dataset.theme),theme,'each saved theme survives reload');
   await page.evaluate(()=>{document.querySelectorAll('dialog[open]').forEach(d=>d.close());window.__ondaNativeState({id:'demo-orbita',playing:true,position:13.2,duration:32,volume:.75});});
  }
 }
 await page.reload();await page.waitForFunction(()=>window.OndaLabs);assert.equal(await page.evaluate(()=>document.documentElement.dataset.theme),'light','saved choice survives reload');
 assert.deepEqual(errors,[]);
 fs.writeFileSync(path.join(out,'results.json'),JSON.stringify(results,null,2));console.log(JSON.stringify({cases:results.length,errors,contrastIssues:results.reduce((n,x)=>n+x.contrast.length,0),results},null,2));
 assert.equal(results.reduce((n,x)=>n+x.contrast.length,0),0,'visible text contrast');
 await context.close();
 }catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
