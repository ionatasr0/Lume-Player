import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,readFile,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {execFileSync} from 'node:child_process';
import {cleanEqualizer} from '../app/src/main/assets/www/equalizer.js';
import {EQ_PRESETS,equalizerHeadroom} from '../app/src/main/assets/www/android-equalizer.js';
const root=fileURLToPath(new URL('../',import.meta.url));

test('ten-band presets copy safely and reserve input headroom only for positive boosts',()=>{
  for(const preset of EQ_PRESETS){assert.equal(preset.gains.length,10);assert.ok(preset.gains.every(x=>Number.isFinite(x)&&x>=-12&&x<=12));}
  assert.equal(equalizerHeadroom({gains:[6,-12,3]}),-6);
  assert.equal(Math.abs(equalizerHeadroom({gains:[-6,-12,-3]})),0);
  const copy=cleanEqualizer({enabled:true,gains:EQ_PRESETS[1].gains});copy.gains[0]=0;assert.equal(EQ_PRESETS[1].gains[0],4);
  const disabled=cleanEqualizer({...copy,enabled:false});assert.deepEqual(disabled.gains,copy.gains);
});
test('native frequency curves, compatibility interpolation and gain margin remain bounded',async()=>{
  const target=await mkdtemp(path.join(tmpdir(),'onda-eq-test-'));
  try{
    execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',target,path.join(root,'app/src/main/java/com/interbus/ondaplayer/EqualizerCurve.java'),path.join(root,'tests/java/EqualizerCurveTest.java')],{stdio:'pipe'});
    assert.match(execFileSync('java',['-cp',target,'com.interbus.ondaplayer.EqualizerCurveTest'],{encoding:'utf8'}),/passed/);
  }finally{await rm(target,{recursive:true,force:true});}
});
test('rotation preserves the same document and session, while the home glass has no active rendering loop',async()=>{
  const [activity,manifest,css]=await Promise.all([readFile(path.join(root,'app/src/main/java/com/interbus/ondaplayer/MainActivity.java'),'utf8'),readFile(path.join(root,'app/src/main/AndroidManifest.xml'),'utf8'),readFile(path.join(root,'app/src/main/assets/www/android-enhancements.css'),'utf8')]);
  assert.match(manifest,/screenOrientation="user"/);assert.match(manifest,/smallestScreenSize\|screenLayout/);
  const rotation=activity.slice(activity.indexOf('@Override public void onConfigurationChanged'),activity.indexOf('private void hideFullscreen'));
  assert.match(rotation,/web\.invalidate\(\)/);assert.match(rotation,/requestApplyInsets/);assert.doesNotMatch(rotation,/loadUrl|reload|setContentView|command\(/);
  assert.match(css,/@media\(orientation:landscape\)/);assert.match(css,/linear-gradient/);assert.match(css,/box-shadow:var\(--shadow-none\)/);
  assert.doesNotMatch(css,/@keyframes|animation\s*:|blur\(|will-change|background-attachment\s*:\s*fixed/);
});

