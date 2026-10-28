import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {JSDOM} from 'jsdom';
import {setupComposePastas} from '../app/src/main/assets/www/android-compose-pastas.js';

test('Pastas projects only shell geometry, guards stale acknowledgements and keeps legacy content hidden behind management dialogs',async()=>{
 const html=readFileSync(new URL('../app/src/main/assets/www/index.html',import.meta.url),'utf8');
 const dom=new JSDOM(html,{pretendToBeVisual:true,url:'https://onda.local/'}),win=dom.window,doc=win.document;
 let frames=[];win.requestAnimationFrame=fn=>{frames.push(fn);return frames.length;};win.cancelAnimationFrame=()=>{};
 const screen=doc.getElementById('files-screen'),stage=doc.getElementById('navigation-swipe');doc.body.dataset.section='folders';screen.hidden=false;
 Object.defineProperties(screen,{offsetLeft:{get:()=>20},offsetTop:{get:()=>0},offsetWidth:{get:()=>350}});stage.getBoundingClientRect=()=>({left:0,top:0});win.innerWidth=390;win.innerHeight=844;
 const values=[];const adapter=setupComposePastas({doc,win,bridge:{composePastasAvailable:()=>true,composePastasUpdate:raw=>values.push(JSON.parse(raw))}});
 const flush=async()=>{await new Promise(setImmediate);for(let i=0;i<4;i++){for(const f of frames.splice(0))f();await Promise.resolve();}};
 try{
  await flush();let value=values.at(-1);assert.equal(value.active,true);assert.deepEqual(value.rect,{x:0,y:0,width:390,height:844});assert.ok(!('items'in value));assert.ok(!('folders'in value));
  win.__ondaPastasAck(value.revision-1,true);assert.equal(doc.getElementById('library').inert,undefined);
  win.__ondaPastasAck(value.revision,true);await flush();assert.equal(doc.getElementById('library').style.visibility,'hidden');assert.equal(doc.getElementById('library').inert,true);
  const dialog=doc.createElement('dialog');dialog.setAttribute('open','');doc.body.append(dialog);await flush();value=values.at(-1);assert.equal(value.active,false);assert.equal(value.visible,true);win.__ondaPastasAck(value.revision,false);assert.equal(doc.getElementById('library').style.visibility,'hidden');
  doc.body.dataset.section='home';await flush();value=values.at(-1);win.__ondaPastasAck(value.revision,false);assert.equal(doc.getElementById('library').inert,false);assert.equal(doc.getElementById('library').style.visibility,'');
 }finally{adapter.destroy();dom.window.close();}
});
test('the web-only runtime does not claim a native Pastas surface',()=>assert.equal(setupComposePastas({bridge:{},doc:{},win:{}}),null));
