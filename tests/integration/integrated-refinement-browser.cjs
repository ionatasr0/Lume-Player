// Real WebView shell; Compose and Android storage/transport are verified separately in native tests.
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const root=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-integrated-qa';fs.mkdirSync(out,{recursive:true});
const shared=fs.readFileSync(path.join(__dirname,'beta10-screens-browser.cjs'),'utf8'),init=shared.slice(shared.indexOf('function init(){'),shared.indexOf('\n(async()=>'));
function integratedDouble(){
 const bridge=window.OndaAndroid;window.overviewMessages=[];window.miniDecisions=[];window.folderMenus=[];window.ambientRequests=[];
 bridge.libraryMode=()=>JSON.stringify({configured:true,mode:'manual'});bridge.configureCatalogDiscovery=()=>{};
 bridge.libraryOverview=raw=>overviewMessages.push(JSON.parse(raw));bridge.showLibraryMode=()=>{window.modeRequested=true;};bridge.showFolderActions=raw=>folderMenus.push(JSON.parse(raw));
 bridge.miniGesture=(dx,dy,elapsed,width)=>{miniDecisions.push({dx,dy,elapsed,width});if(Math.abs(dx)>Math.abs(dy)*1.3&&Math.abs(dx)>48)return dx<0?'next':'previous';if(Math.abs(dy)>72)return dy>0?'hide':'expand';return '';};
 bridge.prepareAmbient=(requestId,data)=>{ambientRequests.push({requestId,data});setTimeout(()=>__ondaAmbientResult?.({requestId,url:data,rgb:[200,40,40]}),3);};bridge.cancelAmbient=()=>{};
 const command=bridge.command;bridge.command=raw=>{command(raw);const d=JSON.parse(raw);if(d.action==='play')setTimeout(()=>__ondaNativeState?.({id:d.track.id,playing:true,position:0,duration:180,volume:.7,queue:d.queue}),0);};
}
const server=http.createServer((req,res)=>{const file=path.resolve(root,'.'+(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!file.startsWith(root+'/'))return res.writeHead(403).end();fs.readFile(file,(err,data)=>{if(err)return res.writeHead(404).end();res.setHeader('Content-Type',{'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png'}[path.extname(file)]||'application/octet-stream');res.end(data);});});
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});const context=await browser.newContext({viewport:{width:390,height:844},isMobile:true,hasTouch:true});
 await context.addInitScript({content:init+'\ninit();('+integratedDouble+')();'});const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));const url=`http://127.0.0.1:${server.address().port}`;await page.goto(url);await page.waitForFunction(()=>!!window.__ondaNativeState);
 await page.evaluate(async()=>{
  const colors=['red','blue','green'];const covers=await Promise.all(colors.map(color=>new Promise(resolve=>{const c=document.createElement('canvas');c.width=c.height=32;const p=c.getContext('2d');p.fillStyle=color;p.fillRect(0,0,32,32);c.toBlob(resolve,'image/png');})));
  const r=indexedDB.open('onda-music',2),db=await new Promise(resolve=>r.onsuccess=()=>resolve(r.result));const tx=db.transaction(['tracks','playlists'],'readwrite');
  for(let i=0;i<3;i++)tx.objectStore('tracks').put({id:['a','b','c'][i],title:'Faixa '+['a','b','c'][i],artist:'Onda',album:'Teste',duration:180,kind:'audio',format:i?'MP3':'FLAC',fileName:i+'.mp3',fileSize:1000,storageVersion:3,tagVersion:2,nativeSource:{provider:'mediastore',uri:'content://media/external/audio/media/'+i},cover:covers[i],availability:'available'});
  tx.objectStore('playlists').put({id:'playlist-keep',name:'Minha playlist',trackIds:['a','b','c'],createdAt:1,updatedAt:1});await new Promise(resolve=>tx.oncomplete=resolve);db.close();
  const settings=JSON.parse(localStorage.getItem('onda:settings'));Object.assign(settings,{currentId:'b',queue:['a','b','c'],baseQueue:['a','b','c']});localStorage.setItem('onda:settings',JSON.stringify(settings));
 });
 await page.reload();await page.waitForFunction(()=>document.getElementById('player-title').textContent==='Faixa b');await page.evaluate(()=>{document.querySelectorAll('dialog[open]').forEach(d=>d.close());__ondaNativeState({id:'b',playing:false,position:0,duration:180,volume:.7,queue:[{id:'a'},{id:'b'},{id:'c'}]});});
 const navigationBefore=await page.locator('#onda-navigation').innerHTML();
 async function swipe(dx,dy){await page.locator('#player-title').evaluate((node,{dx,dy})=>{
  const r=node.getBoundingClientRect(),x=r.x+Math.min(r.width/2,80),y=r.y+r.height/2;
  node.dispatchEvent(new PointerEvent('pointerdown',{bubbles:true,pointerId:7,isPrimary:true,clientX:x,clientY:y,button:0,pointerType:'touch'}));node.dispatchEvent(new PointerEvent('pointermove',{bubbles:true,pointerId:7,isPrimary:true,clientX:x+dx,clientY:y+dy,pointerType:'touch'}));node.dispatchEvent(new PointerEvent('pointerup',{bubbles:true,pointerId:7,isPrimary:true,clientX:x+dx,clientY:y+dy,pointerType:'touch'}));
 },{dx,dy});await page.waitForTimeout(100);}
 await swipe(110,0);await page.waitForFunction(()=>document.getElementById('player-title').textContent==='Faixa a');assert.equal(await page.evaluate(()=>commands.filter(c=>c.action==='play').length),1,'one gesture produces exactly one play');
 await swipe(-110,0);await page.waitForFunction(()=>document.getElementById('player-title').textContent==='Faixa b');assert.equal(await page.evaluate(()=>miniDecisions.length),2);
 const plays=await page.evaluate(()=>commands.filter(c=>c.action==='play').length);await swipe(0,110);assert.equal(await page.locator('#collapsed-player').isVisible(),true);assert.equal(await page.evaluate(()=>commands.filter(c=>c.action==='play').length),plays,'hiding does not change audio');
 await page.locator('#collapsed-player').click();await page.waitForTimeout(120);await page.locator('.now-playing-text').click();await page.waitForFunction(()=>document.getElementById('expanded-player').classList.contains('is-expanded'));
 for(const size of [{width:390,height:844},{width:844,height:390},{width:320,height:740}]){
  await page.setViewportSize(size);await page.waitForTimeout(200);
  assert.equal(await page.locator('.expanded-bottom-tools>button:visible').count(),4);
  const controls=await page.locator('.expanded-bottom-tools>button').evaluateAll(buttons=>buttons.map(b=>({label:b.getAttribute('aria-label'),text:b.textContent.trim(),height:b.getBoundingClientRect().height,width:b.getBoundingClientRect().width})));
  assert.ok(controls.every(b=>b.label&&b.text===''&&b.height>=44&&b.width>=44));await page.screenshot({path:path.join(out,'icons-'+size.width+'.png')});
 }
 await page.setViewportSize({width:390,height:844});await page.waitForFunction(()=>ambientRequests.length>0&&document.querySelector('.ambient-layer.is-visible')?.style.backgroundImage.includes('data:image/'));
 await page.locator('#back-to-library').click();await page.locator('#onda-navigation [data-section="files"]').click();await page.waitForFunction(()=>overviewMessages.some(m=>m.visible&&m.playlists.some(p=>p.id==='playlist-keep')));
 const overview=await page.evaluate(()=>overviewMessages.filter(m=>m.visible).at(-1));assert.ok(overview.rect.height>100&&overview.rect.top>=0);
 await page.evaluate(()=>{document.getElementById('player-bar').hidden=true;dispatchEvent(new Event('resize'));});await page.waitForTimeout(80);
 const bounds=await page.evaluate(()=>({native:overviewMessages.filter(m=>m.visible).at(-1).rect,navigation:document.getElementById('onda-navigation').getBoundingClientRect().top}));assert.ok(bounds.native.top+bounds.native.height<=bounds.navigation,'Compose surface leaves the main navigation reachable even without a miniplayer');assert.equal(overview.playlists[0].name,'Minha playlist');assert.equal(await page.locator('[data-collection="videos"]').count(),0);
 await page.evaluate(()=>__ondaIntegratedEvent({type:'navigate',item:{filter:'all'}}));await page.waitForFunction(()=>overviewMessages.at(-1).visible===false);
 await page.evaluate(()=>document.getElementById('video-add').click());assert.equal(await page.locator('#video-browser').isVisible(),false);
 const navAfter=await page.locator('#onda-navigation').evaluate(n=>[...n.querySelectorAll('[data-section]')].map(b=>b.dataset.section));assert.deepEqual(navAfter,['home','folders','files','settings','search']);
 assert.deepEqual(errors,[]);console.log('Integrated browser passed: native overview projection, playlist IDs, single mini-player gesture owner, previous/next/hide, four accessible icon controls, native ambient bridge, retired videos and unchanged main navigation. Native components use separate Robolectric tests.');
 }catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
