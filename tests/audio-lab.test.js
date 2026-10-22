import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {execFileSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';
const root=fileURLToPath(new URL('../',import.meta.url));
test('Audio Lab filters produce the independently expected audio response',async()=>{
  const target=await mkdtemp(path.join(tmpdir(),'onda-dsp-'));
  try{
    const names=['DspConfig','BiquadDesigner','BiquadCascade'];
    execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',target,...names.map(n=>path.join(root,`app/src/main/java/com/interbus/ondaplayer/${n}.java`)),path.join(root,'tests/java/AudioLabCoreTest.java')]);
    assert.match(execFileSync('java',['-cp',target,'com.interbus.ondaplayer.AudioLabCoreTest'],{encoding:'utf8'}),/core passed/);
  }finally{await rm(target,{recursive:true,force:true});}
});

import {JSDOM} from 'jsdom';
import {registerAudioLab} from '../app/src/main/assets/www/android-labs-audio.js';
test('the basic Lab panel sends real backend commands and releases its listeners',()=>{
  const dom=new JSDOM('<div id="stage"></div>');const previous=globalThis.document;globalThis.document=dom.window.document;
  try{
    let experiment,state={enabled:false,gains:Array(10).fill(0),bassDb:0,status:'OFF'},listeners=new Map();const commands=[];
    const media={nativeBacked:true,audioLabState:()=>state,setAudioLab:value=>commands.push(value),addEventListener:(name,cb)=>listeners.set(name,cb),removeEventListener:(name,cb)=>{if(listeners.get(name)===cb)listeners.delete(name);}};
    registerAudioLab({labs:{register:x=>{experiment=x;return true;}},media});const stage=document.getElementById('stage');experiment.open(stage);
    assert.equal(stage.querySelectorAll('[data-band]').length,10);
    const enabled=stage.querySelector('[data-lab-enabled]');enabled.checked=true;enabled.dispatchEvent(new dom.window.Event('change',{bubbles:true}));
    assert.equal(commands.at(-1).enabled,true);assert.match(stage.textContent,/Aguardando aplicação/);
    const band=stage.querySelector('[data-band="5"]');band.value='-6';band.dispatchEvent(new dom.window.Event('input',{bubbles:true}));band.dispatchEvent(new dom.window.Event('change',{bubbles:true}));assert.equal(commands.at(-1).gains[5],-6);
    const bass=stage.querySelector('[data-lab-bass]');bass.value='4';bass.dispatchEvent(new dom.window.Event('input',{bubbles:true}));bass.dispatchEvent(new dom.window.Event('change',{bubbles:true}));assert.equal(commands.at(-1).bassDb,4);
    state={...commands.at(-1),status:'ACTIVE',bands:10,headroomDb:-4};listeners.get('audiolabchange')();assert.match(stage.textContent,/Ativo · 10 bandas/);
    state={...state,sampleRate:8000,bands:7};listeners.get('audiolabchange')();assert.equal(stage.querySelectorAll('[data-band]:disabled').length,3);
    experiment.close();assert.equal(listeners.size,0);
    experiment.open(stage);experiment.close();assert.equal(listeners.size,0);
  }finally{globalThis.document=previous;dom.window.close();}
});
