// Actual shipped DOM/gestures in Chromium; native media IO is an explicit bridge double.
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),assert=require('node:assert/strict');
const {chromium}=require('playwright');
const base=process.env.ONDA_UI_BASE||path.resolve(__dirname,'../../app/src/main/assets/www');
const baseline=process.env.ONDA_UI_BASELINE==='1',out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-fluidity-qa';fs.mkdirSync(out,{recursive:true});
const shared=fs.readFileSync(path.join(__dirname,'beta10-screens-browser.cjs'),'utf8');
const initSource=shared.slice(shared.indexOf('function init(){'),shared.indexOf('\n(async()=>'));
const server=http.createServer((req,res)=>{const file=path.resolve(base,'.'+(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!file.startsWith(base+'/'))return res.writeHead(403).end();fs.readFile(file,(err,data)=>{if(err)return res.writeHead(404).end();res.setHeader('Content-Type',{'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'}[path.extname(file)]||'application/octet-stream');res.end(data);});});
const median=a=>[...a].sort((a,b)=>a-b)[Math.floor(a.length/2)];
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});
 const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true});
 await context.addInitScript({content:initSource+'\ninit();'});
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}`);await page.waitForFunction(()=>!!window.OndaLabs);
 await page.evaluate(()=>new Promise((resolve,reject)=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,tx=db.transaction('tracks','readwrite');for(let i=0;i<2000;i++)tx.objectStore('tracks').put({id:'fluid-'+i,title:'Faixa '+String(i).padStart(4,'0'),artist:'Artista '+i%100,album:'Álbum '+Math.floor(i/10),format:'FLAC',kind:'audio',duration:180,fileName:'faixa'+i+'.flac',nativeSource:{provider:'mediastore',uri:'content://media/external/audio/media/'+i,relativePath:'Music/'+Math.floor(i/20)+'/',volume:'external_primary'},addedAt:10000-i,availability:'available'});tx.oncomplete=()=>{db.close();const queue=Array.from({length:1000},(_,i)=>'fluid-'+i);localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',currentId:queue[0],queue,baseQueue:queue,animations:true,launchAnimation:false,iconCascade:false}));resolve();};tx.onerror=()=>reject(tx.error);};}));
 await page.reload();await page.waitForFunction(()=>!!window.OndaLabs);await page.waitForTimeout(500);
 await page.evaluate(()=>{document.querySelectorAll('dialog[open]').forEach(d=>d.close());window.__ondaNativeState({id:'fluid-0',playing:true,position:13.2,duration:180,volume:.75});});
 const audio=await page.locator('#audio').elementHandle();
 const navigation=await page.evaluate(async()=>{
  const times={files:[],search:[],query:[]};
  const click=id=>{if(id==='search'){document.getElementById('section-home').click();document.getElementById('home-search').click();}else document.getElementById('section-'+id).click();};
  for(let i=0;i<7;i++){
   click('home');let at=performance.now();click('files');times.files.push(performance.now()-at);
   at=performance.now();click('search');times.search.push(performance.now()-at);
   const input=document.getElementById('search');at=performance.now();input.value='Faixa 19';input.dispatchEvent(new Event('input',{bubbles:true}));times.query.push(performance.now()-at);
   if(!document.querySelector('#track-list .track-row'))throw Error('Search must return seeded tracks');
   input.value='';input.dispatchEvent(new Event('input',{bubbles:true}));
   await new Promise(requestAnimationFrame);
  }
  return times;
 });
 const libraryIdentity=await page.evaluate(()=>{
  document.getElementById('section-files').click();document.getElementById('tab-all').click();
  const list=document.getElementById('track-list'),before=[...list.children],focus=before[1].querySelector('[data-track-action="menu"]');focus.focus({preventScroll:true});
  before[0].querySelector('[data-track-action="favorite"]').click();
  const retained=before.filter(n=>[...list.children].includes(n)).length;
  return {before:before.length,retained,focused:document.activeElement===focus};
 });
 assert.equal(libraryIdentity.retained,libraryIdentity.before-1,'favoriting changes only the affected row');assert.ok(libraryIdentity.focused,'unaffected library focus survives');
 await page.evaluate(()=>document.getElementById('section-home').click());
 await page.locator('#now-playing').click();await page.waitForSelector('#expanded-player.is-expanded');await page.waitForTimeout(600);
 // 60 pointer moves in 12 real frames, through the shipped drag handler.
 const drag=await page.evaluate(async()=>{
  const panel=document.getElementById('expanded-player'),header=document.getElementById('expanded-header'),box=header.getBoundingClientRect(),x=box.left+100,y=box.top+15;
  let rectReads=0,heightReads=0,styleMutations=0;
  const originalRect=panel.getBoundingClientRect.bind(panel),heightGetter=Object.getOwnPropertyDescriptor(HTMLElement.prototype,'offsetHeight').get;
  panel.getBoundingClientRect=()=>{rectReads++;return originalRect();};
  Object.defineProperty(panel,'offsetHeight',{configurable:true,get(){heightReads++;return heightGetter.call(panel);}});
  const observer=new MutationObserver(records=>{styleMutations+=records.length;});observer.observe(panel,{attributes:true,attributeFilter:['style']});
  const send=(type,dy)=>header.dispatchEvent(new PointerEvent(type,{bubbles:true,pointerId:73,pointerType:'mouse',isPrimary:true,button:0,buttons:type==='pointercancel'?0:1,clientX:x,clientY:y+dy}));
  const intervals=[];send('pointerdown',0);let last=await new Promise(requestAnimationFrame);
  for(let i=0;i<12;i++){
   for(let j=0;j<5;j++)send('pointermove',10+i*5+j);
   const now=await new Promise(requestAnimationFrame);intervals.push(now-last);last=now;
  }
  const moved=panel.style.transform.includes('translateY'),result={rectReads,heightReads,styleMutations,moves:60,moved,intervals};
  send('pointercancel',74);observer.disconnect();panel.getBoundingClientRect=originalRect;delete panel.offsetHeight;return result;
 });
 assert.ok(drag.moved,'exercise the actual sheet drag');
 if(!baseline){assert.equal(drag.rectReads,0,'no transformed geometry read while dragging');assert.equal(drag.heightReads,1,'one stable height per gesture');assert.ok(drag.styleMutations<drag.moves,'coalesce visual writes by animation frame');}
 await page.waitForTimeout(600);assert.equal(await page.locator('#expanded-player.is-expanded').count(),1);
 // Playback-state changes must preserve the entire visible queue and keyboard focus.
 await page.locator('#player-queixo').click();await page.waitForTimeout(400);
 assert.equal(await page.locator('#expanded-queue-list [data-queue-item]').count(),baseline?1000:999);
 const queue=await page.evaluate(()=>{
  const list=document.getElementById('expanded-queue-list'),rows=[...list.children],focus=rows[5].querySelector('[data-queue-action="remove"]');focus.focus({preventScroll:true});
  const times=[];for(let i=0;i<8;i++){const at=performance.now();window.__ondaNativeState({id:'fluid-0',playing:i%2===1,position:14+i,duration:180,volume:.75});times.push(performance.now()-at);}
  const sameAfterPause=rows.every((row,i)=>row===list.children[i]),focused=document.activeElement===focus;
  window.__ondaNativeState({id:'fluid-5',playing:true,position:0,duration:180,volume:.75});
  return {times,sameAfterPause,focused,sameAfterTrack:[...list.children].every(row=>rows.find(old=>old.dataset.queueItem===row.dataset.queueItem)===row),current:document.querySelector('[data-queue-now]')?.dataset.trackId||list.querySelector('[aria-current]')?.dataset.queueItem,played:list.querySelectorAll('.is-played').length};
 });
 assert.equal(queue.current,'fluid-5');assert.equal(queue.played,baseline?5:0);
 if(!baseline){assert.ok(queue.sameAfterPause&&queue.sameAfterTrack,'reuse queue nodes on playback changes');assert.ok(queue.focused,'retain the focused queue action');}
 // A real native touch stream must still collapse the sheet, without a media command.
 await page.locator('#queue-return-player').click();await page.waitForTimeout(400);
 const beforeTouch=await page.evaluate(()=>JSON.stringify(window.commands.filter(c=>['play','pause','seek'].includes(c.action))));
 const cdp=await context.newCDPSession(page),header=await page.locator('#expanded-header').boundingBox(),x=Math.round(header.x+header.width/2),y=Math.round(header.y+20);
 await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x,y}]});
 for(let dy=30;dy<=330;dy+=30){await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x,y:y+dy}]});await page.waitForTimeout(16);}
 await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});
 await page.waitForFunction(()=>!document.getElementById('expanded-player').classList.contains('is-expanded'));
 await page.waitForTimeout(600);
 assert.equal(await page.evaluate(()=>JSON.stringify(window.commands.filter(c=>['play','pause','seek'].includes(c.action)))),beforeTouch,'sheet gesture leaves transport alone');
 assert.equal(await page.locator('body.is-dragging-player').count(),0,'no stale gesture after touch end');
 assert.ok(await audio.evaluate(node=>node===document.getElementById('audio')),'retain the media node/session');
 assert.deepEqual(errors,[]);
 const report={baseline,browser:browser.version(),viewport:{width:390,height:844},tracks:2000,queueSize:1000,navigationMs:Object.fromEntries(Object.entries(navigation).map(([k,v])=>[k,median(v)])),queueToggleMs:median(queue.times),queueIdentity:{pause:queue.sameAfterPause,track:queue.sameAfterTrack,focus:queue.focused},drag};
 fs.writeFileSync(path.join(out,baseline?'baseline.json':'optimized.json'),JSON.stringify(report,null,2));console.log(JSON.stringify(report));
}catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
