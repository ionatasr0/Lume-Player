// Screenshot-led Library V2, with explicit native/storage doubles; no physical playback claim.
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),assert=require('node:assert/strict');
const {chromium}=require('playwright');
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-library-v2';fs.mkdirSync(out,{recursive:true});
const shared=fs.readFileSync(path.join(__dirname,'beta10-screens-browser.cjs'),'utf8'),initSource=shared.slice(shared.indexOf('function init(){'),shared.indexOf('\n(async()=>'));
const server=http.createServer((req,res)=>{let url=req.url.split('?')[0];if(url.startsWith('/native-art/')||url.startsWith('/native-thumb/')){const n=Number(url.match(/qa-(\d+)/)?.[1]||0),colors=['#385a73','#ae704e','#4a6846','#85475c'];res.setHeader('Content-Type','image/svg+xml');res.end(`<svg xmlns="http://www.w3.org/2000/svg" width="200" height="200"><rect width="200" height="200" fill="${colors[n%4]}"/><text x="30" y="110" fill="white" font-size="24">ALBUM ${n%4}</text></svg>`);return;}const file=path.resolve(base,'.'+(url==='/'?'/index.html':url));if(!file.startsWith(base+'/'))return res.writeHead(403).end();fs.readFile(file,(e,data)=>{if(e)return res.writeHead(404).end();res.setHeader('Content-Type',{'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.woff2':'font/woff2'}[path.extname(file)]||'application/octet-stream');res.end(data);});});
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{})});const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true});
 await context.addInitScript({content:initSource+'\ninit();'});
 await context.addInitScript(()=>{
  if(!localStorage.getItem('qa:folders'))localStorage.setItem('qa:folders',JSON.stringify(['Forró','Rock'].map(name=>({name,location:{kind:'media',volume:'external_primary',path:'Music/'+name+'/'}}))));
  const send=(id,obj)=>setTimeout(()=>window.__ondaExplorerEvent?.({requestId:id,...obj}),0);
  window.OndaAndroid.explorerSavedFolders=(id,action,json)=>{let folders=JSON.parse(localStorage.getItem('qa:folders'));const item=JSON.parse(json||'{}');if(action==='remove')folders=folders.filter(f=>f.name!==item.name);localStorage.setItem('qa:folders',JSON.stringify(folders));send(id,{type:'done',folders});};
  window.OndaAndroid.explorerList=(id,raw)=>{const start=JSON.parse(raw).path.includes('Rock')?6:0;send(id,{type:'done',complete:true,items:Array.from({length:6},(_,n)=>{const i=start+n;return {name:'faixa'+i+'.flac',title:'Faixa '+i,audio:true,uri:'content://media/'+i,duration:180+i,location:{kind:'media',volume:'external_primary',id:String(i)}};})});};
  window.OndaAndroid.deviceVideos=()=>JSON.stringify({permission:true,items:[{mediaId:'101',title:'Show',fileName:'show.mp4',folder:'Camera',duration:90,width:1280,height:720,fileSize:12000000,mime:'video/mp4',addedAt:1000}]});
  window.OndaAndroid.snapshot=()=>localStorage.getItem('qa:bookmark')||'{}';const command=window.OndaAndroid.command;
  window.OndaAndroid.command=raw=>{command(raw);const c=JSON.parse(raw);if(['play','pause','queue','seek'].includes(c.action)){const old=JSON.parse(localStorage.getItem('qa:bookmark')||'{}');const next={...old,...(c.track?{id:c.track.id,duration:c.track.duration}:{}),...(c.queue?{queue:c.queue}:{}),...(c.action==='play'?{playing:true}:{}),...(c.action==='pause'?{playing:false}:{}),...(c.action==='seek'?{position:c.position/1000}:{}),volume:.75};localStorage.setItem('qa:bookmark',JSON.stringify(next));setTimeout(()=>window.__ondaNativeState?.(next),10);}};
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));await page.goto(`http://127.0.0.1:${server.address().port}`);await page.waitForFunction(()=>!!window.__ondaNativeState);
 await page.evaluate(()=>new Promise((resolve,reject)=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,tx=db.transaction(['tracks','playlists'],'readwrite');for(let i=0;i<12;i++)tx.objectStore('tracks').put({id:'qa-'+i,title:'Faixa '+i,artist:'Artista '+i%3,album:'Álbum '+i%4,year:2000+i%4,format:i%2?'MP3':'FLAC',kind:'audio',duration:180+i,fileSize:10000000+i,fileName:'faixa'+i+'.flac',nativeSource:{provider:'mediastore',uri:'content://media/'+i,relativePath:'Music/'+(i<6?'Forró':'Rock')+'/',volume:'external_primary'},availability:'available',addedAt:i});for(let i=1;i<=3;i++)tx.objectStore('playlists').put({id:'p'+i,name:['','Relax','Drive','Estudos'][i],trackIds:['qa-'+(i-1),'qa-'+i],updatedAt:i,createdAt:i,cover:null});tx.oncomplete=()=>{db.close();resolve();};tx.onerror=()=>reject(tx.error);};}));
 await page.evaluate(()=>{localStorage.setItem('onda:library-playlist-stars',JSON.stringify(['p1','p2']));const s=JSON.parse(localStorage.getItem('onda:settings'));s.favorites=['qa-0','qa-4'];localStorage.setItem('onda:settings',JSON.stringify(s));});
 await page.reload();await page.waitForFunction(()=>!!window.__ondaNativeState);await page.waitForTimeout(250);await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 const collection=async()=>{await page.locator('#section-files').click();await page.waitForTimeout(60);};await collection();
 await page.locator('.v2-library-folder').first().waitFor();assert.equal(await page.locator('.collection-row').count(),6);assert.equal(await page.locator('.v2-library-folder').count(),2);assert.equal(await page.locator('.v2-library-playlist').count(),3);
 assert.ok(await page.locator('.v2-library-folder .v2-cover-mosaic img').count()>=4);assert.equal(await page.locator('#library-title').textContent(),'Biblioteca');
 const beforeBrowse=await page.evaluate(()=>JSON.stringify(window.commands));
 for(const kind of ['all','albums','artists','favorites','playlists','videos']){
  await collection();await page.locator(`.collection-row[data-collection="${kind}"]`).click();await page.waitForTimeout(80);
  if(kind==='all')assert.ok(await page.locator('#track-list .track-row').count()>=12);
  if(kind==='albums')assert.ok(await page.locator('.album-card').count()>=4);
  if(kind==='artists')assert.equal(await page.locator('.group-row').count(),3);
  if(kind==='favorites')assert.equal(await page.locator('#track-list .track-row').count(),2);
  if(kind==='playlists')assert.equal(await page.locator('.playlist-card').count(),3);
  if(kind==='videos')assert.equal(await page.locator('[data-device-video]').count(),1);
 }
 assert.equal(await page.evaluate(()=>JSON.stringify(window.commands)),beforeBrowse,'category browsing never controls playback');
 await collection();await page.locator('[data-collection=starred]').click();assert.equal(await page.locator('.is-starred-folder').count(),2);
 // Explicit folder source: play, then browse another folder; the source highlight stays on Forró.
 await collection();await page.locator('.v2-library-folder').filter({hasText:'Forró'}).locator('[data-v2-folder-menu]').click();await page.waitForFunction(()=>document.getElementById('folder-action-menu')?.getAttribute('aria-busy')==='false');await page.locator('#folder-action-menu [data-folder-menu-action=play]').click();await page.waitForTimeout(100);await collection();
 assert.equal(await page.locator('.v2-library-folder.is-playing-source').count(),1);assert.match(await page.locator('.v2-library-folder.is-playing-source').textContent(),/Forró/);
 await page.locator('.v2-library-folder').filter({hasText:'Rock'}).locator('.v2-folder-open').click();await collection();assert.match(await page.locator('.v2-library-folder.is-playing-source').textContent(),/Forró/);
 await page.evaluate(()=>window.libraryAudioNode=document.getElementById('audio'));
 await page.locator('[data-v2-play=p1]').click();await page.waitForTimeout(120);assert.equal(await page.locator('.v2-library-folder.is-playing-source').count(),0);assert.equal(await page.locator('.v2-library-playlist.is-playing-source').getAttribute('data-source-id'),'p1');
 await page.locator('[data-v2-playlist=p2]').click();await collection();assert.equal(await page.locator('.v2-library-playlist.is-playing-source').getAttribute('data-source-id'),'p1','browsing a playlist cannot change the playing source');
 await page.locator('#play').click();await page.waitForTimeout(80);assert.equal(await page.locator('.is-playing-source').count(),0,'paused sources lose the playing border');await page.locator('#play').click();await page.waitForTimeout(80);assert.equal(await page.locator('.v2-library-playlist.is-playing-source').getAttribute('data-source-id'),'p1');
 // Favorite preference and real playlist edits survive reload without changing audio files.
 await page.locator('[data-collection=playlists]').click();await page.locator('[data-v2-playlist-star=p3]').click();await collection();assert.equal(await page.locator('.v2-library-playlist').count(),4);
 await page.locator('[data-v2-edit=p3]').click();await page.locator('#playlist-name').fill('Estudos novos');await page.locator('#save-playlist').click();await page.waitForTimeout(120);await collection();assert.match(await page.locator('#library-v2-playlists').textContent(),/Estudos novos/);
 await page.locator('[data-v2-create]').click();await page.locator('#playlist-name').fill('Nova seleção');await page.locator('[data-pick-track=qa-0]').check();await page.locator('#save-playlist').click();await page.waitForTimeout(100);assert.match(await page.locator('#playlist-detail-name').textContent(),/Nova seleção/);await collection();
 assert.equal(await page.evaluate(()=>window.libraryAudioNode===document.getElementById('audio')),true,'library actions keep the existing media node');
 await page.reload();await page.waitForFunction(()=>!!window.__ondaNativeState);await page.waitForTimeout(250);await collection();assert.match(await page.locator('#library-v2-playlists').textContent(),/Estudos novos/);assert.equal(await page.locator('.v2-library-playlist.is-playing-source').getAttribute('data-source-id'),'p1','source restored only for the matching queue');
 // Themes, responsive geometry and light motion settings.
 for(const size of [{width:390,height:844},{width:844,height:390},{width:320,height:740},{width:740,height:320}])for(const theme of ['dark','classic','light']){
  await page.setViewportSize(size);await page.evaluate(t=>{const s=document.getElementById('settings-theme');s.value=t;s.dispatchEvent(new Event('change'));},theme);await collection();await page.evaluate(()=>window.scrollTo({top:0,behavior:'instant'}));
  assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true,'no horizontal overflow');
  for(const r of await page.locator('.v2-folder-actions button,.v2-playlist-play,.v2-playlist-more').evaluateAll(items=>items.map(e=>e.getBoundingClientRect().toJSON())))assert.ok(r.width>=44&&r.height>=44,'44px touch targets');
  await page.screenshot({path:path.join(out,`library-${theme}-${size.width}.png`),fullPage:true});
  await page.locator('.collection-row[data-collection=all]').click();assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true,'song controls fit this viewport');await collection();
 }
 await page.emulateMedia({reducedMotion:'reduce'});assert.equal(await page.locator('.v2-library-folder').first().evaluate(e=>getComputedStyle(e).animationName),'none');
 // Unstar uses existing folder APIs and keeps every audio record.
 await page.setViewportSize({width:390,height:844});await page.locator('.v2-library-folder').filter({hasText:'Rock'}).locator('[data-v2-unstar-folder]').click();await page.waitForTimeout(100);assert.equal(await page.locator('.v2-library-folder').count(),1);
 const saved=await page.evaluate(()=>new Promise(resolve=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,q=db.transaction('tracks').objectStore('tracks').getAll();q.onsuccess=()=>{db.close();resolve(q.result);};};}));assert.equal(saved.filter(t=>t.id.startsWith('qa-')).length,12);assert.ok(saved.every(t=>!t.id.startsWith('qa-')||t.fileSize>=10000000));
 assert.deepEqual(errors,[]);console.log('Library V2 passed: all categories, real mosaics, favorite folders/playlists, exact playing-source borders, browsing isolation, restart, create/edit and 12 theme/viewport cases.');
 }catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
