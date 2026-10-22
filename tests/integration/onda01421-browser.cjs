// Onda 0.14.2.1 Alpha browser QA: segurar Anterior/Próxima (−5/+5 s), Temporizador ao lado de Letras e
// Aleatório/Favoritar vindos da notificação. Serviço nativo e notificação são dublês; o aparelho não é exercitado.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda01421-qa');fs.mkdirSync(out,{recursive:true});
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
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());await page.waitForTimeout(400);
 const state=(extra={})=>page.evaluate(extra=>window.__ondaNativeState({id:'demo-horizonte',playing:true,position:20,duration:200,volume:.75,muted:false,repeat:'off',queue:[],...extra}),extra);
 await state();
 const commands=filter=>page.evaluate(filter=>nativeCommands.filter(c=>c.action===filter),filter);
 const plays=async()=>(await commands('play')).length;

 // 1) Segurar Próxima: +5 s e continua enquanto segura; soltar não troca de faixa.
 const next=page.locator('#expanded-player [data-next]'),prev=page.locator('#expanded-player [data-previous]');
 const hold=async(locator,ms)=>{
  const box=await locator.boundingBox(),x=box.x+box.width/2,y=box.y+box.height/2;
  await locator.dispatchEvent('pointerdown',{pointerId:7,isPrimary:true,button:0,pointerType:'touch',clientX:x,clientY:y});
  await page.waitForTimeout(ms);const pill=await page.locator('.hold-seek-pill:not([hidden])').textContent().catch(()=>null);
  await locator.dispatchEvent('pointerup',{pointerId:7,isPrimary:true,button:0,pointerType:'touch',clientX:x,clientY:y});
  await locator.dispatchEvent('click');return pill;
 };
 let before=await plays(),seeksBefore=(await commands('seek')).length;
 const forwardPill=await hold(next,950);
 let seeks=(await commands('seek')).slice(seeksBefore).map(c=>c.position);
 assert.ok(seeks.length>=2,'segurando avança mais de uma vez: '+seeks);assert.deepEqual(seeks.slice(0,2),[25000,30000],'+5 s por vez');
 assert.match(forwardPill,/^\+\d+ s$/);assert.equal(await plays(),before,'soltar depois de segurar não troca de faixa');
 await shot('segurar-proxima');
 // 2) Segurar Anterior: −5 s.
 await state({position:40});await page.waitForTimeout(700);seeksBefore=(await commands('seek')).length;
 const backPill=await hold(prev,600);seeks=(await commands('seek')).slice(seeksBefore).map(c=>c.position);
 assert.equal(seeks[0],35000,'−5 s');assert.match(backPill,/^−\d+ s$/);assert.equal(await plays(),before,'Anterior segurado não troca de faixa');
 // 3) Toque curto continua trocando de faixa.
 await page.waitForTimeout(700);await next.click();await page.waitForTimeout(200);
 const changed=(await commands('play')).at(-1);assert.ok(await plays()>before,'toque curto em Próxima continua com o comportamento de Próxima (fila de uma faixa: recomeça)');
 const nowId=changed.track.id;
 await page.evaluate(id=>window.__ondaNativeState({id,playing:true,position:20,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),nowId);

 // 4) Temporizador ao lado de Letras.
 const timer=page.locator('#expanded-player [data-sleep-timer]'),lyrics=page.locator('#expanded-player [data-lyrics-toggle]');
 const [lb,tb]=[await lyrics.boundingBox(),await timer.boundingBox()];
 assert.ok(Math.abs(lb.y-tb.y)<2&&tb.x>lb.x+lb.width-1,'Timer na mesma linha, ao lado de Letras');
 assert.ok(tb.height>=40&&tb.x+tb.width<=360,'área de toque e dentro da tela');
 assert.equal((await timer.textContent()).trim(),'Timer');
 await timer.click();await page.locator('#sleep-dialog[open]').waitFor();await page.waitForTimeout(450);await shot('timer-dialogo');
 assert.equal(await page.locator('#sleep-dialog [data-sleep-off]').isHidden(),true);
 await page.locator('#sleep-dialog [data-sleep-minutes="30"]').click();
 assert.deepEqual((await commands('sleep')).at(-1),{action:'sleep',mode:'time',minutes:30});
 assert.equal((await timer.textContent()).trim(),'30 min');assert.equal(await timer.getAttribute('aria-pressed'),'true');
 await page.evaluate(id=>window.__ondaNativeState({id,playing:true,position:30,duration:200,volume:.75,muted:false,repeat:'off',queue:[],sleep:{mode:'time',remaining:1500}}),nowId);
 assert.equal((await timer.textContent()).trim(),'25 min','o serviço é quem conta');
 await page.waitForTimeout(300);await shot('timer-ativo');
 await timer.click();await page.locator('#sleep-dialog[open]').waitFor();
 assert.equal(await page.locator('#sleep-dialog [data-sleep-off]').isVisible(),true);
 await page.locator('#sleep-dialog [data-sleep-track]').click();
 assert.deepEqual((await commands('sleep')).at(-1),{action:'sleep',mode:'track'});assert.equal((await timer.textContent()).trim(),'Fim da música');
 // O serviço pausa e desliga: aviso amigável e rótulo volta.
 await page.evaluate(id=>window.__ondaNativeState({id,playing:false,position:200,duration:200,volume:.75,muted:false,repeat:'off',queue:[],sleep:null}),nowId);
 assert.equal((await timer.textContent()).trim(),'Timer');assert.match(await page.locator('#toast').textContent(),/Temporizador: a música foi pausada/);
 await timer.click();await page.locator('#sleep-dialog [data-sleep-minutes="15"]').click();
 await timer.click();await page.locator('#sleep-dialog [data-sleep-off]').click();
 assert.deepEqual((await commands('sleep')).at(-1),{action:'sleep',mode:'off'});assert.equal((await timer.textContent()).trim(),'Timer');

 // 5) Favoritar no app avisa o serviço (coração da notificação acompanha).
 await page.locator('#expanded-like').click();
 assert.deepEqual((await commands('favorite')).at(-1),{action:'favorite',id:nowId,favorite:true});
 await page.locator('#expanded-like').click();

 // 6) Favoritar e Aleatório tocados na notificação chegam ao app.
 const ids=await page.evaluate(()=>[...document.querySelectorAll('[data-track]')].map(e=>e.dataset.track).filter((v,i,a)=>a.indexOf(v)===i));
 await page.evaluate(({id,ids})=>{window.nativePending={favorites:{[id]:true},shuffle:true,order:ids,queue:[id,...ids.filter(x=>x!==id).reverse()]};
  window.__ondaNativeState({id,playing:true,position:21,duration:200,volume:.75,muted:false,repeat:'off',queue:[],modesChanged:true});},{id:nowId,ids});
 assert.equal(await page.locator('#expanded-like').getAttribute('aria-pressed'),'true','favoritada pela notificação');
 assert.equal(await page.locator('#shuffle').getAttribute('aria-pressed'),'true','aleatório ligado pela notificação');
 const lastQueue=(await commands('queue')).at(-1);assert.equal(lastQueue.shuffle,true);assert.deepEqual(lastQueue.order.slice().sort(),ids.slice().sort());
 const savedSettings=await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')));
 assert.ok(savedSettings.favorites.includes(nowId)&&savedSettings.shuffle===true,'guardado no app');
 // Desligar no app manda a ordem original de volta para o serviço.
 await page.locator('#expanded-player #shuffle').click();
 const restored=(await commands('queue')).at(-1);assert.equal(restored.shuffle,false);

 // 7) Mini player: segurar Próxima também pula.
 await page.locator('#back-to-library').click();await page.waitForTimeout(400);
 await page.evaluate(id=>window.__ondaNativeState({id,playing:true,position:50,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),nowId);
 seeksBefore=(await commands('seek')).length;const miniBefore=await plays();
 await hold(page.locator('#next'),600);
 assert.equal((await commands('seek')).slice(seeksBefore)[0]?.position,55000,'mini player +5 s');assert.equal(await plays(),miniBefore);

 // 8) Horizontal: Letras e Timer cabem lado a lado, sem rolagem do player.
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());await page.waitForTimeout(400);
 for(const size of [{width:800,height:360},{width:320,height:568},{width:1280,height:800}]){
  await page.setViewportSize(size);await page.waitForFunction(h=>document.documentElement.style.getPropertyValue('--app-height')===h+'px',size.height,{timeout:3000});await page.waitForTimeout(150);
  const r=await page.evaluate(()=>{const p=document.getElementById('expanded-player'),l=document.querySelector('#expanded-player [data-lyrics-toggle]').getBoundingClientRect(),t=document.querySelector('#expanded-player [data-sleep-timer]').getBoundingClientRect();return {scroll:p.scrollHeight-p.clientHeight,l:l.toJSON(),t:t.toJSON(),w:innerWidth};});
  assert.ok(r.scroll<=1,'sem rolagem do player: '+JSON.stringify(size));assert.ok(r.t.left>=r.l.right-1&&r.t.right<=r.w&&r.t.height>=36,'Timer ao lado de Letras: '+JSON.stringify({size,r}));
  await shot(`player-${size.width}x${size.height}`);
 }
 assert.deepEqual(errors,[],'sem erros de JavaScript');
 console.log('Onda 0.14.2.1 browser QA passed: segurar Próxima/Anterior ±5 s (player e mini player) sem trocar de faixa, toque curto troca, Timer ao lado de Letras (30 min, fim da música, desligar, aviso ao pausar), favorita e aleatório entre app e notificação, layout em 4 tamanhos.');
 await browser.close();server.close();
})().catch(error=>{console.error(error);process.exit(1);});
