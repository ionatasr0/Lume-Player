// Operação Labs 29/10 — Etapas 3 e 4: Slowed/Speed Up no Pro e o equalizador básico como parte do Labs.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {JSDOM} from 'jsdom';
import {setupLabs} from '../app/src/main/assets/www/android-labs.js';
import {registerAudioLab} from '../app/src/main/assets/www/android-labs-audio.js';
import {registerAudioLabPro,cleanLabSpeed,labSpeedLabel,SPEED_PRESETS} from '../app/src/main/assets/www/android-labs-audio-pro.js';

function fakeMedia(flavor){
  const listeners=new Map(),commands=[],speeds=[],modes=[];
  let state={enabled:false,pro:false,gains:Array(10).fill(0),bassDb:0,status:'OFF'},speed=1,mode='preserve';
  const media={nativeBacked:true,buildFlavor:flavor,audioLabState:()=>state,setAudioLab:v=>commands.push(structuredClone(v)),audioLabAB:()=>{},
    get playbackRate(){return speed;},setSpeed:v=>{speed=v;speeds.push(v);},speedMode:()=>mode,setSpeedMode:v=>{mode=v;modes.push(v);},
    addEventListener:(name,cb)=>{if(!listeners.has(name))listeners.set(name,new Set());listeners.get(name).add(cb);},
    removeEventListener:(name,cb)=>{listeners.get(name)?.delete(cb);if(!listeners.get(name)?.size)listeners.delete(name);}};
  return {media,listeners,commands,speeds,modes,setState:v=>{state=v;},fire:name=>[...(listeners.get(name)||[])].forEach(cb=>cb())};
}
function withDom(fn){
  const dom=new JSDOM('<body><div id="home-cards"><div id="home-labs"></div></div></body>',{pretendToBeVisual:true});
  dom.window.HTMLDialogElement.prototype.showModal=function(){this.open=true;};
  dom.window.HTMLDialogElement.prototype.close=function(){this.open=false;this.dispatchEvent(new dom.window.Event('close'));};
  const previous=globalThis.document;globalThis.document=dom.window.document;
  try{fn(dom);}finally{globalThis.document=previous;dom.window.close();}
}

test('Labs: o Audio Lab simples vira o equalizador básico fixo do Labs e some como cartão separado',()=>withDom(dom=>{
  const doc=dom.window.document,fake=fakeMedia('labs');
  const labs=setupLabs({doc});
  registerAudioLabPro({labs,media:fake.media});registerAudioLab({labs,media:fake.media});
  assert.equal(labs.list().some(x=>x.id==='audio-lab'),false,'sem cartão do Audio Lab simples');
  assert.ok(labs.list().some(x=>x.id==='audio-lab-pro'));
  labs.open();
  const feature=doc.getElementById('labs-feature');
  assert.ok(feature&&!feature.hidden,'equalizador básico aparece na página do Labs');
  assert.equal(feature.querySelectorAll('[data-band]').length,10);
  assert.match(feature.textContent,/Equalizador/);
  const on=feature.querySelector('[data-lab-enabled]');on.checked=true;on.dispatchEvent(new dom.window.Event('change',{bubbles:true}));
  assert.equal(fake.commands.at(-1).enabled,true,'liga o processamento real');
  // Abrir o Pro desmonta o básico (sem dois painéis mandando no mesmo Lab) e volta a montá-lo depois.
  labs.openExperiment('audio-lab-pro');
  assert.ok(doc.getElementById('labs-feature').hidden);
  assert.match(doc.querySelector('[data-pro-basic]').textContent,/equalizador básico do Labs/);
  assert.equal(labs.openExperiment('audio-lab'),true,'o caminho antigo do Pro para o básico continua funcionando');
  assert.equal(doc.getElementById('labs-feature').hidden,false);
  labs.page.close();
  assert.equal(fake.listeners.has('audiolabchange'),false,'fechar o Labs solta os ouvintes');
}));

