// Onda 1.0.3 — Pastas: aparelho com capa e detalhes, estrela = biblioteca, Pastas favoritadas.
// Shell real no navegador; armazenamento e transporte nativos são dublês explícitos, não evidência de aparelho.
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const root=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-pastas103';fs.mkdirSync(out,{recursive:true});
const shared=fs.readFileSync(path.join(__dirname,'beta10-screens-browser.cjs'),'utf8');
const initSource=shared.slice(shared.indexOf('function init(){'),shared.indexOf('\n(async()=>'));
// JPEG 1×1 servido como "miniatura do Android".
const JPEG=Buffer.from('/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAP//////////////////////////////////////////////////////////////////////////////////////wgALCAABAAEBAREA/8QAFBABAAAAAAAAAAAAAAAAAAAAAP/aAAgBAQABPxA=','base64');
function storageDouble(){
 const base=window.OndaAndroid,volume={kind:'media',volume:'external_primary',path:''},forro={kind:'media',volume:'external_primary',path:'Minhas Musicas/forró/'};
 const songs=[['A Árvore da Cruz','Shirley Carvalhaes','Renúncia',245],['Nenhuma condenação há','Armando Filho','Nenhuma Condenação',321],['Canção Que Não Envelhece','Julliany Souza','Lindo Momento',493],['Deus Está Contigo','Rose Nascimento','Sempre Fiel',255],['Meu Grande Herói','Eliane Fernandes','Valeu a Pena Esperar',345],['Acima das Estrelas','Shirley Carvalhaes','Sobrevivi',185],['Vendavais','Shirley Carvalhaes','Tudo Sobre Mim',267]];
 const rows=songs.map(([title,artist,album,duration],i)=>({name:`${String(i+1).padStart(2,'0')} ${title}.mp3`,directory:false,audio:true,mime:'audio/mpeg',size:5e6,modified:1e12,uri:`content://media/external_primary/audio/media/${100+i}`,title,artist,album,duration,folder:forro.path,location:{...forro,id:100+i}}));
 const send=(id,data)=>setTimeout(()=>window.__ondaExplorerEvent?.({requestId:id,...data}),0);
 window.quickCalls=[];window.oldImports=0;
 base.explorerRoots=id=>send(id,{type:'done',roots:[{name:'Armazenamento interno',location:volume}],folders:[],permitted:true});
 base.explorerList=(id,json)=>{const loc=JSON.parse(json);const items=loc.path===''?[{name:'Minhas Musicas',directory:true,size:-1,modified:-1,location:{...volume,path:'Minhas Musicas/'}}]:loc.path==='Minhas Musicas/'?[{name:'forró',directory:true,size:-1,modified:-1,location:forro}]:rows;send(id,{type:'done',items,complete:true});};
 base.explorerAck=()=>{};base.explorerCancelList=()=>{};
 base.explorerPreview=(id,json)=>send(id,{type:'done',ids:JSON.parse(json).map(n=>'ext-'+n.location.id)});
 base.explorerImport=()=>{window.oldImports++;};
 base.explorerAddQuick=(id,json,recursive,flac)=>{window.quickCalls.push({nodes:JSON.parse(json),recursive,flac});
  const items=rows.map((r,i)=>({id:'explorer-'+String(i).padStart(32,'0'),contentHash:'quick:'+String(i).padStart(64,'0'),fileName:r.name,fileSize:r.size,lastModified:r.modified,mime:r.mime,kind:'audio',format:'MP3',title:r.title,artist:r.artist,album:r.album,duration:r.duration,availability:'available',storageVersion:3,quickImport:true,storageLabel:'Arquivo indexado pelo Android',nativeSource:{provider:'mediastore',uri:r.uri,volume:'external_primary',relativePath:forro.path}}));
  window.quickItems=items;send(id,{type:'batch',items});setTimeout(()=>send(id,{type:'done',processed:items.length,errors:0,skipped:0,cancelled:false,details:items.length}),5);};
 base.explorerSavedFolders=(id,action,json)=>{let saved=JSON.parse(localStorage.getItem('qa:native-folders')||'[]');const item=JSON.parse(json);if(action==='save'||action==='pin'){saved=saved.filter(f=>JSON.stringify(f.location)!==JSON.stringify(item.location));saved.push(item);}if(action==='remove')saved=saved.filter(f=>JSON.stringify(f.location)!==JSON.stringify(item.location));localStorage.setItem('qa:native-folders',JSON.stringify(saved));send(id,{type:'done',folders:saved});};
 base.explorerLink=(target,candidate,hash)=>window.quickItems?.some(t=>t.id===candidate&&t.contentHash===hash)===true;
 base.explorerValidate=(id)=>send(id,{type:'done',items:[]});
}
const server=http.createServer((req,res)=>{const url=decodeURIComponent(req.url.split('?')[0]);
 if((url.startsWith('/native-audio-thumb/')||url.startsWith('/native-art/'))){window_thumbs.push(url);res.writeHead(200,{'Content-Type':'image/jpeg'}).end(process.env.ONDA_QA_THUMB?fs.readFileSync(process.env.ONDA_QA_THUMB):JPEG);return;}
 const file=path.resolve(root,'.'+(url==='/'?'/index.html':url));if(!file.startsWith(root+'/')){res.writeHead(403).end();return;}fs.readFile(file,(err,data)=>{if(err){res.writeHead(404).end();return;}res.setHeader('Content-Type',{'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml','.png':'image/png'}[path.extname(file)]||'application/octet-stream');res.end(data);});});
