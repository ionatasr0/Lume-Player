// Real bundled interface in Chromium. Android IO/transport below are bridge doubles.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda013-qa');fs.mkdirSync(out,{recursive:true});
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
  window.OndaAndroid={version:()=> '0.13.0-alpha',hasTrack:()=>true,setAppearance(){},consumeOpenPlayer:()=>false,storageReport:()=> '{}',listeningHistory:()=> '{}',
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
 if(process.argv.includes('--performance')){
  await page.locator('#back-to-library').click();await page.locator('#section-settings').click();await page.locator('#settings-animations').check();await page.locator('#section-home').click();await page.locator('.now-playing-text').click();await page.waitForTimeout(400);
  const results={};
  for(const glass of [false,true]){
   await page.evaluate(value=>{document.documentElement.dataset.glass=String(value);},glass);
   const samples={classic:[],lyrics:[],vinyl:[]};
   // Rotate trial order to spread warm-up/load effects across the three modes.
   for(let round=0;round<3;round++)for(const value of ['classic','lyrics','vinyl'].slice(round).concat(['classic','lyrics','vinyl'].slice(0,round))){
    await mode(value);await state('a',8,true);await page.waitForTimeout(120);
    // A folha precisa estar parada (o retorno do arraste anterior pode demorar mais no Chromium por software).
    await page.waitForFunction(()=>!document.getElementById('expanded-player').getAnimations().length,null,{timeout:5000});
    const frames=await page.evaluate(async()=>{
     const panel=document.getElementById('expanded-player'),header=document.getElementById('expanded-header'),rect=header.getBoundingClientRect(),x=rect.left+100,y=rect.top+20;
     const send=(type,dy)=>header.dispatchEvent(new PointerEvent(type,{bubbles:true,pointerId:73,pointerType:'mouse',isPrimary:true,button:0,buttons:type==='pointercancel'?0:1,clientX:x,clientY:y+dy}));
     send('pointerdown',0);let last=await new Promise(requestAnimationFrame);const times=[];
     for(let i=1;i<=24;i++){
      const now=await new Promise(requestAnimationFrame);times.push(now-last);last=now;send('pointermove',i*6);
     }
     const moved=panel.style.transform.includes('translateY');send('pointercancel',144);
     if(!moved)throw Error('The benchmark must exercise the actual sheet gesture handler');return times;
    });
    samples[value].push(...frames);await page.waitForTimeout(370);
   }
   const percentile=(values,p)=>[...values].sort((a,b)=>a-b)[Math.floor((values.length-1)*p)];
   const summary=Object.fromEntries(Object.entries(samples).map(([name,frames])=>[name,{frames:frames.length,medianMs:percentile(frames,.5),p90Ms:percentile(frames,.9)}]));
   results[glass?'glass':'original']=summary;
  }
  fs.writeFileSync(path.join(out,'drag-performance.json'),JSON.stringify({browser:browser.version(),viewport:{width:390,height:844},method:'24 real animation frames per synthetic pointer drag through the existing gesture handler; 3 rotated-order trials/mode/style; software Chromium; p90 tolerance 25% + 3ms for host noise',results},null,2));
  for(const [style,summary] of Object.entries(results))for(const name of ['lyrics','vinyl'])assert.ok(summary[name].p90Ms<=summary.classic.p90Ms*1.25+3,JSON.stringify({style,summary})+': material drag regression');
  console.log('Onda drag comparison passed:',JSON.stringify(results));assert.deepEqual(errors,[]);return;
 }
 const start=await transport();
 for(const value of ['lyrics','vinyl','classic','lyrics'])await mode(value);
 await page.locator('.lyric-line').first().waitFor();
 assert.deepEqual(await transport(),start,'mode changes issue zero transport commands');
 assert.equal(await page.locator('#audio').count(),1);assert.equal(await page.locator('#expanded-play').count(),1);assert.equal(await page.locator('#player-queixo').count(),1);
 assert.equal(await page.locator('.lyrics-source').textContent(),'LRC da pasta');
 await state('a',2.2,true);assert.equal(await page.locator('.lyric-line.is-current').textContent(),'Coração no compasso');
 await state('a',1.8,true);await page.waitForTimeout(350);assert.equal(await page.locator('.lyric-line.is-current').textContent(),'Coração no compasso','interpolation uses the existing native clock');
 await mode('classic');await state('a',8,true);assert.equal(await page.locator('.lyric-line.is-current').textContent(),'Coração no compasso','hidden lyrics do not update DOM');await mode('lyrics');
 const originalNode=await page.locator('.lyric-line').first().elementHandle();
 await page.locator('[data-lyric-index="3"]').click();
 const afterSeek=await transport();assert.equal(afterSeek.length,start.length+1);assert.deepEqual(afterSeek.at(-1),{action:'seek',position:6000});
 assert.equal(await originalNode.evaluate(node=>node===document.querySelector('.lyric-line')),true,'time updates preserve list nodes');
 // User scroll takes precedence, and touch scrolling never dismisses the player.
 await page.locator('#lyrics-viewport').evaluate(e=>{e.dispatchEvent(new WheelEvent('wheel'));e.scrollTop=700;});
 await state('a',10,true);assert.ok(await page.locator('#lyrics-viewport').evaluate(e=>e.scrollTop)>600,'manual scroll is respected');
 await page.waitForTimeout(4700);await state('a',12,true);await page.waitForTimeout(100);
 assert.ok(await page.locator('#lyrics-viewport').evaluate(e=>e.scrollTop)<700,'follow resumes after manual reading');
 await state('b',0,false);await page.locator('.lyrics-status p').filter({hasText:'Sem letras por enquanto. A música continua.'}).waitFor();
 await page.locator('.lyrics-status [data-add-lyrics]').click();await page.locator('#lyrics-text').fill('[00:01.00] Minha letra\n[00:05] Meu próximo verso');await page.locator('#lyrics-save').click();
 await page.locator('.lyric-line').first().filter({hasText:'Minha letra'}).waitFor();
 await page.locator('.lyrics-heading [data-add-lyrics]').click();await page.locator('#lyrics-choose').click();await page.locator('.lyric-line').first().filter({hasText:'Letra escolhida'}).waitFor();
 await page.reload();await page.locator('#expanded-title').waitFor({state:'attached'});await page.locator('.now-playing-text').click();
 assert.equal(await page.locator('#expanded-player').getAttribute('data-player-mode'),'lyrics','last presentation survives restart');
 await state('b',0,false);await page.locator('.lyric-line').first().filter({hasText:'Letra escolhida'}).waitFor();
 await state('c',0,false);await page.waitForFunction(()=>document.getElementById('lyrics-viewport').dataset.synced==='false'&&document.querySelector('.lyric-line')?.textContent==='Uma letra sem relógio');
 assert.equal(await page.locator('button.lyric-line').count(),0,'untimed text cannot seek');
 await state('a',1,false);await page.waitForTimeout(30);
 // Themes/Glass, all presentations, and short portrait/landscape windows.
 const geometry=[];
 for(const [theme,glass] of [['dark',false],['amoled',false],['light',false],['dark',true],['light',true]]){
  await page.evaluate(({theme,glass})=>{document.documentElement.dataset.theme=theme;document.documentElement.dataset.glass=String(glass);},{theme,glass});
  for(const value of ['classic','lyrics','vinyl']){
   await mode(value);
   for(const size of [{width:390,height:844},{width:320,height:480},{width:640,height:360},{width:568,height:320},{width:1280,height:900}]){
    await page.setViewportSize(size);
    await page.waitForFunction(()=>Math.abs(document.getElementById('expanded-player').clientHeight-innerHeight)<1);
    await page.waitForTimeout(80);
    const result=await page.evaluate(()=>{
     const rect=s=>document.querySelector(s).getBoundingClientRect().toJSON(),panel=document.getElementById('expanded-player'),main=document.getElementById('expanded-main-page');
     return {main:rect('#expanded-main-page'),queixo:rect('#player-queixo'),timeline:rect('.sheet-timeline'),actions:rect('.expanded-actions'),tools:rect('.expanded-bottom-tools'),lyrics:rect('#lyrics-viewport'),art:rect('#media-stage'),vinyl:rect('#vinyl-disc'),scroll:main.scrollHeight,client:main.clientHeight,panelScroll:panel.scrollHeight,panelClient:panel.clientHeight,panelTop:panel.scrollTop,panelOverflow:getComputedStyle(panel).overflowY,width:innerWidth,height:innerHeight,documentWidth:document.documentElement.scrollWidth,backdrop:getComputedStyle(document.querySelector('.expanded-actions>.icon-button')).backdropFilter};
    });
    const label=JSON.stringify({theme,glass,value,size,...result});
    assert.ok(result.scroll<=result.client+1,label+': no player scrolling');
    // Glass has an intentionally oversized, clipped background pseudo-element.
    assert.ok(result.panelScroll<=result.panelClient+1||glass&&result.panelOverflow==='hidden'&&result.panelTop===0,label+': no panel scrolling');
    assert.ok(result.queixo.bottom<=size.height+1&&result.queixo.bottom>=size.height-(size.width>680?22:14),label+': no empty chin space');
    assert.ok(result.timeline.bottom<=result.actions.top+1&&result.actions.bottom<=result.tools.top+1&&result.tools.bottom<=result.queixo.top+1,label+': controls do not overlap');
    assert.ok(result.documentWidth<=size.width,label+': no horizontal overflow');assert.equal(result.backdrop,'none');
    if(value==='lyrics')assert.ok(result.lyrics.height>=35&&result.lyrics.bottom<=result.timeline.top+1||size.width>size.height,label+': lyrics remain usable');
    if(value==='vinyl')assert.ok(result.vinyl.width>35&&Math.abs(result.vinyl.width-result.vinyl.height)<2,label+': circular disc');
    geometry.push({theme,glass,value,size,...result});
   }
   await page.setViewportSize({width:390,height:844});await page.screenshot({path:path.join(out,`${theme}-${glass?'glass':'original'}-${value}.png`)});
  }
 }
 await mode('vinyl');await state('a',1,true);
 assert.equal(await page.locator('#vinyl-disc').evaluate(e=>e.getAnimations().filter(a=>a.playState==='running').length),0,'app animations preference stops rotation');
 await state('b',0,false);assert.equal(await page.locator('.vinyl-label').getAttribute('data-empty'),'true','no cover uses the Onda label');
 await state('a',1,false);await page.waitForFunction(()=>document.querySelector('.vinyl-label').dataset.empty==='false');
 assert.equal(await page.locator('.vinyl-label img.is-visible').count(),1,'loaded artwork replaces the label without duplicating the disc');
 // Motion enabled: rotation slows to a stop, resumes the same angle, and sleeps
 // behind the queue, collapsed sheet and hidden document.
 await page.locator('#back-to-library').click();await page.locator('#section-settings').click();await page.locator('#settings-animations').check();await page.locator('#section-home').click();await page.locator('.now-playing-text').click();await page.waitForTimeout(400);await mode('vinyl');
 const angle=()=>page.locator('#vinyl-disc').evaluate(e=>{const m=new DOMMatrixReadOnly(getComputedStyle(e).transform);return (Math.atan2(m.b,m.a)*180/Math.PI+360)%360;});
 const difference=(a,b)=>Math.abs((a-b+540)%360-180);
 await state('a',1,true);await page.waitForFunction(()=>{const m=new DOMMatrixReadOnly(getComputedStyle(document.getElementById('vinyl-disc')).transform);return (Math.atan2(m.b,m.a)*180/Math.PI+360)%360>1;},null,{timeout:3000});const turning=await angle();assert.ok(turning>1);
 await state('a',1.3,false);await page.waitForTimeout(1000);const paused=await angle();await page.waitForTimeout(120);assert.ok(difference(paused,await angle())<.1,'pause stops at its current angle');
 await state('a',1.3,true);const resumed=await angle();assert.ok(difference(resumed,paused)<3,'resume preserves angle');await page.waitForTimeout(200);assert.ok(difference(await angle(),paused)>3,'rotation continues');
 await page.locator('#player-queixo').click();await page.waitForTimeout(250);assert.equal(await page.locator('#vinyl-disc').evaluate(e=>e.getAnimations().filter(a=>a.playState==='running').length),0,'queue suspends vinyl');await page.locator('#queue-return-player').click();await page.waitForTimeout(250);
 await page.evaluate(()=>{Object.defineProperty(document,'hidden',{configurable:true,value:true});document.dispatchEvent(new Event('visibilitychange'));});assert.equal(await page.locator('#vinyl-disc').evaluate(e=>e.getAnimations().filter(a=>a.playState==='running').length),0,'hidden document suspends vinyl');
 await page.evaluate(()=>{delete document.hidden;document.dispatchEvent(new Event('visibilitychange'));});
 await page.emulateMedia({reducedMotion:'reduce'});await page.waitForFunction(()=>!document.getElementById('vinyl-disc').getAnimations().some(a=>a.playState==='running'),null,{timeout:3000}).catch(()=>{});assert.equal(await page.locator('#vinyl-disc').evaluate(e=>e.getAnimations().filter(a=>a.playState==='running').length),0,'system reduced motion stops rotation');await page.emulateMedia({reducedMotion:'no-preference'});
 await page.locator('#back-to-library').click();await page.waitForFunction(()=>!document.getElementById('expanded-player').classList.contains('is-expanded'),null,{timeout:3000});await page.waitForTimeout(100);assert.equal(await page.locator('#vinyl-disc').evaluate(e=>e.getAnimations().filter(a=>a.playState==='running').length),0,'closed sheet suspends vinyl');
 const settings=await page.evaluate(()=>JSON.parse(localStorage.getItem('onda:settings')));assert.deepEqual(settings.favorites,['b']);assert.equal(settings.futurePreference,'preserved');assert.deepEqual(settings.queue,['a','b','c']);
 // Browser fallback uses an ordinary authorized file selection and its own
 // IndexedDB store. No Android bridge, folder probing or network lyric lookup.
 const webContext=await browser.newContext({viewport:{width:390,height:844}});
 await webContext.addInitScript(()=>{if(!localStorage.getItem('onda:profile'))localStorage.setItem('onda:profile',JSON.stringify({welcomed:true}));/* 0.14: recepção já vista */if(!localStorage.getItem('qa-web-seeded')){localStorage.setItem('qa-web-seeded','yes');localStorage.setItem('onda:settings',JSON.stringify({currentId:'demo-orbita',queue:['demo-orbita'],baseQueue:['demo-orbita'],animations:false,playerMode:'lyrics'}));}});
 const web=await webContext.newPage(),requests=[];web.on('pageerror',e=>errors.push(e.stack));web.on('request',r=>requests.push(r.url()));
 await web.goto('http://127.0.0.1:'+server.address().port);await web.locator('#expanded-title').filter({hasText:'Órbita'}).waitFor({state:'attached'});await web.locator('.now-playing-text').click();
 await web.locator('.lyrics-status p').filter({hasText:'Sem letras por enquanto. A música continua.'}).waitFor();
 await web.locator('.lyrics-status [data-add-lyrics]').click();assert.match(await web.locator('#lyrics-platform-note').textContent(),/No navegador/);
 await web.locator('#lyrics-file').setInputFiles({name:'onda.lrc',mimeType:'text/plain',buffer:Buffer.from('[00:01.00] Coração tranquilo\n[00:03] A onda continua','latin1')});
 await web.locator('.lyric-line').first().filter({hasText:'Coração tranquilo'}).waitFor();
 await web.reload();await web.locator('#expanded-title').filter({hasText:'Órbita'}).waitFor({state:'attached'});await web.locator('.now-playing-text').click();await web.locator('.lyric-line').first().filter({hasText:'Coração tranquilo'}).waitFor();
 assert.ok(requests.every(url=>url.startsWith('http://127.0.0.1:')||url.startsWith('blob:')||url.startsWith('data:')),'offline sources never call a lyric service');await webContext.close();
 assert.deepEqual(errors,[]);fs.writeFileSync(path.join(out,'geometry.json'),JSON.stringify({geometry,errors},null,2));
 console.log('Onda 0.13 browser QA passed: one session, zero extra transport on mode switch, exact lyric seek, native time highlight/interpolation, manual/follow scrolling, source/user persistence, web LRC/Latin-1/IndexedDB fallback, 75 theme/layout combinations, original controls/EQ access/queixo, Vinyl cover/placeholder/pause/resume and visibility/reduced motion. Android bridge is simulated; device IO is not claimed.');
 }finally{await browser.close();server.close();}
})().catch(error=>{console.error(error);process.exitCode=1;server.close();});
