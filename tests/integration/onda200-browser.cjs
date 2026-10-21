// Onda 0.200.21.10b1 browser QA: tema automático do celular, Pastas na Biblioteca, deslizar a capa sem
// arrastar a imagem (mesma animação dos botões), Forçar volume (até 300%) e o Fade in/out do Onda Labs.
// Serviço nativo, pastas e tema do sistema são dublês.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda200-qa');fs.mkdirSync(out,{recursive:true});
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'};
const server=http.createServer((req,res)=>{const target=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(target)]||'application/octet-stream'});res.end(bytes);});});
const init=({settings,system='dark'})=>{
  localStorage.setItem('onda:profile',JSON.stringify({welcomed:true,name:'Jooj'}));localStorage.setItem('onda-launch-seen','1');
  if(settings&&!localStorage.getItem('onda:settings'))localStorage.setItem('onda:settings',JSON.stringify(settings));
  window.systemThemeValue=system;window.nativeCommands=[];window.appearances=[];window.folderAsks=[];
  const now=Date.now(),folder={uri:'content://tree/music',name:'Music',state:'available',error:'',count:5,lastScan:now};
  const status=()=>({folders:[folder],automatic:true,recursive:true,lastSync:now,lastAttempt:now,count:5,busy:false,interval:0});
  const doc=(id,title,documentId,extra={})=>({id,title,artist:'Banda',album:'',duration:180,kind:'audio',format:'MP3',contentHash:'h-'+id,fileName:title+'.mp3',nativeSource:{provider:'document-tree',uri:'content://tree/music/document/'+encodeURIComponent(documentId),documentId},storageLabel:'Pasta autorizada',...extra});
  const items=[doc('r1','Rock 1','primary:Music/Rock/r1.mp3'),doc('r2','Rock 2','primary:Music/Rock/r2.mp3'),doc('w1','Áudio do Zap','primary:Download/WhatsApp Audio/w1.mp3'),doc('s1','Do cartão','1234-ABCD:Musicas/Forro/s1.mp3'),
    {id:'m1',title:'Antiga',artist:'Banda',duration:200,kind:'audio',format:'MP3',contentHash:'h-m1',fileName:'Antiga.mp3',nativeSource:{provider:'mediastore',uri:'content://media/external/audio/media/77',volume:'external_primary'},storageLabel:'Armazenamento interno'}];
  const emit=m=>setTimeout(()=>window.__ondaLibraryEvent?.(m),10);
  window.OndaAndroid={version:()=>'0.200.21.10b1',setAppearance:t=>appearances.push(t),systemTheme:()=>window.systemThemeValue,hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=>'{}',snapshot:()=>'{}',listeningHistory:()=>'{}',
    command:json=>{const d=JSON.parse(json);nativeCommands.push(d);if(d.action==='play')setTimeout(()=>window.__ondaNativeState?.({id:d.track?.id,playing:true,position:20,duration:200,volume:1,muted:false,repeat:'off',queue:[]}),20);},
    consumeNativeModes:()=>'{}',pendingSleep:()=>'null',playbackSpeed:()=>1,audioExtras:()=>JSON.stringify({boost:1,fade:false,fadeMs:3000}),
    equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
    libraryStatus:id=>emit({requestId:id,type:'done',status:status()}),configureLibrary:id=>emit({requestId:id,type:'done',status:status()}),
    syncLibrary:id=>{emit({requestId:id,type:'batch',items:items.map(x=>({...x}))});setTimeout(()=>emit({requestId:id,type:'done',status:status(),examined:5,reused:0,changed:5,errors:0}),20);},
    // Música antiga do MediaStore: o Android informa a pasta depois.
    resolveFolders:(request,ids)=>{folderAsks.push(JSON.parse(ids));setTimeout(()=>window.__ondaFolders?.({requestId:request,folders:{m1:{storage:'Armazenamento interno',parts:['Music','Antigas']}}}),30);},
    cancelLibrarySync(){},removeTrack(){},scanMusic(){},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){},readLyrics(){},saveLyrics(){},chooseLyrics(){}};
};
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']});
 const url='http://127.0.0.1:'+(await new Promise(r=>r(server.address().port)));
 const open=async(options)=>{const context=await browser.newContext({viewport:{width:360,height:800},hasTouch:true,isMobile:true,deviceScaleFactor:1});await context.addInitScript(init,options);const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));await page.goto(url);await page.waitForTimeout(900);await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));return {context,page,errors};};
 const shot=(page,name)=>page.screenshot({path:path.join(out,name+'.png')});

 // 1) Tema automático: quem estava no Escuro padrão passa a seguir o celular, e troca junto com ele.
 {const {context,page,errors}=await open({settings:{theme:'dark',animations:false},system:'light'});
  assert.equal(await page.evaluate(()=>document.documentElement.dataset.theme),'light','celular claro → app claro');
  assert.equal(await page.evaluate(()=>document.documentElement.dataset.themeSetting),'auto');
  assert.equal(await page.locator('#settings-theme').inputValue(),'auto');assert.equal(await page.evaluate(()=>appearances.at(-1)),'light','barras do Android acompanham');
  await page.evaluate(()=>{window.systemThemeValue='dark';window.__ondaSystemTheme('dark');});
  assert.equal(await page.evaluate(()=>document.documentElement.dataset.theme),'dark','celular escuro → app escuro na hora');assert.equal(await page.evaluate(()=>appearances.at(-1)),'dark');
  // Escolher um tema fixo para de seguir o celular, e fica salvo.
  await page.evaluate(()=>{const s=document.getElementById('settings-theme');s.value='light';s.dispatchEvent(new Event('change'));});await page.evaluate(()=>window.__ondaSystemTheme('dark'));
  assert.equal(await page.evaluate(()=>document.documentElement.dataset.theme),'light');assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')).themeVersion),2);
  await page.reload();await page.waitForTimeout(700);assert.equal(await page.evaluate(()=>document.documentElement.dataset.theme),'light','escolha fixa continua');
  assert.deepEqual(errors,[]);await context.close();}
 {const {context,page}=await open({settings:{theme:'amoled',animations:false},system:'light'});
  assert.equal(await page.evaluate(()=>document.documentElement.dataset.theme),'amoled','AMOLED escolhido antes continua');await context.close();}

 const {context,page,errors}=await open({settings:{theme:'dark',animations:false},system:'dark'});
 // 2) Pastas na Biblioteca.
 await page.locator('#section-files').click();await page.waitForTimeout(300);
 if(!(await page.locator('[data-track="r1"]').count())){await page.evaluate(()=>document.getElementById('library-engine-sync').click());await page.waitForTimeout(500);}
 await page.waitForFunction(()=>folderAsks.length>0,null,{timeout:6000});assert.deepEqual(await page.evaluate(()=>folderAsks[0]),['m1'],'só pergunta as que não têm pasta');await page.waitForTimeout(200);
 await page.locator('#tab-folders').click();await page.waitForTimeout(250);
 const folders=await page.evaluate(()=>[...document.querySelectorAll('[data-open-folder]')].map(e=>e.querySelector('strong').textContent+' | '+e.querySelector('small').textContent+' | '+e.querySelector('em').textContent));
 assert.deepEqual(folders.map(f=>f.split(' | ')[0]),['Antigas','Forro','Rock','WhatsApp Audio']);
 assert.match(folders[2],/Armazenamento interno › Music\/Rock \| 2 músicas/);assert.match(folders[1],/Cartão SD › Musicas\/Forro/);
 assert.equal(await page.locator('#tab-folders span').innerText(),'4');assert.equal(await page.locator('#track-table').isHidden(),true);
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth),360);await shot(page,'01-pastas');
 await page.locator('[data-open-folder*="Music/Rock"]').click();await page.waitForTimeout(250);
 assert.deepEqual(await page.evaluate(()=>[...new Set([...document.querySelectorAll('#track-list [data-track]')].map(e=>e.dataset.track))]),['r1','r2'],'só as músicas da pasta');
 assert.equal(await page.locator('#library-title').innerText(),'Rock');await shot(page,'02-pasta-rock');
 await page.locator('#folder-play').click();await page.waitForTimeout(250);
 const play=await page.evaluate(()=>nativeCommands.filter(c=>c.action==='play').at(-1));
 assert.equal(play.track.id,'r1');assert.deepEqual(play.queue.map(t=>t.id),['r1','r2'],'a fila é só a pasta');
 await page.locator('#folder-back').click();assert.equal(await page.locator('#folder-browser').isVisible(),true);
 // Voltar do Android dentro de uma pasta volta para a lista de pastas.
 await page.locator('[data-open-folder*="WhatsApp"]').click();assert.equal(await page.evaluate(()=>globalThis.__ondaNavigateBack()),true);assert.equal(await page.locator('#folder-browser').isVisible(),true);

 // 3) Deslizar a capa: a imagem não segue o dedo; troca de faixa como o botão.
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());await page.waitForTimeout(500);await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 const stage=page.locator('#media-stage'),box=await stage.boundingBox(),x=box.x+box.width/2,y=box.y+box.height/2;
 const before=await page.evaluate(()=>nativeCommands.filter(c=>c.action==='play').length);
 await stage.dispatchEvent('pointerdown',{pointerId:5,isPrimary:true,button:0,pointerType:'touch',clientX:x,clientY:y});
 for(let i=1;i<=6;i++){await stage.dispatchEvent('pointermove',{pointerId:5,isPrimary:true,pointerType:'touch',clientX:x-i*28,clientY:y});}
 assert.equal(await page.evaluate(()=>document.getElementById('media-stage').style.transform),'','sem arrastar a imagem (sem travadas)');
 await stage.dispatchEvent('pointerup',{pointerId:5,isPrimary:true,button:0,pointerType:'touch',clientX:x-168,clientY:y});await page.waitForTimeout(300);
 assert.ok(await page.evaluate(()=>nativeCommands.filter(c=>c.action==='play').length)>before,'deslizar troca a faixa');
 assert.equal(await page.evaluate(()=>document.documentElement.dataset.trackSwipe),undefined,'usa a animação dos botões');

 // 4) Forçar volume até 300%.
 await page.locator('[data-player-more]').click();await page.waitForTimeout(200);
 assert.deepEqual(await page.evaluate(()=>[...document.querySelectorAll('[data-boost]')].map(b=>b.textContent)),['100%','150%','200%','250%','300%']);
 await page.locator('[data-boost="3"]').click();
 assert.deepEqual(await page.evaluate(()=>nativeCommands.filter(c=>c.action==='boost').at(-1)),{action:'boost',value:3});
 assert.match(await page.locator('[data-boost-status]').innerText(),/300%[^]*distorce[^]*não garante/);await shot(page,'03-forcar-volume');
 await page.locator('[data-close-dialog="player-tools"]').click();assert.equal(await page.locator('[data-player-more]').innerText(),'300%','botão Mais avisa');
 await page.evaluate(()=>window.__ondaNativeState({id:'r2',playing:true,position:21,duration:200,volume:1,muted:false,repeat:'off',queue:[],boost:1}));
 assert.equal(await page.locator('[data-player-more]').innerText(),'Mais','serviço confirmou 100%');
 await page.evaluate(()=>document.getElementById('back-to-library').click());await page.waitForTimeout(300);

 // 5) Onda Labs: Fade in e fade out (primeiro experimento).
 await page.locator('#section-home').click();await page.waitForTimeout(250);
 assert.match(await page.locator('#home-labs .labs-card-chips').innerText(),/Fade in e fade out · beta/);
 await page.locator('#labs-open').click();await page.waitForTimeout(200);
 assert.match(await page.locator('[data-lab-open="fade"]').innerText(),/Fade in e fade out[^]*Beta/);
 await page.locator('[data-lab-open="fade"]').click();await page.waitForTimeout(200);
 assert.equal(await page.locator('[data-fade-ms]').isDisabled(),true,'duração só com o fade ligado');
 await page.locator('[data-fade-enabled]').check();
 assert.deepEqual(await page.evaluate(()=>nativeCommands.filter(c=>c.action==='fade').at(-1)),{action:'fade',enabled:true,ms:3000});
 await page.locator('[data-fade-ms]').fill('6');await page.locator('[data-fade-ms]').dispatchEvent('change');
 assert.deepEqual(await page.evaluate(()=>nativeCommands.filter(c=>c.action==='fade').at(-1)),{action:'fade',enabled:true,ms:6000});
 assert.match(await page.locator('[data-fade-summary]').innerText(),/Ligado · 6 s/);assert.equal(await page.locator('.labs-fade-curve').count(),1);
 await shot(page,'04-labs-fade');
 assert.deepEqual(errors,[],'sem erros na página');
 await context.close();await browser.close();server.close();
 console.log('Onda 0.200.21.10b1 browser QA passed: tema automático (segue e troca com o celular; escolha fixa mantida), Pastas (lista, pasta antiga perguntada ao Android, ouvir só a pasta, voltar), deslizar sem arrastar a capa, Forçar volume 300% com aviso, Fade in/out no Labs.');
})().catch(error=>{console.error(error);process.exit(1);});
