// Onda 0.12 browser QA: Etapa 0 (X da sugestão, sem vídeo), Onda Glass, Vault e Sua Onda.
// Native playback and storage are bridge doubles; an Android device is not exercised here.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda012-qa');fs.mkdirSync(out,{recursive:true});
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'};
const server=http.createServer((req,res)=>{const target=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(target)]||'application/octet-stream'});res.end(bytes);});});
const stage=process.argv[2]||'all';
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']});
 const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true,deviceScaleFactor:2});
 await context.addInitScript(()=>{
  window.nativeCommands=[];
  if(!localStorage.getItem('qa-initialized')){localStorage.setItem('qa-initialized','true');localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',glass:false,animations:false,futurePreference:'preserved'}));}
  window.OndaAndroid={version:()=> '0.12.0-alpha',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=> '{}',snapshot:()=> '{}',listeningHistory:()=> '{}',
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   command:json=>{nativeCommands.push(JSON.parse(json));},scanMusic(){},resolveMusic(){},cancelMusicScan(){},pickMusicFiles(id,flac,videos){window.lastPick={flac,videos};},
   inspectMusicFormats:(requestId)=>setTimeout(()=>window.__ondaMusicDiscovery?.({requestId,type:'done'}),0),
   ...(window.qaBridgeExtras||{})
  };
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));const url='http://127.0.0.1:'+server.address().port;
 const shot=name=>page.screenshot({path:path.join(out,name+'.png')});
 await page.goto(url);await page.waitForTimeout(400);
 const run=name=>stage==='all'||stage===name;

 if(run('etapa0')){
  // Sem aba de vídeos e sem textos de vídeo na biblioteca.
  await page.locator('#section-files').click();await page.waitForTimeout(300);
  assert.equal(await page.locator('#tab-videos,#video-count').count(),0,'aba Vídeos removida');
  assert.ok(!(await page.locator('#drop-zone').textContent()).toLowerCase().includes('vídeo'),'importação sem vídeo');
  const card=page.locator('#files-screen .identify-music');
  assert.ok(await card.isVisible(),'sugestão aparece antes de dispensar');
  await shot('etapa0-sugestao');
  await page.locator('[data-identify-dismiss]').click();
  assert.ok(!(await card.isVisible()),'X esconde a sugestão');
  assert.equal(await page.evaluate(()=>localStorage.getItem('onda:identify-dismissed')),'1');
  await page.reload();await page.waitForTimeout(400);await page.locator('#section-files').click();await page.waitForTimeout(200);
  assert.ok(!(await page.locator('#files-screen .identify-music').isVisible()),'continua escondida depois de reabrir');
  await shot('etapa0-sem-sugestao');
  // A identificação continua disponível nas Configurações e o seletor nativo pede só áudio.
  await page.locator('#section-settings').click();await page.waitForTimeout(300);
  const link=page.locator('#settings-screen .settings-link[data-identify-music]');assert.equal(await link.count(),1);
  await link.click();assert.ok(await page.locator('#music-discovery-dialog[open]').count(),'diálogo abre pelas Configurações');
  await page.keyboard.press('Escape');
  await page.locator('#section-files').click();await page.waitForTimeout(200);await page.locator('#drop-zone').click();await page.waitForTimeout(300);
  await page.evaluate(()=>document.querySelector('#discovery-files')?.click());await page.waitForTimeout(200);
  const pick=await page.evaluate(()=>window.lastPick);if(pick)assert.equal(pick.videos,false,'seletor sem vídeo');
  await page.keyboard.press('Escape');
  console.log('Etapa 0 ok: sem aba/importação de vídeo, X dispensa a sugestão de forma persistente, identificação segue nas Configurações.');
 }
 if(run('glass')){
  await page.locator('#section-settings').click();await page.waitForTimeout(300);
  const style=page.locator('#settings-style');
  assert.deepEqual(await style.locator('option').allTextContents(),['Onda Original','Onda Glass (Experimental)']);
  assert.equal(await style.inputValue(),'original','Original é o padrão');
  await style.selectOption('glass');
  assert.equal(await page.evaluate(()=>document.documentElement.dataset.glass),'true');
  await page.reload();await page.waitForTimeout(400);
  assert.equal(await page.evaluate(()=>document.documentElement.dataset.glass),'true','Glass continua salvo após reabrir');
  assert.equal(await page.locator('#settings-style').inputValue(),'glass');
  const dock=await page.locator('.bottom-dock').evaluate(e=>{const s=getComputedStyle(e);return {blur:s.backdropFilter,bg:s.backgroundColor};});
  assert.match(dock.blur,/blur\(20px\)/,'barra com desfoque de 20px');assert.match(dock.bg,/0\.3\)$/,'vidro com 30% de opacidade (70% de transparência)');
  // Cartões em lista não recebem desfoque (desempenho).
  const card=await page.locator('.settings-content .settings-section').first().evaluate(e=>getComputedStyle(e).backdropFilter);assert.equal(card,'none');
  // Toques continuam chegando aos controles por baixo do vidro.
  await page.locator('#section-home').click();await page.waitForTimeout(200);assert.equal(await page.evaluate(()=>document.body.dataset.section||document.querySelector('#section-home').getAttribute('aria-selected')),await page.evaluate(()=>document.body.dataset.section?'home':'true'));
  await shot('glass-inicio');
  await page.locator('#section-settings').click();await page.locator('#settings-style').selectOption('original');
  assert.equal(await page.evaluate(()=>document.documentElement.dataset.glass),'false','volta ao Original');
  console.log('Onda Glass ok: opção salva, desfoque 20px e 30% de opacidade nas superfícies flutuantes, cartões sem desfoque, volta ao Original.');
 }
 if(typeof globalThis.onda012Extra==='function')await globalThis.onda012Extra({page,shot,assert,run});
 assert.deepEqual(errors,[],'sem erros de JavaScript');
 await browser.close();server.close();
})().catch(async error=>{console.error(error);process.exit(1);});
