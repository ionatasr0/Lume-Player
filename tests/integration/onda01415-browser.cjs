// Onda 0.14.15.1 — Mais tocadas (3 linhas), biblioteca sem Atividade recente, Seus fixados (fixar, tocar, guardar,
// desafixar), álbuns quadrados e capa das playlists dentro do cartão com o Onda Glass.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda01415-qa');fs.mkdirSync(out,{recursive:true});
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'};
const server=http.createServer((req,res)=>{const target=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(target)]||'application/octet-stream'});res.end(bytes);});});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']});
 const context=await browser.newContext({viewport:{width:360,height:800},hasTouch:true,isMobile:true,deviceScaleFactor:1});
 await context.addInitScript(()=>{
  localStorage.setItem('onda:profile',JSON.stringify({welcomed:true,name:'Jooj'}));localStorage.setItem('onda-launch-seen','1');
  if(!localStorage.getItem('onda:settings'))localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',themeVersion:2,glass:false,animations:false}));
  const now=Date.now();
  if(!localStorage.getItem('onda:listening'))localStorage.setItem('onda:listening',JSON.stringify({version:1,entries:{'demo-horizonte':{lastPlayed:now,count:2},'demo-orbita':{lastPlayed:now-2000,count:9},'demo-mare':{lastPlayed:now-3000,count:4}}}));
  window.OndaAndroid={version:()=>'0.14.15.1',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=>'{}',snapshot:()=>'{}',listeningHistory:()=>'{}',command(){},consumeNativeModes:()=>'{}',pendingSleep:()=>'null',playbackSpeed:()=>1,
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   scanMusic(){},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){},libraryStatus(){},readLyrics(){},saveLyrics(){},chooseLyrics(){}};
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));
 const shot=name=>page.screenshot({path:path.join(out,name+'.png'),fullPage:false});
 const closeDialogs=()=>page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 const click=selector=>page.evaluate(s=>document.querySelector(s).click(),selector);
 await page.goto('http://127.0.0.1:'+server.address().port);await page.waitForTimeout(900);
 // Uma playlist direto no banco (com 3 faixas: capa em mosaico).
 await page.evaluate(()=>new Promise(r=>{const q=indexedDB.open('onda-music',2);q.onsuccess=()=>{const tx=q.result.transaction('playlists','readwrite'),n=Date.now();tx.objectStore('playlists').put({id:'p1',name:'Na estrada',trackIds:['demo-mare','demo-orbita','demo-horizonte'],cover:null,createdAt:n,updatedAt:n});tx.oncomplete=()=>r();};}));
 await page.reload();await page.waitForTimeout(1200);await closeDialogs();

 // Início: Mais tocadas, pela contagem, com o selo de vezes; no máximo 3 linhas.
 assert.equal(await page.locator('#home-recent-title').innerText(),'Mais tocadas');
 const top=await page.evaluate(()=>[...document.querySelectorAll('#home-recent .recent-card')].map(c=>({id:c.dataset.recentTrack,plays:c.querySelector('.recent-plays').textContent,top:Math.round(c.getBoundingClientRect().top)})));
 assert.deepEqual(top.map(t=>t.id),['demo-orbita','demo-mare','demo-horizonte'],'mais repetida primeiro');
 assert.equal(top[0].plays,'9×');assert.ok(top.length<=6&&new Set(top.map(t=>t.top)).size<=3);
 await page.evaluate(()=>document.getElementById('home-recent-title').scrollIntoView({block:'center'}));await page.waitForTimeout(150);await shot('01-mais-tocadas');

 // Biblioteca: categorias e Seus fixados (sem Atividade recente).
 await page.locator('#section-files').click();await page.waitForTimeout(300);
 assert.equal(await page.locator('#collection-recent').count(),0);
 assert.equal(await page.locator('#library-pins .pin-tile.is-empty').count(),4,'quatro espaços para fixar');
 // Fixar artista pela busca e tocar com um toque.
 await click('[data-pin-edit=artist]');await page.waitForTimeout(200);
 assert.equal(await page.locator('#pin-dialog-title').innerText(),'Fixar um artista');assert.equal(await page.locator('#pin-remove').isHidden(),true);
 await page.locator('#pin-search').fill('estudio');await page.waitForTimeout(100);
 assert.ok(await page.locator('#pin-options [data-pin-choice]').count()>=1,'busca sem acento');
 await shot('02-picker');
 await click('#pin-options [data-pin-choice]');await page.waitForTimeout(250);
 assert.equal(await page.locator('#pin-dialog').evaluate(d=>d.open),false);
 // Fixar playlist e música.
 await click('[data-pin-edit=playlist]');await page.waitForTimeout(150);await click('[data-pin-choice="p1"]');await page.waitForTimeout(150);
 await click('[data-pin-edit=track]');await page.waitForTimeout(150);await click('[data-pin-choice="demo-mare"]');await page.waitForTimeout(150);
 assert.equal(await page.locator('#library-pins .pin-tile:not(.is-empty)').count(),3);
 assert.deepEqual(JSON.parse(await page.evaluate(k=>localStorage.getItem(k),'onda:library-pins')),{artist:'Estúdio ONDA',album:'',track:'demo-mare',playlist:'p1'});
 await page.evaluate(()=>document.getElementById('library-pins').scrollIntoView({block:'start'}));await page.waitForTimeout(150);await shot('03-fixados');
 await click('[data-pin-play=track]');await page.waitForTimeout(400);
 assert.match(await page.evaluate(()=>document.querySelector('[data-current-title]').textContent),/Maré mansa/i,'tocou a música fixada');
 await click('[data-pin-play=playlist]');await page.waitForTimeout(400);
 assert.match(await page.evaluate(()=>document.querySelector('[data-current-title]').textContent),/Maré mansa/i,'playlist começa pela primeira');
 // Continua lá depois de reabrir; desafixar pelo ⋮.
 await page.reload();await page.waitForTimeout(1000);await closeDialogs();await page.locator('#section-files').click();await page.waitForTimeout(300);
 assert.equal(await page.locator('#library-pins .pin-tile:not(.is-empty)').count(),3,'fixados guardados');
 await click('[data-pin-edit=track]');await page.waitForTimeout(150);assert.equal(await page.locator('#pin-remove').isHidden(),false);
 await click('#pin-remove');await page.waitForTimeout(200);
 assert.equal(await page.locator('#library-pins .pin-tile:not(.is-empty)').count(),2);assert.equal(JSON.parse(await page.evaluate(()=>localStorage.getItem('onda:library-pins'))).track,'');

 // Álbuns: capas quadradas, duas por linha.
 await click('[data-collection=albums]');await page.waitForTimeout(300);
 const album=await page.evaluate(()=>{const img=document.querySelector('#album-grid .album-card>img').getBoundingClientRect();return {w:Math.round(img.width),h:Math.round(img.height)};});
 assert.equal(album.w,album.h,'capa quadrada');assert.ok(album.w>=140);
 await shot('04-albuns');

 // Onda Glass: a capa da playlist fica dentro do cartão.
 await page.evaluate(()=>{const s=JSON.parse(localStorage.getItem('onda:settings'));s.glass=true;localStorage.setItem('onda:settings',JSON.stringify(s));});
 await page.reload();await page.waitForTimeout(1000);await closeDialogs();await page.locator('#section-files').click();await page.waitForTimeout(300);
 await click('[data-collection=playlists]');await page.waitForTimeout(300);
 assert.equal(await page.evaluate(()=>document.documentElement.dataset.glass),'true');
 const box=await page.evaluate(()=>{const card=document.querySelector('#playlist-grid .playlist-card'),c=card.getBoundingClientRect(),v=card.querySelector('.playlist-cover').getBoundingClientRect(),r=parseFloat(getComputedStyle(card).borderTopLeftRadius);return {inset:v.left-c.left,top:v.top-c.top,r};});
 assert.ok(box.inset>=8&&box.top>=8,'capa afastada da borda arredondada');
 await shot('05-glass-playlists');
 assert.deepEqual(errors,[],'sem erros na página');
 await browser.close();server.close();console.log('Onda 0.14.15.1 browser QA passed: Mais tocadas (contagem, 3 linhas), biblioteca sem Atividade recente, Seus fixados (fixar pela busca, tocar, guardar, desafixar), álbuns quadrados, capa dentro do cartão no Glass');
})().catch(error=>{console.error(error);process.exit(1);});
