import test from 'node:test';
import assert from 'node:assert/strict';
import {explorerEntries,locationKey,loadExplorerFavorites,toggleExplorerFavorite,createExplorerBridge,commitExplorerRecords,createExplorerPanel,setupExplorer,createLibraryMutationQueue} from '../app/src/main/assets/www/android-explorer.js';
import {visibleLibraryTracks} from '../app/src/main/assets/www/android-library-engine.js';
import {rememberRemoved,loadRemoved} from '../app/src/main/assets/www/android-removed.js';
import {JSDOM} from 'jsdom';
const storage=()=>{const m=new Map();return {getItem:k=>m.get(k)||null,setItem:(k,v)=>m.set(k,String(v)),removeItem:k=>m.delete(k)};};
const ref=(id,hash='hash-'+id)=>({id,title:id,fileName:id+'.flac',format:'FLAC',kind:'audio',availability:'available',contentHash:hash,nativeSource:{provider:'document-tree',uri:'content://files/tree/Music/document/'+id,treeUri:'content://files/tree/Music'}});
test('filters keep navigation folders; search and numeric/date/size sorts use the actual rows',()=>{
 const rows=[{name:'Vazia',directory:true},{name:'b.mp3',audio:true,size:20,modified:7},{name:'a.flac',audio:true,size:30,modified:1},{name:'txt.txt',audio:false},{name:'c.opus',audio:true,size:-1,modified:-1}];
 assert.deepEqual(explorerEntries(rows,{filter:'flac'}).map(x=>x.name),['Vazia','a.flac']);
 assert.equal(explorerEntries(rows,{filter:'all'}).length,5);
 assert.deepEqual(explorerEntries(rows,{filter:'audio',sort:'size'}).map(x=>x.name),['Vazia','a.flac','b.mp3','c.opus']);
 assert.deepEqual(explorerEntries(rows,{query:'B.',sort:'date'}).map(x=>x.name),['b.mp3']);
 assert.equal(explorerEntries(rows,{query:'vaz',filter:'flac'})[0].directory,true);
});
test('favorites survive reconstruction, tolerate invalid storage and preserve exact volume/tree identity',()=>{
 const s=storage(),a={name:'Rock',location:{kind:'media',volume:'external_primary',path:'Music/Rock/'}},b={...a,location:{...a.location,volume:'sd-id'}};
 let f=toggleExplorerFavorite([],a,s);f=toggleExplorerFavorite(f,b,s);assert.deepEqual(loadExplorerFavorites(s),[a,b]);
 assert.equal(locationKey(a.location),locationKey({path:'Music/Rock/',volume:'external_primary',kind:'media'}));
 f=toggleExplorerFavorite(loadExplorerFavorites(s),a,s);assert.deepEqual(f,[b]);s.setItem('onda:explorer-favorites','broken');assert.deepEqual(loadExplorerFavorites(s),[]);
});
test('canonical imports avoid duplicates and restore missing originals without breaking playlist IDs or user edits',async()=>{
 const s=storage(),old={...ref('playlist-id','same'),availability:'unavailable',metadataEditedAt:9,title:'Meu título',addedAt:4};const tracks=[old],playlist=['playlist-id'],saved=[];
 const hooks={storage:s,getTracks:()=>tracks,persist:async r=>saved.push(r),link:()=>true,apply:r=>{const at=tracks.findIndex(t=>t.id===r.id);if(at>=0)tracks[at]=r;else tracks.push(r);}};
 const repaired={...ref('candidate','same'),nativeSource:{...ref('candidate').nativeSource,uri:'content://files/new-location'}};
 assert.deepEqual(await commitExplorerRecords([repaired],hooks),{added:0,updated:1,duplicates:0,failed:0});
 assert.equal(tracks[0].id,playlist[0]);assert.equal(tracks[0].title,'Meu título');assert.equal(tracks[0].addedAt,4);assert.equal(tracks[0].nativeSource.uri,'content://files/new-location');
 assert.deepEqual(await commitExplorerRecords([repaired],hooks),{added:0,updated:0,duplicates:1,failed:0});assert.equal(saved.length,1);
 tracks[0].availability='unreadable';assert.equal((await commitExplorerRecords([repaired],hooks)).updated,1,'a previously unreadable file can be repaired');
 rememberRemoved(ref('new'),s);assert.equal(loadRemoved(s).length,1);
 const result=await commitExplorerRecords([ref('new')],{...hooks,persist:async()=>{throw Error('disk full');}});
 assert.equal(result.failed,1);assert.equal(loadRemoved(s).length,1);assert.equal(tracks.length,1);
 assert.equal((await commitExplorerRecords([ref('new')],hooks)).added,1);assert.equal(loadRemoved(s).length,0);
 const denied=await commitExplorerRecords([ref('denied')],{...hooks,link:()=>false});assert.equal(denied.failed,1);assert.equal(tracks.length,2);
});
test('unavailable originals are hidden while playlist membership and metadata remain recoverable',()=>{
 const tracks=[ref('a'),{...ref('b'),availability:'missing'},{...ref('c'),availability:'permission'}],ids=tracks.map(t=>t.id);
 assert.deepEqual(visibleLibraryTracks(tracks,false).map(t=>t.id),['a']);assert.deepEqual(tracks.map(t=>t.id),ids);
});
test('bridge commits batches in order before done/cancel and propagates a failed transaction',async()=>{
 const native={explorerRoots(){},explorerImport(id){queueMicrotask(()=>{for(const n of [1,2])globalThis.__ondaExplorerEvent({requestId:id,type:'batch',items:[n]});globalThis.__ondaExplorerEvent({requestId:id,type:'done',cancelled:true});});}};
 const bridge=createExplorerBridge(native),seen=[];
 const r=await bridge.import([],false,false,{batch:async rows=>{await new Promise(r=>setTimeout(r,2));seen.push(rows[0]);}});assert.deepEqual(seen,[1,2]);assert.equal(r.cancelled,true);
 await assert.rejects(bridge.import([],false,false,{batch:()=>{throw Error('storage failure');}}),/storage failure/);
});
const tick=()=>new Promise(r=>setTimeout(r,5));
test('functional UI: real bridge rows, search, filters, single add, star saves, explicit action adds recursively, unstar keeps songs, cancel twice and revoked access',async()=>{
 const dom=new JSDOM('<div id="files-screen"></div>',{url:'https://appassets.androidplatform.net/'}),doc=dom.window.document;
 const beforeStorage=globalThis.localStorage;globalThis.localStorage=dom.window.localStorage;
 dom.window.HTMLDialogElement.prototype.showModal=function(){this.open=true;};dom.window.HTMLDialogElement.prototype.close=function(){this.open=false;};
 const loc={kind:'media',volume:'external_primary',path:'Music/'},tree={name:'Music',location:loc};
 const entries=[{name:'Sub',directory:true,location:{...loc,path:'Music/Sub/'}},{name:'a.flac',audio:true,directory:false,location:{...loc,id:1},uri:'content://media/1',size:99},{name:'b.mp3',audio:true,directory:false,location:{...loc,id:2},uri:'content://media/2'},{name:'<img src=x>.txt',directory:false,audio:false,location:{...loc,id:3}}];
 const imports=[],batches=[];let revoke=false,pending;
 const send=(id,data)=>queueMicrotask(()=>globalThis.__ondaExplorerEvent({requestId:id,...data}));
 const native={explorerRoots:id=>send(id,{type:'done',roots:[tree],folders:[],permitted:true}),explorerList:(id,json)=>send(id,revoke?{type:'error',message:'Permissão revogada'}:{type:'done',items:JSON.parse(json).path==='Music/'?entries:[]}),explorerImport:(id,json,recursive,flac)=>{imports.push({nodes:JSON.parse(json),recursive,flac});pending=id;},explorerCancel:()=>send(pending,{type:'done',cancelled:true}),explorerValidate:id=>send(id,{type:'done',items:[]})};
 try{
   const panel=createExplorerPanel(doc),ui=setupExplorer({panel,doc,native,ready:async()=>{},getTracks:()=>[],onBatch:async rows=>{batches.push(...rows);return {added:rows.length};},onComplete:()=>{},onAvailability:()=>{},chooseFiles:()=>{},notify:()=>{}});
   ui.activate();await tick();doc.querySelector('#explorer-volumes button').click();await tick();
   assert.equal(doc.querySelectorAll('#explorer-entries .explorer-file').length,2);assert.equal(doc.querySelectorAll('#explorer-entries input[type=checkbox]').length,0,'1.0.3: no selection boxes');
   doc.getElementById('explorer-filter').value='all';doc.getElementById('explorer-filter').dispatchEvent(new dom.window.Event('change'));
   // Only Android thumbnails (never markup from a file name).
   assert.ok(doc.getElementById('explorer-entries').textContent.includes('<img src=x>.txt'));assert.ok([...doc.querySelectorAll('#explorer-entries img')].every(i=>i.parentElement.classList.contains('explorer-art')&&/^native-audio-thumb\/external_primary\/\d+\.jpg$/.test(i.getAttribute('src'))));
   doc.getElementById('explorer-filter').value='flac';doc.getElementById('explorer-filter').dispatchEvent(new dom.window.Event('change'));assert.equal(doc.querySelectorAll('#explorer-entries .explorer-file').length,1);assert.ok(doc.getElementById('explorer-entries').textContent.includes('Sub'));
   doc.getElementById('explorer-search').value='a.flac';doc.getElementById('explorer-search').dispatchEvent(new dom.window.Event('input'));doc.querySelector('#explorer-entries .explorer-add').click();await tick();assert.equal(imports[0].nodes.length,1);assert.equal(imports[0].recursive,false);assert.equal(imports[0].flac,true);
   send(pending,{type:'batch',items:[ref('a')]});send(pending,{type:'done'});await tick();assert.equal(batches.length,1);assert.match(doc.getElementById('explorer-status').textContent,/1 música adicionada/);
   for(let n=0;n<2;n++){
     // Star = favorite folder + add its songs with subfolders.
     doc.getElementById('explorer-star').click();await tick();assert.equal(loadExplorerFavorites(globalThis.localStorage).length,1);assert.equal(ui.busy,false);const inclusion=ui.include(tree);await tick();assert.equal(imports.at(-1).recursive,true);assert.equal(imports.at(-1).nodes[0].directory,true);assert.equal(ui.busy,true);
     assert.equal(ui.back(),true);assert.equal(doc.getElementById('explorer-roots').hidden,false,'navigation remains available during import');doc.getElementById('explorer-cancel').click();await tick();assert.equal(ui.busy,false);assert.equal(doc.getElementById('explorer-cancel').disabled,false);doc.querySelector('#explorer-volumes button').click();await tick();
     if(n===0){const count=imports.length;doc.getElementById('explorer-favorite').click();await tick();assert.equal(loadExplorerFavorites(globalThis.localStorage).length,0,'unstar removes only the folder');assert.equal(imports.length,count,'unstar never imports');}
   }
   assert.equal(ui.back(),true);assert.equal(doc.getElementById('explorer-roots').hidden,false);revoke=true;doc.querySelector('#explorer-favorites button').click();await tick();assert.match(doc.getElementById('explorer-status').textContent,/Permissão revogada.*Autorizar pasta/);
   doc.querySelector('[data-dismiss]').click();assert.equal(globalThis.localStorage.getItem('onda:explorer-hint-dismissed'),'true');
 }finally{globalThis.localStorage=beforeStorage;dom.window.close();}
});

