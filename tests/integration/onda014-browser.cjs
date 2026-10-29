// Onda 0.14 browser QA: recepção, saudação com nome, "Todo o aparelho", botão Letras,
// rolagem que acompanha o verso, espaçamento compacto, Capa/Vinil nas Configurações.
// Native playback, lyrics and discovery are bridge doubles; an Android device is not exercised here.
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
  const lines=Array.from({length:40},(_,i)=>`[${String(Math.floor((5+i*4)/60)).padStart(2,'0')}:${String((5+i*4)%60).padStart(2,'0')}.00]Verso número ${i+1} da onda`).join('\n');
  window.OndaAndroid={version:()=> '0.14.0-alpha',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=> '{}',snapshot:()=> '{}',listeningHistory:()=> '{}',
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   command:json=>{const d=JSON.parse(json);nativeCommands.push(d);if(d.action==='play')setTimeout(()=>window.__ondaNativeState?.({id:d.track?.id,playing:true,position:0,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),20);},
   scanMusic(id,flac){calls.push(['scan',flac]);setTimeout(()=>window.__ondaMusicDiscovery?.({requestId:id,type:'done',stats:{}}),20);},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){},libraryStatus(){},
   libraryScope:()=>scope,setLibraryScope(s){scope=s;localStorage.setItem('qa-scope',s);calls.push(['scope',s]);return true;},musicPermitted:()=>true,
   readLyrics(requestId,id){setTimeout(()=>window.__ondaLyricsEvent?.({requestId,id,type:'done',sidecar:lines,synced:'',plain:'',user:{},warnings:[]}),15);},saveLyrics(){},chooseLyrics(){}
  };
 });
 // 2026: a recepção é opcional (Configurações › Boas-vindas); este teste a liga antes de abrir.
 await context.addInitScript(()=>{if(!localStorage.getItem('onda:profile'))localStorage.setItem('onda:profile',JSON.stringify({enabled:true}));});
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
 assert.equal(await page.locator('#home-screen .home-heading').count(),0,'V2: sem saudação no Início');
 await shot('inicio-saudacao');
 // Nome editável nas Configurações; a recepção não volta.
 await page.locator('#section-settings').click();await page.fill('#settings-name','Jonatas');
 assert.equal(await page.locator('#settings-library-scope').inputValue(),'device');
 await page.reload();await page.waitForTimeout(500);
 assert.equal(await page.locator('#welcome[open]').count(),0,'recepção só uma vez');
 await page.locator('#section-home').click();
 assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:profile')).name),'Jonatas');
 assert.equal(await page.locator('#home-folders-title').textContent(),'Pastas');
 assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')).futurePreference),'preserved','configurações antigas preservadas');

 // 0.13 guardava playerMode:'vinyl' → vira Capa no player = Vinil.
 await page.locator('#section-settings').click();
 assert.equal(await page.locator('#settings-cover-style').inputValue(),'vinyl','migração da 0.13');
 await page.locator('#settings-cover-style').selectOption('cover');
 await page.locator('#section-files').click();await page.evaluate(()=>document.getElementById('tab-all').click());await page.waitForTimeout(200);
 await page.evaluate(()=>document.querySelector('[data-track="demo-horizonte"] [data-track-action=play]').click());await page.waitForTimeout(300);
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());await page.waitForTimeout(500);
 assert.equal(await page.locator('#expanded-player').getAttribute('data-player-mode'),'classic');
 assert.equal(await page.locator('.player-mode-selector').count(),0,'sem seletor de modos no player');

 // Botão Letras junto de Volume e Equalizador; liga e desliga sem comandos de áudio.
 const toggle=page.locator('#expanded-player .expanded-bottom-tools [data-lyrics-toggle]');
 assert.equal(await page.locator('#expanded-player .expanded-bottom-tools>button').count(),4,'Letras, Timer, Playlist e Mais (0.14.2.4)');
 const before=await page.evaluate(()=>nativeCommands.filter(c=>['play','pause','seek'].includes(c.action)).length);
 await toggle.click();await page.locator('.lyric-line').first().waitFor();
 assert.equal(await page.locator('#expanded-player').getAttribute('data-player-mode'),'lyrics');assert.equal(await toggle.getAttribute('aria-pressed'),'true');
 // Rolagem acompanha o verso atual (corrigido na 0.14).
 for(const seconds of [5,61,125]){
  await page.evaluate(t=>window.__ondaNativeState({id:'demo-horizonte',playing:false,position:t,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),seconds);
  await page.waitForTimeout(450);
  const r=await page.evaluate(()=>{const v=document.getElementById('lyrics-viewport').getBoundingClientRect(),c=document.querySelector('.lyric-line.is-current').getBoundingClientRect();return {top:c.top-v.top,height:v.height,text:document.querySelector('.lyric-line.is-current').textContent};});
  assert.ok(r.top>=-1&&r.top<=r.height*.6,`verso atual visível na parte de cima (${seconds}s → ${JSON.stringify(r)})`);
 }
 // Espaçamento compacto: um verso de uma linha ocupa menos de 50px.
 const step=await page.evaluate(()=>{const l=[...document.querySelectorAll('.lyric-line')];return l[1].getBoundingClientRect().top-l[0].getBoundingClientRect().top;});
 assert.ok(step<50,'espaçamento entre versos: '+step);
 assert.equal(await page.locator('.lyric-line.is-past').count()>0,true,'versos anteriores suavizados');
 await shot('letras');
 await toggle.click();assert.equal(await page.locator('#expanded-player').getAttribute('data-player-mode'),'classic');
 assert.equal(await page.evaluate(()=>nativeCommands.filter(c=>['play','pause','seek'].includes(c.action)).length),before,'alternar Letras não mexe no áudio');
 // Fundo com a cor da capa (capa real) e sem rolagem no player.
 await page.waitForFunction(()=>document.getElementById('expanded-player').dataset.hasArt==='true',null,{timeout:3000});
 assert.ok(await page.evaluate(()=>{const p=document.getElementById('expanded-player');return p.scrollHeight<=p.clientHeight+1&&p.scrollWidth<=p.clientWidth+1;}),'fundo desfocado não cria rolagem');
 await shot('player');
 assert.deepEqual(errors,[],'sem erros de JavaScript');
 console.log('Onda 0.14 browser QA passed: recepção uma vez (nome e Todo o aparelho), Início sem saudação e perfil preservado, migração do vinil, botão Letras sem comandos de áudio, letra acompanha o verso, espaçamento compacto, fundo da capa sem rolagem.');
 await browser.close();server.close();
})().catch(error=>{console.error(error);process.exit(1);});
