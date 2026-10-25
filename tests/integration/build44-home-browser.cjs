// Shipped shell in Chromium. Native storage, PCM and Media3 transport are explicit doubles.
const fs=require('node:fs'),http=require('node:http'),path=require('node:path'),assert=require('node:assert/strict');
const {chromium}=require('playwright');
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../docs/qa/build44');fs.mkdirSync(out,{recursive:true});
const shared=fs.readFileSync(path.join(__dirname,'beta10-screens-browser.cjs'),'utf8');
const init=shared.slice(shared.indexOf('function init(){'),shared.indexOf('\n(async()=>'));
const server=http.createServer((req,res)=>{const file=path.resolve(base,'.'+(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!file.startsWith(base+'/'))return res.writeHead(403).end();fs.readFile(file,(e,d)=>{if(e)return res.writeHead(404).end();res.setHeader('Content-Type',({'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'})[path.extname(file)]||'application/octet-stream');res.end(d);});});
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});
 const context=await browser.newContext({viewport:{width:390,height:844},isMobile:true,hasTouch:true,timezoneId:'America/Sao_Paulo'});
 await context.addInitScript({content:init+`\ninit();
 // The removed library bridge must not be required by any screen.
 for(const key of ['libraryStatus','configureLibrary','syncLibrary','cancelLibrarySync'])delete window.OndaAndroid[key];
 const send=(id,value)=>queueMicrotask(()=>window.__ondaExplorerEvent?.({requestId:id,...value}));
 window.testFolders=[{name:'Forró',pinned:true,location:{kind:'media',volume:'external_primary',path:'Music/Forro/'}}];
 window.OndaAndroid.explorerSavedFolders=(id,action,raw)=>{const item=JSON.parse(raw);if(action==='pin')window.testFolders=window.testFolders.map(f=>({...f,pinned:item.pinned}));send(id,{type:'done',folders:window.testFolders});};
 window.OndaAndroid.explorerRoots=id=>send(id,{type:'done',permitted:true,roots:[{name:'Armazenamento interno',location:{kind:'media',volume:'external_primary',path:''}}],folders:window.testFolders});
 window.OndaAndroid.explorerList=id=>send(id,{type:'done',items:[],complete:true});
 window.OndaAndroid.explorerPermission=id=>send(id,{type:'done',permitted:true});
 if(!localStorage.getItem('onda:settings'))localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',launchAnimation:false,iconCascade:false}));
 `});
 const p=await context.newPage(),errors=[];p.on('pageerror',e=>errors.push(e.stack));await p.goto('http://127.0.0.1:'+server.address().port);
 await p.waitForFunction(()=>!!window.OndaLabs);await p.waitForTimeout(200);
 assert.equal(await p.locator('#library,#library-tabs,#library-pins').count(),0);
 assert.equal(await p.locator('#home44-recent button').count(),0);
 assert.equal(await p.locator('#home44-count').textContent(),'Explore suas pastas para começar.');
 await p.screenshot({path:path.join(out,'home-empty.png')});
 // Fixture metadata exists only in this test; no demo cards are shipped to the user.
 await p.evaluate(()=>new Promise((resolve,reject)=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,tx=db.transaction(['tracks','playlists'],'readwrite');for(let i=0;i<6;i++)tx.objectStore('tracks').put({id:'qa-'+i,title:['Faixa de teste FLAC','Faixa de teste MP3','Seleção local','Gravação ao vivo','Instrumental','Última tocada'][i],artist:'Artista de teste',album:'Validação',kind:'audio',format:i%2?'MP3':'FLAC',duration:180,fileName:'test'+i+(i%2?'.mp3':'.flac'),nativeSource:{provider:'mediastore',uri:'content://media/external/audio/media/'+(100+i)},nativeArtwork:false,availability:'available'});
 tx.objectStore('playlists').put({id:'preserve-playlist',name:'Não apagar',trackIds:['qa-0','unknown-id'],createdAt:1,updatedAt:2});
 tx.oncomplete=()=>{db.close();localStorage.setItem('onda:profile',JSON.stringify({name:'Jooj',welcomed:true}));localStorage.setItem('onda:library-pins',JSON.stringify({track:'unknown-id'}));localStorage.setItem('onda:listening',JSON.stringify({entries:Object.fromEntries(Array.from({length:6},(_,i)=>['qa-'+i,{lastPlayed:1000-i,count:1}]))}));localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',currentId:'qa-0',queue:['qa-0','qa-1'],baseQueue:['qa-0','qa-1'],favorites:['qa-1','unknown-id'],autoAddDevice:false,launchAnimation:false,iconCascade:false}));resolve();};tx.onerror=()=>reject(tx.error);};}));
 await p.reload();await p.waitForFunction(()=>!!window.OndaLabs);await p.waitForFunction(()=>document.querySelectorAll('#home44-recent button').length===6);
 await p.waitForTimeout(200);await p.evaluate(()=>window.__ondaNativeState({id:'qa-0',playing:true,position:30,duration:180,volume:.75}));
 assert.match(await p.locator('#home44-greeting').textContent(),/Jooj/);assert.equal(await p.locator('#home44-count').textContent(),'6 músicas disponíveis');
 await p.locator('#home44-add').click();await p.locator('[data-pin-track="qa-0"]').click();assert.equal(await p.locator('.home44-pin:not(.home44-add)').count(),2);
 await p.waitForTimeout(250);await p.screenshot({path:path.join(out,'home-populated-test-data.png')});
 // Miniplayer, expanded player and navigation preserve the same media node/session.
 const media=await p.locator('#audio').elementHandle();await p.locator('#now-playing').click();await p.waitForSelector('#expanded-player.is-expanded');await p.waitForTimeout(500);
 await p.locator('#back-to-library').click();await p.waitForTimeout(500);
 for(const tab of ['files','folders','search','settings','home']){await p.locator('#section-'+tab).click();await p.waitForTimeout(100);assert.equal(await p.locator('body').getAttribute('data-section'),tab);}
 await p.locator('#section-files').click();assert.ok(await p.getByRole('heading',{name:'Uma nova biblioteca vem aí.'}).isVisible());await p.getByRole('button',{name:'Explorar pastas'}).click();assert.ok(await p.locator('#explorer-screen').isVisible());
 await p.locator('#section-search').click();await p.locator('#session-search').fill('MP3');assert.equal(await p.locator('#session-results button').count(),1);await p.locator('#session-results button').click();await p.waitForTimeout(100);
 const commands=await p.evaluate(()=>window.commands);assert.ok(commands.some(c=>c.action==='play'&&JSON.stringify(c).includes('qa-1')),'MP3 reference reaches native transport');
 await p.locator('#section-home').click();await p.locator('[data-home44-play="qa-0"]').click();await p.waitForTimeout(100);assert.ok((await p.evaluate(()=>window.commands)).some(c=>c.action==='play'&&JSON.stringify(c).includes('qa-0')),'FLAC reference reaches native transport');
 await p.locator('#home44-edit').click();await p.locator('[data-home44-pin="0"]').click();assert.equal(await p.locator('.home44-pin:not(.home44-add)').count(),1);await p.locator('#home44-edit').click();
 const layouts=[];
 for(const size of [{width:320,height:740},{width:390,height:844},{width:780,height:1000},{width:844,height:390}]){
  await p.setViewportSize(size);await p.waitForTimeout(100);
  for(const theme of ['dark','classic','light']){await p.evaluate(theme=>{const e=document.getElementById('settings-theme');e.value=theme;e.dispatchEvent(new Event('change'));},theme);await p.waitForTimeout(60);const layout=await p.evaluate(()=>({width:innerWidth,scroll:document.documentElement.scrollWidth,background:getComputedStyle(document.body).backgroundColor,cols:getComputedStyle(document.getElementById('home44-recent')).gridTemplateColumns}));assert.ok(layout.scroll<=layout.width+1,JSON.stringify({size,theme,layout}));assert.equal(layout.cols.split(' ').length,2);if(theme==='dark')assert.equal(layout.background,'rgb(0, 0, 0)');layouts.push({size,theme,...layout});}
 }
 assert.ok(await media.evaluate(n=>n===document.getElementById('audio')));
 const saved=await p.evaluate(()=>({settings:JSON.parse(localStorage.getItem('onda:settings')),pins:localStorage.getItem('onda:library-pins')}));assert.deepEqual(saved.settings.favorites,['qa-1','unknown-id']);assert.equal(saved.settings.autoAddDevice,false);assert.equal(saved.pins,'{"track":"unknown-id"}');
 const records=await p.evaluate(()=>new Promise((resolve,reject)=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,tx=db.transaction('playlists');const q=tx.objectStore('playlists').get('preserve-playlist');tx.oncomplete=()=>{db.close();resolve(q.result);};tx.onerror=()=>reject(tx.error);};}));assert.deepEqual(records.trackIds,['qa-0','unknown-id']);
 assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'browser-results.json'),JSON.stringify({browser:browser.version(),nativeTransport:'mocked',layouts,checks:['empty Home','real record grid','Home pins','library reconstruction','Explorer navigation','MP3 and FLAC command routing','expanded player','same media node','three themes','persistent playlists/favorites/old pins'],errors},null,2));console.log('Build 44 browser checks passed; native audio remains a separate validation.');
 }finally{await browser?.close();server.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