test('automatic scan, Explorer and explicit imports share a serial mutation queue, even after a failure',async()=>{
 const run=createLibraryMutationQueue(),order=[];
 const first=run(async()=>{order.push('scan-start');await tick();order.push('scan-end');});
 const second=run(()=>{order.push('explorer');throw Error('full disk');});
 const third=run(()=>order.push('manual'));
 await first;await assert.rejects(second,/full disk/);await third;assert.deepEqual(order,['scan-start','scan-end','explorer','manual']);
});


test('progressive rows appear before done; star saves without adding, play actions never import music',async()=>{
 const dom=new JSDOM('<div id="files-screen"></div>',{url:'https://appassets.androidplatform.net/'}),doc=dom.window.document,previous=globalThis.localStorage;globalThis.localStorage=dom.window.localStorage;
 const loc={kind:'media',volume:'external_primary',path:'Music/'},saved=[],played=[],events=[];let pending=null,imports=0;
 const send=(id,data)=>queueMicrotask(()=>globalThis.__ondaExplorerEvent({requestId:id,...data}));
 const entries=[{name:'a.flac',audio:true,uri:'content://media/1',location:{...loc,id:1}},{name:'b.mp3',audio:true,uri:'content://media/2',location:{...loc,id:2}}];
 const native={explorerRoots:id=>send(id,{type:'done',permitted:true,roots:[{name:'Music',location:loc}]}),explorerList:id=>{pending=id;send(id,{type:'batch',items:[entries[0]],sequence:0});},explorerAck:id=>events.push(['ack',id]),explorerPreview:(id,json)=>send(id,{type:'done',ids:JSON.parse(json).map(n=>'ext-'+n.location.id)}),explorerValidate:id=>send(id,{type:'done',items:[]}),explorerImport:()=>imports++,explorerSavedFolders:(id,action,json)=>{const item=JSON.parse(json);if(action==='save')saved.push(item);if(action==='remove')saved.splice(0);send(id,{type:'done',folders:[...saved]});}};
 try{
  const panel=createExplorerPanel(doc),ui=setupExplorer({panel,doc,native,ready:async()=>{},getTracks:()=>[],onBatch:()=>{throw Error('must not import');},onComplete:()=>{},chooseFiles:()=>{},notify:()=>{},onPlay:(list,start,options)=>played.push({list,start,options})});
  ui.activate();await tick();doc.querySelector('#explorer-volumes button').click();await tick();assert.equal(doc.querySelectorAll('#explorer-entries .explorer-file').length,1);assert.equal(events[0][0],'ack');assert.equal(doc.getElementById('explorer-play-all').disabled,true);
  panel.hidden=false;const focused=doc.querySelector('.explorer-file');focused.focus();
  send(pending,{type:'done',items:[entries[1]],complete:true});await tick();assert.equal(doc.querySelectorAll('#explorer-entries .explorer-file').length,2);assert.equal(doc.getElementById('explorer-play-all').disabled,false);assert.equal(doc.querySelector('.explorer-file'),focused);assert.equal(doc.activeElement,focused,'streaming preserves keyboard focus');
  doc.getElementById('explorer-star').click();await tick();assert.equal(saved.length,1);assert.deepEqual(saved[0].location,loc);assert.equal(imports,0,'favorite never imports music');
  doc.getElementById('explorer-play-all').click();await tick();await tick();assert.equal(played.at(-1).list.length,2);assert.equal(played[0].options.origin,'Music');
  doc.getElementById('explorer-shuffle').click();await tick();await tick();assert.equal(played.at(-1).options.shuffle,true);assert.equal(imports,0,'playing never imports');assert.equal(ui.back(),true);assert.ok(doc.getElementById('explorer-favorites').textContent.includes('Music'));
 }finally{globalThis.localStorage=previous;dom.window.close();}
});
