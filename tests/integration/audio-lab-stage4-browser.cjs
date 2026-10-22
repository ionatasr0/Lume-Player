// Real Chromium UI/Worker; synthetic PCM/native confirmation only. This is not an Android device test.
const fs=require('node:fs'),http=require('node:http'),path=require('node:path'),assert=require('node:assert/strict');
const {chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright'));
const base=path.resolve(__dirname,'../../app/src/main/assets/www');
const styles=fs.readFileSync(path.join(base,'index.html'),'utf8').match(/<link[^>]+rel="stylesheet"[^>]*>/g).join('\n');
const harness=`import {registerAudioLabPro} from '/android-labs-audio-pro.js';
let experiment,frame=0;const target=new EventTarget();
window.state={pro:true,mode:'graphic',bandCount:31,gains:Array(31).fill(0),enabled:true,status:'ACTIVE',bands:31,activeFilters:0,headroomDb:0,sampleRate:48000,activeSlot:'A'};
window.sent=[];window.pulls=0;window.notifications=[];window.labClosed=false;
const media={nativeBacked:true,audioLabState:()=>window.state,setAudioLab:c=>{window.sent.push(structuredClone(c));window.state={...window.state,...structuredClone(c),status:'PENDING'};target.dispatchEvent(new Event('audiolabchange'));setTimeout(()=>{window.state.status='ACTIVE';window.state.activeFilters=1;window.state.headroomDb=-3.5;target.dispatchEvent(new Event('audiolabchange'));},8);},audioLabAB(){},
audioLabPresets:()=>({presets:[]}),audioLabSpectrum:on=>{if(!on)return null;window.pulls++;return {rate:48000,frame:frame+=4800,samples:Array.from({length:2048},(_,i)=>Math.round(16384*Math.sin(2*Math.PI*32*Math.floor(i/2)/1024))*(i%2?-1:1))};},
addEventListener:(...a)=>target.addEventListener(...a),removeEventListener:(...a)=>target.removeEventListener(...a)};
registerAudioLabPro({labs:{register:x=>experiment=x,openExperiment(){}},media,notify:x=>window.notifications.push(x)});experiment.open(document.getElementById('stage'));window.closeLab=()=>{experiment.close();window.labClosed=true;};window.ready=true;`;
const server=http.createServer((req,res)=>{const url=decodeURIComponent(req.url.split('?')[0]);const headers={'Content-Security-Policy':"default-src 'self' blob: data:; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:; media-src 'self' blob:; connect-src 'self' blob:; frame-src 'none'; object-src 'none'",'X-Content-Type-Options':'nosniff'};
  if(url==='/'){res.writeHead(200,{...headers,'Content-Type':'text/html'});res.end(`<!doctype html><html data-theme="dark"><meta name="viewport" content="width=device-width,initial-scale=1">${styles}<body style="overflow:auto;height:auto"><div id="stage" style="max-width:560px;margin:auto;padding:18px"></div><script type="module" src="/harness.js"></script></body></html>`);return;}
  if(url==='/harness.js'){res.writeHead(200,{...headers,'Content-Type':'application/javascript'});res.end(harness);return;}
  const file=path.resolve(base,'.'+url);if(!file.startsWith(base+path.sep)){res.writeHead(404).end();return;}
  try{res.writeHead(200,{...headers,'Content-Type':{'.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml'}[path.extname(file)]||'application/octet-stream'});res.end(fs.readFileSync(file));}catch{res.writeHead(404).end();}
});
(async()=>{let browser;try{
  await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM}:{}),args:['--no-sandbox']});
  const page=await browser.newPage({viewport:{width:390,height:844}}),errors=[];page.on('pageerror',e=>{errors.push(e.message);console.error('PAGE ERROR',e.message);});page.on('console',m=>{if(m.type()==='error')console.error('CONSOLE',m.text());});await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.ready,{},{timeout:5000});
  assert.equal(await page.locator('[data-pro-band]').count(),31);
  const stable=await page.evaluate(async()=>{const els=[...document.querySelectorAll('[data-pro-meta],.pro-toolbar,.pro-band-scroll,.pro-gains,.pro-ab,[data-pro-presets],.pro-analyzer')],rects=els.map(e=>e.getBoundingClientRect().toJSON()),input=document.querySelector('[data-pro-band="15"]');let movement=0;
    for(let i=0;i<25;i++){input.value=String(-6+i*.5);input.dispatchEvent(new Event('input'));input.dispatchEvent(new Event('change'));await new Promise(r=>requestAnimationFrame(r));els.forEach((e,k)=>{const a=e.getBoundingClientRect(),b=rects[k];if(Math.abs(a.x-b.x)>.5||Math.abs(a.y-b.y)>.5||Math.abs(a.width-b.width)>.5||Math.abs(a.height-b.height)>.5)movement++;});}return movement;});assert.equal(stable,0,'no layout shift during confirmation/drag');
  await page.locator('[data-pro-analyzer]').check();await page.waitForFunction(()=>document.querySelector('[data-spectrum-status]').textContent.includes('46.9 Hz/bin'));
  const before=await page.locator('[data-pro-spectrum]').evaluate(c=>c.toDataURL());assert.ok(before.length>1000,'worker painted actual canvas');
  await page.locator('[data-pro-mode]').selectOption('parametric');const dot=page.locator('[data-handle="15"]');await dot.focus();await page.keyboard.press('ArrowUp');assert.equal(await page.evaluate(()=>window.sent.at(-1).filters[15].gain),6.5);
  await page.locator('[data-fx="reverb"]').fill('0.25');await page.locator('[data-fx="reverb"]').dispatchEvent('change');assert.equal(await page.evaluate(()=>window.sent.at(-1).effects.reverb),.25);
  const overflow=await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth);assert.equal(overflow,false,'390px has no page horizontal overflow');
  const out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-stage4-qa';fs.mkdirSync(out,{recursive:true});
  await page.screenshot({path:path.join(out,'pro-dark.png'),fullPage:true});await page.evaluate(()=>document.documentElement.dataset.theme='light');await page.screenshot({path:path.join(out,'pro-light.png'),fullPage:true});
  const thumb=page.locator('[data-handle="15"]');await thumb.scrollIntoViewIfNeeded();const box=await thumb.boundingBox();await page.mouse.move(box.x+box.width/2,box.y+box.height/2);await page.mouse.down();await page.mouse.move(box.x+30,box.y+10,{steps:6});await page.mouse.up();assert.ok(await page.evaluate(()=>window.sent.at(-1).filters[15].frequency>1000),'pointer changes actual frequency');
  await page.evaluate(()=>window.closeLab());const pulls=await page.evaluate(()=>window.pulls);await page.waitForTimeout(250);assert.equal(await page.evaluate(()=>window.pulls),pulls,'no capture after closing');
  assert.deepEqual(errors,[]);console.log(JSON.stringify({browser:browser.version(),layoutChanges:stable,fft:'real worker under app CSP, anti-phase stereo',themes:['dark','light'],errors,screenshots:out}));
}finally{await browser?.close();await new Promise(r=>server.close(r));}})().catch(e=>{console.error(e);process.exitCode=1;});
