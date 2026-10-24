// Real Chromium/CSS/gestures with the existing explicit native bridge double; no physical audio claim.
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),assert=require('node:assert/strict');
const {chromium}=require('playwright');
const base=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-interface-qa';fs.mkdirSync(out,{recursive:true});
const shared=fs.readFileSync(path.join(__dirname,'beta10-screens-browser.cjs'),'utf8');
const initSource=shared.slice(shared.indexOf('function init(){'),shared.indexOf('\n(async()=>'));
const server=http.createServer((req,res)=>{const file=path.resolve(base,'.'+(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!file.startsWith(base+'/'))return res.writeHead(403).end();fs.readFile(file,(err,data)=>{if(err)return res.writeHead(404).end();res.setHeader('Content-Type',{'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml','.png':'image/png','.mp3':'audio/mpeg'}[path.extname(file)]||'application/octet-stream');res.end(data);});});
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});const context=await browser.newContext({viewport:{width:390,height:844},hasTouch:true,isMobile:true});
 await context.addInitScript({content:`if(!localStorage.getItem('onda:settings'))localStorage.setItem('onda:settings',JSON.stringify({theme:'dark',glass:true,animations:true,launchAnimation:false,iconCascade:false}));${initSource}\ninit();`});
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}`);await page.waitForFunction(()=>!!window.OndaLabs);
 await page.evaluate(()=>new Promise((resolve,reject)=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,tx=db.transaction('tracks','readwrite');tx.objectStore('tracks').put({id:'qa-vinyl',title:'Interface Kotlin',artist:'Onda',album:'Teste',format:'FLAC',kind:'audio',duration:180,fileName:'teste.flac',nativeSource:{provider:'mediastore',uri:'content://media/external/audio/media/1',volume:'external_primary'},addedAt:1000,availability:'available'});tx.oncomplete=()=>{db.close();resolve();};tx.onerror=()=>reject(tx.error);};}));
 await page.reload();await page.waitForFunction(()=>!!window.OndaLabs);await page.waitForTimeout(350);
 await page.evaluate(()=>window.__ondaNativeState({id:'qa-vinyl',playing:true,position:13.2,duration:180,volume:.75}));
 await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 await page.waitForSelector('.lab-surface');await page.waitForSelector('.onda-surface');
 assert.equal(await page.locator('#settings-style').count(),0);assert.equal(await page.locator('#glass-ambient').count(),0);
 assert.equal(await page.evaluate(()=>document.documentElement.dataset.glass),undefined);
 assert.equal(await page.evaluate(()=>Object.hasOwn(JSON.parse(localStorage.getItem('onda:settings')),'glass')),false);
 assert.equal(await page.locator('#next-music-scroll').evaluate(e=>getComputedStyle(e).scrollbarWidth),'none');
 const commands=await page.evaluate(()=>window.commands.length);
 // A native touch gesture exercises scroll/pointercancel, not a synthetic change of CSS variables.
 const cdp=await context.newCDPSession(page),box=await page.locator('#home-cards').boundingBox(),y=Math.round(box.y+box.height/2);
 await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x:300,y}]});
 for(let x=280;x>=80;x-=20){await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x,y}]});await page.waitForTimeout(16);}
 const moving=await page.evaluate(()=>({drift:parseFloat(document.getElementById('home-cards').style.getPropertyValue('--liquid-drift')),left:document.getElementById('home-cards').scrollLeft}));
 assert.ok(moving.left>0,'native horizontal scrolling still works');assert.ok(moving.drift<0,'liquid follows leftward swipe');
 await page.screenshot({path:path.join(out,'cards-drag-left.png')});
 await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});await page.waitForTimeout(1500);
 await page.waitForFunction(()=>Math.abs(parseFloat(document.getElementById('home-cards').style.getPropertyValue('--liquid-drift'))||0)<.02);
 await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x:80,y}]});
 for(let x=100;x<=300;x+=20){await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x,y}]});await page.waitForTimeout(16);}
 assert.ok(await page.locator('#home-cards').evaluate(e=>parseFloat(e.style.getPropertyValue('--liquid-drift')))>0,'liquid follows rightward swipe');
 await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});await page.waitForTimeout(1500);
 assert.equal(await page.evaluate(()=>window.commands.length),commands,'card motion sends no audio commands');
 for(const theme of ['dark','classic','light']){
  await page.evaluate(theme=>{const select=document.getElementById('settings-theme');select.value=theme;select.dispatchEvent(new Event('change'));},theme);
  await page.locator('#home-cards').evaluate(e=>e.scrollTo({left:0,behavior:'instant'}));await page.waitForTimeout(800);
  await page.screenshot({path:path.join(out,theme+'-home.png')});
  assert.equal(await page.evaluate(()=>getComputedStyle(document.querySelector('#home-cards'),'::-webkit-scrollbar').display),'none');
  await page.locator('#now-playing').click();
  await page.waitForSelector('#expanded-player.is-expanded');await page.waitForTimeout(700);
  await page.evaluate(()=>{const select=document.getElementById('settings-cover-style');select.value='vinyl';select.dispatchEvent(new Event('change'));});
  await page.waitForFunction(()=>{const e=document.getElementById('vinyl-disc'),r=e.getBoundingClientRect();return getComputedStyle(document.getElementById('vinyl-scene')).display!=='none'&&r.width>100&&r.height>100;});
  await page.waitForTimeout(200);
  assert.equal(await page.locator('#vinyl-disc').evaluate(e=>getComputedStyle(e).boxShadow),'none');
  const d=await page.locator('#vinyl-disc').boundingBox();assert.ok(Math.abs(d.width-d.height)<2,'vinyl remains circular');
  await page.screenshot({path:path.join(out,theme+'-vinyl.png')});
  await page.locator('#back-to-library').click();await page.waitForTimeout(400);
 }
 await page.emulateMedia({reducedMotion:'reduce'});
 await page.locator('#home-cards').evaluate(e=>{e.scrollLeft=0;});await page.waitForTimeout(100);
 assert.equal(await page.locator('.lab-surface').evaluate(e=>getComputedStyle(e).transform),'none');
 await page.setViewportSize({width:844,height:390});await page.waitForTimeout(300);
 assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'no horizontal page overflow in landscape');
 assert.deepEqual(errors,[]);console.log('Interface browser passed: native drag/liquid, settling, retired Glass, themes, vinyl shadow/circle, reduced motion and landscape.');
}catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
