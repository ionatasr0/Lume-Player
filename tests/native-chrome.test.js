import test from 'node:test';
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
import {setupNativePlayerChrome} from '../app/src/main/assets/www/android-native-chrome.js';
import {readFileSync} from 'node:fs';
import {parseLrc,displayLines} from '../app/src/main/assets/www/android-lyrics.js';
test('native shell anchor survives animated child transforms, dialogs and viewport changes without music rendering',async()=>{
 const dom=new JSDOM('<body><div id="dock"><div id="player-bar"></div></div><div id="onda-navigation"></div><dialog id="modal"></dialog></body>',{pretendToBeVisual:true});const win=dom.window,doc=win.document,calls=[],frames=[];
 win.requestAnimationFrame=f=>{frames.push(f);return frames.length;};win.cancelAnimationFrame=()=>{};
 win.OndaAndroid={nativePlayerChromeAvailable:()=>true,nativePlayerChrome:value=>calls.push(JSON.parse(value))};
 const dock=doc.getElementById('dock'),bar=doc.getElementById('player-bar');let y=640,width=350;
 dock.getBoundingClientRect=()=>({left:20,top:y});Object.defineProperties(bar,{offsetParent:{get:()=>dock},offsetLeft:{get:()=>0},offsetTop:{get:()=>0},offsetWidth:{get:()=>width},offsetHeight:{get:()=>64}});bar.getBoundingClientRect=()=>({left:-20,top:700,width:320,height:64});
 const adapter=setupNativePlayerChrome({win,doc,getConfig:()=>({hasTrack:true,theme:'dark',origin:'Pasta'})});
 const flush=async()=>{await new Promise(setImmediate);for(let i=0;i<3;i++)for(const f of frames.splice(0))f();};
 try{await flush();assert.equal(calls.at(-1).active,true);assert.deepEqual(calls.at(-1).rect,{x:20,y:640,width:350,height:64});assert.equal(bar.inert,true);assert.equal('position' in calls.at(-1),false);
  doc.getElementById('modal').setAttribute('open','');await flush();assert.equal(calls.at(-1).active,false);
  doc.getElementById('modal').removeAttribute('open');y=220;width=430;win.dispatchEvent(new win.Event('resize'));await flush();assert.equal(calls.at(-1).active,true);assert.equal(calls.at(-1).rect.y,220);assert.equal(calls.at(-1).rect.width,430);
 }finally{adapter.destroy();win.close();}
});
test('lyrics parity fixture continues to describe the approved web rules',()=>{const cases=JSON.parse(readFileSync(new URL('./fixtures/player-lyrics-parity.json',import.meta.url)));for(const c of cases)assert.deepEqual(displayLines(parseLrc(c.input)),c.lines);});
