import test from 'node:test';
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
import {setupComposeHome} from '../app/src/main/assets/www/android-compose-home.js';

test('Home is automatically native and extends behind the mini, with a separate navigation cutout',async()=>{
 const dom=new JSDOM('<body data-section="home"><main id="navigation-swipe"><section id="home-screen"><b id="home-folder-total">8</b></section></main><div id="dock"><div id="player-bar"></div></div><nav id="onda-navigation"></nav><dialog id="modal"></dialog></body>',{pretendToBeVisual:true,url:'https://onda.local/'});
 const win=dom.window,doc=win.document,calls=[],frames=[];win.requestAnimationFrame=f=>{frames.push(f);return frames.length;};win.cancelAnimationFrame=()=>{};win.scrollTo=()=>{};win.matchMedia=()=>({matches:false});
 const oldObserver=globalThis.MutationObserver;globalThis.MutationObserver=win.MutationObserver;
 Object.defineProperty(win,'innerHeight',{value:844,configurable:true});Object.defineProperty(win,'innerWidth',{value:390,configurable:true});
 const stage=doc.getElementById('navigation-swipe'),home=doc.getElementById('home-screen'),bar=doc.getElementById('player-bar'),dock=doc.getElementById('dock'),nav=doc.getElementById('onda-navigation');
 stage.getBoundingClientRect=()=>({left:0,top:110});Object.defineProperties(home,{offsetParent:{get:()=>stage},offsetLeft:{get:()=>20},offsetTop:{get:()=>0},offsetWidth:{get:()=>350}});
 dock.getBoundingClientRect=()=>({left:12,top:650});Object.defineProperties(bar,{offsetParent:{get:()=>dock},offsetTop:{get:()=>0}});bar.getBoundingClientRect=()=>({left:-35,top:710,width:366,height:64});nav.getBoundingClientRect=()=>({left:12,top:730,width:366,height:68});
 doc.body.classList.add('native-player-chrome');win.localStorage.setItem('onda:compose-home','0');
 const bridge={composeHomeAvailable:()=>true,composeHomeUpdate:raw=>{const v=JSON.parse(raw);calls.push(v);win.__ondaComposeHomeAck?.(v.revision,v.active);}};
 let adapter;
 try{adapter=setupComposeHome({win,doc,bridge});const flush=async()=>{await new Promise(setImmediate);for(let i=0;i<4;i++)for(const f of frames.splice(0))f();};await flush();
  const value=calls.at(-1);assert.equal(value.active,true);assert.equal(doc.getElementById('settings-compose-home'),null);
  assert.equal(value.rect.y+value.rect.height,844);assert.ok(value.rect.y+value.rect.height>650+64);
  assert.equal(value.bottomInset,206);assert.equal(value.navigation.y,730);assert.equal(doc.body.classList.contains('native-home-owned'),true);
  home.style.transform='translateX(-45px)';await flush();assert.deepEqual(calls.at(-1).rect,value.rect);
  doc.body.dataset.section='files';await flush();assert.equal(calls.at(-1).active,false);
  doc.body.dataset.section='home';await flush();assert.equal(calls.at(-1).active,true);
  Object.defineProperty(win,'innerHeight',{value:390,configurable:true});Object.defineProperty(win,'innerWidth',{value:844,configurable:true});
  nav.getBoundingClientRect=()=>({left:12,top:20,width:70,height:340});dock.getBoundingClientRect=()=>({left:300,top:220});win.dispatchEvent(new win.Event('resize'));await flush();assert.equal(calls.at(-1).bottomInset,182,'side navigation must not create a tall empty footer');
  doc.getElementById('modal').setAttribute('open','');await flush();assert.equal(calls.at(-1).active,false);assert.ok(doc.body.classList.contains('native-home-modal'));
 }finally{adapter?.destroy();globalThis.MutationObserver=oldObserver;win.close();}
});

test('V2: native Home also draws the top bar where the WebView bar was, with the optional greeting',async()=>{
 const dom=new JSDOM('<body data-section="home"><div class="app-shell"><header class="topbar"><a class="mobile-brand">onda.</a><button id="home-search"></button></header><main id="navigation-swipe"><section id="home-screen"><b id="home-folder-total">8</b></section></main></div><nav id="onda-navigation"></nav></body>',{pretendToBeVisual:true,url:'https://onda.local/'});
 const win=dom.window,doc=win.document,calls=[],frames=[];win.requestAnimationFrame=f=>{frames.push(f);return frames.length;};win.cancelAnimationFrame=()=>{};win.scrollTo=()=>{};win.matchMedia=()=>({matches:false});
 const oldObserver=globalThis.MutationObserver;globalThis.MutationObserver=win.MutationObserver;
 Object.defineProperty(win,'innerHeight',{value:844,configurable:true});Object.defineProperty(win,'innerWidth',{value:390,configurable:true});
 const stage=doc.getElementById('navigation-swipe'),home=doc.getElementById('home-screen'),bar=doc.querySelector('.topbar'),brand=doc.querySelector('.mobile-brand'),nav=doc.getElementById('onda-navigation');
 stage.getBoundingClientRect=()=>({left:0,top:84});Object.defineProperties(home,{offsetParent:{get:()=>stage},offsetLeft:{get:()=>20},offsetTop:{get:()=>0},offsetWidth:{get:()=>350}});
 bar.getBoundingClientRect=()=>({left:0,top:0,width:390,height:84});brand.getBoundingClientRect=()=>({left:20,top:39,width:90,height:30});nav.getBoundingClientRect=()=>({left:12,top:760,width:366,height:68});
 let searched=0;doc.getElementById('home-search').addEventListener('click',()=>searched++);
 win.__ondaWelcomeState=()=>({enabled:true,name:'Jooj'});
 const bridge={composeHomeAvailable:()=>true,composeHomeUpdate:raw=>{const v=JSON.parse(raw);calls.push(v);win.__ondaComposeHomeAck?.(v.revision,v.active);}};
 let adapter;
 try{adapter=setupComposeHome({win,doc,bridge});const flush=async()=>{await new Promise(setImmediate);for(let i=0;i<4;i++)for(const f of frames.splice(0))f();};await flush();
  const value=calls.at(-1);assert.equal(value.active,true);
  assert.equal(value.rect.y,0,'the native viewport starts at the top bar');assert.equal(value.rect.height,844);
  assert.deepEqual(value.header,{top:32,content:84,brandSize:parseFloat(win.getComputedStyle(brand).fontSize)||26});
  assert.deepEqual(value.welcome,{enabled:true,name:'Jooj'});
  win.__ondaComposeHomeAction('search','');assert.equal(searched,1);
 }finally{adapter?.destroy();globalThis.MutationObserver=oldObserver;win.close();}
});
