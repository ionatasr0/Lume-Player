// Real browser layout/interaction test; native playback is a bridge double.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/launch-qa');fs.mkdirSync(out,{recursive:true});
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg','.woff2':'font/woff2'};
const server=http.createServer((req,res)=>{const target=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(target)]||'application/octet-stream'});res.end(bytes);});});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox']});
 const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true,deviceScaleFactor:1});
 await context.addInitScript(()=>{if(!localStorage.getItem('onda:profile'))localStorage.setItem('onda:profile',JSON.stringify({welcomed:true}));/* 0.14: recepção já vista */
  window.nativeCommands=[];window.introOpenCount=0;
  const modal=HTMLDialogElement.prototype.showModal;HTMLDialogElement.prototype.showModal=function(){if(this.id==='launch-intro')window.introOpenCount++;return modal.call(this);};
  if(!localStorage.getItem('qa-launch-initialized')){localStorage.setItem('qa-launch-initialized','true');localStorage.setItem('onda:settings',JSON.stringify({theme:'amoled',glass:false,animations:true,favorites:['a'],currentId:'a',queue:['a'],baseQueue:['a'],futurePreference:'preserved'}));}
  window.nativeState={id:'a',playing:true,position:42,duration:200,volume:.75,muted:false,repeat:'off',queue:[{id:'a'}]};
  window.OndaAndroid={version:()=> '0.11.1-alpha',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=> '{}',snapshot:()=>JSON.stringify(nativeState),listeningHistory:()=> '{}',
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   command:json=>{nativeCommands.push(JSON.parse(json));},scanMusic(){},resolveMusic(){},cancelMusicScan(){},
   inspectMusicFormats:(requestId)=>setTimeout(()=>window.__ondaMusicDiscovery?.({requestId,type:'done'}),0)
  };
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));const url='http://127.0.0.1:'+server.address().port;
 await page.goto(url);await page.locator('#launch-intro[open]').waitFor();
 assert.equal(await page.locator('#launch-message').textContent(),'Aperte o play. Desligue o resto.');
 assert.ok(await page.locator('.launch-waves g').first().evaluate(e=>e.getAnimations().length)>0,'actual animated wave');
 const bounds=await page.locator('#launch-intro').boundingBox();assert.equal(bounds.height,844);assert.equal(bounds.width,390);
 await page.waitForTimeout(700);await page.screenshot({path:path.join(out,'launch-amoled.png')});
 await page.locator('#launch-intro[open]').waitFor({state:'hidden',timeout:2500});
 assert.equal(await page.evaluate(()=>introOpenCount),1,'launch runs once');
 assert.equal(await page.locator('.topbar button,#home-search,#settings-screen .settings-content>.dialog-heading button').count(),0);
 await page.locator('#section-settings').click();assert.equal(await page.locator('#settings-screen').isVisible(),true);assert.ok(await page.locator('#library-engine-add').isVisible());
 await page.waitForTimeout(350);await page.screenshot({path:path.join(out,'settings-clean.png')});
 await page.locator('#section-home').click();await page.waitForTimeout(350);await page.screenshot({path:path.join(out,'home-clean.png')});
 assert.equal(await page.evaluate(()=>introOpenCount),1,'screen navigation cannot replay the welcome');
 // A real restored library and playing native session remain untouched by the next launch.
 await page.evaluate(async()=>{const req=indexedDB.open('onda-music',2),db=await new Promise(resolve=>req.onsuccess=()=>resolve(req.result)),tx=db.transaction('tracks','readwrite');tx.objectStore('tracks').put({id:'a',title:'Minha música',artist:'Banda',album:'Álbum',fileName:'original.flac',kind:'audio',format:'FLAC',mime:'audio/flac',fileSize:1234,lastModified:10,nativeFormatVersion:1,nativeSource:{provider:'document-tree',uri:'content://sd/Music/a',treeUri:'content://sd/Music'},storageVersion:3,duration:200});await new Promise(resolve=>tx.oncomplete=resolve);db.close();const s=JSON.parse(localStorage.getItem('onda:settings'));Object.assign(s,{currentId:'a',queue:['a'],baseQueue:['a'],favorites:['a']});localStorage.setItem('onda:settings',JSON.stringify(s));});
 await page.reload();await page.locator('#launch-intro[open]').waitFor();await page.locator('#launch-enter').click();await page.locator('#launch-intro[open]').waitFor({state:'hidden'});await page.locator('#player-title').filter({hasText:'Minha música'}).waitFor();
 assert.deepEqual(await page.evaluate(()=>nativeCommands.filter(c=>['play','pause','seek','video'].includes(c.action))),[],'launch does not control or restart playback');
 await page.evaluate(()=>{window.__ondaLibraryResume?.();window.dispatchEvent(new Event('pageshow'));document.dispatchEvent(new Event('visibilitychange'));});
 assert.equal(await page.evaluate(()=>introOpenCount),1,'resume does not replay launch');
 await page.locator('#section-settings').click();await page.locator('#settings-animations').uncheck();await page.reload();await page.locator('#player-title').filter({hasText:'Minha música'}).waitFor();assert.equal(await page.evaluate(()=>introOpenCount),0,'app animation preference skips launch');
 await page.locator('#section-settings').click();await page.locator('#settings-animations').check();await page.emulateMedia({reducedMotion:'reduce'});await page.reload();await page.locator('#player-title').filter({hasText:'Minha música'}).waitFor();assert.equal(await page.evaluate(()=>introOpenCount),0,'system reduced motion skips launch');
 await page.emulateMedia({reducedMotion:'no-preference'});await page.reload();await page.locator('#launch-intro[open]').waitFor();await page.emulateMedia({reducedMotion:'reduce'});await page.locator('#launch-intro[open]').waitFor({state:'hidden',timeout:500});
 const saved=await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')));assert.deepEqual(saved.favorites,['a']);assert.equal(saved.futurePreference,'preserved');assert.equal(await page.locator('#audio').count(),1);assert.deepEqual(errors,[]);
 console.log('Alpha 11.1 launch browser QA passed: removed marked shortcuts/settings X, accessible bottom navigation, animated waves and exact phrase, automatic dismissal and touch skip, one animation per launch, no replay on resume/navigation, app/system reduced motion, preserved references/favorites/preferences and zero playback transport commands. Android device not exercised.');
 await browser.close();server.close();
})().catch(error=>{console.error(error);process.exit(1);});
