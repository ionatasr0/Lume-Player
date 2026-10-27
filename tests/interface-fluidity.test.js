import test from 'node:test';
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
import {latestFrame} from '../app/src/main/assets/www/interface-motion.js';
import {setupQueueView} from '../app/src/main/assets/www/queue-ui.js';
import {groupAlbums,filterAlbums} from '../app/src/main/assets/www/track-metadata.js';

function frames(){let serial=0;const tasks=new Map();return {tasks,request:fn=>{tasks.set(++serial,fn);return serial;},cancel:id=>tasks.delete(id),tick(){const batch=[...tasks.values()];tasks.clear();batch.forEach(fn=>fn());}};}
test('gesture visual updates use the latest value once per frame and cancel stale work',()=>{
 const clock=frames(),seen=[],update=latestFrame(value=>seen.push(value),clock);
 for(let i=0;i<50;i++)update.schedule(i);assert.equal(clock.tasks.size,1);assert.deepEqual(seen,[]);
 clock.tick();assert.deepEqual(seen,[49]);update.schedule(50);update.cancel();clock.tick();assert.deepEqual(seen,[49]);
 update.schedule(51);update.flush();clock.tick();assert.deepEqual(seen,[49,51]);update.cancel();update.flush();
});
test('album snapshot filtering preserves order, track membership and accent-insensitive search',()=>{
 const tracks=[{id:'a',album:'Águas',artist:'João',title:'Coração'},{id:'b',album:'Águas',artist:'João',title:'Outra'},{id:'c',album:'Z',artist:'Ana',title:'Sol'}];
 const albums=groupAlbums(tracks);for(const query of ['', 'coracao','joao','sol','nada'])assert.deepEqual(filterAlbums(albums,query),groupAlbums(tracks,query));
 assert.equal(filterAlbums(albums),albums);assert.equal(albums[0].tracks.length,2);
});
test('visible queue playback patches preserve nodes, focus and scroll without layout reads',()=>{
 const dom=new JSDOM('<div id="queue"></div>'),previous=globalThis.document;globalThis.document=dom.window.document;
 try{
  const surface=document.getElementById('queue'),tracks=Array.from({length:200},(_,i)=>({id:'t'+i,title:'Música '+i,artist:'Artista '+i,artwork:'cover.svg',duration:180}));
  let ids=tracks.map(t=>t.id),current='t0',playing=false,visible=true,reads=0;
  const escape=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  dom.window.HTMLElement.prototype.getBoundingClientRect=function(){reads++;return {top:0,height:60};};
  const view=setupQueueView(surface,{getIds:()=>ids,getTracks:()=>tracks,getCurrentId:()=>current,isPlaying:()=>playing,onPlay(){},onRemove(){},onMove(){},escape,icon:()=>'',motion:()=>true,visible:()=>visible});
  view.render();const rows=[...surface.children],focus=rows[10].querySelector('[data-queue-action="remove"]');focus.focus();surface.scrollTop=123;reads=0;
  playing=true;view.render();assert.equal(rows[0].querySelector('small').textContent,'Tocando agora · Artista 0');
  current='t80';view.render();assert.equal(surface.querySelectorAll('.is-played').length,80);assert.equal(surface.querySelector('[aria-current]').dataset.queueItem,current);
  current='t3';playing=false;view.render();assert.equal(surface.querySelectorAll('.is-played').length,3);assert.equal(rows[3].querySelector('small').textContent,'Selecionada · Artista 3');
  assert.ok(rows.every((row,i)=>row===surface.children[i]));assert.equal(document.activeElement,focus);assert.equal(surface.scrollTop,123);assert.equal(reads,0);
  visible=false;current='t5';view.render();assert.equal(surface.querySelector('[aria-current]').dataset.queueItem,'t3');visible=true;view.flush();assert.equal(surface.querySelector('[aria-current]').dataset.queueItem,'t5');
  tracks[5].title='Nome novo';tracks[5].artist='<Artista novo>';view.render();assert.equal(surface.children[5].querySelector('strong').textContent,'Nome novo');assert.equal(surface.children[5].querySelector('small').textContent,'Selecionada · <Artista novo>');
  ids=ids.filter(id=>id!=='t0');view.render();assert.equal(surface.children.length,199);assert.equal(surface.firstElementChild.dataset.queueItem,'t1');assert.equal(surface.firstElementChild.querySelector('[data-queue-action="up"]').disabled,true);
  current=null;view.render();assert.equal(surface.querySelector('[aria-current]'),null);assert.equal(surface.querySelectorAll('.is-played').length,0);
 }finally{globalThis.document=previous;dom.window.close();}
});


