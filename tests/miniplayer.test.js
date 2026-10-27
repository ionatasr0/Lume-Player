import test from 'node:test';
import assert from 'node:assert/strict';
import {shouldStore} from '../app/src/main/assets/www/miniplayer.js';
test('miniplayer: deliberate right fling or more than 40 percent stores',()=>{
 assert.equal(shouldStore({distance:181,width:450}),true);
 assert.equal(shouldStore({distance:180,width:450}),false);
 assert.equal(shouldStore({distance:40,width:450,velocity:.8}),true);
 assert.equal(shouldStore({distance:20,width:450,velocity:2}),false);
 assert.equal(shouldStore({distance:40,width:450,velocity:-2}),false);
 assert.equal(shouldStore({distance:-200,width:450,velocity:2}),false);
});

import {JSDOM} from 'jsdom';
import {bindMiniplayerDrag} from '../app/src/main/assets/www/miniplayer.js';
test('miniplayer: cancellation, controls, ghost clicks and direction lock',()=>{
 const dom=new JSDOM('<footer><button id="title" data-toggle-view>Title</button><button id="play">Play</button><button id="toggle-queue">Fila</button></footer>');
 globalThis.window=dom.window;globalThis.document=dom.window.document;
 const surface=document.querySelector('footer');surface.getBoundingClientRect=()=>({width:350});let commits=0,clicks=0;
 bindMiniplayerDrag(surface,{onCommit:()=>commits++});surface.addEventListener('click',()=>clicks++);
 const send=(target,type,x,y=0)=>{const e=new dom.window.Event(type,{bubbles:true,cancelable:true});Object.assign(e,{pointerId:1,clientX:x,clientY:y,button:0,isPrimary:true});target.dispatchEvent(e);};
 const title=document.getElementById('title'),play=document.getElementById('play');
 send(play,'pointerdown',0);send(surface,'pointermove',200);send(surface,'pointerup',200);assert.equal(commits,0,'transport excluded');
 send(document.getElementById('toggle-queue'),'pointerdown',0);send(surface,'pointermove',200);send(surface,'pointerup',200);assert.equal(commits,0,'queue button cannot store the player');
 send(title,'pointerdown',0);send(surface,'pointermove',180);send(surface,'pointercancel',180);assert.equal(commits,0);assert.equal(surface.style.getPropertyValue('--mini-drag-x'),'');
 send(title,'pointerdown',0);send(surface,'pointermove',-100);assert.equal(surface.style.getPropertyValue('--mini-drag-x'),'');send(surface,'pointerup',-100);assert.equal(commits,0);
 send(title,'pointerdown',0);send(surface,'pointermove',180);send(surface,'pointerup',180);assert.equal(commits,1);title.click();assert.equal(clicks,0,'release click cannot open expanded player');
 dom.window.close();delete globalThis.window;delete globalThis.document;
});
