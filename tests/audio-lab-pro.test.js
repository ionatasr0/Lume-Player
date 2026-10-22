import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {execFileSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';
import {JSDOM} from 'jsdom';
import {proConfig,asParametric,graphicFrequency,graphicQ} from '../app/src/main/assets/www/audio-lab-pro-config.js';
import {registerAudioLabPro} from '../app/src/main/assets/www/android-labs-audio-pro.js';
const root=fileURLToPath(new URL('../',import.meta.url));
test('16/31/64 graphic sections, PEQ, Q, preamp and limiter change real signals',async()=>{
  const target=await mkdtemp(path.join(tmpdir(),'onda-pro-'));
  try{
    execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',target,...['DspConfig','BiquadDesigner','BiquadCascade','SamplePeakLimiter'].map(n=>path.join(root,`app/src/main/java/com/interbus/ondaplayer/${n}.java`)),path.join(root,'tests/java/AudioLabProCoreTest.java')]);
    assert.match(execFileSync('java',['-cp',target,'com.interbus.ondaplayer.AudioLabProCoreTest'],{encoding:'utf8'}),/Pro passed/);
  }finally{await rm(target,{recursive:true,force:true});}
});
test('graphic-to-parametric conversion preserves real frequencies, gains and widths',()=>{
  for(const count of [10,16,31,64]){
    const config=proConfig({pro:true,mode:'graphic',bandCount:count,gains:Array(count).fill(-3),experimental64:count===64}),peq=asParametric(config);
    assert.equal(peq.filters.length,count);peq.filters.forEach((b,i)=>{assert.equal(b.frequency,graphicFrequency(count,i));assert.equal(b.gain,-3);assert.equal(b.q,graphicQ(count));});
  }
});
test('Pro UI sends real parameter and A/B commands, gates 64, and removes listeners',()=>{
  const dom=new JSDOM('<div id="stage"></div>'),previous=globalThis.document;globalThis.document=dom.window.document;
  try{
    let experiment,state={pro:true,enabled:false,bandCount:16,mode:'graphic',gains:Array(16).fill(0),status:'OFF',activeSlot:'A'},listeners=new Map();const commands=[],ab=[];
    const media={nativeBacked:true,audioLabState:()=>state,setAudioLab:v=>commands.push(structuredClone(v)),audioLabAB:(...v)=>ab.push(v),addEventListener:(name,cb)=>listeners.set(name,cb),removeEventListener:(name,cb)=>{if(listeners.get(name)===cb)listeners.delete(name);}};
    registerAudioLabPro({labs:{register:x=>{experiment=x;return true;},openExperiment(){}},media});const stage=document.getElementById('stage');experiment.open(stage);
    assert.equal(stage.querySelectorAll('[data-pro-band]').length,16);
    assert.equal(stage.querySelector('[data-pro-count] option[value="64"]').disabled,true);
    let input=stage.querySelector('[data-pro-count]');input.value='31';input.dispatchEvent(new dom.window.Event('change'));assert.equal(commands.at(-1).bandCount,31);assert.equal(stage.querySelectorAll('[data-pro-band]').length,31);
    input=stage.querySelector('[data-pro-mode]');input.value='parametric';input.dispatchEvent(new dom.window.Event('change'));assert.equal(commands.at(-1).filters.length,31);
    input=stage.querySelector('[data-filter="q"]');input.value='8';input.dispatchEvent(new dom.window.Event('change'));assert.equal(commands.at(-1).filters[0].q,8);
    input=stage.querySelector('[data-filter="frequency"]');input.value='1500';input.dispatchEvent(new dom.window.Event('change'));assert.equal(commands.at(-1).filters[0].frequency,1500);
    input=stage.querySelector('[data-filter="type"]');input.value='lowShelf';input.dispatchEvent(new dom.window.Event('change'));assert.equal(commands.at(-1).filters[0].type,'lowShelf');
    input=stage.querySelector('[data-filter="enabled"]');input.checked=false;input.dispatchEvent(new dom.window.Event('change'));assert.equal(commands.at(-1).filters[0].enabled,false);
    input=stage.querySelector('[data-pro-preamp]');input.value='-6';input.dispatchEvent(new dom.window.Event('change'));assert.equal(commands.at(-1).preampDb,-6);
    stage.querySelector('[data-pro-copy="B"]').click();assert.deepEqual(ab.at(-1),['copy','B']);stage.querySelector('[data-pro-slot="B"]').click();assert.deepEqual(ab.at(-1),['select','B']);
    state={...commands.at(-1),mode:'graphic',bandCount:64,gains:Array(64).fill(0),experimental64:true,activeSlot:'B',status:'PENDING'};listeners.get('audiolabchange')();assert.equal(stage.querySelectorAll('[data-pro-band]').length,64);
    state={...state,sampleRate:8000,status:'ACTIVE',bands:48,activeFilters:0,headroomDb:0};listeners.get('audiolabchange')();assert.ok(stage.querySelectorAll('[data-pro-band]:disabled').length>0);
    experiment.close();assert.equal(listeners.size,0);experiment.open(stage);experiment.close();assert.equal(listeners.size,0);
  }finally{globalThis.document=previous;dom.window.close();}
});
