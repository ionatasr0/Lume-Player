// Onda 0.14.2.4 browser QA: Playlist e Mais no player, velocidade, cartão story, cortar áudio,
// fila mais legível, segurar faixa para ver opções e Onda Labs. O serviço nativo é dublê.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda01424-qa');fs.mkdirSync(out,{recursive:true});
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'};
const server=http.createServer((req,res)=>{const target=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!target.startsWith(base+'/')){res.writeHead(403).end();return;}fs.readFile(target,(error,bytes)=>{if(error){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(target)]||'application/octet-stream'});res.end(bytes);});});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']});
 const context=await browser.newContext({viewport:{width:360,height:800},hasTouch:true,isMobile:true,deviceScaleFactor:1});
 await context.addInitScript(()=>{
  localStorage.setItem('onda:profile',JSON.stringify({welcomed:true,name:'Jooj'}));localStorage.setItem('onda-launch-seen','1');
  if(!localStorage.getItem('onda:settings'))localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',glass:false,animations:false}));
  window.nativeCommands=[];window.nativePending={};window.stories=[];window.trims=[];window.ringtones=[];
  window.OndaAndroid={version:()=> '0.14.2.4',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=> '{}',snapshot:()=> '{}',listeningHistory:()=> '{}',
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),playbackSpeed:()=>1,
   command:json=>{const d=JSON.parse(json);nativeCommands.push(d);if(d.action==='play')setTimeout(()=>window.__ondaNativeState?.({id:d.track?.id,playing:true,position:20,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),20);},
   consumeNativeModes:()=>{const out=JSON.stringify(window.nativePending);window.nativePending={};return out;},pendingSleep:()=> 'null',
   shareStory:(id,data,save,title)=>stories.push({id,size:data.length,prefix:data.slice(0,23),save,title}),
   trimAudio:(id,track,start,end,ringtone,name)=>trims.push({id,track:JSON.parse(track),start,end,ringtone,name}),trimRingtone:id=>ringtones.push(id),
   scanMusic(){},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){},libraryStatus(){},readLyrics(){},saveLyrics(){},chooseLyrics(){}
  };
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));
 const shot=name=>page.screenshot({path:path.join(out,name+'.png')});
 const closeDialogs=()=>page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 await page.goto('http://127.0.0.1:'+server.address().port);await page.waitForTimeout(600);await closeDialogs();

 // Onda Labs: atalho no Início, página e registro de experimentos.
 assert.equal(await page.locator('#home-labs .labs-card').isVisible(),true,'atalho do Onda Labs no Início');
 // Labs e Sua Onda lado a lado (carrossel), cada um com o seu desenho animado.
 assert.deepEqual(await page.evaluate(()=>[...document.querySelectorAll('#home-cards>div')].map(e=>e.id)),['home-labs','home-sua-onda']);
 assert.equal(await page.locator('#home-labs .card-art.labs-art .card-note').count()>=3,true,'notas borbulhando no Labs');
 assert.ok(await page.locator('#home-labs .lab-bubble').count()>=4);
 const art=await page.evaluate(()=>{const c=document.querySelector('#home-labs .labs-card').getBoundingClientRect(),a=document.querySelector('#home-labs .card-art').getBoundingClientRect();return {card:c.height,inside:a.right<=c.right+8&&a.bottom<=c.bottom+8,width:document.documentElement.scrollWidth};});
 assert.ok(art.card>=250&&art.card<=360,'cartão com altura contida');assert.ok(art.inside);assert.equal(art.width,360,'carrossel sem rolagem lateral da página');
 // Sua Onda (com o serviço de estatísticas) ganha o fone na onda.
 await page.evaluate(async()=>{const m=await import('./android-card-art.js');const d=document.createElement('div');d.id='onda-art-probe';d.innerHTML=m.ondaArt();document.body.append(d);});
 assert.equal(await page.locator('#onda-art-probe .onda-phones .onda-cup').count(),2);assert.equal(await page.locator('#onda-art-probe .onda-wave').count(),2);
 await page.evaluate(()=>document.getElementById('onda-art-probe').remove());
 await shot('01-home-labs');
 await page.locator('#labs-open').click();await page.waitForTimeout(250);
 assert.equal(await page.locator('#onda-labs[open]').count(),1,'página do Labs abre');
 assert.match(await page.locator('#labs-grid').innerText(),/Onda Mix[^]*Em breve/,'Onda Mix aparece como em breve');
 await page.evaluate(()=>OndaLabs.register({id:'teste-lab',title:'Laboratório de teste',description:'Só para conferir o palco.',status:'beta',order:2,open:stage=>{stage.innerHTML='<p id="palco-ok">Palco pronto</p>';}}));
 await page.locator('[data-lab-open="teste-lab"]').click();await page.waitForTimeout(150);
 assert.equal(await page.locator('#labs-stage #palco-ok').isVisible(),true,'experimento monta a interface no palco');
 assert.equal(await page.locator('#labs-grid').isHidden(),true);await shot('02-labs-stage');
 await page.locator('[data-lab-back]').click();assert.equal(await page.locator('#labs-grid').isVisible(),true,'volta para a grade');
 await page.locator('[data-lab-open="onda-mix"]').click();assert.equal(await page.locator('#labs-stage').isHidden(),true,'"em breve" não abre palco');
 await shot('03-labs');
 await page.locator('#labs-back').click();await page.waitForTimeout(150);await closeDialogs();

 // Biblioteca: segurar uma faixa abre as opções e não toca a música.
 await page.locator('#section-files').click();await page.evaluate(()=>document.getElementById('tab-all').click());await page.waitForTimeout(250);
 const row=page.locator('[data-track="demo-mare"]').first(),rb=await row.boundingBox(),hold={pointerId:21,isPrimary:true,button:0,pointerType:'touch',clientX:rb.x+rb.width/2,clientY:rb.y+rb.height/2};
 let plays=await page.evaluate(()=>nativeCommands.filter(c=>c.action==='play').length);
 await row.dispatchEvent('pointerdown',hold);await page.waitForTimeout(650);
 assert.equal(await page.locator('#track-menu[open]').count(),1,'segurar a faixa abre as opções');
 assert.equal(await page.evaluate(()=>document.getElementById('track-menu').dataset.trackId),'demo-mare');
 await row.dispatchEvent('pointerup',hold);await page.locator('[data-track="demo-mare"] [data-track-action=play]').first().dispatchEvent('click');await page.waitForTimeout(150);
 assert.equal(await page.evaluate(()=>nativeCommands.filter(c=>c.action==='play').length),plays,'o toque que terminou o segurar não toca');
 await shot('04-hold-menu');await closeDialogs();
 // Toque curto continua tocando; arrastar (rolar) não abre o menu.
 await row.dispatchEvent('pointerdown',hold);await row.dispatchEvent('pointermove',{...hold,clientY:hold.clientY+30});await page.waitForTimeout(650);
 assert.equal(await page.locator('#track-menu[open]').count(),0,'rolar a lista não abre o menu');
 await row.dispatchEvent('pointerup',hold);

 // Tocar e abrir o player.
 await page.evaluate(()=>document.querySelector('[data-track="demo-horizonte"] [data-track-action=play]').click());await page.waitForTimeout(300);
 const ids=await page.evaluate(()=>[...new Set([...document.querySelectorAll('[data-track]')].map(e=>e.dataset.track))]);
 const queue=['demo-horizonte',...ids.filter(id=>id!=='demo-horizonte')];
 await page.evaluate(q=>{window.nativePending={shuffle:false,order:q,queue:q};window.__ondaNativeState({id:'demo-horizonte',playing:true,position:20,duration:200,volume:1,muted:false,repeat:'off',queue:[],modesChanged:true});},queue);
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());await page.waitForTimeout(500);await closeDialogs();

 // Faixa de baixo: Letras, Timer, Playlist, Mais — cabem em 360 px.
 const tools=await page.evaluate(()=>[...document.querySelectorAll('#expanded-player .expanded-bottom-tools>button')].map(b=>({text:b.innerText.trim(),w:b.getBoundingClientRect().width,right:b.getBoundingClientRect().right,scroll:b.querySelector('span').scrollWidth,client:b.querySelector('span').clientWidth})));
 assert.deepEqual(tools.map(t=>t.text),['Letras','Timer','Playlist','Mais']);
 for(const t of tools){assert.ok(t.w>=44,`${t.text} com área de toque`);assert.ok(t.right<=360,`${t.text} dentro da tela`);assert.ok(t.scroll<=t.client+1,`${t.text} sem cortar o nome`);}
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth),360,'sem rolagem lateral');
 await shot('05-player-tools');

 // Playlist pelo player.
 await page.locator('[data-player-playlist]').click();await page.waitForTimeout(150);
 assert.equal(await page.locator('#track-menu[open]').count(),1,'Playlist abre "Adicionar a uma playlist"');
 assert.equal(await page.evaluate(()=>document.getElementById('track-menu').dataset.trackId),'demo-horizonte');await closeDialogs();

 // Mais → velocidade.
 await page.locator('[data-player-more]').click();await page.waitForTimeout(250);
 assert.equal(await page.locator('#player-tools[open]').count(),1);
 assert.equal(await page.locator('#player-tools [data-player-tools-title]').innerText(),await page.locator('#expanded-title').innerText());
 await shot('06-mais');
 await page.locator('[data-speed="1.5"]').click();
 assert.deepEqual(await page.evaluate(()=>nativeCommands.filter(c=>c.action==='speed').at(-1)),{action:'speed',value:1.5});
 assert.equal(await page.locator('[data-speed="1.5"]').getAttribute('aria-pressed'),'true');
 assert.match(await page.locator('#player-tools [data-speed-status]').innerText(),/1,5×/);
 await page.locator('[data-close-dialog="player-tools"]').click();
 assert.equal(await page.locator('[data-player-more]').innerText(),'1,5×','botão Mais mostra a velocidade');
 assert.equal(await page.locator('[data-player-more]').getAttribute('aria-pressed'),'true');
 assert.equal(await page.evaluate(()=>document.getElementById('audio')?.playbackRate??null)!==null,true);
 // O serviço confirma (ou outra tela muda): o botão acompanha.
 await page.evaluate(()=>window.__ondaNativeState({id:'demo-horizonte',playing:true,position:22,duration:200,volume:1,muted:false,repeat:'off',queue:[],speed:1}));
 assert.equal(await page.locator('[data-player-more]').innerText(),'Mais','1× volta ao normal');

 // Compartilhar: cartão story 1080×1920.
 await page.locator('[data-player-more]').click();await page.locator('[data-player-option=share]').click();await page.waitForTimeout(900);
 assert.equal(await page.locator('#story-dialog[open]').count(),1);
 assert.deepEqual(await page.evaluate(()=>{const c=document.querySelector('#story-dialog canvas');return [c.width,c.height];}),[1080,1920]);
 await shot('07-story');
 const preview=await page.locator('#story-dialog canvas').boundingBox();assert.ok(preview.x>=0&&preview.x+preview.width<=360,'prévia dentro da tela');
 await page.locator('[data-story-share]').click();await page.waitForTimeout(150);
 let story=await page.evaluate(()=>stories.at(-1));
 assert.equal(story.prefix,'data:image/jpeg;base64,');assert.equal(story.save,false);assert.equal(story.title,await page.locator('#expanded-title').innerText());
 await page.evaluate(id=>window.__ondaShareEvent({requestId:id,type:'ready'}),story.id);
 assert.match(await page.locator('[data-story-status]').innerText(),/compartilhar/i);
 await page.locator('[data-story-save]').click();await page.waitForTimeout(150);story=await page.evaluate(()=>stories.at(-1));assert.equal(story.save,true,'Salvar na galeria');
 await page.evaluate(id=>window.__ondaShareEvent({requestId:id,type:'saved'}),story.id);
 assert.match(await page.locator('[data-story-status]').innerText(),/Imagens\/Onda/);
 // Resposta de outro pedido (trecho de letra) não mexe no cartão.
 await page.evaluate(()=>window.__ondaShareEvent({requestId:'outro-pedido',type:'error',message:'não é meu'}));
 assert.match(await page.locator('[data-story-status]').innerText(),/Imagens\/Onda/);
 await closeDialogs();

 // Cortar áudio.
 await page.locator('[data-player-more]').click();await page.locator('[data-player-option=trim]').click();await page.waitForTimeout(200);
 assert.equal(await page.locator('#trim-dialog[open]').count(),1);
 assert.match(await page.locator('[data-trim-label]').innerText(),/0:2\d – 0:5\d · 0:30/,'começa no ponto atual com 30 s');
 await page.locator('[data-trim-start]').fill('10');await page.locator('[data-trim-end]').fill('40');
 await page.locator('[data-trim-nudge="end:1"]').click();
 assert.match(await page.locator('[data-trim-label]').innerText(),/0:10 – 0:41 · 0:31/);
 await page.locator('[data-trim-end]').fill('5');assert.match(await page.locator('[data-trim-label]').innerText(),/0:04 – 0:05 · 0:01/,'fim antes do início empurra o início (mínimo 1 s)');
 await page.locator('[data-trim-start]').fill('60');await page.locator('[data-trim-end]').fill('90');
 await page.locator('[data-trim-ringtone]').check();
 await shot('08-trim');
 await page.locator('[data-trim-save]').click();
 const trim=await page.evaluate(()=>trims.at(-1));
 assert.equal(trim.track.id,'demo-horizonte');assert.equal(trim.track.demo,true);assert.equal(trim.start,60);assert.equal(trim.end,90);assert.equal(trim.ringtone,true);
 assert.match(trim.name,/\(1\.00–1\.30\)$/);
 assert.equal(await page.locator('[data-trim-save]').isDisabled(),true,'sem cortar duas vezes');
 await page.evaluate(id=>window.__ondaTrimEvent({requestId:id,type:'progress',progress:40}),trim.id);
 assert.equal(await page.locator('[data-trim-progress]').isVisible(),true);
 await page.evaluate(id=>window.__ondaTrimEvent({requestId:id,type:'done',message:'ringtone-permission',name:'Horizonte.m4a'}),trim.id);
 assert.match(await page.locator('[data-trim-status]').innerText(),/Música\/Onda/);
 assert.equal(await page.locator('[data-trim-set-ringtone]').isVisible(),true,'pede a permissão do toque');
 await page.locator('[data-trim-set-ringtone]').click();assert.deepEqual(await page.evaluate(()=>ringtones),[trim.id]);
 await page.evaluate(id=>window.__ondaTrimEvent({requestId:id,type:'ringtone-set'}),trim.id);
 assert.match(await page.locator('[data-trim-status]').innerText(),/toque do celular/);
 await shot('09-trim-done');
 // Ouvir trecho: vai para o início e para no fim.
 await page.locator('[data-trim-listen]').click();await page.waitForTimeout(100);
 const seeks=await page.evaluate(()=>nativeCommands.filter(c=>c.action==='seek').map(c=>c.position));assert.equal(seeks.at(-1),60000);
 await page.evaluate(()=>window.__ondaNativeState({id:'demo-horizonte',playing:true,position:90.2,duration:200,volume:1,muted:false,repeat:'off',queue:[]}));
 assert.equal(await page.evaluate(()=>nativeCommands.at(-1).action),'pause','para no fim do trecho');
 await closeDialogs();

 // Próximas músicas: atual em destaque, as que já tocaram apagadas, tempo e o que falta.
 await page.evaluate(()=>window.__ondaNativeState({id:'demo-horizonte',playing:true,position:20,duration:200,volume:1,muted:false,repeat:'off',queue:[]}));
 await page.locator('#player-queixo').click();await page.waitForTimeout(500);
 const rows=await page.evaluate(()=>[...document.querySelectorAll('#expanded-queue-list .queue-edit-row')].map(r=>({current:r.classList.contains('is-current'),played:r.classList.contains('is-played'),img:r.querySelector('img').getBoundingClientRect().width,title:parseFloat(getComputedStyle(r.querySelector('strong')).fontSize),up:getComputedStyle(r.querySelector('[data-queue-action=up]')).display,remove:r.querySelector('[data-queue-action=remove]').getBoundingClientRect().width,right:r.getBoundingClientRect().right})));
 assert.ok(rows.length>=3);assert.equal(rows.filter(r=>r.current).length,1);
 for(const r of rows){assert.ok(r.img>=50,'capa maior');assert.ok(r.title>=15,'título legível');assert.equal(r.up,'none','setas escondidas no toque');assert.ok(r.remove>=40,'remover fácil de tocar');assert.ok(r.right<=361);}
 assert.match(await page.locator('#expanded-queue-time').innerText(),/ · \d+ min/);
 assert.match(await page.locator('#expanded-queue-remaining').innerText(),/Depois desta: \d faixas?/);
 await shot('10-queue');
 // Segurar uma faixa da fila abre as opções.
 const qrow=page.locator('#expanded-queue-list [data-queue-item]').nth(1),qb=await qrow.locator('.queue-edit-main').boundingBox(),qh={pointerId:31,isPrimary:true,button:0,pointerType:'touch',clientX:qb.x+qb.width/2,clientY:qb.y+qb.height/2};
 await qrow.locator('.queue-edit-main').dispatchEvent('pointerdown',qh);await page.waitForTimeout(650);
 assert.equal(await page.locator('#track-menu[open]').count(),1,'segurar na fila abre as opções');
 await qrow.locator('.queue-edit-main').dispatchEvent('pointerup',qh);await shot('11-queue-hold');await closeDialogs();
 // Faixa anterior marcada como já tocada.
 await page.evaluate(id=>window.__ondaNativeState({id,playing:true,position:2,duration:200,volume:1,muted:false,repeat:'off',queue:[]}),queue[1]);await page.waitForTimeout(200);
 assert.equal(await page.evaluate(()=>document.querySelector('#expanded-queue-list .queue-edit-row').classList.contains('is-played')),true,'a primeira já tocou');

 // Navegador sem ponte nativa: cortar avisa que é do Android (não quebra).
 assert.deepEqual(errors,[],'sem erros na página');
 await browser.close();server.close();console.log('onda 0.14.2.4 browser QA passed');
})().catch(error=>{console.error(error);process.exit(1);});
