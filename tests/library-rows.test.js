import test from 'node:test';
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
import {reconcileLibraryRows} from '../app/src/main/assets/www/library-rows.js';
const render=(t,i)=>`<div data-track="${t.id}" data-index="${i}"><button>${t.title}</button></div>`;
test('library rows retain unaffected images/focus and reflect edits, insertion, reorder and removal',()=>{
 const dom=new JSDOM('<div id="list"></div>'),list=dom.window.document.getElementById('list');
 const a={id:'a',title:'A'},b={id:'b',title:'B'};
 reconcileLibraryRows(list,[a,b],render);const first=list.children[0],second=list.children[1];second.querySelector('button').focus();
 reconcileLibraryRows(list,[{...a,title:'Edited'},b],render);
 assert.notEqual(list.children[0],first);assert.equal(list.children[1],second);assert.equal(dom.window.document.activeElement,second.querySelector('button'));
 assert.equal(list.children[0].textContent,'Edited');
 reconcileLibraryRows(list,[b,a],render);assert.deepEqual([...list.children].map(n=>n.dataset.track),['b','a']);assert.equal(list.children[0].dataset.index,'0');
 reconcileLibraryRows(list,[b],render);assert.equal(list.children.length,1);assert.equal(list.firstChild.dataset.track,'b');
 reconcileLibraryRows(list,[],render);assert.equal(list.children.length,0);dom.window.close();
});