const window_thumbs=[];
const count=page=>page.evaluate(()=>new Promise((resolve,reject)=>{const request=indexedDB.open('onda-music',2);request.onsuccess=()=>{const db=request.result,q=db.transaction('tracks').objectStore('tracks').getAll();q.onsuccess=()=>{resolve(q.result.filter(t=>!t.demo));db.close();};q.onerror=()=>reject(q.error);};}));
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});const context=await browser.newContext({viewport:{width:390,height:844},isMobile:true,hasTouch:true});await context.addInitScript({content:`${initSource}\ninit();(${storageDouble})();`});const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}`);await page.waitForFunction(()=>!!window.__ondaNativeState);await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 // Pastas abre direto no aparelho: sem as abas "Na biblioteca / No aparelho".
 await page.locator('#section-home').click();await page.locator('#home-folders-all').click();
 assert.equal(await page.locator('#folder-source').count(),0,'tabs Na biblioteca/No aparelho are gone');
 await page.locator('#explorer-screen').waitFor({state:'visible'});
 await page.locator('#explorer-volumes .explorer-open').first().click();await page.locator('#explorer-entries .explorer-open').first().click();await page.locator('#explorer-entries .explorer-open').first().click();
 await page.locator('#explorer-entries .explorer-file').first().waitFor();
 // Capa, título, artista, álbum e duração na hora.
 const first=await page.locator('#explorer-entries .explorer-row').first().evaluate(r=>({img:r.querySelector('.explorer-art img')?.getAttribute('src'),title:r.querySelector('strong').textContent,lines:[...r.querySelectorAll('small')].map(s=>s.textContent),time:r.querySelector('.explorer-time')?.textContent}));
 assert.equal(first.img,'native-audio-thumb/external_primary/100.jpg?v=5000000%7C1000000000000');assert.equal(first.title,'A Árvore da Cruz');assert.deepEqual(first.lines,['Shirley Carvalhaes','Renúncia']);assert.equal(first.time,'4:05');
 await page.waitForFunction(()=>[...document.querySelectorAll('#explorer-entries .explorer-art img')].some(i=>i.complete&&i.naturalWidth>0));
 assert.equal(await page.locator('#explorer-entries input[type=checkbox]').count(),0,'no selection checkboxes');
 assert.equal(await page.locator('#explorer-select-all').count(),0);
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true,'no horizontal overflow');
 await page.screenshot({path:path.join(out,'pastas-forro.png')});
 // Tocar sem adicionar leva a capa do Android para o player.
 await page.locator('#explorer-entries .explorer-file').nth(1).click();await page.waitForFunction(()=>window.commands.some(c=>c.action==='play'));
 assert.equal(await page.evaluate(()=>document.getElementById('player-art').getAttribute('src')),'native-art/ext-101.jpg?v=5000000%7C1000000000000&size=192');
 assert.equal((await count(page)).length,0,'playing does not import');
 // Estrela = pasta favoritada + músicas na biblioteca (leitura rápida, com subpastas).
 assert.equal(await page.locator('#explorer-favorite').getAttribute('aria-pressed'),'false');
 await page.locator('#explorer-favorite').click();
 await page.waitForFunction(()=>window.quickCalls.length===1);await page.waitForFunction(()=>document.getElementById('explorer-favorite').getAttribute('aria-pressed')==='true');
 const call=await page.evaluate(()=>window.quickCalls[0]);assert.equal(call.recursive,true);assert.equal(call.nodes[0].directory,true);assert.equal(call.nodes[0].location.path,'Minhas Musicas/forró/');assert.equal(await page.evaluate(()=>window.oldImports),0,'quick path used');
 await page.waitForFunction(()=>/7 músicas adicionadas/.test(document.getElementById('explorer-status').textContent));
 let tracks=await count(page);assert.equal(tracks.length,7);assert.ok(tracks.every(t=>t.contentHash.startsWith('quick:')));
 await page.waitForFunction(()=>[...document.querySelectorAll('#explorer-entries .explorer-row')].filter(r=>r.classList.contains('is-imported')).length===7);
 await page.screenshot({path:path.join(out,'pastas-favoritada.png')});
 // Detalhes em segundo plano (formato real e taxa) atualizam sem trocar id nem edições.
 await page.evaluate(()=>{const items=window.quickItems.slice(0,2).map(t=>({...t,format:'FLAC',sampleRate:44100,formatVerified:true,quickImport:false,title:t.title+' (tag)'}));window.__ondaExplorerEvent({requestId:'explorer-details',type:'details',items});window.__ondaExplorerEvent({requestId:'explorer-details',type:'details-done',completed:2});});
 await page.waitForFunction(()=>new Promise(resolve=>{const r=indexedDB.open('onda-music',2);r.onsuccess=()=>{const q=r.result.transaction('tracks').objectStore('tracks').get('explorer-'+'0'.repeat(32));q.onsuccess=()=>{resolve(q.result?.format==='FLAC');r.result.close();};};}));
 tracks=await count(page);assert.equal(tracks.length,7,'details never add or remove songs');
 // Biblioteca: Gêneros saiu; Pastas favoritadas lista a pasta com as 7 músicas.
 await page.locator('#onda-navigation [data-section="files"]').click();
 assert.equal(await page.locator('[data-collection="genres"]').count(),0);assert.equal(await page.locator('#tab-genres').count(),0);
 await page.waitForFunction(()=>document.getElementById('collection-starred').textContent==='1');
 await page.locator('[data-collection="starred"]').click();await page.locator('#group-list .group-row').first().waitFor();
 const row=await page.locator('#group-list .group-row').first().textContent();assert.match(row,/forró/);assert.match(row,/7 músicas/);
 await page.screenshot({path:path.join(out,'biblioteca-favoritadas.png')});
 await page.locator('#group-list .group-row').first().click();await page.waitForFunction(()=>document.querySelectorAll('#track-list .track-row').length===7);
 await page.screenshot({path:path.join(out,'biblioteca-favoritada-aberta.png')});
 // Tirar a estrela: a pasta sai, as músicas ficam.
 await page.locator('#section-home').click();await page.locator('#home-folders-all').click();await page.locator('#explorer-favorite').waitFor({state:'visible'});
 await page.locator('#explorer-favorite').click();await page.waitForFunction(()=>document.getElementById('explorer-favorite').getAttribute('aria-pressed')==='false');
 assert.equal((await count(page)).length,7,'unstarring keeps the songs');assert.equal(await page.evaluate(()=>window.quickCalls.length),1,'unstarring does not import');
 await page.locator('#onda-navigation [data-section="files"]').click();await page.waitForFunction(()=>document.getElementById('collection-starred').textContent==='0');
 // Voltar do Android em Pastas: sobe as pastas e depois vai para o Início (não existe mais "Na biblioteca").
 await page.locator('#section-home').click();await page.locator('#home-folders-all').click();await page.locator('#explorer-browser').waitFor({state:'visible'});
 for(let i=0;i<3;i++)await page.evaluate(()=>window.__ondaNavigateBack());
 assert.equal(await page.evaluate(()=>document.getElementById('explorer-browser').hidden),true);
 await page.evaluate(()=>window.__ondaNavigateBack());assert.equal(await page.evaluate(()=>document.body.dataset.section),'home');
 assert.ok(window_thumbs.length>0,'thumbnails requested');assert.deepEqual(errors,[]);
 console.log('Pastas 1.0.3 browser passed: device rows with cover/artist/album/duration, no selection tabs, star adds quickly with subfolders, details update in place, starred folders replace genres, unstar keeps songs.');
}catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
