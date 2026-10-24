// Etapa 6: Configuracoes no shell b2. Ponte nativa simulada; nao e evidencia de aparelho.
const fs=require('node:fs'),http=require('node:http'),path=require('node:path'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-settings-qa';fs.mkdirSync(out,{recursive:true});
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
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true});await context.addInitScript(init);await context.addInitScript(()=>{const add=()=>{if(!window.OndaAndroid){setTimeout(add,0);return;}window.links=[];window.copied=[];window.nativeDetails=[];Object.assign(window.OndaAndroid,{openDeviceInfo:(theme,count)=>{window.nativeDetails.push({theme,count});return true;},deviceInfo:()=>JSON.stringify({manufacturer:'samsung',model:'SM-A546E',release:'15',sdk:35,versionName:'0.200.22.10b2',versionCode:32,output:'Fone com fio'}),openLink:k=>{window.links.push(k);return true;},copyText:t=>{window.copied.push(t);return true;}});};add();});const page=await context.newPage(),errors=[],results=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}`);await page.waitForFunction(()=>!!window.__ondaNativeState);
 await page.evaluate(()=>new Promise((resolve,reject)=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,tx=db.transaction('tracks','readwrite');for(let i=0;i<48;i++)tx.objectStore('tracks').put({id:'qa-'+i,title:i===0?'With No Shoes':i===1?"Tellin’ Stories":i===2?'Numb':'Faixa '+String(i).padStart(2,'0'),artist:i<2?'The Charlatans UK':i===2?'Linkin Park':'Artista '+i%5,album:'Álbum '+i%3,format:['FLAC','MP3','AAC','OGG'][i%4],kind:'audio',duration:180+i,fileName:'faixa'+i+'.'+['flac','mp3','aac','ogg'][i%4],nativeSource:{provider:'mediastore',uri:'content://media/external/audio/media/'+i,relativePath:'Music/'+(i<24?'Forró':'Rock')+'/',volume:'external_primary'},addedAt:1000-i,availability:'available'});tx.oncomplete=()=>{db.close();resolve();};tx.onerror=()=>reject(tx.error);};}));
 await page.reload();await page.waitForFunction(()=>!!window.__ondaNativeState);await page.waitForTimeout(350);await page.evaluate(()=>{document.querySelectorAll('dialog[open]').forEach(d=>d.close());window.__ondaNativeState({id:'qa-0',playing:true,position:13.2,duration:180,volume:.75});window.audioNode=document.getElementById('audio');window.searchNode=document.getElementById('search');window.sourceNode=document.getElementById('folder-source');});
 const geometry=selector=>page.locator(selector).first().evaluate(e=>{const r=e.getBoundingClientRect();return {x:r.x,y:r.y,w:r.width,h:r.height};});
 const open=async()=>{await page.locator('#onda-navigation [data-section="settings"]').click();await page.waitForTimeout(250);};
 await open();
 for(const size of [{width:390,height:844},{width:844,height:390},{width:320,height:740},{width:740,height:320}])for(const theme of ['dark','classic','light']){
  await page.evaluate(t=>{const s=document.getElementById('settings-theme');s.value=t;s.dispatchEvent(new Event('change'));},theme);await page.setViewportSize(size);await page.waitForTimeout(150);
  const landscape=size.width>size.height;
  assert.equal(await page.locator('.settings-app-version').textContent(),'Versão 0.200.22.10b2 · build 32');
  assert.equal(await page.locator('.settings-beta-badge').textContent(),'BETA');
  const values=await page.locator('.settings-device-row dd').allTextContents();assert.deepEqual(values.slice(0,3),['Samsung SM-A546E','15 · API 35','0.200.22.10b2 (32)']);assert.equal(values[4],'Fone com fio');
  assert.ok(Number(values[3])>0,'track count from the library');
  for(const sel of ['.settings-app-card','.settings-about-beta','.settings-device','.settings-faq'])assert.equal(await page.locator(sel).count(),1);
  assert.equal(await page.locator('.settings-footer').textContent(),'Feito por JoojDevs');
  const btns=await page.locator('#settings-screen .settings-external, #settings-screen .settings-copy, #settings-screen .settings-news').evaluateAll(l=>l.map(b=>b.getBoundingClientRect().height));assert.ok(btns.every(h=>h>=44),'touch targets');
  const about=await geometry('.settings-about-beta'),you=await geometry('#settings-screen .settings-section');
  if(landscape)assert.ok(about.x>you.x+50,'two columns in landscape');else assert.equal(Math.round(about.x),Math.round(you.x));
  assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true,'no horizontal overflow');
  await page.screenshot({path:path.join(out,'settings-'+theme+'-'+size.width+'.png'),fullPage:true});results.push({size,theme});
 }
 await page.setViewportSize({width:390,height:844});await page.waitForTimeout(150);
 await page.locator('[data-external-link="repo"]').click();await page.locator('.settings-about-beta [data-external-link="issues"]').click();await page.locator('.settings-ask').click();
 assert.deepEqual(await page.evaluate(()=>window.links),['repo','issues','issues']);
 await page.locator('.settings-copy:not(.settings-device-details)').click();await page.waitForTimeout(50);const copied=await page.evaluate(()=>window.copied.at(-1));assert.match(copied,/Aparelho: Samsung SM-A546E/);assert.match(copied,/Saída de áudio: Fone com fio/);
 assert.equal(await page.locator('.settings-faq-item[open]').count(),1);await page.locator('.settings-faq-item:nth-of-type(2)>summary').click();await page.waitForTimeout(80);
 assert.equal(await page.locator('.settings-faq-item[open]').count(),1);assert.match(await page.locator('.settings-faq-item[open]>summary').textContent(),/miniplayer/);
 // Native information launch must not close Settings, recreate media elements or send transport commands.
 const beforeDetails=await page.evaluate(()=>({commands:JSON.stringify(window.commands),settings:localStorage.getItem('onda:settings')}));
 await page.locator('.settings-device-details').click();
 assert.equal(await page.evaluate(()=>window.nativeDetails.length),1);
 const details=await page.evaluate(()=>window.nativeDetails[0]);assert.equal(details.theme,await page.evaluate(()=>document.documentElement.dataset.theme));assert.ok(details.count>0);
 assert.equal(await page.locator('#settings-screen').isVisible(),true);
 assert.equal(await page.evaluate(()=>window.audioNode===document.getElementById('audio')),true);
 assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),beforeDetails.commands);
 assert.equal(await page.evaluate(()=>localStorage.getItem('onda:settings')),beforeDetails.settings);
 // Existing settings keep working.
 await page.locator('#settings-launch').evaluate(e=>e.click());assert.equal(await page.locator('#settings-launch').isChecked(),false);await page.locator('#settings-launch').evaluate(e=>e.click());
 await page.evaluate(()=>{const s=document.getElementById('settings-theme');s.value='light';s.dispatchEvent(new Event('change'));});assert.equal(await page.evaluate(()=>document.documentElement.dataset.theme),'light');
 assert.deepEqual(errors,[]);console.log('Settings:',results.length,'theme/viewport combinations; app card, about links, device info, copy, FAQ and existing settings passed');
 }catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
