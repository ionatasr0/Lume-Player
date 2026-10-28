import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {JSDOM} from 'jsdom';
import {libraryPage,setupComposeLibrary} from '../app/src/main/assets/www/android-compose-library.js';

test('library pages expose the complete tail without accepting unaligned or negative offsets',()=>{
 const rows=Array.from({length:10003},(_,i)=>({key:'track:'+i}));
 assert.equal(libraryPage(rows,0).items.length,80);
 assert.deepEqual(libraryPage(rows,10000).items.map(r=>r.key),['track:10000','track:10001','track:10002']);
 assert.equal(libraryPage(rows,-80),null);assert.equal(libraryPage(rows,1),null);assert.equal(libraryPage(rows,NaN),null);
});

test('Library handoff waits for current acknowledgement, protects source generations and restores HTML on failure',async()=>{
 const html=readFileSync(new URL('../app/src/main/assets/www/index.html',import.meta.url),'utf8');
 const dom=new JSDOM(html,{pretendToBeVisual:true,url:'https://onda.local/'}),win=dom.window,doc=win.document;
 win.localStorage.setItem('onda:library-compose','off');win.scrollTo=()=>{};let frames=[];win.requestAnimationFrame=f=>{frames.push(f);return frames.length;};win.cancelAnimationFrame=()=>{};
 doc.body.dataset.section='files';const library=doc.getElementById('library'),screen=doc.getElementById('files-screen'),stage=doc.getElementById('navigation-swipe');screen.hidden=false;library.classList.add('is-collection');doc.getElementById('library-collection').hidden=false;
 Object.defineProperties(screen,{offsetParent:{get:()=>stage},offsetLeft:{get:()=>20},offsetTop:{get:()=>0},offsetWidth:{get:()=>350}});
 stage.getBoundingClientRect=()=>({left:0,top:0});win.innerWidth=390;win.innerHeight=844;
 doc.getElementById('onda-navigation').getBoundingClientRect=()=>({x:12,y:730,left:12,top:730,width:366,height:68});
 doc.getElementById('library-v2-playlists').innerHTML='<article class="v2-library-playlist" data-source-kind="favorites" data-source-id="@favorites"><button class="v2-playlist-open"><span><img src="native-art/one.jpg"></span><span><strong>Favoritas</strong><small>1 faixa · 3 min</small></span></button><button data-v2-play="@favorites">Play</button></article>';
 let plays=0;doc.querySelector('[data-v2-play]').addEventListener('click',()=>plays++);
 const snapshots=[],pages=[];const bridge={composeLibraryAvailable:()=>true,composeLibraryUpdate:raw=>snapshots.push(JSON.parse(raw)),composeLibraryPage:raw=>pages.push(JSON.parse(raw))};
 const adapter=setupComposeLibrary({doc,win,bridge,getTracks:()=>[],getVideos:()=>[],openVideo(){},trackAction(){}});
 const flush=async()=>{await new Promise(setImmediate);for(let i=0;i<4;i++){for(const f of frames.splice(0))f();await Promise.resolve();}};
 try{
  await flush();let value=snapshots.at(-1);assert.equal(value.active,true);assert.equal(doc.getElementById('settings-compose-library'),null);assert.equal(library.style.visibility,'');
  win.__ondaComposeLibraryAck(value.revision-1,true);assert.equal(library.style.visibility,'');
  win.__ondaComposeLibraryAck(value.revision,true);await flush();assert.equal(library.style.visibility,'hidden');
  assert.equal(snapshots.length,1,'acknowledgement must not republish itself');
  const row=value.items[0];await win.__ondaComposeLibraryAction(JSON.stringify({generation:value.generation-1,type:'click',key:row.play}));assert.equal(plays,0);
  await win.__ondaComposeLibraryAction(JSON.stringify({generation:value.generation,type:'click',key:row.play}));assert.equal(plays,1);await flush();
  screen.style.transform='translateX(-34px)';win.dispatchEvent(new win.Event('resize'));await flush();assert.deepEqual(snapshots.at(-1).rect,value.rect);
  const current=snapshots.at(-1);win.__ondaComposeLibraryAck(current.revision,true);win.__ondaComposeLibraryFailed();assert.equal(library.style.visibility,'');assert.equal(snapshots.at(-1).active,false);assert.equal(library.inert,false);
 }finally{adapter.destroy();dom.window.close();}
});