test('V2 manual section headings follow real queue order and preserve rows when markers change',()=>{
 const dom=new JSDOM('<section class="expanded-queue-section"><section data-queue-now><img><span data-queue-now-status></span><strong data-queue-now-title></strong><small data-queue-now-artist></small></section><h3 data-queue-upcoming-title></h3><p data-queue-context></p><p data-queue-no-next></p><div id="queue" data-queue-view="v2"></div></section>'),previous=globalThis.document;globalThis.document=dom.window.document;
 try{
  const surface=document.getElementById('queue'),tracks=['a','b','c','d'].map(id=>({id,title:id,artist:'Artist',artwork:'cover.svg',duration:100}));let ids=['a','b','c','d'],manual=['c'];
  const view=setupQueueView(surface,{getIds:()=>ids,getManualIds:()=>manual,getTracks:()=>tracks,getCurrentId:()=> 'a',isPlaying:()=>true,onPlay(){},onRemove(){},onMove(){},escape:String,icon:()=>'',motion:()=>false});view.render();
  const rows=[...surface.children],images=rows.map(row=>row.querySelector('img'));
  assert.deepEqual(rows.map(row=>row.dataset.queueItem),['b','c','d']);assert.equal(rows[1].querySelector('h3').firstChild.textContent,'Adicionadas por você');assert.equal(rows[2].querySelector('h3').textContent,'A seguir');
  manual=['b','c'];view.render();assert.equal(document.querySelector('[data-queue-upcoming-title]').textContent,'Adicionadas por você');assert.equal(rows[1].querySelector('h3'),null);assert.ok(rows.every((row,i)=>surface.children[i]===row&&row.querySelector('img')===images[i]));
  ids=['a','d','b','c'];view.render();assert.deepEqual([...surface.children].map(row=>row.dataset.queueItem),['d','b','c']);assert.equal(surface.children[1].querySelector('h3').firstChild.textContent,'Adicionadas por você');assert.equal(surface.children[0],rows[2]);
 }finally{globalThis.document=previous;dom.window.close();}
});

test('queue Clear targets only upcoming manual additions, preserving the current song and history',()=>{
 const dom=new JSDOM('<section class="expanded-queue-section"><section data-queue-now><img><span data-queue-now-status></span><strong data-queue-now-title></strong><small data-queue-now-artist></small></section><h3 data-queue-upcoming-title></h3><p data-queue-context></p><p data-queue-overview></p><p data-queue-no-next></p><button data-queue-clear>Limpar</button><div id="queue" data-queue-view="v2"></div></section>'),previous=globalThis.document;globalThis.document=dom.window.document;
 try{
  let ids=['old','a','b','c'];const tracks=ids.map(id=>({id,title:id,artist:'Artist',artwork:'cover.svg',duration:60})),cleared=[],played=[];
  const view=setupQueueView(document.getElementById('queue'),{getIds:()=>ids,getManualIds:()=>['old','a','b'],getTracks:()=>tracks,getCurrentId:()=> 'a',isPlaying:()=>true,onPlay:id=>played.push(id),onRemove:id=>{ids=ids.filter(item=>item!==id);view.render();},onMove(){},onClear:items=>cleared.push(items),escape:String,icon:()=>'',motion:()=>false});view.render();
  document.querySelector('[data-queue-clear]').click();assert.deepEqual(cleared,[['b']]);assert.deepEqual(ids,['old','a','b','c']);
  assert.equal(document.querySelector('[data-queue-upcoming-title]').dataset.count,'1');assert.match(document.querySelector('[data-queue-overview]').textContent,/2 restantes · 2 min/);
  const remove=document.querySelector('[data-queue-action=remove][data-id=b]');remove.focus();remove.click();document.querySelector('[data-queue-action=play][data-id=c]').click();assert.deepEqual(played,['c'],'removing a revealed row must not swallow the next song tap');
 }finally{globalThis.document=previous;dom.window.close();}
});
