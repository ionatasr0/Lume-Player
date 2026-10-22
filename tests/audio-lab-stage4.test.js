import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {execFileSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';
import {JSDOM} from 'jsdom';
import {spectrum} from '../app/src/main/assets/www/audio-lab-spectrum.js';
import {createAnalyzer} from '../app/src/main/assets/www/audio-lab-analyzer.js';
import {decodePreset,mountPresets} from '../app/src/main/assets/www/audio-lab-presets.js';
import {registerAudioLabPro} from '../app/src/main/assets/www/android-labs-audio-pro.js';
const root=fileURLToPath(new URL('../',import.meta.url));
test('real room/crossfeed audio, tail, dry/mono, reset and bounded PCM tap',async()=>{
  const target=await mkdtemp(path.join(tmpdir(),'onda-stage4-'));
  try{execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',target,...['DspConfig','RoomEffects','SpectrumTap'].map(n=>path.join(root,`app/src/main/java/com/interbus/ondaplayer/${n}.java`)),path.join(root,'tests/java/AudioLabStage4CoreTest.java')]);
    assert.match(execFileSync('java',['-cp',target,'com.interbus.ondaplayer.AudioLabStage4CoreTest'],{encoding:'utf8'}),/Stage4 passed/);
  }finally{await rm(target,{recursive:true,force:true});}
});
test('FFT measures coherent Hann amplitude, frequency, silence and anti-phase without cancellation',()=>{
  for(const rate of [8000,44100,48000,96000]){
    const n=1024,bin=32,pcm=Array.from({length:2*n},(_,i)=>Math.round(16384*Math.sin(2*Math.PI*bin*Math.floor(i/2)/n))*(i%2?-1:1));
    const result=spectrum(pcm,rate),peak=result.db.indexOf(Math.max(...result.db));assert.equal(peak,bin);assert.ok(Math.abs(result.db[bin]+6.0206)<.02);assert.equal(peak*rate/result.size,bin*rate/n);
    assert.ok(spectrum(Array(2*n).fill(0),rate).db.every(v=>v===-120));
    const mono=spectrum(pcm.map((v,i)=>i%2?0:v),rate);assert.ok(Math.abs(mono.db[bin]-result.db[bin]+3.0103)<.02);
  }
});
function domTest(fn){const dom=new JSDOM('<div id="stage"></div>',{pretendToBeVisual:true});const previous=globalThis.document;globalThis.document=dom.window.document;try{fn(dom);}finally{globalThis.document=previous;dom.window.close();}}
test('curve keyboard edits real filters; FX persist in outgoing native configuration',()=>domTest(dom=>{
  let experiment;const sent=[],state={pro:true,mode:'parametric',enabled:true,filters:[{type:'peak',frequency:1000,gain:-3,q:2,enabled:true}],status:'ACTIVE',bands:1,effects:{reverb:.2,crossfeed:.3}};
  const media={nativeBacked:true,audioLabState:()=>state,setAudioLab:x=>sent.push(structuredClone(x)),audioLabAB(){},addEventListener(){},removeEventListener(){}};
  registerAudioLabPro({labs:{register:x=>{experiment=x;},openExperiment(){}},media});experiment.open(document.getElementById('stage'));
  const dot=document.querySelector('[data-handle]');dot.dispatchEvent(new dom.window.KeyboardEvent('keydown',{key:'ArrowUp',bubbles:true}));assert.equal(sent.at(-1).filters[0].gain,-2.5);
  dot.dispatchEvent(new dom.window.KeyboardEvent('keydown',{key:'ArrowRight',bubbles:true}));assert.equal(sent.at(-1).filters[0].frequency,1030);
  const reverb=document.querySelector('[data-fx="reverb"]');reverb.value='.4';reverb.dispatchEvent(new dom.window.Event('change'));assert.equal(sent.at(-1).effects.reverb,.4);assert.equal(sent.at(-1).effects.crossfeed,.3);
  assert.equal(document.querySelector('[data-pro-status]').textContent,'Ativo · 1 bandas');experiment.close();
}));
test('preset UI saves validated drafts, preserves enable on apply, and renders hostile names as text',()=>domTest(dom=>{
  const host=document.getElementById('stage');let presets=[],config={pro:true,enabled:true,version:3,mode:'graphic',bandCount:16,gains:Array(16).fill(0),effects:{reverb:.2,crossfeed:.3}},applied;
  const media={audioLabPresets(op,payload){if(op==='save')presets.push({id:'1',name:payload.name,settings:payload.settings});if(op==='delete')presets=[];return {presets};}};
  mountPresets({host,media,getConfig:()=>config,apply:x=>applied=x,flush(){},notify(){}});
  host.querySelector('[data-preset-name]').value='<img src=x onerror=alert(1)>';host.querySelector('[data-preset-save]').click();assert.equal(host.querySelectorAll('img').length,0);
  host.querySelector('[data-preset-load]').click();assert.equal(applied.enabled,true);assert.equal(applied.effects.reverb,.2);
  host.querySelector('[data-preset-export]').click();const json=host.querySelector('[data-preset-json]').value;assert.equal(decodePreset(json).settings.enabled,false);assert.throws(()=>decodePreset('{"format":"other"}'));assert.throws(()=>decodePreset(JSON.stringify({format:'onda-audio-lab-preset',version:1,settings:{pro:true,version:99}})));
  host.querySelector('[data-preset-delete]').click();assert.equal(host.querySelector('[data-preset-load]').disabled,true);
}));
test('analyzer keeps one in-flight job, stops on hide/close, and terminates stale workers',()=>domTest(dom=>{
  const calls=[],workers=[];let frame=0,handler;class WorkerStub{constructor(){workers.push(this);}postMessage(data){this.data=data;}terminate(){this.stopped=true;}}
  const media={nativeBacked:true,audioLabSpectrum:enabled=>{calls.push(enabled);return enabled?{frame:++frame,rate:48000,samples:Array(2048).fill(0)}:null;},addEventListener:(name,cb)=>handler=cb,removeEventListener(){handler=null;}};
  const canvas=document.createElement('canvas');canvas.getContext=()=>null;const status=document.createElement('p');const analyzer=createAnalyzer({media,canvas,status,WorkerClass:WorkerStub});
  assert.equal(analyzer.setEnabled(true),true);assert.equal(workers.length,1);assert.equal(workers[0].data.frame,1);
  Object.defineProperty(document,'hidden',{configurable:true,value:true});document.dispatchEvent(new dom.window.Event('visibilitychange'));assert.equal(workers[0].stopped,true);assert.equal(calls.at(-1),false);
  Object.defineProperty(document,'hidden',{configurable:true,value:false});document.dispatchEvent(new dom.window.Event('visibilitychange'));assert.equal(workers.length,2);media.nativeBacked=false;handler();assert.equal(workers[1].stopped,true);
  analyzer.dispose();assert.equal(calls.at(-1),false);assert.equal(handler,null);
}));

test('worker failure unchecks analyzer instead of leaving a fictitious active control',()=>domTest(()=>{
  let worker;const states=[];class FailedWorker{constructor(){worker=this;}postMessage(){}terminate(){this.stopped=true;}}
  const canvas=document.createElement('canvas');canvas.getContext=()=>null;const status=document.createElement('p');
  const media={nativeBacked:true,audioLabSpectrum:()=>({frame:1,rate:48000,samples:Array(2048).fill(0)}),addEventListener(){},removeEventListener(){}};
  const analyzer=createAnalyzer({media,canvas,status,onEnabled:x=>states.push(x),WorkerClass:FailedWorker});
  analyzer.setEnabled(true);worker.onerror();assert.deepEqual(states,[true,false]);assert.equal(worker.stopped,true);assert.match(status.textContent,/indisponível/);analyzer.dispose();
}));
