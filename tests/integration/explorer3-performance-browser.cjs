// Real Chromium DOM measurements. Storage and audio are doubles: NOT Android/audio latency.
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const root=path.resolve(process.env.ONDA_UI_BASE||path.join(__dirname,'../../app/src/main/assets/www'));
const output=process.env.ONDA_EXPLORER_REPORT||'/tmp/onda-explorer3-performance.json',baseline=process.env.ONDA_UI_BASELINE==='1';
const server=http.createServer((req,res)=>{const url=req.url.split('?')[0];if(url==='/'){res.setHeader('Content-Type','text/html');return res.end('<!doctype html><meta charset="utf-8"><main id="explorer-host"></main>');}const file=path.resolve(root,'.'+url);if(!file.startsWith(root+'/'))return res.writeHead(403).end();fs.readFile(file,(e,data)=>{if(e)return res.writeHead(404).end();res.setHeader('Content-Type',file.endsWith('.js')?'application/javascript':file.endsWith('.css')?'text/css':'application/octet-stream');res.end(data);});});
const summary=a=>{const sorted=[...a].sort((a,b)=>a-b);return {median:sorted[Math.floor(sorted.length/2)],p95:sorted[Math.ceil(sorted.length*.95)-1]};};
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true,...(process.env.ONDA_CHROMIUM?{executablePath:process.env.ONDA_CHROMIUM,args:['--no-sandbox','--disable-gpu']}:{})});
 const page=await browser.newPage({viewport:{width:390,height:844}}),errors=[];page.on('pageerror',e=>errors.push(e.message));await page.goto(`http://127.0.0.1:${server.address().port}`);
 await page.evaluate(async()=>{
  const {createExplorerPanel,setupExplorer}=await import('/android-explorer.js');
  const loc={kind:'media',volume:'external_primary',path:'Music/'},send=(id,data)=>window.__ondaExplorerEvent({requestId:id,...data});
  window.qa={loc,send,ack:null,request:null};
  const native={explorerRoots:id=>queueMicrotask(()=>send(id,{type:'done',roots:[],folders:[],permitted:true})),explorerList:id=>{qa.request=id;},explorerAck:()=>qa.ack?.(),explorerCancelList(){},explorerPreview:(id,raw)=>send(id,{type:'done',ids:JSON.parse(raw).map(n=>'ext-'+n.location.id)})};
  const panel=createExplorerPanel();panel.hidden=false;
  window.ui=setupExplorer({panel,ready:async()=>{},getTracks:()=>[],onBatch:async()=>({}),onComplete:async()=>{},notify(){},onPlay:()=>{},native});
 });
 const results=[];
 for(const count of [100,1000,5000]){
  const runs=[];for(let repeat=0;repeat<30;repeat++)runs.push(await page.evaluate(async count=>{
   const rows=Array.from({length:count},(_,i)=>({name:`Song ${String(i).padStart(5,'0')}.flac`,audio:true,size:4000,duration:180,uri:`content://media/external_primary/audio/media/${i}`,location:{...qa.loc,id:i}}));
   const start=performance.now();const opening=ui.open({name:'Music',location:qa.loc});await Promise.resolve();
   let first=null,kept=true,added=0;const batches=[];
   const observer=new MutationObserver(records=>{for(const r of records)added+=r.addedNodes.length;});observer.observe(document.getElementById('explorer-entries'),{childList:true});
   for(let i=0;i<count;i+=100){const at=performance.now();await new Promise(resolve=>{qa.ack=resolve;qa.send(qa.request,{type:'batch',items:rows.slice(i,i+100)});});batches.push(performance.now()-at);const row=document.querySelector('.explorer-file');if(first)kept=kept&&first===row;else {first=row;first.focus();}}
   qa.send(qa.request,{type:'done',items:[],complete:true});await opening;await Promise.resolve();observer.disconnect();
   return {totalMs:performance.now()-start,batches,kept,added,focused:document.activeElement===first,rows:document.querySelectorAll('.explorer-file').length};
  },count));
  const result={count,runs,totalMs:summary(runs.map(x=>x.totalMs)),batchMs:summary(runs.flatMap(x=>x.batches)),addedNodes:summary(runs.map(x=>x.added)),kept:runs.every(x=>x.kept)};results.push(result);
  for(const r of runs)assert.equal(r.rows,Math.min(100,count));
  if(!baseline&&count>100){assert.ok(runs.every(x=>x.focused),'streaming keeps keyboard focus');assert.ok(result.kept,'streaming keeps the focused/touched row');assert.ok(result.addedNodes.p95<=100,'only the first visible rows are created');}
 }
 // Reorder/filter/navigation must not leave stale rows or lose track of the clicked file.
 await page.evaluate(()=>{const s=document.getElementById('explorer-search');s.value='Song 04999';s.dispatchEvent(new Event('input'));});
 await page.waitForFunction(()=>document.querySelectorAll('.explorer-file').length===1);assert.match(await page.locator('.explorer-file strong').textContent(),/04999/);
 assert.deepEqual(errors,[]);const report={scope:'Chromium DOM only; native storage/audio doubled',baseline,browser:browser.version(),viewport:{width:390,height:844},repetitions:30,results};fs.mkdirSync(path.dirname(output),{recursive:true});fs.writeFileSync(output,JSON.stringify(report,null,2));console.log(JSON.stringify({...report,results:results.map(({runs,...r})=>r)}));
}catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
