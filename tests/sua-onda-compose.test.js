import test from 'node:test';
import assert from 'node:assert/strict';
import {setupSuaOnda,formatListening,formatShort,playsLabel,chartBars,cleanReport} from '../app/src/main/assets/www/android-sua-onda.js';

class Element extends EventTarget {
  constructor(tag='dialog'){super();this.tagName=tag.toUpperCase();this.open=false;this.hidden=false;this.innerHTML='';this.attributes={};}
  setAttribute(name,value){this.attributes[name]=value;}
  showModal(){this.open=true;}
  close(){this.open=false;queueMicrotask(()=>this.dispatchEvent(new Event('close')));}
}
test('native Sua Onda owns the full page, honors motion, and never starts the legacy timer or reads stats synchronously',async()=>{
  const doc=new EventTarget(),nodes=new Map(),opened=[];let reads=0,closed=0;
  doc.body={append:page=>nodes.set(page.id,page)};
  doc.documentElement={getAttribute:()=> 'classic'};
  doc.getElementById=id=>id==='settings-animations'?{checked:false}:nodes.get(id)||null;
  doc.createElement=tag=>new Element(tag);
  const bridge={nativeSuaOndaAvailable:()=>true,nativeSuaOndaOpen:raw=>opened.push(JSON.parse(raw)),nativeSuaOndaClose:()=>closed++,listeningStats:()=>{reads++;return '{}';}};
  const oldInterval=globalThis.setInterval;globalThis.setInterval=()=>assert.fail('Native page cannot keep the legacy timer running');
  try{
    const sua=setupSuaOnda({getTracks:()=>[],doc,bridge});
    sua.open();assert.deepEqual(opened,[{theme:'classic',motion:false}]);
    assert.equal(sua.page.innerHTML,'');assert.equal(sua.page.hidden,true);assert.equal(reads,0);
    globalThis.__ondaSuaOndaVisibility(true);assert.equal(sua.page.open,true);
    globalThis.__ondaSuaOndaVisibility(false);await new Promise(resolve=>setImmediate(resolve));
    assert.equal(sua.page.open,false);assert.equal(closed,0);
    globalThis.__ondaSuaOndaVisibility(true);sua.page.close();await new Promise(resolve=>setImmediate(resolve));assert.equal(closed,1);
    const cancel=new Event('cancel',{cancelable:true});sua.page.dispatchEvent(cancel);assert.equal(cancel.defaultPrevented,true);assert.equal(closed,2);
  }finally{globalThis.setInterval=oldInterval;delete globalThis.__ondaSuaOndaVisibility;delete globalThis.__ondaSuaOndaSummary;}
});
test('the retained web reference keeps the same Portuguese labels and calendar chart',()=>{
  assert.equal(formatListening((42*60+18)*60000),'42 horas e 18 minutos');
  assert.equal(formatShort(185*60000),'3 h 05 min');assert.equal(playsLabel(1),'1 reprodução');
  const report=cleanReport({period:'week',from:20261026,series:[{key:20261026,ms:2000},{key:20261031,ms:1000}]});
  const bars=chartBars(report,new Date(2026,9,31));assert.equal(bars.length,7);assert.equal(bars[0].label,'S');assert.equal(bars[5].height,50);
});
