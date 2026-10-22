// Onda 0.14.15.2 — abertura no primeiro quadro, deslizar entre telas acompanhando o dedo, capa menor com nome
// rolante, Vídeos na biblioteca com o player de vídeo e "Abrir com Onda" (áudio e vídeo). Ponte Android é dublê.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda014152-qa');fs.mkdirSync(out,{recursive:true});
const videoFile=path.resolve(__dirname,'../fixtures/onda-test-video.webm'),videoBytes=fs.readFileSync(videoFile);
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'};
const server=http.createServer((req,res)=>{
  const url=decodeURIComponent(req.url.split('?')[0]);
  // O nativo serve o vídeo com Range (NativeMediaStream); aqui o dublê faz o mesmo com um WebM pequeno.
  if(url.startsWith('/native-media/')){
    const range=/bytes=(\d+)-(\d*)/.exec(req.headers.range||''),size=videoBytes.length;
    if(range){const start=+range[1],end=range[2]?Math.min(+range[2],size-1):size-1;res.writeHead(206,{'Content-Type':'video/webm','Accept-Ranges':'bytes','Content-Range':`bytes ${start}-${end}/${size}`,'Content-Length':end-start+1});res.end(videoBytes.subarray(start,end+1));}
    else{res.writeHead(200,{'Content-Type':'video/webm','Accept-Ranges':'bytes','Content-Length':size});res.end(videoBytes);}
    return;
  }
  if(url.startsWith('/native-thumb/')){res.writeHead(200,{'Content-Type':'image/svg+xml'});res.end(fs.readFileSync(path.join(base,'assets/local-video.svg')));return;}
  const target=path.resolve(base,'.'+(url==='/'?'/index.html':url));if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}
  fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(target)]||'application/octet-stream'});res.end(bytes);});
});
const LONG='Shine On You Crazy Diamond (Pts. 1-5) [2011 Remastered Version]';
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist','--autoplay-policy=no-user-gesture-required']});
 const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true,deviceScaleFactor:1});
 await context.addInitScript(()=>{
  localStorage.setItem('onda:profile',JSON.stringify({welcomed:true,name:'Jooj'}));
  if(!localStorage.getItem('onda:settings'))localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',themeVersion:2,glass:false,animations:true}));
  window.bridgeCalls=[];window.extPending=null;
  window.nativeState={id:'long',playing:false,position:10,duration:813,volume:.75,muted:false,repeat:'off',queue:[{id:'long'}]};
  window.OndaAndroid={version:()=>'0.14.15.2',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=>'{}',snapshot:()=>JSON.stringify(nativeState),listeningHistory:()=>'{}',
   command:json=>bridgeCalls.push(['command',JSON.parse(json).action]),consumeNativeModes:()=>'{}',pendingSleep:()=>'null',playbackSpeed:()=>1,
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   consumeExternalOpen:()=>{const v=window.extPending;window.extPending=null;return v?JSON.stringify(v):'';},
   videoMode:on=>bridgeCalls.push(['videoMode',on]),videoOrientation:mode=>bridgeCalls.push(['videoOrientation',mode]),removeTrack:id=>bridgeCalls.push(['removeTrack',id]),
   scanMusic(){},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){},libraryStatus(){},readLyrics(){},saveLyrics(){},chooseLyrics(){}};
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));
 const shot=name=>page.screenshot({path:path.join(out,name+'.png')});
 const closeDialogs=()=>page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 const click=s=>page.evaluate(s=>document.querySelector(s).click(),s);
 const url='http://127.0.0.1:'+server.address().port;

 // Abertura: começa já no primeiro quadro (antes do app carregar) e sai sozinha.
 await page.goto(url);
 assert.ok(await page.evaluate(()=>Number.isFinite(window.__ondaLaunchStartedAt)),'abertura começou cedo');
 assert.equal(await page.evaluate(()=>document.getElementById('launch-intro').open),true);
 assert.ok(await page.locator('.launch-brand svg path').evaluate(e=>e.getAnimations().length)>0,'a onda se desenha');
 await page.locator('#launch-intro[open]').waitFor({state:'hidden',timeout:3000});

 // Biblioteca no banco: uma música de nome longo e um vídeo (referências do Android).
 await page.evaluate(t=>new Promise(r=>{const q=indexedDB.open('onda-music',2);q.onsuccess=()=>{const tx=q.result.transaction('tracks','readwrite'),s=tx.objectStore('tracks');
   s.put({id:'long',title:t,artist:'Pink Floyd',album:'Wish You Were Here',fileName:'x.flac',kind:'audio',format:'FLAC',mime:'audio/flac',fileSize:1234,lastModified:10,nativeFormatVersion:1,nativeSource:{provider:'document-tree',uri:'content://sd/Music/a',treeUri:'content://sd/Music'},storageVersion:3,duration:813});
   s.put({id:'video-a',title:'Show na praia',fileName:'show.mp4',kind:'video',format:'MP4',mime:'video/mp4',fileSize:15000000,duration:14,addedAt:5,nativeSource:{provider:'document',uri:'content://docs/show.mp4'},storageVersion:3});
   tx.oncomplete=()=>r();};}),LONG);
 const s=JSON.parse(await page.evaluate(()=>localStorage.getItem('onda:settings')));Object.assign(s,{animations:false,currentId:'long',queue:['long'],baseQueue:['long']});
 await page.evaluate(v=>localStorage.setItem('onda:settings',v),JSON.stringify(s));
 await page.reload();await page.waitForTimeout(1200);await closeDialogs();
 assert.equal(await page.evaluate(()=>document.querySelector('[data-track="video-a"]')),null,'vídeo não entra na lista de músicas');

 // Deslizar no Início: a tela acompanha o dedo e troca para a Biblioteca / Configurações.
 const cdp=await context.newCDPSession(page);
 const touch=async(type,x,y)=>cdp.send('Input.dispatchTouchEvent',{type,touchPoints:type==='touchEnd'?[]:[{x,y}]});
 const swipe=async(from,to,{peek=false,y=520}={})=>{await touch('touchStart',from,y);const steps=8;let mid=null;for(let i=1;i<=steps;i++){await touch('touchMove',from+(to-from)*i/steps,y);if(i===steps/2&&peek)mid=await page.evaluate(()=>document.getElementById('home-screen').style.transform);}await touch('touchEnd');await page.waitForTimeout(450);return mid;};
 const active=()=>page.evaluate(()=>['settings','home','files'].find(id=>!document.getElementById(id==='files'?'files-screen':id+'-screen').hidden));
 assert.equal(await active(),'home');
 const mid=await swipe(320,90,{peek:true});
 assert.match(mid||'',/translateX\(-\d/,'a tela segue o dedo');
 assert.equal(await active(),'files','deslizar para a esquerda abre a Biblioteca');
 await swipe(80,320);assert.equal(await active(),'home');
 await swipe(80,320);assert.equal(await active(),'settings','para a direita abre as Configurações');
 assert.equal(await page.evaluate(()=>document.getElementById('settings-screen').style.transform),'','sem sobra de arrasto');
 await swipe(300,270,{y:170});assert.equal(await active(),'settings','arrasto curto volta para o lugar');
 await swipe(320,90,{y:170});assert.equal(await active(),'home','controles das Configurações não atrapalham no título');

 // Player: capa menor e nome numa linha que rola (o texto do elemento continua o nome uma vez só).
 await page.evaluate(()=>{const s=JSON.parse(localStorage.getItem('onda:settings'));s.animations=true;localStorage.setItem('onda:settings',JSON.stringify(s));});
 await page.reload();await page.locator('#launch-intro[open]').waitFor({state:'hidden',timeout:3000}).catch(()=>{});await page.waitForTimeout(600);await closeDialogs();
 await page.evaluate(()=>document.querySelector('#player .player-art-button, .player-art-button')?.click());await page.waitForTimeout(700);
 if(!(await page.evaluate(()=>document.getElementById('expanded-player').classList.contains('is-expanded'))))await page.evaluate(()=>document.querySelector('[data-expand-player],#expand-player,.now-playing')?.click());
 await page.waitForFunction(()=>document.getElementById('expanded-player').classList.contains('is-expanded'),null,{timeout:3000});await page.waitForTimeout(600);
 const title=await page.evaluate(()=>{const h=document.getElementById('expanded-title'),r=h.getBoundingClientRect();return {text:h.textContent,over:h.classList.contains('is-overflowing'),height:Math.round(r.height),inner:h.querySelector('.marquee-inner')?.dataset.text};});
 assert.equal(title.text,LONG,'texto do título intacto');assert.equal(title.over,true,'nome longo rola');assert.equal(title.inner,LONG);assert.ok(title.height<50,'uma linha só');
 const art=await page.evaluate(()=>{const a=document.getElementById('media-stage').getBoundingClientRect(),p=document.querySelector('#expanded-player .expanded-details').getBoundingClientRect();return {a:a.width,p:p.width};});
 assert.ok(art.a<=art.p*.81,'capa menor que a largura do conteúdo');
 await page.waitForTimeout(2200);
 assert.ok(await page.evaluate(()=>document.querySelector('#expanded-title .marquee-inner').getAnimations().length)>0,'começou a rolar');await shot('01-nome-rolante');
 await page.evaluate(()=>document.getElementById('back-to-library').click());await page.waitForTimeout(500);

 // Biblioteca → Vídeos → player de vídeo.
 await page.locator('#section-files').click();await page.waitForTimeout(300);
 assert.equal(await page.locator('#collection-videos').innerText(),'1');
 await click('[data-collection=videos]');await page.waitForTimeout(300);
 assert.equal(await page.locator('#video-grid .video-card').count(),1);assert.equal(await page.locator('#track-table').isHidden(),true);
 assert.match(await page.locator('#video-grid .video-card small').innerText(),/0:14 · MP4 · 14,3 MB/);
 await shot('02-videos');
 await click('[data-open-video="video-a"]');
 await page.waitForFunction(()=>{const v=document.querySelector('#video-player video');return document.getElementById('video-player').open&&v.currentTime>0.3;},null,{timeout:8000});
 assert.deepEqual(await page.evaluate(()=>bridgeCalls.filter(c=>c[0]==='videoMode')),[['videoMode',true]],'tela cheia e tela acesa');
 assert.equal(await page.locator('.vp-title').innerText(),'Show na praia');
 await click('[data-vp=speed]');assert.equal(await page.locator('[data-vp=speed]').innerText(),'1,25×');
 assert.equal(await page.evaluate(()=>document.querySelector('#video-player video').playbackRate),1.25);
 const before=await page.evaluate(()=>document.querySelector('#video-player video').currentTime);await click('[data-vp=fwd10]');
 assert.ok(await page.evaluate(b=>document.querySelector('#video-player video').currentTime>=Math.min(b+9,13),before),'avança 10 s');
 await click('[data-vp=rotate]');assert.deepEqual(await page.evaluate(()=>bridgeCalls.find(c=>c[0]==='videoOrientation')),['videoOrientation','landscape']);
 await click('[data-vp=fit]');assert.equal(await page.evaluate(()=>document.getElementById('video-player').classList.contains('is-fill')),true);
 await page.evaluate(()=>{const v=document.querySelector('#video-player video');v.pause();v.currentTime=7;});await page.waitForTimeout(300);await shot('03-player-video');
 await click('[data-vp=close]');await page.waitForTimeout(200);
 assert.equal(await page.evaluate(()=>document.getElementById('video-player').open),false);
 assert.deepEqual(await page.evaluate(()=>bridgeCalls.filter(c=>c[0]==='videoMode').map(c=>c[1])),[true,false]);
 assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:video-positions'))['video-a'].t),7,'lembra onde parou');
 // Reabrir continua de onde parou.
 await click('[data-open-video="video-a"]');await page.waitForFunction(()=>document.querySelector('#video-player video').currentTime>=6.5,null,{timeout:8000});await closeDialogs();await page.waitForTimeout(200);
 // Tirar do Onda.
 await click('[data-video-menu="video-a"]');await click('[data-remove-video="video-a"]');await page.waitForTimeout(300);
 assert.equal(await page.locator('#video-grid .video-card').count(),0);
 assert.equal(await page.evaluate(()=>new Promise(r=>{const q=indexedDB.open('onda-music',2);q.onsuccess=()=>{const g=q.result.transaction('tracks').objectStore('tracks').get('video-a');g.onsuccess=()=>r(g.result===undefined);};})),true,'saiu do banco');

 // Abrir com Onda: áudio de outro app toca no player e não entra na biblioteca.
 await page.evaluate(()=>{window.extPending={id:'ext-0011223344556677aabb',title:'Miss You Love',artist:'Silverchair',album:'',duration:241,fileName:'Silverchair - Miss You Love.flac',fileSize:28000000,mime:'audio/flac',kind:'audio',format:'FLAC',external:true,hasArt:false};window.__ondaExternalOpen();});
 await page.waitForFunction(()=>document.getElementById('expanded-player').classList.contains('is-expanded'),null,{timeout:3000});
 assert.equal(await page.locator('#expanded-title').textContent(),'Miss You Love');
 await page.evaluate(()=>document.getElementById('back-to-library').click());await page.waitForTimeout(400);
 await page.evaluate(()=>document.getElementById('library-back').click());await click('[data-collection=all]');await page.waitForTimeout(300);
 assert.equal(await page.evaluate(()=>document.querySelector('[data-track="ext-0011223344556677aabb"]')),null,'fora da biblioteca');
 // E vídeo de outro app abre direto no player de vídeo.
 await page.evaluate(()=>{window.extPending={id:'ext-99aa',title:'Vídeo do grupo',fileName:'video.mp4',duration:14,fileSize:900000,mime:'video/mp4',kind:'video',format:'MP4',external:true};window.__ondaExternalOpen();});
 await page.waitForFunction(()=>document.getElementById('video-player').open,null,{timeout:3000});
 assert.equal(await page.locator('.vp-title').innerText(),'Vídeo do grupo');await closeDialogs();
 // Erro do Android vira aviso, sem quebrar nada.
 await page.evaluate(()=>{window.extPending={error:'Não foi possível abrir este arquivo.'};window.__ondaExternalOpen();});await page.waitForTimeout(200);

 assert.deepEqual(errors,[],'sem erros na página');
 await browser.close();server.close();console.log('Onda 0.14.15.2 browser QA passed: abertura no primeiro quadro, deslizar acompanhando o dedo (Biblioteca/Configurações, volta no arrasto curto), capa menor e nome rolante, Vídeos (lista, player com velocidade/±10 s/girar/preencher, continua de onde parou, tirar do Onda), Abrir com Onda (áudio fora da biblioteca, vídeo no player).');
})().catch(error=>{console.error(error);process.exit(1);});
