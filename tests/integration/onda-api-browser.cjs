// Onda API UI and mixed queue; native transport and catalog responses are controlled doubles.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda-api-qa');fs.mkdirSync(out,{recursive:true});
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'};
const server=http.createServer((req,res)=>{const target=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(target)]||'application/octet-stream'});res.end(bytes);});});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']});
 const context=await browser.newContext({viewport:{width:360,height:800},hasTouch:true,isMobile:true,deviceScaleFactor:1});
 await context.addInitScript(()=>{
  localStorage.setItem('onda:profile',JSON.stringify({welcomed:true,name:'Jooj'}));localStorage.setItem('onda-launch-seen','1');
  if(!localStorage.getItem('onda:settings'))localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',glass:false,animations:false}));
  window.nativeCommands=[];window.nativePending={};
  window.OndaAndroid={version:()=> '0.1.0-alpha',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=> '{}',snapshot:()=> '{}',listeningHistory:()=> '{}',
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   command:json=>{const d=JSON.parse(json);nativeCommands.push(d);if(d.action==='play')setTimeout(()=>window.__ondaNativeState?.({id:d.track?.id,playing:true,position:20,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),20);},
   consumeNativeModes:()=>{const out=JSON.stringify(window.nativePending);window.nativePending={};return out;},pendingSleep:()=> 'null',
   scanMusic(){},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){},libraryStatus(){},readLyrics(){},saveLyrics(){},chooseLyrics(){}
  };
 });

 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));
 const mbid='550e8400-e29b-41d4-a716-446655440000';let unavailable=false;
 await page.route('**/online-catalog?**',async route=>{
  if(unavailable){await route.fulfill({status:503,json:{error:'Sem conexão com o catálogo.'}});return;}
  const p=new URL(route.request().url()).searchParams,op=p.get('op');let body;
  if(op==='search'&&p.get('kind')==='artist')body={artists:[{id:mbid,name:'Belchior',country:'BR'}],count:21};
  else if(op==='artist'||op==='search'&&p.get('kind')==='release-group')body={'release-groups':[{id:mbid,title:'Alucinação','artist-credit':[{name:'Belchior'}]}],'release-group-count':1};
  else if(op==='album'||op==='recording')body={releases:[{id:mbid,title:'Alucinação · edição 1976'}],'release-count':1};
  else if(op==='release')body={media:[{tracks:[{title:'Apenas um rapaz latino-americano',recording:{id:mbid,length:180000}}]}]};
  else body={recordings:[{id:mbid,title:'Apenas um rapaz latino-americano','artist-credit':[{name:'Belchior'}],length:180000}],count:1};
  await route.fulfill({json:body});
 });
 await page.goto('http://127.0.0.1:'+server.address().port);await page.waitForTimeout(700);
 await page.evaluate(async()=>{
  document.querySelector('dialog[open]')?.close();
  await new Promise((resolve,reject)=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,tx=db.transaction('tracks','readwrite');tx.objectStore('tracks').put({id:'test-flac',title:'Meu FLAC',artist:'Artista local',album:'Meu álbum',kind:'audio',format:'FLAC',mime:'audio/flac',nativeSource:{provider:'document',uri:'content://example/music'},addedAt:1,duration:120});tx.oncomplete=()=>{db.close();resolve();};tx.onerror=reject;};r.onerror=reject;});
 });
 await page.reload();await page.waitForTimeout(700);await page.evaluate(()=>document.querySelector('dialog[open]')?.close());
 await page.locator('#section-files').click();await page.locator('[data-track="test-flac"] .track-main[data-track-action="play"]').click();await page.waitForTimeout(100);
 assert.equal(await page.evaluate(()=>nativeCommands.filter(c=>c.action==='play').at(-1).track.id),'test-flac');
 const plays=await page.evaluate(()=>nativeCommands.filter(c=>c.action==='play').length);
 await page.locator('#section-online').click();assert.equal(await page.locator('#online-screen').isVisible(),true);
 await page.locator('[data-online-enqueue="online-moonlight-presto"]').click();
 assert.equal(await page.evaluate(()=>nativeCommands.filter(c=>c.action==='play').length),plays,'enqueue does not interrupt local audio');
 assert.equal(await page.evaluate(()=>nativeCommands.filter(c=>c.action==='queue').at(-1).queue.some(t=>t.online&&t.id==='online-moonlight-presto')),true);
 await page.locator('[data-online-play="online-moonlight-adagio"]').click();await page.waitForTimeout(100);
 const online=await page.evaluate(()=>nativeCommands.filter(c=>c.action==='play').at(-1).track);assert.equal(online.online,true);assert.equal(online.id,'online-moonlight-adagio');assert.equal(online.url,undefined);
 await page.reload();await page.waitForTimeout(700);assert.equal(await page.locator('#player-title').textContent(),'Sonata ao Luar · I. Adagio sostenuto');
 await page.locator('#section-files').click();assert.equal(await page.locator('#all-count').textContent(),'4','online tracks never become local files');
 assert.equal(await page.locator('[data-track="test-flac"]').count(),1);
 await page.locator('#section-online').click();await page.getByLabel('Pesquisar catálogo online').fill('Belchior');await page.locator('#online-screen form').evaluate(e=>e.requestSubmit());
 await page.locator('[data-online-detail="0"]').first().waitFor();assert.equal(await page.locator('[data-online-results] [data-online-play]').count(),0);
 await page.getByLabel('Tipo de pesquisa').selectOption('artist');await page.waitForFunction(()=>document.querySelector('[data-online-results] .online-title')?.textContent==='Belchior');await page.locator('[data-online-detail="0"]').first().click();
 await page.waitForFunction(()=>document.querySelector('[data-online-results]').textContent.includes('Alucinação'));
 await page.locator('[data-online-detail="0"]').first().click();await page.waitForFunction(()=>document.querySelector('[data-online-results]').textContent.includes('edição 1976'));
 await page.locator('[data-online-detail="0"]').first().click();await page.waitForFunction(()=>document.querySelector('[data-online-results]').textContent.includes('Apenas um rapaz'));
 await page.locator('[data-online-back]').click();await page.waitForFunction(()=>document.querySelector('[data-online-results]').textContent.includes('edição 1976'));
 unavailable=true;await page.locator('#online-screen form').evaluate(e=>e.requestSubmit());await page.locator('[data-online-retry]').waitFor();
 assert.match(await page.locator('[data-online-status]').textContent(),/Sem conexão/);unavailable=false;await page.locator('[data-online-retry]').click();await page.locator('[data-online-detail="0"]').first().waitFor();
 assert.equal(await page.locator('[data-online-next]').isVisible(),true);await page.locator('[data-online-next]').click();await page.waitForTimeout(100);assert.equal(await page.locator('[data-online-previous]').isVisible(),true);
 for(const width of [320,360,800,1280]){
  await page.setViewportSize({width,height:850});
  for(const theme of ['dark','light','amoled']){
   await page.locator('#section-settings').click();await page.locator('#settings-theme').selectOption(theme);await page.locator('#section-online').click();
   const overflow=await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth+1);assert.equal(overflow,false,`${width}/${theme} horizontal overflow`);
   await page.screenshot({path:path.join(out,`online-${width}-${theme}.png`),fullPage:true});
  }
 }
 await page.locator('#section-files').click();await page.locator('[data-track="test-flac"] .track-main[data-track-action="play"]').click();await page.waitForTimeout(100);
 assert.equal(await page.evaluate(()=>nativeCommands.filter(c=>c.action==='play').at(-1).track.id),'test-flac','return to local playback');
 assert.deepEqual(errors,[]);console.log('Onda API browser passed: catalog search/detail/pagination/errors, mixed queue, restart, local FLAC isolation and 12 theme/viewport layouts. Native audio is a double.');
 await browser.close();server.close();
})().catch(error=>{console.error(error);process.exit(1);});
