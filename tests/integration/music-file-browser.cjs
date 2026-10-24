// Objetivo 3: "Editar arquivo" no menu da faixa abre a tela nativa e o resultado volta para a biblioteca.
// Ponte nativa simulada (a edição real do arquivo é testada no Gradle: AudioTagsTest).
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const root=path.resolve(__dirname,'../../app/src/main/assets/www');
const shared=fs.readFileSync(path.join(__dirname,'beta10-screens-browser.cjs'),'utf8');
const initSource=shared.slice(shared.indexOf('function init(){'),shared.indexOf('\n(async()=>'));
function fileDouble(){window.opened=[];window.OndaAndroid.openMusicFile=(track,theme)=>{window.opened.push({track:JSON.parse(track),theme});return true;};}
const server=http.createServer((req,res)=>{const file=path.resolve(root,'.'+(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!file.startsWith(root+'/')){res.writeHead(403).end();return;}fs.readFile(file,(err,data)=>{if(err){res.writeHead(404).end();return;}res.setHeader('Content-Type',{'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml'}[path.extname(file)]||'application/octet-stream');res.end(data);});});
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});
 const context=await browser.newContext({viewport:{width:390,height:844},isMobile:true,hasTouch:true});
 await context.addInitScript({content:`${initSource}\ninit();(${fileDouble})();`});const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}`);await page.waitForFunction(()=>!!window.__ondaNativeState);
 await page.evaluate(()=>new Promise((resolve,reject)=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const db=r.result,tx=db.transaction('tracks','readwrite');
  for(let i=0;i<2;i++)tx.objectStore('tracks').put({id:'mf-'+i,title:'Faixa '+i,artist:'Artista',album:'Disco',format:'FLAC',kind:'audio',duration:180,fileName:'faixa'+i+'.flac',fileSize:100+i,lastModified:1000,contentHash:'sha256:'+i,
   nativeSource:{provider:'mediastore',uri:'content://media/external/audio/media/'+i,volume:'external_primary'},addedAt:1000-i,availability:'available'});
  tx.oncomplete=()=>{db.close();resolve();};tx.onerror=()=>reject(tx.error);};r.onerror=()=>reject(r.error);}));
 await page.reload();await page.waitForFunction(()=>!!window.__ondaNativeState);await page.waitForTimeout(300);
 await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 await page.locator('#onda-navigation [data-section="files"]').click();await page.waitForTimeout(150);await page.locator('[data-collection="all"]').click();
 await page.locator('[data-track="mf-0"] [data-track-action=menu]').first().click();
 await page.waitForFunction(()=>document.getElementById('track-menu').open);
 assert.match(await page.locator('#track-edit').textContent(),/Editar arquivo.*excluir do aparelho/);
 await page.locator('#track-edit').click();
 const opened=await page.evaluate(()=>window.opened);
 assert.equal(opened.length,1);assert.equal(opened[0].track.id,'mf-0');assert.equal(opened[0].track.fileName,'faixa0.flac');assert.equal(opened[0].theme,'dark');
 assert.equal(await page.evaluate(()=>document.getElementById('track-editor').open),false,'editor da biblioteca não abre junto');
 // Resultado: informações gravadas no arquivo + registro novo.
 await page.evaluate(()=>window.__ondaFileManager({id:'mf-0',inFile:true,track:{title:'Água de março',artist:'Elis',album:'Elis & Tom',albumArtist:'',trackNumber:'1',year:'1974',genre:'MPB'},file:{fileSize:222,lastModified:2000,contentHash:'sha256:new'}}));
 await page.waitForFunction(()=>document.body.textContent.includes('Água de março'));
 const stored=await page.evaluate(()=>new Promise(resolve=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const q=r.result.transaction('tracks').objectStore('tracks').get('mf-0');q.onsuccess=()=>{r.result.close();resolve(q.result);};};}));
 assert.equal(stored.title,'Água de março');assert.equal(stored.fileSize,222);assert.equal(stored.contentHash,'sha256:new');assert.equal(stored.nativeSource.provider,'mediastore');
 // Exclusão confirmada na tela nativa: sai da biblioteca sem outro diálogo.
 await page.evaluate(()=>window.__ondaFileManager({id:'mf-1',deleted:true,trash:true}));
 await page.waitForFunction(()=>!document.querySelector('[data-track="mf-1"]'));
 assert.match(await page.locator('#toast, .toast').first().textContent(),/lixeira do Android/);
 assert.equal(await page.evaluate(()=>document.getElementById('remove-dialog').open),false);
 // Sem a ponte nova (APK antigo), o mesmo item abre o editor da biblioteca.
 await page.evaluate(()=>{delete window.OndaAndroid.openMusicFile;});
 await page.locator('[data-track="mf-0"] [data-track-action=menu]').first().click();await page.waitForFunction(()=>document.getElementById('track-menu').open);
 assert.match(await page.locator('#track-edit').textContent(),/Editar nome e informações/);
 await page.locator('#track-edit').click();assert.equal(await page.evaluate(()=>document.getElementById('track-editor').open),true);
 assert.deepEqual(errors,[]);console.log('Music file browser passed: Editar arquivo opens the native screen, results update the library and IndexedDB, deletion removes without a second dialog, old APKs keep the library editor.');
}catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