test('Labs: Slowed e Speed Up no Pro mudam a velocidade real e o modo do tom',()=>withDom(dom=>{
  const doc=dom.window.document,fake=fakeMedia('labs');
  const labs=setupLabs({doc});registerAudioLabPro({labs,media:fake.media});
  labs.open('audio-lab-pro');
  const speed=doc.querySelector('[data-pro-speed]');assert.ok(speed,'seção Slowed e Speed Up no Pro');
  speed.querySelector('[data-speed-preset="0.8"]').click();assert.equal(fake.speeds.at(-1),.8);
  speed.querySelector('[data-speed-preset="1.25"]').click();assert.equal(fake.speeds.at(-1),1.25);
  const range=speed.querySelector('[data-speed]');range.value='0.5';range.dispatchEvent(new dom.window.Event('change'));assert.equal(fake.speeds.at(-1),.5);
  range.value='2';range.dispatchEvent(new dom.window.Event('change'));assert.equal(fake.speeds.at(-1),2);
  speed.querySelector('[data-speed-preset="1"]').click();assert.equal(fake.speeds.at(-1),1,'volta a 1,00×');
  speed.querySelector('[data-speed-mode="vary"]').click();assert.equal(fake.modes.at(-1),'vary');
  assert.equal(speed.querySelector('[data-speed-mode="vary"]').getAttribute('aria-pressed'),'true');
  assert.match(speed.textContent,/Tom acompanha/);
  speed.querySelector('[data-speed-mode="preserve"]').click();assert.equal(fake.modes.at(-1),'preserve');
  assert.equal(doc.querySelector('[data-speed-value]').textContent,labSpeedLabel(1));
  labs.page.close();assert.equal(fake.listeners.has('ratechange'),false);
}));

test('Standard fica como era: Audio Lab com cartão próprio e Pro sem a seção de velocidade',()=>withDom(dom=>{
  const doc=dom.window.document,fake=fakeMedia(undefined);
  const labs=setupLabs({doc});registerAudioLabPro({labs,media:fake.media});registerAudioLab({labs,media:fake.media});
  assert.ok(labs.list().some(x=>x.id==='audio-lab'));
  labs.open();assert.equal(doc.getElementById('labs-feature'),null);
  labs.openExperiment('audio-lab-pro');assert.equal(doc.querySelector('[data-pro-speed]'),null);
  assert.match(doc.querySelector('[data-pro-basic]').textContent,/Audio Lab de 10 bandas/);
  assert.deepEqual([...doc.querySelectorAll('#home-labs .labs-card-chips>span')].map(x=>x.textContent),['Audio Lab · beta']);
}));

test('velocidade: faixa 0,50×–2,00×, rótulo pt-BR e presets na faixa',()=>{
  assert.equal(cleanLabSpeed(.3),.5);assert.equal(cleanLabSpeed(9),2);assert.equal(cleanLabSpeed('x'),1);assert.equal(cleanLabSpeed(1.234),1.23);
  assert.equal(labSpeedLabel(.75),'0,75×');assert.equal(labSpeedLabel(1),'1,00×');
  assert.ok(SPEED_PRESETS.every(([v])=>v>=.5&&v<=2));assert.ok(SPEED_PRESETS.some(([v])=>v<1)&&SPEED_PRESETS.some(([v])=>v>1)&&SPEED_PRESETS.some(([v])=>v===1));
  const service=readFileSync(new URL('../app/src/main/kotlin/com/interbus/ondaplayer/PlaybackService.kt',import.meta.url),'utf8');
  assert.match(service,/PlaybackParameters\(value, pitch\)/,'tom acompanha = pitch igual à velocidade');
  const prefs=readFileSync(new URL('../app/src/main/kotlin/com/interbus/ondaplayer/AudioPreferences.kt',import.meta.url),'utf8');
  assert.match(prefs,/fun pitchFor\(speed: Float, mode: String\?\): Float = if \(cleanPitchMode\(mode\) == PITCH_VARY\) clampSpeed\(speed\) else 1f/);
});
