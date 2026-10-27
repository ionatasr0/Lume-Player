import test from 'node:test';
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
import {trackFormatLabel,setupFolderSourceKeys} from '../app/src/main/assets/www/main-screens.js';

test('format badges show supplied file metadata and leave unknown formats unlabelled',()=>{
 for(const format of ['FLAC','MP3','AAC','OGG','OPUS','WAV','ALAC'])assert.equal(trackFormatLabel({format}),format);
 assert.equal(trackFormatLabel({format:' mp3 '}),'MP3');
 for(const format of [undefined,'','Áudio','Unknown','Local','Vídeo'])assert.equal(trackFormatLabel({format}),'');
 const track={format:'FLAC',sampleRate:96000};trackFormatLabel(track);assert.deepEqual(track,{format:'FLAC',sampleRate:96000});
});
test('folder source tabs support arrow, home and end keys through the existing click action',()=>{
 const dom=new JSDOM('<div id="source"><button data-source="library">Na biblioteca</button><button data-source="device">No aparelho</button></div>');
 const source=dom.window.document.getElementById('source'),tabs=[...source.children],selected=[];setupFolderSourceKeys(source);
 source.addEventListener('click',e=>selected.push(e.target.dataset.source));
 tabs[0].dispatchEvent(new dom.window.KeyboardEvent('keydown',{key:'ArrowRight',bubbles:true,cancelable:true}));assert.equal(dom.window.document.activeElement,tabs[1]);
 tabs[1].dispatchEvent(new dom.window.KeyboardEvent('keydown',{key:'Home',bubbles:true,cancelable:true}));assert.equal(dom.window.document.activeElement,tabs[0]);
 tabs[0].dispatchEvent(new dom.window.KeyboardEvent('keydown',{key:'End',bubbles:true,cancelable:true}));assert.deepEqual(selected,['device','library','device']);dom.window.close();
});

import {homeFolderCards,renderHomeFolderCards} from '../app/src/main/assets/www/android-shell.js';
test('V2 Home merges favorite paths, prioritizes explicit pins then favorites and caps real cards at four without changing input',()=>{
 const folders=Array.from({length:6},(_,i)=>({id:String(i),storage:'Armazenamento interno',path:'Music/'+i,label:'Pasta '+i,tracks:[{id:i}]}));
 const item={name:'Pasta 5',location:{kind:'media',volume:'external_primary',path:'Music/5/'}};
 const favorites=[{id:'favorite',name:'Pasta 5',tracks:[{id:5}],item}],before=JSON.stringify({folders,favorites});
 const view=homeFolderCards({folders,favorites,pinned:['2']});assert.equal(view.total,6);assert.equal(view.cards.length,4);
 assert.equal(view.cards[1].name,'Pasta 5');assert.equal(view.cards[1].favorite,true);assert.equal(view.cards[1].count,1);assert.equal(view.cards[1].item,item);
 assert.equal(view.cards[0].folderId,'2');assert.equal(JSON.stringify({folders,favorites}),before);
 assert.deepEqual(homeFolderCards(),{total:0,cards:[]});
});
test('V2 folder rendering escapes names, preserves focus on unchanged data and uses the existing open action',()=>{
 const dom=new JSDOM('<span id="count"></span><div id="grid"></div>'),doc=dom.window.document,grid=doc.getElementById('grid'),counter=doc.getElementById('count'),opened=[];
 const folders=[{id:'x',storage:'Armazenamento interno',path:'Music',label:'<img src=x onerror=alert(1)>',tracks:[{},{}]}];
 const options={grid,counter,folders,onOpen:card=>opened.push(card.folderId)};renderHomeFolderCards(options);
 const button=grid.firstChild;button.focus();renderHomeFolderCards(options);assert.equal(grid.firstChild,button);assert.equal(doc.activeElement,button);
 assert.equal(grid.querySelector('img'),null);assert.match(button.textContent,/<img/);assert.equal(counter.textContent,'1');button.click();assert.deepEqual(opened,['x']);
 renderHomeFolderCards({...options,folders:[]});assert.equal(grid.children.length,0);assert.equal(counter.textContent,'0');dom.window.close();
});
