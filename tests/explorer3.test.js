import test from 'node:test';
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
import {createExplorerPanel,setupExplorer} from '../app/src/main/assets/www/android-explorer.js';

test('Fixar pasta no Onda and Android shortcuts are independent of importing and recover lost access',async()=>{
 const dom=new JSDOM('<main id="explorer-host"></main>',{url:'https://appassets.androidplatform.net/'}),doc=dom.window.document,before=globalThis.localStorage;
 globalThis.localStorage=dom.window.localStorage;
 const location={kind:'media',volume:'external_primary',path:'Music/Rock/'},item={name:'Rock',location},saved=[],pins=[],repairs=[],notices=[];let imports=0,latest=[];
 const send=(id,data)=>queueMicrotask(()=>globalThis.__ondaExplorerEvent({requestId:id,...data}));
 const chosen={kind:'tree',treeUri:'content://files/tree/Music',documentId:'Music/Rock'};
 const native={explorerRoots:id=>send(id,{type:'done',permitted:true,roots:[],folders:[]}),explorerList:id=>send(id,{type:'done',items:[],complete:true}),
  explorerValidate:id=>send(id,{type:'done',items:[]}),explorerImport:()=>imports++,explorerSavedFolders:(id,action,raw)=>{const value=JSON.parse(raw);if(action!=='list'){saved.splice(0);saved.push(value);}send(id,{type:'done',folders:[...saved]});},
  explorerPinShortcut:(id,raw)=>{pins.push(JSON.parse(raw));send(id,{type:'done',message:'Solicitação enviada. Confirme no Android.'});},
  explorerChooseTree:id=>send(id,{type:'done',name:'Rock recuperado',location:chosen}),explorerReconnectShortcut:(id,key,raw)=>{repairs.push({key,item:JSON.parse(raw)});send(id,{type:'done',message:'Atalho reconectado.'});}};
 try{
  const panel=createExplorerPanel(doc);panel.hidden=false;
  const ui=setupExplorer({panel,doc,native,ready:async()=>{},getTracks:()=>[],onSavedFolders:x=>latest=x,onBatch:()=>assert.fail('pin must not import'),onComplete(){},notify:x=>notices.push(x)});
  await new Promise(r=>setTimeout(r,5));await ui.open(item);
  doc.getElementById('explorer-pin-onda').click();await new Promise(r=>setTimeout(r,5));
  assert.equal(latest[0].pinned,true);assert.deepEqual(latest[0].location,location);assert.equal(imports,0);
  doc.getElementById('explorer-pin-android').click();await new Promise(r=>setTimeout(r,5));
  assert.deepEqual(pins[0].location,location);assert.ok(notices.some(x=>x.includes('Confirme')));assert.equal(imports,0);
  await ui.openShortcut({...item,shortcutId:'onda-folder-test'},'Acesso revogado');
  assert.match(doc.getElementById('explorer-status').textContent,/revogado/);assert.equal(doc.getElementById('explorer-recovery').hidden,false);
  doc.getElementById('explorer-reconnect').click();await new Promise(r=>setTimeout(r,10));
  assert.equal(repairs[0].key,'onda-folder-test');assert.deepEqual(repairs[0].item.location,chosen);assert.equal(doc.getElementById('explorer-recovery').hidden,true);assert.equal(imports,0);
 }finally{globalThis.localStorage=before;dom.window.close();}
});
