// Onda 0.14.1 browser QA: recepção, saudação com nome, "Todo o aparelho", Capa/Vinil nas Configurações,
// controlador sem fundo e sem Volume, EQ no topo, fundo dinâmico liga/desliga e vinil sem regressão.
// Native playback and discovery are bridge doubles; an Android device is not exercised here.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda014-qa');fs.mkdirSync(out,{recursive:true});
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'};
const server=http.createServer((req,res)=>{const target=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(target)]||'application/octet-stream'});res.end(bytes);});});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']});
 const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true,deviceScaleFactor:1});
 await context.addInitScript(()=>{
  if(!localStorage.getItem('qa-014')){localStorage.setItem('qa-014','1');localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',glass:false,animations:false,playerMode:'vinyl',futurePreference:'preserved'}));}
  let scope=localStorage.getItem('qa-scope')||'folders';window.nativeCommands=[];window.calls=[];
  window.OndaAndroid={version:()=> '0.14.0-alpha',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=> '{}',snapshot:()=> '{}',listeningHistory:()=> '{}',
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   command:json=>{const d=JSON.parse(json);nativeCommands.push(d);if(d.action==='play')setTimeout(()=>window.__ondaNativeState?.({id:d.track?.id,playing:true,position:0,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),20);},
   scanMusic(id,flac){calls.push(['scan',flac]);setTimeout(()=>window.__ondaMusicDiscovery?.({requestId:id,type:'done',stats:{}}),20);},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){},libraryStatus(){},
   libraryScope:()=>scope,setLibraryScope(s){scope=s;localStorage.setItem('qa-scope',s);calls.push(['scope',s]);return true;},musicPermitted:()=>true,
  };
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));
 const shot=name=>page.screenshot({path:path.join(out,name+'.png')});
 await page.goto('http://127.0.0.1:'+server.address().port);

 // Recepção: aparece uma vez, guarda o nome e a escolha "Todo o aparelho".
 await page.locator('#welcome[open]').waitFor();await shot('recepcao');
 await page.click('#welcome [data-step=hello] [data-next]');
 await page.fill('#welcome-name','Jooj');
 assert.match(await page.locator('#welcome-preview').textContent(),/^(Bom dia|Boa tarde|Boa noite|Boa madrugada), Jooj!$/);
 await page.click('#welcome [data-step=name] [data-next]');
 assert.equal(await page.locator('#welcome [data-scope=device]').getAttribute('aria-checked'),'true','Todo o aparelho é a sugestão');
 await page.click('#welcome [data-step=library] [data-next]');await page.click('#welcome [data-step=look] [data-next]');
 await page.click('#welcome [data-finish]');await page.waitForTimeout(600);
 assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='scope').map(c=>c[1]).at(-1)),'device');
 assert.ok(await page.evaluate(()=>calls.some(c=>c[0]==='scan'&&c[1]===false)),'busca em todo o aparelho, todos os formatos');
 const profile=await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:profile')));
 assert.equal(profile.name,'Jooj');assert.equal(profile.welcomed,true);assert.equal(profile.scope,'device');
 await page.evaluate(()=>document.querySelector('dialog[open]')?.close());
 await page.locator('#section-home').click();
 assert.match(await page.locator('#home-screen .home-heading h1').textContent(),/^(Bom dia|Boa tarde|Boa noite|Boa madrugada), Jooj!$/,'saudação com nome');
 await shot('inicio-saudacao');
 // Nome editável nas Configurações; a recepção não volta.
 await page.locator('#section-settings').click();await page.fill('#settings-name','Jonatas');
 assert.equal(await page.locator('#settings-library-scope').inputValue(),'device');
 await page.reload();await page.waitForTimeout(500);
 assert.equal(await page.locator('#welcome[open]').count(),0,'recepção só uma vez');
 await page.locator('#section-home').click();
 assert.match(await page.locator('#home-screen .home-heading h1').textContent(),/, Jonatas!$/);
 assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')).futurePreference),'preserved','configurações antigas preservadas');

 // 0.13 guardava playerMode:'vinyl' → vira Capa no player = Vinil.
 await page.locator('#section-settings').click();
 assert.equal(await page.locator('#settings-cover-style').inputValue(),'vinyl','migração da 0.13');
 await page.locator('#settings-cover-style').selectOption('cover');
 await page.locator('#section-files').click();await page.waitForTimeout(200);
 await page.evaluate(()=>document.querySelector('[data-track="demo-horizonte"] [data-track-action=play]').click());await page.waitForTimeout(300);
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());await page.waitForTimeout(500);
 assert.equal(await page.locator('#expanded-player').getAttribute('data-player-mode'),'classic');
 assert.equal(await page.locator('.player-mode-selector').count(),0,'sem seletor de modos no player');

 // 0.14.1: sem Letras, sem Volume; EQ no topo; cinco comandos sem fundo.
 assert.equal(await page.locator('[data-lyrics-toggle],#lyrics-viewport,.lyric-line').count(),0,'Onda Letras removido');
 assert.equal(await page.locator('#expanded-player [data-volume-popup],#expanded-player .expanded-volume,#expanded-player .expanded-bottom-tools').count(),0,'sem Volume no player');
 const controls=await page.evaluate(()=>[...document.querySelectorAll('#expanded-player .expanded-actions>button')].map(b=>{const s=getComputedStyle(b),r=b.getBoundingClientRect();return {id:b.id||b.getAttribute('aria-label'),bg:s.backgroundColor,image:s.backgroundImage,border:s.borderTopWidth,shadow:s.boxShadow,w:r.width,h:r.height};}));
 assert.equal(controls.length,5);
 for(const c of controls){assert.ok(/rgba\(0, 0, 0, 0\)|transparent/.test(c.bg)&&c.image==='none'&&c.border==='0px'&&c.shadow==='none',JSON.stringify(c)+': sem fundo');assert.ok(c.w>=48&&c.h>=48,JSON.stringify(c)+': toque de 48 px');}
 const before=await page.evaluate(()=>nativeCommands.filter(c=>['play','pause','seek'].includes(c.action)).length);
 const eq=page.locator('#expanded-header .player-eq-button');assert.equal((await eq.textContent()).trim(),'EQ');
 const eqBox=await eq.boundingBox(),back=await page.locator('#back-to-library').boundingBox();
 assert.ok(eqBox.x+eqBox.width<=back.x+1&&Math.abs((eqBox.y+eqBox.height/2)-(back.y+back.height/2))<6,'EQ à esquerda do recolher, na mesma linha');
 await eq.click();await page.locator('#equalizer-dialog[open]').waitFor();await shot('eq');
 await page.evaluate(()=>document.getElementById('equalizer-dialog').close());
 await page.locator('#shuffle').click();
 assert.equal(await page.evaluate(()=>getComputedStyle(document.getElementById('shuffle'),'::after').content),'""','aleatório ligado mostra o ponto');
 await page.locator('#shuffle').click();
 assert.equal(await page.evaluate(()=>nativeCommands.filter(c=>['play','pause','seek'].includes(c.action)).length),before,'EQ e aleatório não mexem no áudio');
 // Telas pequenas e paisagem: nada sobreposto, sem rolagem.
 for(const size of [{width:320,height:480},{width:640,height:360},{width:390,height:844}]){
  await page.setViewportSize(size);await page.waitForTimeout(250);
  const r=await page.evaluate(()=>{const g=s=>document.querySelector(s).getBoundingClientRect(),m=document.getElementById('expanded-main-page');return {timeline:g('.sheet-timeline').bottom,actionsTop:g('.expanded-actions').top,actionsBottom:g('.expanded-actions').bottom,queixo:g('#player-queixo').top,scroll:m.scrollHeight-m.clientHeight,eq:g('.player-eq-button').right,back:g('#back-to-library').left};});
  assert.ok(r.timeline<=r.actionsTop+1&&r.actionsBottom<=r.queixo+1&&r.scroll<=1&&r.eq<=r.back+1,JSON.stringify({size,...r}));
 }
 // Fundo dinâmico desligado: fundo liso do tema, sem capa desfocada.
 await page.evaluate(()=>{document.getElementById('settings-dynamic-bg').checked=false;document.getElementById('settings-dynamic-bg').dispatchEvent(new Event('change'));});
 assert.equal(await page.evaluate(()=>document.documentElement.dataset.dynamicBg),'off');
 assert.equal(await page.evaluate(()=>getComputedStyle(document.getElementById('expanded-player'),'::before').display),'none');
 assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')).dynamicBackground),false);
 await shot('fundo-liso');
 await page.evaluate(()=>{document.getElementById('settings-dynamic-bg').checked=true;document.getElementById('settings-dynamic-bg').dispatchEvent(new Event('change'));});
 // Vinil sem regressão: gira tocando, para no mesmo ângulo, retoma de onde parou, dorme com o player fechado.
 await page.evaluate(()=>{document.body.classList.remove('reduce-motion');const s=document.getElementById('settings-animations');if(!s.checked){s.checked=true;s.dispatchEvent(new Event('change'));}const c=document.getElementById('settings-cover-style');c.value='vinyl';c.dispatchEvent(new Event('change'));});
 assert.equal(await page.locator('#expanded-player').getAttribute('data-player-mode'),'vinyl');
 const angle=()=>page.locator('#vinyl-disc').evaluate(e=>{const m=new DOMMatrixReadOnly(getComputedStyle(e).transform);return (Math.atan2(m.b,m.a)*180/Math.PI+360)%360;});
 const diff=(a,b)=>Math.abs((a-b+540)%360-180);
 const nativeState=(playing,position)=>page.evaluate(([p,t])=>window.__ondaNativeState({id:'demo-horizonte',playing:p,position:t,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),[playing,position]);
 await nativeState(true,30);await page.waitForFunction(()=>{const m=new DOMMatrixReadOnly(getComputedStyle(document.getElementById('vinyl-disc')).transform);return Math.abs(m.b)>.02;},null,{timeout:4000});
 await nativeState(false,31);await page.waitForTimeout(1100);const paused=await angle();await page.waitForTimeout(200);
 assert.ok(diff(paused,await angle())<.2,'vinil para no ângulo atual');
 await nativeState(true,31);const resumed=await angle();assert.ok(diff(resumed,paused)<3,'retoma do mesmo ângulo');
 await shot('vinil');
 await page.locator('#back-to-library').click();await page.waitForFunction(()=>!document.getElementById('expanded-player').classList.contains('is-expanded'),null,{timeout:3000});await page.waitForTimeout(150);
 assert.equal(await page.locator('#vinyl-disc').evaluate(e=>e.getAnimations().filter(a=>a.playState==='running').length),0,'player fechado: vinil parado');
 await page.evaluate(()=>{const c=document.getElementById('settings-cover-style');c.value='cover';c.dispatchEvent(new Event('change'));});
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());await page.waitForTimeout(500);
 // Fundo com a cor da capa (capa real) e sem rolagem no player.
 await page.waitForFunction(()=>document.getElementById('expanded-player').dataset.hasArt==='true',null,{timeout:3000});
 assert.ok(await page.evaluate(()=>{const p=document.getElementById('expanded-player');return p.scrollHeight<=p.clientHeight+1&&p.scrollWidth<=p.clientWidth+1;}),'fundo desfocado não cria rolagem');
 await shot('player');
 assert.deepEqual(errors,[],'sem erros de JavaScript');
 console.log('Onda 0.14.1 browser QA passed: recepção uma vez (nome e Todo o aparelho), saudação com nome, migração do vinil, sem Letras e sem Volume, EQ no topo abre o equalizador, cinco comandos sem fundo com 48 px, telas pequenas e paisagem, fundo dinâmico liga/desliga, vinil sem regressão, fundo da capa sem rolagem.');
 await browser.close();server.close();
})().catch(error=>{console.error(error);process.exit(1);});
