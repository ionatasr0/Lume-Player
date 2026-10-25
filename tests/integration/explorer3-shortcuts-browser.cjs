// Real app shell; Android storage/launcher are explicit doubles, not physical launcher evidence.
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const root=path.resolve(__dirname,'../../app/src/main/assets/www');
const shared=fs.readFileSync(path.join(__dirname,'beta10-screens-browser.cjs'),'utf8'),init=shared.slice(shared.indexOf('function init(){'),shared.indexOf('\n(async()=>'));
const existing=fs.readFileSync(path.join(__dirname,'explorer2-browser.cjs'),'utf8'),storage=existing.slice(existing.indexOf('function storageDouble(){'),existing.indexOf('\nconst server='));
function shortcutsDouble(){
 const bridge=window.OndaAndroid;window.shortcutRequests=[];window.folderRequests=[];
 window.pendingFolder=JSON.stringify({folder:{name:'Music',location:{kind:'media',volume:'external_primary',path:'Music/'},shortcutId:'onda-folder-test'}});
 bridge.consumeExplorerFolder=()=>{const raw=window.pendingFolder;window.pendingFolder='';return raw;};
 bridge.explorerPinShortcut=(id,raw)=>{shortcutRequests.push(JSON.parse(raw));setTimeout(()=>__ondaExplorerEvent({requestId:id,type:'done',message:'Solicitação enviada. Confirme o atalho no Android.'}),0);};
 const list=bridge.explorerList;bridge.explorerList=(id,raw)=>{folderRequests.push(JSON.parse(raw));list(id,raw);};
}
const server=http.createServer((req,res)=>{const file=path.resolve(root,'.'+(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!file.startsWith(root+'/'))return res.writeHead(403).end();fs.readFile(file,(e,data)=>{if(e)return res.writeHead(404).end();res.setHeader('Content-Type',{'.html':'text/html','.js':'application/javascript','.css':'text/css','.svg':'image/svg+xml'}[path.extname(file)]||'application/octet-stream');res.end(data);});});
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});const context=await browser.newContext({viewport:{width:390,height:844},isMobile:true,hasTouch:true});
 await context.addInitScript({content:init+'\ninit();'+storage+'\n(storageDouble)();('+shortcutsDouble+')();'});
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));await page.goto(`http://127.0.0.1:${server.address().port}`);
 await page.waitForFunction(()=>window.folderRequests?.length&&document.querySelectorAll('.explorer-file').length===100);
 assert.equal(await page.evaluate(()=>window.folderRequests.at(-1).path),'Music/','cold start consumes exact folder after JS readiness');
 await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 await page.locator('.explorer-folder-options summary').click();await page.locator('#explorer-pin-onda').click();
 await page.waitForFunction(()=>JSON.parse(localStorage.getItem('qa:native-folders')||'[]').some(f=>f.pinned));
 await page.locator('.explorer-folder-options summary').click();await page.locator('#explorer-pin-android').click();
 await page.waitForFunction(()=>window.shortcutRequests.length===1);assert.equal(await page.evaluate(()=>window.shortcutRequests[0].location.path),'Music/');
 await page.locator('#onda-navigation [data-section="home"]').click();await page.locator('#home-folders button').filter({hasText:'Music'}).waitFor();
 await page.evaluate(()=>{pendingFolder=JSON.stringify({folder:{name:'Rock',location:{kind:'media',volume:'external_primary',path:'Music/Rock/'},shortcutId:'onda-folder-test'}});__ondaFolderShortcut();});
 await page.waitForFunction(()=>window.folderRequests.at(-1)?.path==='Music/Rock/'&&document.getElementById('explorer-title').textContent==='Rock');
 await page.evaluate(()=>{pendingFolder=JSON.stringify({folder:{name:'Rock',location:{kind:'media',volume:'external_primary',path:'Music/Rock/'},shortcutId:'onda-folder-test'},error:'O acesso a esta pasta foi revogado.'});__ondaFolderShortcut();});
 await page.waitForFunction(()=>!document.getElementById('explorer-recovery').hidden);assert.match(await page.locator('#explorer-status').textContent(),/revogado/);
 const count=await page.evaluate(()=>new Promise(resolve=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,q=db.transaction('tracks').objectStore('tracks').count();q.onsuccess=()=>{db.close();resolve(q.result);};};}));
 assert.equal(count,0);assert.equal(await page.evaluate(()=>window.commands.filter(c=>c.action==='play').length),0);assert.deepEqual(errors,[]);
 console.log('Explorer 3 browser passed: cold/warm folder dispatch, pin in Onda, separate launcher request, revoked-grant recovery, no import and no playback.');
}catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
