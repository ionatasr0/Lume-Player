// Conta Onda + coleção: real local HTML and modules, native account/audio boundary mocked.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/interbus-qa');fs.mkdirSync(out,{recursive:true});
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

 await page.goto(`http://127.0.0.1:${server.address().port}/`,{waitUntil:'networkidle'});
 await page.locator('#section-settings').click();
 const emit=value=>page.evaluate(state=>window.__ondaAccountState(state),value);
 const common={configured:true,development:true,entitlements:[],campaign:'available',busy:false};
 await emit(common);
 await page.locator('#onda-collection-title').scrollIntoViewIfNeeded();
 assert.equal(await page.locator('#interbus-status').textContent(),'Login necessário');
 await page.locator('#interbus-preview').click();
 assert.equal(await page.locator('html').getAttribute('data-edition'),'interbus_onda_limited_2026');
 assert.equal(await page.locator('#interbus-preview-note').isVisible(),true);
 await page.screenshot({path:path.join(out,'collection-preview.png'),fullPage:true});
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);
 await page.locator('#interbus-default').click();
 assert.equal(await page.locator('html').getAttribute('data-edition'),'default');
 await emit({...common,user:{uid:'alice',name:'Jooj'}});
 assert.equal(await page.locator('#interbus-status').textContent(),'Disponível para resgate');
 await page.evaluate(()=>{window.OndaAndroid.account=action=>{window.accountAction=action;};});
 await page.locator('#interbus-redeem').click();
 await emit({...common,busy:true,user:{uid:'alice',name:'Jooj'}});
 assert.equal(await page.locator('#interbus-status').textContent(),'Resgatando…');
 assert.equal(await page.locator('#interbus-activate').isHidden(),true);
 const right={themeId:'interbus_onda_limited_2026',campaignId:'interbus_onda_limited_2026',permanent:true,redeemedAt:1000};
 const owner={...common,user:{uid:'alice',name:'Jooj'},entitlements:[right],campaign:'ended'};
 await emit(owner);
 assert.equal(await page.locator('#interbus-unlocked').evaluate(d=>d.open),true);
 await page.screenshot({path:path.join(out,'unlocked.png')});
 await page.locator('#interbus-unlocked-close').click();
 await page.locator('#interbus-activate').click();
 assert.equal(await page.locator('#interbus-status').textContent(),'Ativo');
 await emit({...owner,error:'UNAVAILABLE',campaign:'unavailable'});
 assert.equal(await page.locator('#interbus-status').textContent(),'Ativo');
 // Existing theme preferences and Glass retain their values under the edition.
 await page.locator('#settings-theme').selectOption('light');
 await page.locator('#settings-style').selectOption('glass');
 assert.equal(await page.locator('html').getAttribute('data-edition'),right.themeId);
 await page.locator('#interbus-default').click();
 assert.equal(await page.locator('html').getAttribute('data-theme'),'light');
 assert.equal(await page.locator('html').getAttribute('data-glass'),'true');
 await page.locator('#interbus-activate').click();
 await page.reload({waitUntil:'networkidle'});
 await emit(owner);
 assert.equal(await page.locator('html').getAttribute('data-edition'),right.themeId);
 await page.locator('#section-settings').click();
 await page.locator('#onda-delete').click();
 assert.match(await page.locator('#onda-delete-dialog').textContent(),/permanentemente/);
 await page.locator('#onda-delete-cancel').click();
 await emit({...common,user:{uid:'bob',name:'Outro usuário'},campaign:'ended'});
 assert.equal(await page.locator('#interbus-status').textContent(),'Evento encerrado');
 assert.equal(await page.locator('html').getAttribute('data-edition'),'default');
 // No account, no internet or service configuration is needed for local controls.
 await emit({configured:false,entitlements:[],campaign:'unavailable'});
 await page.locator('#section-home').click();
 await page.locator('#section-files').click();
 await page.evaluate(()=>document.querySelector('[data-track="demo-horizonte"] [data-track-action=play]').click());
 assert.equal(await page.evaluate(()=>nativeCommands.some(c=>c.action==='play')),true);
 await page.locator('#section-settings').click();
 await emit(owner);
 assert.equal(await page.locator('html').getAttribute('data-edition'),right.themeId);
 await page.locator('#section-files').click();
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());
 await page.waitForTimeout(450);
 assert.equal(await page.locator('#expanded-player').evaluate(el=>getComputedStyle(el).backgroundColor),'rgb(10, 23, 37)');
 assert.equal(await page.locator('#expanded-title').evaluate(el=>getComputedStyle(el).color),'rgb(215, 231, 241)');
 await page.screenshot({path:path.join(out,'player.png'),animations:'disabled'});
 assert.deepEqual(errors,[]);
 console.log('InterBus browser: preview, redeem states, confirmation, persistence, base themes, offline cache, UID isolation, delete dialog, local playback controls PASS');
 await browser.close(); server.close();
})().catch(error=>{console.error(error);server.close();process.exit(1);});
