import test from 'node:test';
import assert from 'node:assert/strict';
import {setupPlayerPages} from '../app/src/main/assets/www/player-pages.js';
class Element{
  constructor(id){this.id=id;this.dataset={};this.attributes=new Map();this.events=new Map();this.inert=false;this.clientWidth=390;this.scrollLeft=0;this.calls=[];this.classList={toggle:()=>{}};}
  addEventListener(name,callback){this.events.set(name,callback);}
  setAttribute(name,value){this.attributes.set(name,value);}
  getAttribute(name){return this.attributes.get(name);}
  contains(){return false;}
  focus(){this.focused=true;}
  scrollTo(value){this.calls.push(value);this.scrollLeft=value.left;}
  emit(name,event={}){this.events.get(name)?.(event);}
}
function setup(motion=true){
  const viewport=new Element('viewport'),pages={player:new Element('player'),queue:new Element('queue')},buttons=['player','queue'].map(id=>{const button=new Element(id);button.dataset.playerPage=id;button.setAttribute('role','tab');return button;});
  const controller=setupPlayerPages({viewport,pages,buttons,motionEnabled:()=>motion});
  return {controller,viewport,pages,buttons};
}
test('native horizontal scrolling reveals the queue and updates the accessible tab state',()=>{
  const {controller,viewport,pages,buttons}=setup();
  assert.equal(controller.active,'player');assert.equal(pages.queue.inert,true);
  viewport.scrollLeft=390;viewport.emit('scroll');
  assert.equal(controller.active,'queue');assert.equal(pages.player.inert,true);assert.equal(pages.queue.inert,false);assert.equal(buttons[1].getAttribute('aria-selected'),'true');
  viewport.scrollLeft=0;viewport.emit('scroll');assert.equal(controller.active,'player');
});
test('PC buttons and keyboard access the same pages, while reduced motion is immediate',()=>{
  const {controller,viewport,buttons}=setup(false);buttons[1].emit('click');
  assert.equal(controller.active,'queue');assert.deepEqual(viewport.calls.at(-1),{left:390,top:0,behavior:'instant'});
  let prevented=false;buttons[1].emit('keydown',{key:'ArrowLeft',preventDefault(){prevented=true;},stopPropagation(){}});
  assert.equal(prevented,true);assert.equal(controller.active,'player');assert.equal(buttons[0].focused,true);
});
test('intermediate smooth scroll frames cannot select the wrong page, and resize keeps the selection',()=>{
  const {controller,viewport}=setup();controller.show('queue');assert.equal(viewport.calls.at(-1).behavior,'smooth');
  viewport.scrollLeft=1;viewport.emit('scroll');assert.equal(controller.active,'queue');
  viewport.scrollLeft=200;viewport.emit('scroll');assert.equal(controller.active,'queue');
  viewport.scrollLeft=390;viewport.emit('scroll');viewport.clientWidth=740;controller.refresh();
  assert.equal(controller.active,'queue');assert.equal(viewport.calls.at(-1).left,740);assert.equal(viewport.calls.at(-1).behavior,'instant');
});
test('the user can interrupt a programmatic scroll and return by gesture without changing playback',()=>{
  const {controller,viewport}=setup();controller.show('queue');viewport.emit('touchstart');viewport.scrollLeft=0;viewport.emit('scroll');assert.equal(controller.active,'player');
  assert.equal(controller.show('unknown'),false);
});
