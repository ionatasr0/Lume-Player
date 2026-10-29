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
  window.pastas=[];window.pastasResults=[];window.memberships=[];window.opens=[];
  OndaAndroid.composePastasAvailable=()=>true;OndaAndroid.composePastasUpdate=raw=>{const v=JSON.parse(raw);pastas.push(v);setTimeout(()=>__ondaPastasAck(v.revision,v.active),0);};
  OndaAndroid.composePastasMembership=raw=>memberships.push(JSON.parse(raw));OndaAndroid.composePastasResult=raw=>pastasResults.push(JSON.parse(raw));OndaAndroid.composePastasOpen=raw=>opens.push(JSON.parse(raw));OndaAndroid.composePastasPermission=()=>{};OndaAndroid.composePastasAuthorize=()=>{};
  OndaAndroid.composeLibraryAvailable=()=>true;OndaAndroid.composeLibraryUpdate=raw=>{const v=JSON.parse(raw);setTimeout(()=>__ondaComposeLibraryAck(v.revision,v.active,v.session),0);};
  OndaAndroid.nativePlayerChromeAvailable=()=>true;OndaAndroid.nativePlayerChrome=()=>{};OndaAndroid.composePlayerAvailable=()=>true;OndaAndroid.openComposePlayer=()=>true;
  const send=value=>setTimeout(()=>__ondaExplorerEvent(value),0);
  OndaAndroid.explorerPreview=(id,raw)=>send({requestId:id,type:'done',ids:JSON.parse(raw).map(n=>'ext-pastas-'+n.location.id)});
  OndaAndroid.explorerSavedFolders=(id,action,raw)=>{let folders=JSON.parse(localStorage.getItem('qa:pastas')||'[]');const node=JSON.parse(raw),key=o=>JSON.stringify(o.location);if(action==='remove')folders=folders.filter(x=>key(x)!==key(node));if(action==='save'||action==='pin'){const old=folders.find(x=>key(x)===key(node));folders=folders.filter(x=>key(x)!==key(node));folders.push({...node,included:action==='save'||!!old?.included});}localStorage.setItem('qa:pastas',JSON.stringify(folders));send({requestId:id,type:'done',folders});};
  OndaAndroid.explorerLink=()=>true;OndaAndroid.explorerAck=()=>{};
  OndaAndroid.explorerAddQuick=(id,raw)=>{const records=window.qaEntries.map(e=>({id:'pastas-'+e.location.id,title:e.title,artist:e.artist,album:'Album',fileName:e.name,fileSize:1024,lastModified:1000,kind:'audio',mime:'audio/flac',format:'FLAC',duration:e.duration,nativeArtwork:true,contentHash:'qa-pastas-'+e.location.id,storageVersion:3,availability:'available',nativeSource:{provider:'mediastore',uri:e.uri}}));send({requestId:id,type:'batch',items:records});send({requestId:id,type:'done',errors:0,skipped:0,cancelled:false,processed:records.length});};
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.OndaLabs?.list().length>0&&window.__ondaPastasCommand);
 await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 const before=await page.evaluate(()=>commands.filter(c=>['play','seek','next','previous','queue'].includes(c.action)).length);
 await page.evaluate(()=>__ondaOpenExplorer());await page.waitForFunction(()=>document.body.classList.contains('compose-pastas-active'));
 assert.equal(await page.locator('#explorer-screen').evaluate(n=>getComputedStyle(n).visibility),'hidden');assert.equal(await page.locator('#library').evaluate(n=>n.inert),true);
 for(const [width,height] of [[390,844],[360,800],[412,915],[844,390]]){await page.setViewportSize({width,height});await page.waitForTimeout(100);const v=await page.evaluate(()=>pastas.filter(v=>v.active).at(-1));assert.equal(Math.round(v.rect.width+v.rect.x),width);assert.ok(v.bottomInset>=24);assert.ok(!('items'in v),'No folder content projected by HTML');assert.ok(!('rows'in v));}
 await page.setViewportSize({width:390,height:844});assert.equal(await page.evaluate(()=>commands.filter(c=>['play','seek','next','previous','queue'].includes(c.action)).length),before,'Opening/resizing Pastas cannot alter transport');
 const entries=Array.from({length:125},(_,i)=>({name:`Song ${i}.flac`,title:`Música ${i}`,artist:'Artista',duration:180,audio:true,directory:false,uri:`content://media/external_primary/audio/media/${i}`,location:{kind:'media',volume:'external_primary',path:'Music/Forro/',id:i}}));await page.evaluate(e=>window.qaEntries=e,entries);
 const expectedCount=Number(await page.locator('#all-count').textContent())+entries.length;
 const folder={name:'Forro',directory:true,location:{kind:'media',volume:'external_primary',path:'Music/Forro/'}};
 let serial=0;
 const command=async(type,node,rows=[])=>{const token='test-'+(++serial);await page.evaluate(async({type,node,rows,token})=>{for(let offset=0;offset<Math.max(1,rows.length);offset+=40)await __ondaPastasCommand(JSON.stringify({token,type,node,origin:'Forro',offset,final:offset+40>=rows.length,items:rows.slice(offset,offset+40)}));},{type,node,rows,token});await page.waitForFunction(t=>pastasResults.some(r=>r.token===t),token);const result=await page.evaluate(t=>pastasResults.find(r=>r.token===t),token);assert.ok(!result.error,result.error);};
 await command('track',entries[60],entries);let plays=await page.evaluate(()=>commands.filter(c=>c.action==='play'));assert.ok(plays.some(c=>c.track?.id==='ext-pastas-60'));
 await command('shuffle',folder,entries);assert.ok(await page.evaluate(()=>commands.some(c=>c.action==='play')));
 await command('pin',folder);assert.equal(await page.evaluate(()=>memberships.at(-1)[0].included),false,'A pin cannot claim inclusion');
 await command('star',folder);assert.equal(await page.evaluate(()=>memberships.at(-1)[0].included),true);assert.equal(await page.locator('#all-count').textContent(),String(expectedCount));
 await command('star',folder);assert.deepEqual(await page.evaluate(()=>memberships.at(-1)),[]);assert.equal(await page.locator('#all-count').textContent(),String(expectedCount),'Unstar preserves imported music');
 await command('star',folder);assert.equal(await page.locator('#all-count').textContent(),String(expectedCount),'Repeated inclusion cannot duplicate canonical IDs');
 await command('queue',folder,entries);assert.ok(await page.evaluate(()=>commands.some(c=>c.action==='queue')));
 await command('track-menu',entries[0],[entries[0]]);await page.waitForFunction(()=>!document.body.classList.contains('compose-pastas-active'));assert.equal(await page.locator('#track-menu').evaluate(n=>n.open),true);await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));await page.waitForFunction(()=>document.body.classList.contains('compose-pastas-active'));
 await page.evaluate(f=>__ondaPlayerNavigation({type:'folder',folder:f}),folder);assert.equal(await page.evaluate(()=>opens.at(-1).name),'Forro');
 // Início entries tell Pastas where Voltar returns: folder, "No aparelho" (all songs) and "Todas as pastas" (folder list).
 const home=async()=>{await page.evaluate(()=>document.getElementById('section-home').click());await page.waitForFunction(()=>document.body.dataset.section==='home');};
 await home();await page.evaluate(()=>document.getElementById('home-device').click());await page.waitForFunction(()=>document.body.dataset.section==='folders');
 assert.deepEqual(await page.evaluate(()=>opens.at(-1)),{all:true,origin:'home'},'No aparelho opens Todas as músicas do aparelho');
 await home();await page.evaluate(()=>document.getElementById('home-folders-all').click());await page.waitForFunction(()=>document.body.dataset.section==='folders');
 assert.deepEqual(await page.evaluate(()=>opens.at(-1)),{root:true,origin:'home'},'Todas as pastas opens the folder list with Voltar');
 await home();await page.evaluate(f=>__ondaPlayerNavigation({type:'folder',folder:f}),folder);
 assert.equal(await page.evaluate(()=>opens.at(-1).origin),'home');assert.equal(await page.evaluate(()=>opens.at(-1).name),'Forro');
 assert.equal(await page.evaluate(()=>__ondaNavigateBack()),true);assert.equal(await page.evaluate(()=>document.body.dataset.section),'home');
 // Pastas favoritadas opens the same Pastas page (Tocar · Aleatório · Estrela) and Voltar returns to that list.
 await page.evaluate(()=>document.getElementById('section-files').click());await page.waitForFunction(()=>document.body.dataset.section==='files');
 await page.evaluate(()=>document.querySelector('[data-collection=starred]').click());await page.waitForFunction(()=>document.getElementById('library').dataset.filter==='starred'&&document.querySelector('#group-list [data-open-group]'));
 await page.evaluate(()=>document.querySelector('#group-list [data-open-group]').click());await page.waitForFunction(()=>document.body.dataset.section==='folders');
 assert.equal(await page.evaluate(()=>opens.at(-1).origin),'files');assert.equal(await page.evaluate(()=>opens.at(-1).name),'Forro');
 // Native Pastas leaves through shell("files"), i.e. the Biblioteca tab, as ComposePastasHost does.
 await page.evaluate(()=>document.getElementById('section-files').click());await page.waitForFunction(()=>document.body.dataset.section==='files');
 assert.equal(await page.evaluate(()=>document.getElementById('library').dataset.filter),'starred','Voltar returns to Pastas favoritadas, not the hub');
 await page.reload();await page.waitForFunction(()=>window.__ondaPastasCommand);await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));await page.evaluate(()=>__ondaOpenExplorer());await page.waitForFunction(()=>document.body.classList.contains('compose-pastas-active'));assert.equal(await page.evaluate(()=>memberships.at(-1)?.[0]?.included),true);
 assert.deepEqual(errors,[]);console.log(JSON.stringify({nativeOnlyPresentation:true,layouts:4,transportPreservedOnOpen:true,chunkedTracks:125,chosenTrack:true,shuffle:true,canonicalImport:true,unstarKeepsSongs:true,pinDistinct:true,persistedSelectionAfterReload:true,existingTrackMenu:true,folderReturn:true,homeEntries:true,starredOpensPastas:true,errors}));
 }finally{await browser?.close();await new Promise(r=>server.close(r));}})().catch(e=>{console.error(e);process.exitCode=1;});
