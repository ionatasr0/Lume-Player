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
 await context.addInitScript(()=>{if(!localStorage.getItem('onda:profile'))localStorage.setItem('onda:profile',JSON.stringify({welcomed:true}));/* 0.14: recepção já vista */
  window.nativeCommands=[];
  if(!localStorage.getItem('qa-initialized')){localStorage.setItem('qa-initialized','true');localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',glass:false,animations:false,futurePreference:'preserved'}));}
  window.OndaAndroid={version:()=> '0.12.0-alpha',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=> '{}',snapshot:()=> '{}',listeningHistory:()=> '{}',
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   command:json=>{nativeCommands.push(JSON.parse(json));},scanMusic(){},resolveMusic(){},cancelMusicScan(){},pickMusicFiles(id,flac,videos){window.lastPick={flac,videos};},
   inspectMusicFormats:(requestId)=>setTimeout(()=>window.__ondaMusicDiscovery?.({requestId,type:'done'}),0),
   // Onda Vault em memória: guarda ids e tamanhos como o nativo faria.
   vaultReport(){const v=JSON.parse(localStorage.getItem('qa-vault')||'{}');const ids=Object.keys(v);return JSON.stringify({count:ids.length,bytes:ids.reduce((n,id)=>n+v[id],0),files:ids.length,ids});},
   vaultSave(requestId,json){window.vaultSaves=(window.vaultSaves||0)+1;const tracks=JSON.parse(json);let i=0;const v=JSON.parse(localStorage.getItem('qa-vault')||'{}');let saved=0,already=0;
     const step=()=>{if(i<tracks.length){window.__ondaVaultEvent({requestId,type:'progress',done:i,total:tracks.length,title:tracks[i].title});if(v[tracks[i].id])already++;else{v[tracks[i].id]=12345678;saved++;}i++;setTimeout(step,20);return;}
       localStorage.setItem('qa-vault',JSON.stringify(v));window.__ondaVaultEvent({requestId,type:'done',saved,already,failed:0,errors:[],report:JSON.parse(window.OndaAndroid.vaultReport())});};setTimeout(step,10);},
   vaultRemove(json){const v=JSON.parse(localStorage.getItem('qa-vault')||'{}');for(const id of JSON.parse(json))delete v[id];localStorage.setItem('qa-vault',JSON.stringify(v));return window.OndaAndroid.vaultReport();},
   vaultCancel(){},
   // Sua Onda em memória: relatório no formato do ListeningStats nativo.
   listeningStats(period){
     if(localStorage.getItem('qa-stats-cleared'))return JSON.stringify({period,totalMs:0,plays:0,distinctTracks:0,totals:{today:0,week:0,month:0,year:0,all:0},tracks:[],artists:[],albums:[],history:[],series:[]});
     window.statsCalls=(window.statsCalls||[]).concat(period);
     const now=new Date(),key=d=>d.getFullYear()*10000+(d.getMonth()+1)*100+d.getDate();const series=[];
     for(let i=0;i<20;i++){const d=new Date(now);d.setDate(now.getDate()-i);series.push({key:key(d),ms:(i*37%11+1)*600000});}
     const scale={today:.05,week:.25,month:1,year:3,all:4}[period]||1;
     return JSON.stringify({period,from:period==='week'?key(new Date(now.getFullYear(),now.getMonth(),now.getDate()-now.getDay())):0,totalMs:Math.round(152280000*scale),plays:Math.round(214*scale),distinctTracks:38,
       totals:{today:7600000,week:38000000,month:152280000,year:456840000,all:609120000},
       tracks:[{id:'demo-orbita',title:'Órbita',artist:'Estúdio ONDA',album:'Sessão ONDA, Vol. 01',plays:31,ms:5520000},{id:'demo-horizonte',title:'Horizonte',artist:'Estúdio ONDA',album:'Sessão ONDA, Vol. 01',plays:22,ms:3900000},{id:'gone',title:'Faixa removida',artist:'NX Zero',album:'Sete chaves',plays:9,ms:1900000}],
       artists:[{name:'Estúdio ONDA',ms:9420000,plays:53,track:'demo-orbita'},{name:'NX Zero',ms:1900000,plays:9,track:'gone'}],
       albums:[{name:'Sessão ONDA, Vol. 01',artist:'Estúdio ONDA',ms:9420000,plays:53,track:'demo-horizonte'}],
       history:[{id:'demo-orbita',title:'Órbita',artist:'Estúdio ONDA',at:Date.now()-5*60000,ms:30000},{id:'demo-horizonte',title:'Horizonte',artist:'Estúdio ONDA',at:Date.now()-26*3600000,ms:32000}],
       series:period==='all'?[{key:now.getFullYear()*100+now.getMonth()+1,ms:152280000}]:series,seriesUnit:period==='all'?'month':'day'});
   },
   clearListeningStats(){localStorage.setItem('qa-stats-cleared','1');return true;}
  };
 });
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.stack));const url='http://127.0.0.1:'+server.address().port;
 const shot=name=>page.screenshot({path:path.join(out,name+'.png')});
 await page.goto(url);await page.waitForTimeout(400);
 const run=name=>stage==='all'||stage===name;

 if(run('etapa0')){
  // Sem aba de vídeos e sem textos de vídeo na biblioteca.
  await page.locator('#section-files').click();await page.evaluate(()=>document.getElementById('tab-all').click());await page.waitForTimeout(300);
  assert.equal(await page.locator('#tab-videos,#video-count').count(),0,'aba Vídeos removida');
  assert.ok(!(await page.locator('#drop-zone').textContent()).toLowerCase().includes('vídeo'),'importação sem vídeo');
  // 2026: o antigo "Identificar músicas" saiu da interface; a sugestão agora leva ao Explorer (Pastas › Adicionar músicas).
  assert.equal(await page.locator('#files-screen .identify-music,[data-identify-music]').count(),0,'sem o explorador antigo');
  const card=page.locator('#files-screen .explorer-hint');
  if(await card.isVisible()){await shot('etapa0-sugestao');await card.locator('[data-dismiss]').click();assert.ok(!(await card.isVisible()),'X esconde a sugestão');
    assert.equal(await page.evaluate(()=>localStorage.getItem('onda:explorer-hint-dismissed')),'true');}
  await page.reload();await page.waitForTimeout(400);await page.locator('#section-files').click();await page.waitForTimeout(200);
  assert.ok(!(await page.locator('#files-screen .explorer-hint').isVisible()),'continua escondida depois de reabrir');
  await shot('etapa0-sem-sugestao');
  // Vincular originais de versões anteriores continua nas Configurações (usa a revisão em lote).
  await page.locator('#section-settings').click();await page.waitForTimeout(300);
  await page.locator('#android-link-originals').click();assert.ok(await page.locator('#music-discovery-dialog[open]').count(),'revisão abre pelas Configurações');
  await page.keyboard.press('Escape');
  await page.locator('#section-files').click();await page.evaluate(()=>document.getElementById('tab-all').click());await page.waitForTimeout(200);await page.locator('#drop-zone').click();await page.waitForTimeout(300);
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
  // 0.200.22: vidro mais transparente (16% de preenchimento) e desfoque de 26px com mais saturação.
  assert.match(dock.blur,/blur\(26px\) saturate\(1\.85\)/,'barra com desfoque de 26px');assert.match(dock.bg,/0\.(16|34)\)$/,'vidro bem transparente (16% no escuro, 34% no claro)');
  // Cartões em lista não recebem desfoque (desempenho).
  const card=await page.locator('.settings-content .settings-section').first().evaluate(e=>getComputedStyle(e).backdropFilter);assert.equal(card,'none');
  // Toques continuam chegando aos controles por baixo do vidro.
  await page.locator('#section-home').click();await page.waitForTimeout(200);assert.equal(await page.evaluate(()=>document.body.dataset.section||document.querySelector('#section-home').getAttribute('aria-selected')),await page.evaluate(()=>document.body.dataset.section?'home':'true'));
  await shot('glass-inicio');
  await page.locator('#section-settings').click();await page.locator('#settings-style').selectOption('original');
  assert.equal(await page.evaluate(()=>document.documentElement.dataset.glass),'false','volta ao Original');
  console.log('Onda Glass ok: opção salva, desfoque 26px e 16% de opacidade nas superfícies flutuantes, cartões sem desfoque, volta ao Original.');
 }
 if(run('vault')){
  await page.evaluate(async()=>{
   const request=indexedDB.open('onda-music',2),db=await new Promise(resolve=>request.onsuccess=()=>resolve(request.result));
   const tx=db.transaction(['tracks'],'readwrite');
   const songs=[['a','Razões e emoções','NX Zero','FLAC'],['b','Do lado de cá','Chimarruts','MP3'],['c','Sol de inverno','Artista de teste','FLAC']];
   songs.forEach(([id,title,artist,format],i)=>tx.objectStore('tracks').put({id,title,artist,album:'Meu álbum',fileName:id+'.'+format.toLowerCase(),format,mime:format==='FLAC'?'audio/flac':'audio/mpeg',kind:'audio',nativeSource:{provider:'document',uri:'content://qa/'+id},storageVersion:3,tagVersion:2,fileSize:12345678,contentHash:'qa-'+id,duration:200,color:i,addedAt:10-i,availability:id==='c'?'missing':'available'}));
   await new Promise(r=>tx.oncomplete=r);
  });
  await page.reload();await page.waitForTimeout(500);
  await page.locator('#section-settings').click();await page.waitForTimeout(200);
  assert.ok(await page.locator('#vault-settings').isVisible(),'seção Onda Vault nas Configurações');
  assert.equal(await page.locator('#vault-count').textContent(),'Nenhuma música guardada');
  await page.locator('#vault-settings').scrollIntoViewIfNeeded();await shot('vault-configuracoes');
  await page.locator('#vault-manage').click();await page.locator('#vault-dialog[open]').waitFor();
  assert.equal(await page.locator('#vault-list .vault-row').count(),3,'só músicas reais, sem as demonstrações');
  await page.locator('#vault-select-all').check();
  assert.equal(await page.locator('#vault-save').textContent(),'Salvar no Onda (3)');
  await page.locator('#vault-save').click();await page.waitForFunction(()=>!document.getElementById('vault-dialog').classList.contains('is-busy'));
  assert.equal(await page.locator('#vault-dialog-summary').textContent(),'3 músicas guardadas · 35 MB ocupados');
  assert.equal(await page.locator('#vault-list .vault-badge').count(),3,'todas marcadas como No Vault');
  await shot('vault-gerenciar');
  // Salvar de novo não duplica: nada é pedido ao nativo.
  const saves=await page.evaluate(()=>window.vaultSaves);
  await page.locator('#vault-select-all').check();assert.ok(await page.locator('#vault-save').isDisabled(),'nada novo para salvar');
  // Excluir uma cópia pede confirmação e mantém a música na biblioteca.
  await page.locator('#vault-select-all').uncheck();await page.locator('[data-vault-id="b"]').check();
  await page.locator('#vault-delete').click();await page.locator('#vault-confirm[open]').waitFor();await shot('vault-confirmar');
  await page.locator('#vault-confirm-yes').click();
  assert.equal(await page.locator('#vault-dialog-summary').textContent(),'2 músicas guardadas · 24 MB ocupados');
  await page.locator('#vault-dialog [data-close-dialog]').click();
  assert.equal(await page.evaluate(()=>window.vaultSaves),saves);
  // Biblioteca: uma entrada por música, selo do Vault e aviso de original indisponível.
  await page.locator('#section-files').click();await page.evaluate(()=>document.getElementById('tab-all').click());await page.waitForTimeout(300);
  assert.equal(await page.locator('[data-track="a"]').count(),1,'sem entradas duplicadas');
  assert.equal(await page.locator('[data-track="a"] .track-vault-badge').count(),1);assert.equal(await page.locator('[data-track="b"] .track-vault-badge').count(),0);
  assert.ok((await page.locator('[data-track="c"]').textContent()).includes('tocando a cópia do Onda Vault'));
  await shot('vault-biblioteca');
  // Menu da faixa: salvar uma música individualmente.
  await page.locator('[data-track="b"] [data-track-action=menu], [data-track="b"] .track-menu-button').first().click();await page.locator('#track-menu[open]').waitFor();
  assert.ok((await page.locator('#track-vault').textContent()).includes('Salvar no Onda'));await shot('vault-menu');
  await page.locator('#track-vault').click();await page.waitForFunction(()=>JSON.parse(localStorage.getItem('qa-vault')||'{}').b);await page.waitForTimeout(200);
  assert.equal(await page.locator('[data-track="b"] .track-vault-badge').count(),1,'salva pelo menu');
  console.log('Onda Vault ok: seção nas Configurações, salvar várias e uma pelo menu, sem duplicar, excluir com confirmação, selo e fallback na biblioteca.');
 }
 if(run('sua-onda')){
  await page.locator('#section-home').click();await page.waitForTimeout(300);
  const card=page.locator('#home-sua-onda');assert.ok(await card.isVisible(),'cartão Sua Onda no Início');
  assert.ok((await card.textContent()).includes('Sua Onda neste mês'));
  assert.ok((await card.textContent()).includes('42 horas e 18 minutos'),'formato amigável');
  await card.scrollIntoViewIfNeeded();await shot('sua-onda-inicio');
  await page.locator('#sua-onda-open').click();await page.locator('#sua-onda[open]').waitFor();
  assert.equal(await page.locator('#sua-onda-title').textContent(),'Sua Onda.');
  assert.equal(await page.locator('.sua-onda-subtitle').textContent(),'Cada minuto tem uma trilha sonora.');
  assert.deepEqual(await page.locator('[data-sua-period]').allTextContents(),['Hoje','Semana','Mês','Ano','Tudo']);
  for(const h of ['Resumo','Seus artistas','Suas músicas','Seus álbuns','Seu histórico'])assert.ok((await page.locator('#sua-onda-body').textContent()).includes(h),h);
  assert.equal(await page.locator('.sua-onda-bar').count(),new Date().getDate(),'uma barra por dia do mês');
  await shot('sua-onda-mes');
  await page.locator('.sua-onda-scroll').evaluate(e=>e.scrollTop=700);await page.waitForTimeout(150);await shot('sua-onda-rankings');
  await page.locator('[data-sua-period="week"]').click();await page.waitForTimeout(150);
  assert.equal(await page.locator('.sua-onda-bar').count(),7,'semana com 7 dias');
  assert.ok((await page.locator('.sua-onda-hero-label').textContent()).includes('nesta semana'));
  await page.locator('[data-sua-period="year"]').click();await page.waitForTimeout(150);assert.equal(await page.locator('.sua-onda-bar').count(),new Date().getMonth()+1);
  await page.locator('[data-sua-period="all"]').click();await page.waitForTimeout(150);assert.equal(await page.locator('.sua-onda-bar').count(),12);
  // Faixa removida da biblioteca continua no ranking, mas não pode ser tocada.
  await page.locator('[data-sua-period="month"]').click();await page.waitForTimeout(150);
  assert.ok(await page.locator('[data-sua-play="gone"]').isDisabled());
  // Tocar a partir do ranking usa o mesmo player.
  const before=await page.evaluate(()=>nativeCommands.length);
  await page.locator('[data-sua-play="demo-horizonte"]').click();await page.waitForTimeout(300);
  assert.ok(!(await page.locator('#sua-onda[open]').count()),'fecha a tela ao tocar');
  assert.ok(await page.evaluate(b=>nativeCommands.slice(b).some(c=>c.action==='play'&&c.track?.id==='demo-horizonte'),before),'tocou pelo player existente');
  // Apagar exige confirmação explícita.
  await page.locator('.bottom-dock').waitFor();await page.evaluate(()=>document.querySelector('#expanded-player.is-expanded')&&document.querySelector('#back-to-library')?.click());await page.waitForTimeout(200);
  await page.locator('#section-home').click();await page.locator('#sua-onda-open').click();await page.locator('#sua-onda[open]').waitFor();
  await page.locator('#sua-onda-clear').click();await page.locator('#sua-onda-confirm[open]').waitFor();await shot('sua-onda-apagar');
  await page.locator('#sua-onda-keep').click();assert.equal(await page.evaluate(()=>localStorage.getItem('qa-stats-cleared')),null,'Manter não apaga');
  await page.locator('#sua-onda-clear').click();await page.locator('#sua-onda-erase').click();await page.waitForTimeout(150);
  assert.ok((await page.locator('#sua-onda-body').textContent()).includes('0 minutos'),'estatísticas zeradas');
  await page.locator('#sua-onda-back').click();
  assert.ok((await page.locator('#home-sua-onda').textContent()).includes('Cada minuto tem uma trilha sonora.'));
  console.log('Sua Onda ok: cartão no Início com formato amigável, filtros Hoje/Semana/Mês/Ano/Tudo, seções, gráfico discreto, tocar pelo ranking, apagar só com confirmação.');
 }
 if(typeof globalThis.onda012Extra==='function')await globalThis.onda012Extra({page,shot,assert,run});
 assert.deepEqual(errors,[],'sem erros de JavaScript');
 await browser.close();server.close();
})().catch(async error=>{console.error(error);process.exit(1);});
