// Onda 0.14.2 browser QA: movimento (abrir player, cascata e verso ativo das letras, rolagem própria, troca de faixa,
// ícone de play, progresso, diálogos) com animações ligadas e desligadas. Bridge nativo simulado; aparelho não exercitado.
const path=require('node:path'),fs=require('node:fs'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||path.resolve(__dirname,'../../build/onda0142-qa');fs.mkdirSync(out,{recursive:true});

const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'};
const server=http.createServer((req,res)=>{const t=path.resolve(base,'.'+decodeURIComponent(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));fs.readFile(t,(e,b)=>{if(e){res.writeHead(404).end();return;}res.writeHead(200,{'Content-Type':types[path.extname(t)]||'application/octet-stream'});res.end(b);});});
async function run(reduced){
 const browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']});
 const ctx=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true,deviceScaleFactor:1});
 await ctx.addInitScript(anim=>{
  localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',glass:false,animations:anim}));localStorage.setItem('onda:profile',JSON.stringify({welcomed:true,name:'Jooj'}));localStorage.setItem('onda-launch-seen','1');
  window.nativeCommands=[];
  const lrc=Array.from({length:30},(_,i)=>`[00:${String(5+i*2).padStart(2,'0')}.00]${i%7===3?'':'Verso '+(i+1)+' da onda que passa'}`).join('\n');
  window.OndaAndroid={version:()=>'x',setAppearance(){},hasTrack:()=>true,consumeOpenPlayer:()=>false,requestWidget:()=>false,storageReport:()=>'{}',snapshot:()=>'{}',listeningHistory:()=>'{}',
   equalizerSettings:()=>JSON.stringify({version:1,enabled:false,gains:Array(10).fill(0),status:'off',saved:true,bands:0}),
   command(json){const d=JSON.parse(json);nativeCommands.push(d);if(d.action==='play')setTimeout(()=>window.__ondaNativeState?.({id:d.track?.id,playing:false,position:0,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}),20);},
   readLyrics(r,id){setTimeout(()=>window.__ondaLyricsEvent?.({requestId:r,id,type:'done',sidecar:lrc,synced:'',plain:'',user:{},warnings:[]}),10);},saveLyrics(){},chooseLyrics(){},scanMusic(){},resolveMusic(){},cancelMusicScan(){},inspectMusicFormats(){}};
 },!reduced);
 const page=await ctx.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:'+server.address().port);await page.waitForTimeout(800);
 await page.evaluate(()=>document.querySelector('dialog[open]')?.close());
 await page.locator('#section-files').click();await page.evaluate(()=>document.getElementById('tab-all').click());await page.waitForTimeout(200);
 await page.evaluate(()=>document.querySelector('[data-track="demo-horizonte"] [data-track-action=play]').click());await page.waitForTimeout(300);
 const anims=()=>page.evaluate(()=>document.getAnimations().map(a=>{const k=a.effect?.getKeyframes?.()||[];const t=a.effect?.target;return {name:a.animationName||a.transitionProperty||'waapi',target:t?.id||(typeof t?.className==='string'?t.className:t?.tagName),props:[...new Set(k.flatMap(f=>Object.keys(f).filter(x=>!['offset','easing','composite','computedOffset'].includes(x))))]};}));
 const result={};
 // 1. Abrir o player: conteúdo sobe em cascata.
 await page.evaluate(()=>document.querySelector('.bottom-dock .player-art-button').click());await page.waitForTimeout(60);
 result.open=await anims();
 await page.screenshot({path:path.join(out,`motion-open${reduced?'-r':''}.png`)});
 await page.waitForTimeout(900);
 // 2. Letras: cascata dos versos visíveis.
 await page.locator('#expanded-player [data-lyrics-toggle]').click();await page.locator('.lyric-line').first().waitFor();await page.waitForTimeout(40);
 result.lyricsEnter=(await anims()).filter(a=>String(a.target).includes('lyric')).length;
 await page.screenshot({path:path.join(out,`motion-lyrics-enter${reduced?'-r':''}.png`)});
 await page.waitForTimeout(900);
 // 3. Verso ativo: escala 1.04, opacidade por distância; rolagem própria (vários quadros, não instantânea).
 await page.evaluate(()=>window.__ondaNativeState({id:'demo-horizonte',playing:false,position:30,duration:200,volume:.75,muted:false,repeat:'off',queue:[]}));
 const scrolls=await page.evaluate(async()=>{const v=document.getElementById('lyrics-viewport'),seen=[];for(let i=0;i<50;i++){await new Promise(r=>requestAnimationFrame(r));seen.push(Math.round(v.scrollTop));}return seen;});
 result.scrollFrames=new Set(scrolls).size;result.scrollEnd=scrolls.at(-1);
 await page.waitForTimeout(500);
 result.current=await page.evaluate(()=>{const c=document.querySelector('.lyric-line.is-current');const all=[...document.querySelectorAll('.lyrics-lines>*')];const i=all.indexOf(c);
  return {text:c.textContent,transform:getComputedStyle(c).transform,opacity:getComputedStyle(c).opacity,near:[-3,-2,-1,1,2,3,4,6].map(d=>all[i+d]?.className+':'+(all[i+d]?getComputedStyle(all[i+d]).opacity:''))};});
 await page.screenshot({path:path.join(out,`motion-lyrics${reduced?'-r':''}.png`)});
 // 4. Volta para Capa e troca de faixa: fantasma da capa antiga.
 await page.locator('#expanded-player [data-lyrics-toggle]').click();await page.waitForTimeout(30);
 result.modeBack=(await anims()).map(a=>a.target);
 await page.waitForTimeout(700);
 const title0=await page.locator('#expanded-title').textContent();
 await page.evaluate(()=>{window.__log=[];const t0=performance.now();new MutationObserver(r=>{for(const m of r){for(const n of m.addedNodes)if(n.classList?.contains('art-ghost'))__log.push(['add',Math.round(performance.now()-t0)]);for(const n of m.removedNodes)if(n.classList?.contains('art-ghost'))__log.push(['rm',Math.round(performance.now()-t0)]);if(m.attributeName==='src')__log.push(['src',Math.round(performance.now()-t0)]);}}).observe(document.getElementById('media-stage'),{childList:true,subtree:true,attributes:true,attributeFilter:['src']});new MutationObserver(()=>__log.push(['title',Math.round(performance.now()-t0)])).observe(document.getElementById('expanded-title'),{childList:true});});
 await page.evaluate(()=>{const ids=[...document.querySelectorAll('[data-track]')].map(e=>e.dataset.track).filter(id=>id!=='demo-horizonte');document.querySelector(`[data-track="${ids[0]}"] [data-track-action=play]`).click();});
 await page.waitForFunction(t=>document.getElementById('expanded-title').textContent!==t,title0,{timeout:3000});await page.waitForTimeout(30);
 result.trackChange={title:[title0,await page.locator('#expanded-title').textContent()],ghost:await page.locator('.art-ghost').count(),anims:(await anims()).map(a=>a.target+'['+a.props+']')};
 await page.screenshot({path:path.join(out,`motion-track${reduced?'-r':''}.png`)});
 await page.waitForTimeout(800);result.ghostAfter=await page.locator('.art-ghost').count();result.log=await page.evaluate(()=>__log);
 // 5. Play/pause: ícone novo anima.
 const icon0=await page.evaluate(()=>document.querySelector('#expanded-play use').getAttribute('href'));
 await page.evaluate(()=>{const c=nativeCommands.filter(c=>c.track).at(-1);window.__ondaNativeState({id:c?.track?.id,playing:true,position:1,duration:200,volume:.75,muted:false,repeat:'off',queue:[]});});await page.waitForTimeout(60);
 result.icon=[icon0,await page.evaluate(()=>document.querySelector('#expanded-play use').getAttribute('href'))];
 result.play=(await anims()).filter(a=>a.target==='svg'||a.target==='SVG'||String(a.target).includes('svg')).length;
 // 6. Barra de progresso ao arrastar.
 result.scrub=await page.evaluate(async()=>{const row=document.querySelector('#expanded-player .sheet-timeline');row.classList.add('is-scrubbing');await new Promise(r=>setTimeout(r,400));const t=getComputedStyle(row.querySelector('.onda-progress')).transform;row.classList.remove('is-scrubbing');return t;});
 // 7. Diálogo (EQ): entra com fade/subida; fecha e não bloqueia toques.
 await page.locator('#expanded-player .player-eq').click();await page.waitForTimeout(40);
 result.dialogIn=await page.evaluate(()=>{const d=document.getElementById('equalizer-dialog');return {open:d.open,opacity:getComputedStyle(d).opacity,transform:getComputedStyle(d).transform};});
 await page.screenshot({path:path.join(out,`motion-dialog${reduced?'-r':''}.png`)});
 await page.waitForTimeout(600);await page.screenshot({path:path.join(out,`motion-dialog-open${reduced?'-r':''}.png`)});
 await page.evaluate(()=>document.getElementById('equalizer-dialog').close());await page.waitForTimeout(30);
 result.dialogOut=await page.evaluate(()=>{const d=document.getElementById('equalizer-dialog');return {open:d.open,opacity:getComputedStyle(d).opacity,display:getComputedStyle(d).display,pe:getComputedStyle(d).pointerEvents};});
 await page.waitForFunction(()=>getComputedStyle(document.getElementById('equalizer-dialog')).display==='none',null,{timeout:3000}).catch(()=>{});
 result.dialogGone=await page.evaluate(()=>getComputedStyle(document.getElementById('equalizer-dialog')).display);
 result.errors=errors;await browser.close();return result;
}
(async()=>{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));
 const full=await run(false),calm=await run(true);
 const waapi=list=>list.filter(a=>a.name==='waapi'&&a.target!=='expanded-player');
 // Abrir o player: conteúdo sobe em cascata; reduzido: só opacidade.
 assert.ok(waapi(full.open).length>=5,'cascata ao abrir: '+JSON.stringify(full.open));
 assert.ok(waapi(full.open).every(a=>a.props.every(p=>['opacity','transform'].includes(p))));
 assert.ok(waapi(calm.open).every(a=>a.props.join()==='opacity'),'reduzido: só opacidade ao abrir');
 // Letras: cascata limitada aos versos visíveis; verso ativo em scale(1.04); vizinhos mais visíveis que os distantes.
 assert.ok(full.lyricsEnter>=5&&full.lyricsEnter<=14,'cascata das letras: '+full.lyricsEnter);
 assert.equal(full.current.transform,'matrix(1.04, 0, 0, 1.04, 0, 0)');assert.equal(calm.current.transform,'none');
 const near=full.current.near.map(x=>Number(x.split(':').at(-1)));
 assert.ok(near[3]>near[4]&&near[4]>near[5]&&near[5]>=near[6],'futuros apagam com a distância: '+full.current.near);
 assert.ok(near[2]<near[3],'passado vizinho um pouco mais apagado que o futuro vizinho');
 // Rolagem própria: vários quadros com movimento; reduzido: salto direto.
 assert.ok(full.scrollFrames>=8,'rolagem animada em quadros: '+full.scrollFrames);assert.equal(calm.scrollFrames,1,'reduzido: rolagem instantânea');
 assert.equal(full.scrollEnd,calm.scrollEnd,'mesma posição final');
 // Troca de faixa: capa nova, título e artista animam; o fantasma da capa antiga é removido.
 assert.notEqual(full.trackChange.title[0],full.trackChange.title[1]);
 assert.ok(full.trackChange.anims.some(a=>a.startsWith('expanded-title[')),'título anima: '+full.trackChange.anims);
 assert.equal(full.ghostAfter,0,'capa fantasma removida');
 assert.ok(full.log.some(([kind])=>kind==='add')&&full.log.some(([kind])=>kind==='rm'),'capa anterior sai por baixo da nova: '+JSON.stringify(full.log));
 assert.ok(!calm.log.some(([kind])=>kind==='add'),'reduzido: sem slide de capa');
 // Play/pausa: ícone novo anima.
 assert.deepEqual(full.icon,['#i-play','#i-pause']);assert.ok(full.play>=1,'ícone de play anima');
 // Progresso: trilha engrossa ao arrastar; reduzido: nada cresce.
 assert.equal(full.scrub,'matrix(1, 0, 0, 1.5, 0, 0)');assert.equal(calm.scrub,'none');
 // Diálogo: entra com fade + subida, sai sem bloquear toques e some.
 assert.equal(full.dialogIn.open,true);assert.ok(Number(full.dialogIn.opacity)<1,'EQ entra com fade');
 assert.equal(full.dialogOut.open,false);assert.equal(full.dialogOut.pe,'none','diálogo saindo não recebe toques');
 assert.equal(full.dialogGone,'none');assert.equal(calm.dialogIn.transform,'none','reduzido: diálogo sem deslocamento');
 assert.deepEqual(full.errors,[]);assert.deepEqual(calm.errors,[]);
 console.log('Onda 0.14.2 motion QA passed: cascata ao abrir, letras em cascata/verso ativo 1.04/opacidade por distância/rolagem própria, slide da capa e do título, ícone de play, progresso ao arrastar, diálogos com entrada e saída; animações desligadas = só opacidade.');
 server.close();
})().catch(e=>{console.error(e);process.exit(1);});
