// Onda 0.14.2.4 — Início (playlists em fileira, Últimas tocadas em duas colunas) e a correção de
// "música removida volta (sem capa)". A atualização da biblioteca do Android é dublê.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda01424-qa');fs.mkdirSync(out,{recursive:true});
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'};
const server=http.createServer((req,res)=>{const target=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(target)]||'application/octet-stream'});res.end(bytes);});});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']});
 const context=await browser.newContext({viewport:{width:360,height:800},hasTouch:true,isMobile:true,deviceScaleFactor:1});
 await context.addInitScript(()=>{
  localStorage.setItem('onda:profile',JSON.stringify({welcomed:true,name:'Jooj'}));localStorage.setItem('onda-launch-seen','1');
  if(!localStorage.getItem('onda:settings'))localStorage.setItem('onda:settings',JSON.stringify({theme:'light',glass:false,animations:false}));
  const now=Date.now();
  if(!localStorage.getItem('onda:listening'))localStorage.setItem('onda:listening',JSON.stringify({version:1,entries:{'demo-horizonte':{lastPlayed:now-1000,count:3},'demo-orbita':{lastPlayed:now-2000,count:2},'demo-mare':{lastPlayed:now-3000,count:1},'lib-a':{lastPlayed:now,count:5}}}));
  // A pasta autorizada sempre devolve a mesma música (como no aparelho: o arquivo continua lá).
  const folder={uri:'content://tree/music',name:'Music',state:'available',error:'',count:1,lastScan:now};
  const status=()=>({folders:[folder],automatic:true,recursive:true,lastSync:now,lastAttempt:now,count:1,busy:false,interval:0});
  const entry={id:'lib-a',title:'Life Goes On',artist:'BTS',album:'BE',duration:207,kind:'audio',format:'MP3',contentHash:'hash-life-goes-on',fileName:'Life Goes On.mp3',nativeSource:{provider:'document-tree',uri:'content://tree/music/document/primary%3AMusic%2FLife.mp3',documentId:'primary:Music/Life.mp3'},nativeArtwork:'',storageLabel:'Armazenamento interno'};
  const emit=m=>setTimeout(()=>window.__ondaLibraryEvent?.(m),10);
  window.syncs=0;window.removedNative=[];
  window.OndaAndroid={version:()=>'0.14.2.4',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=>'{}',snapshot:()=>'{}',listeningHistory:()=>'{}',command(){},consumeNativeModes:()=>'{}',pendingSleep:()=>'null',playbackSpeed:()=>1,
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   libraryStatus:id=>emit({requestId:id,type:'done',status:status()}),configureLibrary:id=>emit({requestId:id,type:'done',status:status()}),
   syncLibrary:id=>{syncs++;emit({requestId:id,type:'batch',items:[{...entry}]});setTimeout(()=>emit({requestId:id,type:'done',status:status(),examined:1,reused:0,changed:1,errors:0}),20);},
   cancelLibrarySync(){},removeTrack:id=>removedNative.push(id),
   scanMusic(){},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){},readLyrics(){},saveLyrics(){},chooseLyrics(){}};
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));
 const shot=name=>page.screenshot({path:path.join(out,name+'.png'),fullPage:false});
 const closeDialogs=()=>page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 const inLibrary=()=>page.evaluate(()=>!!document.querySelector('[data-track="lib-a"]')||[...document.querySelectorAll('#home-recent [data-recent-track]')].some(e=>e.dataset.recentTrack==='lib-a'));
 const syncNow=async()=>{const before=await page.evaluate(()=>syncs);await page.evaluate(()=>document.getElementById('library-engine-sync').click());await page.waitForFunction(n=>syncs>n,before);await page.waitForTimeout(400);};
 await page.goto('http://127.0.0.1:'+server.address().port);await page.waitForTimeout(800);await closeDialogs();
 if(!(await inLibrary()))await syncNow();
 assert.equal(await inLibrary(),true,'a pasta trouxe a música');

 // Início: sem os cartões grandes de playlist/artista; Labs/Sua Onda → playlists → Últimas tocadas.
 assert.equal(await page.locator('#home-favorite-playlist,#home-favorite-artist,.highlight-card').count(),0,'cartões grandes saíram');
 const order=await page.evaluate(()=>['home-cards','home-playlists','home-recent'].map(id=>document.getElementById(id).getBoundingClientRect().top));
 assert.ok(order[0]<order[1]&&order[1]<order[2],'Labs → playlists → Últimas tocadas');
 assert.equal(await page.locator('#home-playlists-title').innerText(),'Suas playlists favoritas');
 assert.match(await page.locator('#home-playlists .home-playlist-new').innerText(),/Crie sua primeira/);
 // Últimas tocadas: duas colunas, sem o botão de play ocupando a direita.
 const recent=await page.evaluate(()=>[...document.querySelectorAll('#home-recent .recent-card')].slice(0,4).map(e=>{const r=e.getBoundingClientRect();return {left:Math.round(r.left),top:Math.round(r.top),right:r.right,play:getComputedStyle(e.querySelector('svg')).display};}));
 assert.ok(recent.length>=4);assert.equal(recent[0].top,recent[1].top,'duas por linha');assert.ok(recent[1].left>recent[0].left);
 assert.equal(recent[2].left,recent[0].left);for(const r of recent){assert.equal(r.play,'none');assert.ok(r.right<=361);}
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth),360,'sem rolagem lateral');
 await page.evaluate(()=>document.getElementById('home-playlists').scrollIntoView({block:'start'}));await page.waitForTimeout(150);await shot('12-home-playlists-recent');

 // Remover a música da biblioteca.
 await page.locator('#section-files').click();await page.evaluate(()=>document.getElementById('tab-all').click());await page.waitForTimeout(250);
 await page.evaluate(()=>document.querySelector('[data-track="lib-a"] [data-track-action=menu]').click());await page.waitForTimeout(150);
 await page.locator('#menu-remove-track').click();await page.waitForTimeout(150);await page.locator('#confirm-remove').click();await page.waitForTimeout(300);
 assert.equal(await inLibrary(),false,'saiu da biblioteca');assert.deepEqual(await page.evaluate(()=>removedNative),['lib-a']);
 assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:removed')).map(x=>x.contentHash).join()),'hash-life-goes-on');
 // A atualização da pasta acha o arquivo de novo… e ele NÃO volta (nem ao reabrir o app).
 await syncNow();assert.equal(await inLibrary(),false,'não volta na atualização das pastas');
 await page.reload();await page.waitForTimeout(900);await closeDialogs();await syncNow();
 assert.equal(await inLibrary(),false,'não volta ao reabrir o app');
 // Configurações → Músicas removidas: traz de volta.
 await page.locator('#section-settings').click();await page.waitForTimeout(250);
 assert.match(await page.locator('#settings-removed').innerText(),/1 música não volta/);await shot('13-settings-removed');
 const before=await page.evaluate(()=>syncs);await page.locator('#settings-removed').click();await page.waitForFunction(n=>syncs>n,before);await page.waitForTimeout(400);
 assert.equal(await page.locator('#settings-removed').isHidden(),true);assert.equal(await inLibrary(),true,'voltou quando pedido');

 // Capa que não carrega vira capa neutra (sem ícone quebrado).
 const fallback=await page.evaluate(()=>new Promise(resolve=>{const img=document.createElement('img');img.src='/nao-existe.jpg';img.onload=()=>resolve(img.getAttribute('src'));document.getElementById('home-recent').append(img);setTimeout(()=>resolve(img.getAttribute('src')),1500);}));
 assert.equal(fallback,'assets/local-orbita.svg');
 assert.deepEqual(errors,[],'sem erros na página');
 await browser.close();server.close();console.log('onda 0.14.2.4 home QA passed: playlists em fileira, Últimas tocadas em duas colunas, removida não volta (pastas e reabrir), restaurar nas Configurações, capa reserva');
})().catch(error=>{console.error(error);process.exit(1);});
