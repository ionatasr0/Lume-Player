// Onda 0.14.2.3 browser QA: deslizar a capa/mini player troca de faixa, tocar na capa abre as informações,
// Normalização de volume nas Configurações (volume do app aposentado). Serviço nativo é dublê.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda01423-qa');fs.mkdirSync(out,{recursive:true});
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
  window.OndaAndroid={version:()=> '0.14.2.1-alpha',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=> '{}',snapshot:()=> '{}',listeningHistory:()=> '{}',
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   command:json=>{const d=JSON.parse(json);nativeCommands.push(d);if(d.action==='play')setTimeout(()=>window.__ondaNativeState?.({id:d.track?.id,playing:true,position:20,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),20);},
   consumeNativeModes:()=>{const out=JSON.stringify(window.nativePending);window.nativePending={};return out;},pendingSleep:()=> 'null',
   scanMusic(){},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){},libraryStatus(){},readLyrics(){},saveLyrics(){},chooseLyrics(){}
  };
 });

 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));
 const shot=name=>page.screenshot({path:path.join(out,name+'.png')});
 await page.goto('http://127.0.0.1:'+server.address().port);await page.waitForTimeout(600);
 await page.evaluate(()=>document.querySelector('dialog[open]')?.close());
 await page.locator('#section-files').click();await page.evaluate(()=>document.getElementById('tab-all').click());await page.waitForTimeout(200);
 await page.evaluate(()=>document.querySelector('[data-track="demo-horizonte"] [data-track-action=play]').click());await page.waitForTimeout(300);
 const ids=await page.evaluate(()=>[...new Set([...document.querySelectorAll('[data-track]')].map(e=>e.dataset.track))]);
 // Fila com as três faixas de demonstração, começando na atual.
 const queue=['demo-horizonte',...ids.filter(id=>id!=='demo-horizonte')];
 await page.evaluate(q=>{window.nativePending={shuffle:false,order:q,queue:q};window.__ondaNativeState({id:'demo-horizonte',playing:true,position:20,duration:200,volume:1,muted:false,repeat:'off',queue:[],modesChanged:true});},queue);
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());await page.waitForTimeout(500);
 const plays=()=>page.evaluate(()=>nativeCommands.filter(c=>c.action==='play').map(c=>c.track?.id));
 const swipe=async(selector,dx,dy=0)=>{
  const box=await page.locator(selector).boundingBox(),x=box.x+box.width/2,y=box.y+box.height/2;
  await page.locator(selector).dispatchEvent('pointerdown',{pointerId:9,isPrimary:true,button:0,pointerType:'touch',clientX:x,clientY:y});
  for(let i=1;i<=8;i++){await page.locator(selector).dispatchEvent('pointermove',{pointerId:9,isPrimary:true,pointerType:'touch',clientX:x+dx*i/8,clientY:y+dy*i/8});await page.waitForTimeout(16);}
  await page.locator(selector).dispatchEvent('pointerup',{pointerId:9,isPrimary:true,button:0,pointerType:'touch',clientX:x+dx,clientY:y+dy});
  await page.locator(selector).dispatchEvent('click',{clientX:x+dx,clientY:y+dy});await page.waitForTimeout(250);
 };
 const now=async()=>{const p=await plays();return p.at(-1);};
 const confirm=id=>page.evaluate(id=>window.__ondaNativeState({id,playing:true,position:3,duration:200,volume:1,muted:false,repeat:'off',queue:[]}),id);
 // 1) Capa: deslizar para a esquerda = próxima.
 let before=(await plays()).length;await swipe('#media-stage',-170);
 assert.ok((await plays()).length>before,'deslizar para a esquerda troca de faixa');const second=await now();assert.equal(second,queue[1],'próxima da fila');await confirm(second);await page.waitForTimeout(400);
 // 2) Para a direita = anterior (sempre a faixa anterior, mesmo depois de 3 s).
 await swipe('#media-stage',170);assert.equal(await now(),queue[0],'deslizar para a direita volta uma faixa');await confirm(queue[0]);await page.waitForTimeout(400);
 // 3) Arrasto curto ou vertical não troca.
 before=(await plays()).length;await swipe('#media-stage',-25);await swipe('#media-stage',8,120);
 assert.equal((await plays()).length,before,'arrasto curto/vertical não troca de faixa');
 // O arrasto vertical continua sendo do player (desceu = fechou).
 await page.waitForTimeout(500);assert.equal(await page.evaluate(()=>document.getElementById('expanded-player').classList.contains('is-expanded')),false,'arrastar para baixo continua fechando o player');
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());await page.waitForTimeout(500);
 // 4) Tocar na capa: informações da música.
 await page.locator('dialog[open]').count().then(n=>n&&page.evaluate(()=>document.querySelector('dialog[open]').close()));
 const box=await page.locator('#media-stage').boundingBox();
 await page.locator('#media-stage').dispatchEvent('pointerdown',{pointerId:11,isPrimary:true,button:0,pointerType:'touch',clientX:box.x+50,clientY:box.y+50});
 await page.locator('#media-stage').dispatchEvent('pointerup',{pointerId:11,isPrimary:true,button:0,pointerType:'touch',clientX:box.x+50,clientY:box.y+50});
 await page.locator('#track-info-dialog[open]').waitFor({timeout:2000});await page.waitForTimeout(450);
 const info=await page.locator('#track-info-fields dt').allTextContents();
 for(const key of ['Artista','Álbum','Duração','Formato','Origem'])assert.ok(info.includes(key),'informação: '+key+' em '+info);
 await shot('informacoes');await page.evaluate(()=>document.getElementById('track-info-dialog').close());await page.waitForTimeout(250);
 // 5) Mini player: deslizar troca de faixa e não abre o player.
 await page.locator('#back-to-library').click();await page.waitForTimeout(500);
 before=(await plays()).length;await swipe('#now-playing',-160);
 assert.ok((await plays()).length>before,'mini player: deslizar troca de faixa');
 assert.equal(await page.evaluate(()=>document.getElementById('expanded-player').classList.contains('is-expanded')),false,'deslizar no mini player não abre o player');
 await confirm(await now());await page.waitForTimeout(300);
 before=(await plays()).length;await swipe('#now-playing',160);assert.ok((await plays()).length>before,'mini player: para a direita volta');
 await shot('mini-player');
 // 6) Configurações: sem volume do app, com Normalização de volume.
 await page.locator('#section-settings').click();await page.waitForTimeout(300);
 assert.equal(await page.locator('#settings-screen [data-volume-control], .settings-volume').count(),0,'volume do app aposentado nas Configurações');
 const normalize=page.locator('#settings-normalize');assert.equal(await normalize.isChecked(),true,'normalização ligada por padrão');
 await normalize.evaluate(e=>e.click());
 assert.deepEqual(await page.evaluate(()=>nativeCommands.filter(c=>c.action==='normalize').at(-1)),{action:'normalize',enabled:false});
 assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')).normalize),false,'guardado');
 await normalize.evaluate(e=>e.click());await shot('configuracoes-som');
 assert.deepEqual(errors,[],'sem erros de JavaScript');
 console.log('Onda 0.14.2.3 gestures QA passed: capa desliza para próxima/anterior, arrasto curto/vertical ignorado, toque abre as informações (artista, álbum, duração, formato, origem), mini player desliza sem abrir o player, Normalização de volume no lugar do volume do app.');
 await browser.close();server.close();
})().catch(error=>{console.error(error);process.exit(1);});
