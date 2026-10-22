// Onda 0.14.2.2 Alpha browser QA: letras sem "..." nem pausas visíveis, verso que descansa na pausa,
// [offset:] e ajuste de sincronia por música. Serviço nativo é dublê; o aparelho não é exercitado.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda01422-qa');fs.mkdirSync(out,{recursive:true});
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'};
const server=http.createServer((req,res)=>{const target=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(target)]||'application/octet-stream'});res.end(bytes);});});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']});
 const context=await browser.newContext({viewport:{width:360,height:800},hasTouch:true,isMobile:true,deviceScaleFactor:1});
 await context.addInitScript(()=>{
  localStorage.setItem('onda:profile',JSON.stringify({welcomed:true,name:'Jooj'}));localStorage.setItem('onda-launch-seen','1');
  if(!localStorage.getItem('onda:settings'))localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',glass:false,animations:false}));
  window.nativeCommands=[];window.qaLrc=['[offset:+1000]','[00:02.00]Um verso... que começa','[00:04.00]...','[00:05.00]...','[00:05.50]♪','[00:07.00]<00:07.00>Dois <00:07.40>tempos','[00:09.00]Três...','[00:11.00]…Quatro','[00:21.00]'].join('\n');window.nativePending={};
  window.OndaAndroid={version:()=> '0.14.2.1-alpha',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=> '{}',snapshot:()=> '{}',listeningHistory:()=> '{}',
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   command:json=>{const d=JSON.parse(json);nativeCommands.push(d);if(d.action==='play')setTimeout(()=>window.__ondaNativeState?.({id:d.track?.id,playing:true,position:20,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),20);},
   consumeNativeModes:()=>{const out=JSON.stringify(window.nativePending);window.nativePending={};return out;},pendingSleep:()=> 'null',
   scanMusic(){},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){},libraryStatus(){},readLyrics(requestId,id){setTimeout(()=>window.__ondaLyricsEvent?.({requestId,id,type:'done',sidecar:window.qaLrc,synced:'',plain:'',user:{},warnings:[]}),15);},saveLyrics(){},chooseLyrics(){}
  };
 });

 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));
 const shot=name=>page.screenshot({path:path.join(out,name+'.png')});
 await page.goto('http://127.0.0.1:'+server.address().port);await page.waitForTimeout(600);
 await page.evaluate(()=>document.querySelector('dialog[open]')?.close());
 await page.locator('#section-files').click();await page.evaluate(()=>document.getElementById('tab-all').click());await page.waitForTimeout(200);
 await page.evaluate(()=>document.querySelector('[data-track="demo-horizonte"] [data-track-action=play]').click());await page.waitForTimeout(300);
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());await page.waitForTimeout(400);
 const at=async t=>{await page.evaluate(t=>window.__ondaNativeState({id:'demo-horizonte',playing:false,position:t,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),t);await page.waitForTimeout(80);
  return page.evaluate(()=>{const c=document.querySelector('.lyric-line.is-current');return c?{text:c.textContent,resting:c.classList.contains('is-resting')}:null;});};
 await page.locator('#expanded-player [data-lyrics-toggle]').click();await page.locator('.lyric-line').first().waitFor();
 // Só versos, texto limpo.
 const texts=await page.locator('.lyrics-lines>*').evaluateAll(n=>n.map(e=>e.className.includes('lyric-line')?e.textContent:'['+e.className+']'));
 assert.deepEqual(texts,['Um verso que começa','Dois tempos','Três','Quatro'],'sem pausas nem "..." na tela: '+JSON.stringify(texts));
 assert.equal(await page.locator('.lyric-pause').count(),0);
 // [offset:+1000]: tudo 1 s mais cedo. Na pausa o destaque fica no verso anterior, mais calmo.
 assert.deepEqual(await at(1.2),{text:'Um verso que começa',resting:false},'offset +1 s: o verso das 2 s acende em 1 s');
 assert.deepEqual(await at(3.4),{text:'Um verso que começa',resting:true},'na pausa: mesmo verso, descansando');
 await shot('pausa-descansando');
 assert.deepEqual(await at(6.1),{text:'Dois tempos',resting:false});
 // Ajuste por música: "A letra está atrasada" = +0,5 s.
 await page.locator('#expanded-player .lyrics-more').click();await page.locator('#lyrics-dialog[open]').waitFor();
 assert.equal(await page.locator('#lyrics-shift').isVisible(),true);
 await page.locator('[data-lyrics-shift="0.5"]').click();
 assert.equal(await page.locator('#lyrics-shift-status').textContent(),'Letra 0,5 s mais cedo');
 await shot('ajuste-sincronia');
 await page.evaluate(()=>document.getElementById('lyrics-dialog').close());
 assert.equal((await at(7.6)).text,'Três','7,6 s + 0,5 s alcança o verso das 8 s (9 s − offset)');
 assert.deepEqual(JSON.parse(await page.evaluate(()=>localStorage.getItem('onda:lyrics-shift'))),{'demo-horizonte':.5},'guardado por música');
 // Tocar num verso já considera o ajuste.
 const seeks=()=>page.evaluate(()=>nativeCommands.filter(c=>c.action==='seek').map(c=>c.position));
 const before=(await seeks()).length;await page.locator('.lyric-line',{hasText:'Quatro'}).click();
 assert.equal((await seeks()).slice(before)[0],9500,'verso das 10 s (11 − offset) com ajuste de +0,5 s → 9,5 s');
 // Zerar.
 await page.locator('#expanded-player .lyrics-more').click();await page.locator('[data-lyrics-shift="0"]').click();
 assert.equal(await page.locator('#lyrics-shift-status').textContent(),'No tempo do arquivo');
 await page.evaluate(()=>document.getElementById('lyrics-dialog').close());
 assert.deepEqual(JSON.parse(await page.evaluate(()=>localStorage.getItem('onda:lyrics-shift'))),{});
 assert.deepEqual(errors,[],'sem erros de JavaScript');
 console.log('Onda 0.14.2.2 lyrics QA passed: só versos (sem pausas nem reticências), verso descansa na pausa, [offset:] pela especificação, ajuste de sincronia por música com seek coerente.');
 await browser.close();server.close();
})().catch(error=>{console.error(error);process.exit(1);});
