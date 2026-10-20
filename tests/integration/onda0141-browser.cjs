// Real bundled interface in Chromium. Android IO/transport below are bridge doubles.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda0141-qa');fs.mkdirSync(out,{recursive:true});
const server=http.createServer((req,res)=>{
 if(req.url==='/native-art/a.jpg'){res.writeHead(200,{'Content-Type':'image/svg+xml'});res.end(fs.readFileSync(path.join(base,'assets/cover-horizonte.svg')));return;}
 const target=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));
 if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}
 fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}const ext=path.extname(target);res.writeHead(200,{'Content-Type':{'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'}[ext]||'application/octet-stream'});res.end(bytes);});
});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader']});
 try{
 const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true,deviceScaleFactor:1});
 await context.addInitScript(()=>{if(!localStorage.getItem('onda:profile'))localStorage.setItem('onda:profile',JSON.stringify({welcomed:true}));/* 0.14: recepção já vista */
  window.nativeCommands=[];window.lyricReads=[];
  window.nativeState={id:'a',playing:false,position:0,duration:200,volume:.65,queue:[{id:'a'},{id:'b'},{id:'c'}],repeat:'off'};
  const reply=(requestId,id,data)=>setTimeout(()=>window.__ondaLyricsEvent?.({requestId,id,type:'done',...data}),15);
  window.OndaAndroid={shareLyricsImage(requestId,png){window.sharedPng=png;setTimeout(()=>window.__ondaShareEvent?.({requestId,type:window.shareError?'error':'ready',message:'Erro de teste'}),20);},version:()=> '0.14.1',hasTrack:()=>true,setAppearance(){},consumeOpenPlayer:()=>false,storageReport:()=> '{}',listeningHistory:()=> '{}',
   snapshot:()=>localStorage.getItem('qa-seeded')?JSON.stringify(nativeState):'{}',equalizerSettings:()=>JSON.stringify({enabled:false,gains:Array(10).fill(0),saved:true,status:'off',bands:0}),
   readLyrics(requestId,id){lyricReads.push(id);const user=JSON.parse(localStorage.getItem('qa-lyrics-'+id)||'{}');reply(requestId,id,{sidecar:id==='a'?Array.from({length:90},(_,i)=>`[${String(Math.floor(i*2/60)).padStart(2,'0')}:${String(i*2%60).padStart(2,'0')}.00] ${i===1?'Coração no compasso':'Um verso original '+i}`).join('\n'):'',plain:id==='c'?'Uma letra sem relógio\n\nCom espaço para respirar':'',user,canReadSibling:id==='a'});},
   saveLyrics(requestId,id,text){const user={text,name:'Letra adicionada'};localStorage.setItem('qa-lyrics-'+id,JSON.stringify(user));reply(requestId,id,{type:'saved',user});},
   chooseLyrics(requestId,id){const user={text:'[00:01] Letra escolhida\n[00:03] Outro verso',name:'letra.lrc'};localStorage.setItem('qa-lyrics-'+id,JSON.stringify(user));reply(requestId,id,{type:'saved',user});},
   command(json){const data=JSON.parse(json);nativeCommands.push(data);if(data.action==='play')nativeState={...nativeState,id:data.track.id,playing:true};if(data.action==='pause')nativeState.playing=false;if(data.action==='seek')nativeState.position=data.position/1000;},
   inspectMusicFormats(requestId){setTimeout(()=>window.__ondaMusicDiscovery?.({requestId,type:'done'}),0);},scanMusic(){},resolveMusic(){},cancelMusicScan(){}
  };
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));
 await page.goto('http://127.0.0.1:'+server.address().port);await page.locator('#home-personal-summary').waitFor();
 await page.evaluate(async()=>{
  localStorage.setItem('qa-seeded','true');localStorage.setItem('onda:settings',JSON.stringify({currentId:'a',queue:['a','b','c'],baseQueue:['a','b','c'],favorites:['b'],animations:false,theme:'dark',glass:false,futurePreference:'preserved',equalizer:{enabled:false,gains:Array(10).fill(0)}}));
  const r=indexedDB.open('onda-music',2),db=await new Promise(resolve=>r.onsuccess=()=>resolve(r.result)),tx=db.transaction('tracks','readwrite');
  for(const [i,id] of ['a','b','c'].entries())tx.objectStore('tracks').put({id,title:['A onda começa','Uma música sem letra','Uma faixa com um título muito comprido para testar telas pequenas'][i],artist:'Onda de teste',album:'Canções de teste',format:'FLAC',mime:'audio/flac',kind:'audio',duration:200,fileName:id+'.flac',fileSize:1234,storageVersion:3,nativeFormatVersion:1,tagVersion:2,nativeArtwork:id==='a',nativeSource:{provider:id==='a'?'document-tree':'document',uri:'content://qa/'+id},addedAt:i+1});
  await new Promise(resolve=>tx.oncomplete=resolve);db.close();
 });
 await page.reload();await page.locator('#expanded-title').filter({hasText:'A onda começa'}).waitFor({state:'attached'});await page.waitForTimeout(100);
 await page.locator('.now-playing-text').click();
 const transport=()=>page.evaluate(()=>nativeCommands.filter(c=>['play','pause','seek'].includes(c.action)));
 const state=async(id='a',position=0,playing=false)=>page.evaluate(({id,position,playing})=>{nativeState={...nativeState,id,position,playing};window.__ondaNativeState(nativeState);},{id,position,playing});
 // 0.14: Letras é um botão do player; Capa/Vinil é escolha das Configurações.
 const mode=async value=>{
  const lyricsOpen=await page.locator('[data-lyrics-toggle]').getAttribute('aria-pressed')==='true';
  if((value==='lyrics')!==lyricsOpen)await page.locator('#expanded-player [data-lyrics-toggle]').click();
  if(value!=='lyrics')await page.evaluate(v=>{const s=document.getElementById('settings-cover-style');s.value=v==='vinyl'?'vinyl':'cover';s.dispatchEvent(new Event('change'));},value);
 };
 const before=await transport();
 for(const theme of ['dark','light','amoled'])for(const glass of [false,true]){
  await page.evaluate(({theme,glass})=>{document.documentElement.dataset.theme=theme;document.documentElement.dataset.glass=String(glass);},{theme,glass});
  for(const value of ['classic','lyrics','vinyl']){
   await mode(value);
   for(const size of [{width:390,height:844},{width:320,height:480},{width:568,height:320}]){
    await page.setViewportSize(size);await page.waitForFunction(h=>document.documentElement.style.getPropertyValue('--app-height')===h+'px',size.height,{timeout:3000});await page.waitForTimeout(70);
    const r=await page.evaluate(()=>{
     const panel=document.getElementById('expanded-player'),eq=document.querySelector('.player-eq').getBoundingClientRect(),back=document.getElementById('back-to-library').getBoundingClientRect(),viewport=document.getElementById('lyrics-viewport');
     return {scroll:panel.scrollHeight-panel.clientHeight,eq:JSON.parse(JSON.stringify(eq)),back:JSON.parse(JSON.stringify(back)),lyricHeight:viewport.clientHeight,lyricFont:parseFloat(getComputedStyle(document.querySelector('.lyric-line')||document.body).fontSize),hasLine:!!document.querySelector('.lyric-line'),buttons:[...document.querySelectorAll('.expanded-actions>button')].map(b=>{const s=getComputedStyle(b),r=b.getBoundingClientRect();return {width:r.width,height:r.height,bg:s.backgroundColor,image:s.backgroundImage,border:s.borderWidth,shadow:s.boxShadow};})};
    });
    assert.equal(r.buttons.length,5);for(const button of r.buttons){assert.equal(button.bg,'rgba(0, 0, 0, 0)');assert.equal(button.image,'none');assert.equal(button.border,'0px');assert.equal(button.shadow,'none');assert.ok(button.width>=44&&button.height>=44);}
    assert.ok(r.scroll<=1);assert.ok(r.eq.right<=r.back.left+1&&r.eq.top>=0&&r.back.right<=size.width);assert.ok(r.eq.width>=44&&r.eq.height>=44);
    if(value==='lyrics'&&r.hasLine&&size.width>size.height)assert.ok(r.lyricFont<=22,'0.14.2: fonte da letra na horizontal segue a altura: '+r.lyricFont);
    if(value==='lyrics')assert.ok(r.lyricHeight>=50,'space to read lyrics: '+JSON.stringify({theme,glass,size,r}));
   }
  }
 }
 assert.deepEqual(await transport(),before,'layout/mode changes never send transport commands');
 await page.setViewportSize({width:390,height:844});await page.evaluate(()=>{document.documentElement.dataset.theme='dark';document.documentElement.dataset.glass='false';});
 assert.equal(await page.locator('#expanded-player [data-volume-popup]').count(),0);
 assert.equal(await page.locator('#expanded-player [data-open-equalizer]').count(),1);await page.locator('.player-eq').click();await page.locator('#equalizer-dialog[open]').waitFor();await page.locator('[data-close-dialog=equalizer-dialog]').click();
 assert.equal(await page.locator('#audio').count(),1);assert.equal(await page.locator('#expanded-play').count(),1);
 await mode('lyrics');await state('a',16,true);await page.locator('.lyric-line.is-current').waitFor();
 await page.locator('#lyrics-viewport').evaluate(e=>{e.dispatchEvent(new WheelEvent('wheel'));e.scrollTop=700;});await state('a',18,true);
 assert.ok(await page.locator('#lyrics-follow').isVisible());assert.ok(await page.locator('#lyrics-viewport').evaluate(e=>e.scrollTop)>600);
 await page.locator('#lyrics-follow').click();assert.equal(await page.locator('#lyrics-follow').isVisible(),false);assert.ok(await page.locator('#lyrics-viewport').evaluate(e=>e.scrollTop)<600);
 // Paused time does not drift, backward seek returns to the proper verse.
 await state('a',4,false);await page.waitForTimeout(800);assert.equal(await page.locator('.lyric-line.is-current').textContent(),'Um verso original 2');
 await state('a',10,false);assert.equal(await page.locator('.lyric-line.is-current').textContent(),'Um verso original 5');
 await page.screenshot({path:path.join(out,'letras-0141.png')});
 const shareStart=await transport();await page.locator('#lyrics-share').click();await page.locator('#share-send:enabled').waitFor();
 await page.locator('#share-lines button').nth(3).click();await page.locator('#share-send:enabled').waitFor();assert.equal(await page.locator('#share-lines [aria-pressed=true]').count(),4);
 const selected=await page.locator('#share-lines [aria-pressed=true]').allTextContents();assert.equal(selected[0],'Um verso original 0');assert.equal(selected.at(-1),'Um verso original 3');
 const preview=await page.locator('#share-preview').evaluate(c=>({w:c.width,h:c.height,png:c.toDataURL()}));assert.equal(preview.w,1080);assert.equal(preview.h,1080);
 fs.writeFileSync(path.join(out,'share-1080.png'),Buffer.from(preview.png.split(',')[1],'base64'));
 await page.locator('#share-lines button').nth(8).click();await page.locator('#share-send:enabled').waitFor();assert.equal(await page.locator('#share-lines [aria-pressed=true]').count(),1,'fifth/nonconsecutive range starts a new selection');
 // A song change does not silently replace the already reviewed card.
 const card=await page.locator('#share-preview').evaluate(c=>c.toDataURL());await state('b',0,false);assert.equal(await page.locator('#share-preview').evaluate(c=>c.toDataURL()),card);
 await page.locator('#share-send').click();await page.waitForFunction(()=>!!window.sharedPng);assert.equal(await page.evaluate(()=>window.sharedPng),card);
 await page.locator('#share-status').filter({hasText:'Imagem enviada'}).waitFor();
 await page.evaluate(()=>window.shareError=true);await page.locator('#share-send').click();await page.locator('#share-status').filter({hasText:'Erro de teste'}).waitFor();assert.equal(await page.locator('#share-send').isDisabled(),false);
 await page.locator('[data-close-dialog=share-dialog]').first().click();assert.equal(await page.locator('#lyrics-share').isDisabled(),true,'no lyrics cannot share phantom verses');
 await state('c',0,false);await page.locator('#lyrics-share:enabled').waitFor();await page.locator('#lyrics-share').click();await page.locator('#share-send:enabled').waitFor();assert.ok(await page.locator('#share-lines').textContent());
 await page.evaluate(()=>delete window.OndaAndroid.shareLyricsImage);const downloading=page.waitForEvent('download');await page.locator('#share-send').click();const download=await downloading;assert.equal(download.suggestedFilename(),'Onda-trecho.png');await download.saveAs(path.join(out,'web-share.png'));
 const bytes=fs.readFileSync(path.join(out,'web-share.png'));assert.equal(bytes.readUInt32BE(16),1080);assert.equal(bytes.readUInt32BE(20),1080);
 await page.locator('[data-close-dialog=share-dialog]').first().click();assert.deepEqual(await transport(),shareStart,'Share never controls audio');
 // Same origin artwork errors -> neutral; bounded raster/cache and latest-request wins.
 const ambient=await page.evaluate(async()=>{
  const {setupAmbient}=await import('./android-ambient.js');const p=document.createElement('div');document.body.append(p);let track={id:'test',artwork:'assets/cover-horizonte.svg'},writes=0;
  const original=HTMLCanvasElement.prototype.toDataURL;HTMLCanvasElement.prototype.toDataURL=function(...args){writes++;return original.apply(this,args);};
  try{
   const a=setupAmbient({panel:p,getTrack:()=>track,initial:'dynamic',motionEnabled:()=>true});a.refresh();
   await new Promise(r=>setTimeout(r,120));const first=writes;for(let i=0;i<100;i++)a.refresh();const stable=writes===first;
   track={id:'bad',artwork:'missing-cover-test.png'};a.refresh();await new Promise(r=>setTimeout(r,100));const bad=p.dataset.hasArt;
   track={id:'placeholder',artwork:'assets/local-mare.svg'};a.refresh();const neutral=p.dataset.hasArt;
   a.setStyle('off');track={id:'test',artwork:'assets/cover-horizonte.svg'};a.refresh();const off=p.dataset.background;a.setStyle('reduced');await new Promise(r=>setTimeout(r,50));
   return {stable,first,bad,neutral,off,reduced:p.dataset.background,layers:p.querySelectorAll('.ambient-layer').length,duration:(()=>{const had=document.body.classList.contains('reduce-motion');document.body.classList.remove('reduce-motion');p.querySelector('.player-ambient').dataset.swap='crossfade';const value=getComputedStyle(p.querySelector('.ambient-layer.is-visible')||p.querySelector('.ambient-layer')).transitionDuration;document.body.classList.toggle('reduce-motion',had);return value;})(),inline:p.querySelector('.ambient-layer').style.transition};
  }finally{HTMLCanvasElement.prototype.toDataURL=original;p.remove();}
 });
 assert.equal(ambient.first,1);assert.ok(ambient.stable);assert.equal(ambient.bad,'false');assert.equal(ambient.neutral,'false');assert.equal(ambient.off,'off');assert.equal(ambient.reduced,'reduced');assert.equal(ambient.layers,2);assert.ok(parseFloat(ambient.duration)>=1,'0.14.2: crossfade do fundo mais longo: '+ambient.duration);assert.equal(ambient.inline,'','duração vem dos tokens de movimento');
 await page.evaluate(()=>{const s=document.getElementById('settings-background');s.value='off';s.dispatchEvent(new Event('change'));});await page.reload();await page.locator('#expanded-title').waitFor({state:'attached'});await page.locator('.now-playing-text').click();assert.equal(await page.locator('#expanded-player').getAttribute('data-background'),'off');
 const cdp=await context.newCDPSession(page);
 await cdp.send('HeapProfiler.collectGarbage');const heapBefore=(await cdp.send('Runtime.getHeapUsage')).usedSize;
 for(let i=0;i<15;i++){await mode('lyrics');await mode('vinyl');await mode('classic');}
 await cdp.send('HeapProfiler.collectGarbage');const heapAfter=(await cdp.send('Runtime.getHeapUsage')).usedSize;
 assert.ok(heapAfter-heapBefore<6*1024*1024,'bounded JS heap after 45 mode switches');
 assert.equal(await page.locator('.player-ambient').count(),1);assert.equal(await page.locator('.ambient-layer').count(),2);
 fs.writeFileSync(path.join(out,'memory.json'),JSON.stringify({browser:browser.version(),method:'Chromium JS heap after forced GC, before and after 45 mode switches; excludes native/GPU memory',heapBefore,heapAfter,delta:heapAfter-heapBefore},null,2));
 assert.deepEqual(errors,[],'no uncaught JS errors');
 console.log('Onda 0.14.1 browser QA passed: 54 layout/theme/mode combinations, all five controls bare, header EQ, no volume, explicit lyric follow, clock/seek/pause, one audio session, local Share ranges/1080 PNG/native callback/error/web download/frozen selection, bounded ambient raster/cache/error/settings. Android device/chooser not exercised.');
 }finally{await browser.close();server.close();}
})().catch(error=>{console.error(error);process.exit(1);});
