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
  window.nativeHomes=[];OndaAndroid.composeHomeAvailable=()=>true;OndaAndroid.composeHomeUpdate=raw=>{const v=JSON.parse(raw);nativeHomes.push(v);setTimeout(()=>__ondaComposeHomeAck(v.revision,v.active),0)};
  window.nativeLibraries=[];window.libraryPages=[];window.libraryImages=[];window.nativeMinis=[];window.playerLaunches=[];
  OndaAndroid.nativePlayerChromeAvailable=()=>true;OndaAndroid.nativePlayerChrome=raw=>nativeMinis.push(JSON.parse(raw));
  OndaAndroid.composePlayerAvailable=()=>true;OndaAndroid.openComposePlayer=(...args)=>{playerLaunches.push(args);return true;};
  OndaAndroid.composeLibraryAvailable=()=>true;
  OndaAndroid.composeLibraryUpdate=raw=>{const v=JSON.parse(raw);nativeLibraries.push(v);setTimeout(()=>__ondaComposeLibraryAck(v.revision,v.active),0);};
  OndaAndroid.composeLibraryPage=raw=>libraryPages.push(JSON.parse(raw));
  OndaAndroid.composeLibraryImage=raw=>libraryImages.push(JSON.parse(raw));
  OndaAndroid.deviceVideos=()=>JSON.stringify({permission:true,items:[{mediaId:'11',title:'Vídeo real',folder:'Movies',duration:34}]});
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.OndaLabs?.list().length>0);
 await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 const seed=Array.from({length:210},(_,i)=>({id:'lib-'+i,title:'Faixa '+String(i).padStart(3,'0'),artist:'Artista '+i%7,album:'Álbum '+i%12,fileName:i+'.flac',fileSize:1024*1024,lastModified:2000,contentHash:'compose-'+i,kind:'audio',format:'FLAC',mime:'audio/flac',duration:180,nativeSource:{provider:'mediastore',uri:'content://media/external_primary/audio/media/'+i,volume:'external_primary'},storageVersion:3,availability:'available'}));
 await page.evaluate(items=>{__ondaLibraryEvent({requestId:'catalog-auto',type:'batch',items});__ondaLibraryEvent({requestId:'catalog-auto',type:'done',examined:items.length});},seed);
 await page.waitForFunction(()=>Number(document.getElementById('all-count').textContent)>=210);
 await page.locator('#section-files').click();await page.waitForFunction(()=>document.body.classList.contains('compose-library-active'));
 const current=()=>page.evaluate(()=>nativeLibraries.filter(v=>v.active).at(-1));
 const send=async(type,key,extra={})=>{await page.evaluate(({type,key,extra})=>{const v=nativeLibraries.filter(v=>v.active).at(-1);return __ondaComposeLibraryAction(JSON.stringify({generation:v.generation,type,key,...extra}));},{type,key,extra});await page.waitForTimeout(100);};
 let v=await current();assert.equal(v.hub,true);assert.deepEqual(v.categories.map(c=>c.key),['all','albums','artists','playlists','favorites','videos']);assert.equal(v.colors.length,9);
 assert.equal(v.items.filter(r=>r.kind==='pin').length,4);assert.ok(v.rect.width>300);assert.equal(v.rect.y+v.rect.height,844);
 const transport=await page.evaluate(()=>JSON.stringify(commands.filter(c=>['play','seek','next','previous'].includes(c.action))));
 for(const size of [{width:320,height:740},{width:390,height:844},{width:844,height:390}]){
  await page.setViewportSize(size);await page.waitForTimeout(80);
  for(const theme of ['dark','classic','light']){
   await page.evaluate(t=>{const n=document.getElementById('settings-theme');n.value=t;n.dispatchEvent(new Event('change'));},theme);await page.waitForTimeout(80);
   v=await current();assert.equal(v.active,true);assert.ok(v.rect.width>250);assert.equal(v.colors.length,9);
   const layout=await page.evaluate(()=>{const s=document.getElementById('files-screen'),a=document.getElementById('navigation-swipe');return {left:a.getBoundingClientRect().left+a.clientLeft+s.offsetLeft-a.scrollLeft,width:s.offsetWidth}});
   assert.ok(Math.abs(v.rect.x+v.contentInset-layout.left)<1,'native content must have exactly the approved web margin');
   assert.ok(Math.abs(v.rect.width-2*v.contentInset-layout.width)<1,'no double inset inside categories');
  }
 }
 await page.setViewportSize({width:390,height:844});
 for(const category of ['all','albums','artists','favorites','playlists','videos']){
  await page.evaluate(()=>document.getElementById('section-files').click());await page.waitForTimeout(80);v=await current();
  await send('click',v.categories.find(c=>c.key===category).action);v=await current();assert.equal(v.filter,category);
  if(category==='all'){
   assert.ok(v.total>=210);assert.equal(v.items.length,80);const old=v.generation;
   await send('page','',{offset:160});const pg=await page.evaluate(()=>libraryPages.at(-1));assert.equal(pg.offset,160);assert.equal(pg.items.length,v.total-160);assert.ok(pg.items.length>0);
   await send('favorite','lib-0');await send('query','Faixa 000');v=await current();assert.equal(v.items.find(t=>t.id==='lib-0').favorite,true);await send('query','');
   await page.evaluate(generation=>__ondaComposeLibraryAction(JSON.stringify({generation,type:'favorite',key:'lib-0'})),old);
   await send('track-menu','lib-0');assert.equal(await page.locator('#track-menu').evaluate(n=>n.open),true);assert.equal(await page.evaluate(()=>nativeLibraries.at(-1).active),false);
   await page.evaluate(()=>document.getElementById('track-menu').close());await page.waitForTimeout(80);
   await send('query','Faixa 209');v=await current();assert.equal(v.total,1);assert.equal(v.items[0].id,'lib-209');
   await send('query','');
  }
  if(category==='albums')assert.ok(v.total>=12);
  if(category==='artists')assert.ok(v.total>=7);
  if(category==='favorites')assert.equal(v.total,1);
  if(category==='playlists'){
   const control=v.controls.find(c=>c.label==='Criar playlist');assert.ok(control);await send('click',control.action);
   await page.locator('#playlist-name').fill('Playlist preservada');await page.locator('[data-pick-track="lib-0"]').check();await page.locator('#save-playlist').click();await page.waitForTimeout(180);
   v=await current();assert.equal(v.total,1);assert.equal(v.detail.title,'Playlist preservada');
   await send('click',v.controls.find(c=>c.label==='Voltar às playlists').action);v=await current();assert.equal(v.items[0].title,'Playlist preservada');
   await send('click',v.items[0].star);v=await current();assert.equal(v.items[0].favorite,true);
   await send('click',v.items[0].open);v=await current();assert.ok(v.detail);assert.equal(v.total,1);assert.ok(v.controls.some(c=>c.label==='Editar playlist'));
  }
  if(category==='videos'){assert.equal(v.total,1);assert.equal(v.items[0].title,'Vídeo real');assert.equal(v.selects.length,2);}
 }
 await page.evaluate(()=>document.getElementById('section-files').click());await page.waitForTimeout(100);v=await current();
 const fav=v.items.find(t=>t.favorite&&t.kind==='playlist');assert.ok(fav.art.length>0);assert.ok(v.items.some(t=>t.title==='Playlist preservada'));
 await send('image',fav.art[0]);assert.ok((await page.evaluate(()=>libraryImages.at(-1))).data.startsWith('data:image/png;base64,'));
 const pin=v.items.find(t=>t.kind==='pin');await send('click',pin.open);assert.equal(await page.locator('#pin-dialog').evaluate(d=>d.open),true);
 await page.evaluate(()=>document.getElementById('pin-dialog').close());await page.waitForTimeout(80);
 v=await current();await send('click',v.search);v=await current();assert.equal(v.searching,true);assert.equal(v.title,'Pesquisar');
 await send('query','Faixa 209');v=await current();assert.equal(v.total,1);assert.equal(v.items[0].id,'lib-209');
 await page.evaluate(()=>document.getElementById('section-files').click());await page.waitForTimeout(100);v=await current();
 assert.equal(await page.evaluate(()=>JSON.stringify(commands.filter(c=>['play','seek','next','previous'].includes(c.action)))),transport,'presentation must never start or seek playback by itself');
 await send('click',v.items.find(t=>t.favorite&&t.kind==='playlist').play);await page.waitForFunction(()=>commands.some(c=>c.action==='play'&&c.track?.id==='lib-0'));
 await page.evaluate(()=>__ondaNativeState({id:'lib-0',playing:true,position:0,duration:180,queue:[{id:'lib-0'}]}));
 await page.evaluate(()=>document.getElementById('section-files').click());await page.waitForTimeout(100);
 v=await current();assert.equal(v.items.find(t=>t.favorite&&t.kind==='playlist').playing,true);
 assert.equal(await page.evaluate(()=>nativeMinis.at(-1).active),true);assert.equal(await page.evaluate(()=>nativeMinis.at(-1).video),false);
 await page.evaluate(()=>{const n=document.getElementById('settings-animations');n.checked=true;n.dispatchEvent(new Event('change'));document.getElementById('section-home').click()});await page.waitForTimeout(100);
 const home=await page.evaluate(()=>nativeHomes.at(-1));assert.equal(home.active,true);assert.equal(home.transition.to,'home');assert.equal(home.transition.motion,true);
 await page.locator('#section-files').click();await page.waitForTimeout(100);v=await current();assert.equal(v.transition.to,'files');assert.equal(v.transition.motion,true);assert.notEqual(v.transition.id,home.transition.id);
 await page.evaluate(()=>__ondaComposeLibraryAck(-1,false));assert.equal(await page.locator('body').evaluate(n=>n.classList.contains('compose-library-active')),true);
 await page.evaluate(()=>{const n=document.getElementById('settings-compose-library');n.checked=false;n.dispatchEvent(new Event('change'));});await page.waitForTimeout(80);
 assert.equal(await page.locator('#library').evaluate(n=>getComputedStyle(n).visibility),'visible');assert.equal(await page.evaluate(()=>nativeLibraries.at(-1).active),false);
 await page.evaluate(()=>{const n=document.getElementById('settings-compose-library');n.checked=true;n.dispatchEvent(new Event('change'));});await page.waitForTimeout(80);
 await page.evaluate(()=>__ondaComposeLibraryFailed());assert.equal(await page.locator('#library').evaluate(n=>getComputedStyle(n).visibility),'visible');
 assert.deepEqual(errors,[]);
 console.log(JSON.stringify({categories:6,themesAndSizes:9,tracks:210,pagedTail:true,search:true,favorite:true,playlistCreateStarDetail:true,pinDialog:true,artRasterContract:true,explicitPlayback:true,sourceIndicator:true,nativeMini:true,staleActionIgnored:true,staleAckIgnored:true,rollback:true,errors}));
 }finally{await browser?.close();await new Promise(r=>server.close(r));}})().catch(e=>{console.error(e);process.exitCode=1;});
