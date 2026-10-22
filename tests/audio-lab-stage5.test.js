import {mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {execFileSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';
import test from 'node:test';
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
import {registerFade} from '../app/src/main/assets/www/android-labs-fade.js';
import {registerAudioLab} from '../app/src/main/assets/www/android-labs-audio.js';

test('basic Lab restores numeric readouts after sample rate makes bands available again',()=>{
  const dom=new JSDOM('<div id="stage"></div>'),previous=globalThis.document;globalThis.document=dom.window.document;
  try{
    let panel,state={enabled:true,gains:[0,0,0,0,0,0,0,0,3,-2],status:'ACTIVE',bands:7,sampleRate:8000};const listeners=new Map();
    const media={audioLabState:()=>state,setAudioLab(){},addEventListener:(n,fn)=>listeners.set(n,fn),removeEventListener:(n,fn)=>{if(listeners.get(n)===fn)listeners.delete(n);}};
    registerAudioLab({labs:{register:x=>panel=x},media});panel.open(document.getElementById('stage'));
    assert.equal(document.querySelector('[data-db="8"]').textContent,'—');assert.equal(document.querySelector('[data-band="8"]').disabled,true);
    state={...state,sampleRate:48000,bands:10};listeners.get('audiolabchange')();
    assert.equal(document.querySelector('[data-band="8"]').disabled,false);assert.equal(document.querySelector('[data-db="8"]').textContent,'+3');assert.equal(document.querySelector('[data-db="9"]').textContent,'−2');
    panel.close();assert.equal(listeners.size,0);
  }finally{globalThis.document=previous;dom.window.close();}
});

test('reopening Fade releases its media listener while preserving native fade settings',()=>{
  const dom=new JSDOM('<div id="stage"></div>'),previous=globalThis.document;globalThis.document=dom.window.document;
  try{
    let panel;const callbacks=new Set(),saved={fade:true,fadeMs:5500};
    const media={setFade(){throw Error('opening or closing cannot change audio');},audioExtras:()=>saved,addEventListener:(n,fn)=>callbacks.add(fn),removeEventListener:(n,fn)=>callbacks.delete(fn)};
    registerFade({labs:{register:x=>panel=x},media});
    for(let i=0;i<25;i++){panel.open(document.getElementById('stage'));assert.equal(callbacks.size,1);assert.equal(document.querySelector('[data-fade-enabled]').checked,true);panel.close();assert.equal(callbacks.size,0);}
    assert.deepEqual(saved,{fade:true,fadeMs:5500});
  }finally{globalThis.document=previous;dom.window.close();}
});

test('control edits retain continuous audio state; cache invalidation, limiter reset and concurrent tap are real',async()=>{
  const root=fileURLToPath(new URL('../',import.meta.url)),target=await mkdtemp(path.join(tmpdir(),'onda-stage5-'));
  try{
    execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',target,...['DspConfig','BiquadDesigner','BiquadCascade','SamplePeakLimiter','SpectrumTap'].map(n=>path.join(root,`app/src/main/java/com/interbus/ondaplayer/${n}.java`)),path.join(root,'tests/java/AudioLabStage5CoreTest.java')]);
    assert.match(execFileSync('java',['-cp',target,'com.interbus.ondaplayer.AudioLabStage5CoreTest'],{encoding:'utf8'}),/Stage5 passed/);
  }finally{await rm(target,{recursive:true,force:true});}
});
