import test from 'node:test';
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
import {setupFolderMenu} from '../app/src/main/assets/www/android-folder-menu.js';
import {bindLongPress} from '../app/src/main/assets/www/android-long-press.js';
import {homeFolderCards} from '../app/src/main/assets/www/android-shell.js';
const tick=()=>new Promise(r=>setTimeout(r,10));
function dom(){const d=new JSDOM('<body><button data-folder="a">A</button></body>');d.window.HTMLDialogElement.prototype.showModal=function(){this.open=true;};d.window.HTMLDialogElement.prototype.close=function(){this.open=false;this.dispatchEvent(new d.window.Event('close'));};return d;}
test('folder actions keep actual scope, escape metadata, update toggles and recover from failures',async()=>{
 const d=dom(),doc=d.window.document,calls=[],errors=[];let fail=false;
 const folder={name:'<script> & Forró',item:{location:{kind:'media',path:'Music/Forró/'}},tracks:[{id:'a',title:'Faixa',artist:'Jooj',duration:60}],favorite:true,pinned:false};
 const menu=setupFolderMenu({doc,describe:async f=>f,onAction:async(a,f)=>{calls.push([a,f.item]);if(fail)throw Error('Sem permissão');return a==='pin'?{pinned:true}:{favorite:false};},notify:s=>errors.push(s)});
 await menu.open(folder);assert.equal(menu.dialog.querySelector('script'),null);assert.equal(doc.getElementById('folder-action-title').textContent,folder.name);
 const click=id=>menu.dialog.querySelector(`[data-folder-menu-action=${id}]`).click();click('pin');await tick();assert.equal(menu.dialog.querySelector('[data-folder-menu-action=pin]').getAttribute('aria-pressed'),'true');
 click('favorite');await tick();assert.equal(menu.dialog.querySelector('[data-folder-menu-action=favorite]').getAttribute('aria-pressed'),'false');assert.equal(calls[0][1],folder.item);
 fail=true;click('next');await tick();assert.equal(menu.dialog.open,true);assert.deepEqual(errors,['Sem permissão']);assert.equal(menu.dialog.querySelector('[data-folder-menu-action=close]').disabled,false);
 fail=false;click('queue');await tick();assert.equal(menu.dialog.open,false);
 await menu.open({...folder,tracks:[]});for(const a of ['play','shuffle','next','queue'])assert.equal(menu.dialog.querySelector(`[data-folder-menu-action=${a}]`).disabled,true);d.window.close();
});
test('a late folder read cannot overwrite a newer menu or reopen a dismissed one',async()=>{
 const d=dom();let finish;const menu=setupFolderMenu({doc:d.window.document,describe:f=>f.name==='slow'?new Promise(r=>finish=r):Promise.resolve(f),onAction:()=>{}});
 const first=menu.open({name:'slow'});await menu.open({name:'new'});finish({name:'old'});await first;assert.equal(d.window.document.getElementById('folder-action-title').textContent,'new');menu.dialog.close();assert.equal(menu.dialog.open,false);d.window.close();
});
test('folder long press suppresses release click, while movement cancels the gesture',async()=>{
 const d=dom(),doc=d.window.document,button=doc.querySelector('button'),holds=[],clicks=[];
 const binding=bindLongPress(doc.body,{selector:'[data-folder]',idOf:e=>e.dataset.folder,delay:5,onHold:id=>holds.push(id)});
 button.addEventListener('click',()=>clicks.push('click'));
 const event=(type,x=0)=>{const e=new d.window.Event(type,{bubbles:true,cancelable:true});Object.assign(e,{clientX:x,clientY:0,pointerId:1,button:0});button.dispatchEvent(e);};
 event('pointerdown');await tick();event('pointerup');button.click();assert.deepEqual(holds,['a']);assert.deepEqual(clicks,[]);
 event('pointerdown');event('pointermove',30);await tick();event('pointerup');button.click();assert.deepEqual(holds,['a']);assert.deepEqual(clicks,['click']);binding.cancel();d.window.close();
});
test('pinning a saved folder with no library group puts it visibly on Home',()=>{
 const favorites=Array.from({length:6},(_,i)=>({id:'f'+i,name:'Pasta '+i,tracks:[],item:{location:{kind:'media',path:'Music/'+i}}}));
 assert.equal(homeFolderCards({favorites,pinned:['saved:f5']}).cards[0].name,'Pasta 5');
});
