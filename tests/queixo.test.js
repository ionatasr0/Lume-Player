import test from 'node:test';
import assert from 'node:assert/strict';
import {nextQueueTrack,renderQueixo,setupQueuePages} from '../app/src/main/assets/www/android-queue-pages.js';
const tracks=[{id:'a',title:'Primeira',artist:'Um',artwork:'a.jpg'},{id:'b',title:'Segunda',artist:'Dois',artwork:'b.jpg'},{id:'c',title:'Terceira',artist:'Três',artwork:'c.jpg'}];
test('queixo follows the existing queue including manual reorders and repeat modes',()=>{
 assert.equal(nextQueueTrack(['a','b','c'],'a','off',tracks).id,'b');assert.equal(nextQueueTrack(['a','c','b'],'a','off',tracks).id,'c');
 assert.equal(nextQueueTrack(['a','b','c'],'c','off',tracks),null);assert.equal(nextQueueTrack(['a','b','c'],'c','all',tracks).id,'a');
 assert.equal(nextQueueTrack(['a','b'],'a','one',tracks).id,'a');assert.equal(nextQueueTrack([],'a','all',tracks),null);
});
class Element{
 constructor(){this.attributes={};this.handlers={};this.inert=false;}
 setAttribute(k,v){this.attributes[k]=v;}removeAttribute(k){delete this.attributes[k];}
 addEventListener(k,v){this.handlers[k]=v;}contains(){return false;}focus(){this.focused=true;}
}
test('FIM DA FILA keeps a single clickable button with no fabricated track metadata',()=>{
 const root=new Element(),children=Object.fromEntries(['[data-queixo-label]','[data-queixo-title]','[data-queixo-artist]','img'].map(k=>[k,new Element()]));root.dataset={};root.querySelector=k=>children[k];
 renderQueixo(root,tracks[1]);assert.equal(children['[data-queixo-label]'].textContent,'PRÓXIMA FAIXA');assert.equal(children.img.src,'b.jpg');
 renderQueixo(root,null);assert.equal(children['[data-queixo-label]'].textContent,'FIM DA FILA');assert.equal(children.img.hidden,true);assert.equal(children['[data-queixo-title]'].textContent,'');assert.match(root.attributes['aria-label'],/Abrir Próximas músicas/);
});
test('one queue navigation preserves scroll, focus and reduced motion without media objects',()=>{
 const pages={player:new Element(),queue:new Element()},queixo=new Element(),back=new Element(),events=[];
 pages.queue.scrollTop=983;queixo.id='player-queixo';queixo.dataset={playerPage:'queue'};back.dataset={playerPage:'player'};
 const nav=setupQueuePages({viewport:new Element(),pages,buttons:[queixo,back],motionEnabled:()=>false,onChange:page=>events.push(page)});
 queixo.handlers.click();assert.equal(nav.active,'queue');assert.equal(pages.player.inert,true);assert.equal(back.focused,true);
 back.handlers.click();assert.equal(nav.active,'player');assert.equal(queixo.focused,true);assert.equal(pages.queue.scrollTop,983);assert.deepEqual(events,['player','queue','player']);assert.equal(nav.show('other'),false);
});
