import test from 'node:test';
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
import {bindCardLiquidMotion} from '../app/src/main/assets/www/card-liquid-motion.js';
function setup(){
 const dom=new JSDOM('<div id="cards"><button>Labs</button></div>'),win=dom.window,doc=win.document,root=doc.getElementById('cards');
 let time=0,id=0,hidden=false,reduced=false;const frames=new Map();
 Object.defineProperty(doc,'hidden',{get:()=>hidden});Object.defineProperty(win.performance,'now',{value:()=>time});
 win.matchMedia=()=>({get matches(){return reduced;},addEventListener(){},removeEventListener(){}});
 win.requestAnimationFrame=callback=>{frames.set(++id,callback);return id;};win.cancelAnimationFrame=id=>frames.delete(id);
 const api=bindCardLiquidMotion(root,{doc,win});
 const tick=(n=1)=>{for(let i=0;i<n;i++){time+=16;const callbacks=[...frames.values()];frames.clear();callbacks.forEach(f=>f(time));}};
 const pointer=(type,x,y=0)=>{const e=new win.Event(type,{bubbles:true,cancelable:true});Object.assign(e,{pointerId:1,clientX:x,clientY:y,button:0,isPrimary:true});root.dispatchEvent(e);return e;};
 return {root,doc,win,frames,api,tick,pointer,drift:()=>parseFloat(root.style.getPropertyValue('--liquid-drift'))||0,
  hidden(value){hidden=value;doc.dispatchEvent(new win.Event('visibilitychange'));},reduced(value){reduced=value;},close(){api.destroy();win.close();}};
}
test('liquid follows both horizontal drag directions and returns to rest without blocking clicks or scrolling',()=>{
 const x=setup();let clicks=0;x.root.addEventListener('click',()=>clicks++);
 x.pointer('pointerdown',100);assert.equal(x.pointer('pointermove',140).defaultPrevented,false);x.tick(4);assert.ok(x.drift()>0);
 x.pointer('pointerup',140);x.tick(180);assert.equal(x.drift(),0);assert.equal(x.frames.size,0);
 x.pointer('pointerdown',100);x.pointer('pointermove',60);x.tick(4);assert.ok(x.drift()<0);
 x.pointer('pointerup',60);x.tick(180);x.root.querySelector('button').click();assert.equal(clicks,1);assert.equal(x.frames.size,0);x.close();
});
test('native carousel scroll and momentum continue after pointer cancellation and then settle',()=>{
 const x=setup();x.pointer('pointerdown',100);x.pointer('pointercancel',100);
 x.root.scrollLeft=40;x.root.dispatchEvent(new x.win.Event('scroll'));x.tick(4);assert.ok(x.drift()<0);
 x.tick(180);assert.equal(x.frames.size,0);x.root.scrollLeft=0;x.root.dispatchEvent(new x.win.Event('scroll'));x.tick(4);assert.ok(x.drift()>0);x.close();
});
test('vertical gestures, reduced motion and hidden documents do not leave an animation loop',()=>{
 const x=setup();x.pointer('pointerdown',100);x.pointer('pointermove',102,50);assert.equal(x.frames.size,0);
 x.reduced(true);x.pointer('pointermove',150);assert.equal(x.frames.size,0);
 x.reduced(false);x.pointer('pointermove',190);x.tick(3);assert.ok(x.drift()>0);x.hidden(true);assert.equal(x.frames.size,0);assert.equal(x.drift(),0);x.close();
});
test('binding is idempotent and disposal releases pending frames and listeners',()=>{
 const x=setup();assert.equal(bindCardLiquidMotion(x.root,{doc:x.doc,win:x.win}),x.api);
 x.pointer('pointerdown',10);x.pointer('pointermove',60);assert.equal(x.frames.size,1);x.api.destroy();assert.equal(x.frames.size,0);
 x.pointer('pointerdown',10);x.pointer('pointermove',60);assert.equal(x.frames.size,0);x.win.close();
});
