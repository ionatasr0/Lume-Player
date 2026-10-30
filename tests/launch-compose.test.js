import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import {setupLaunchIntro} from '../app/src/main/assets/www/android-launch.js';

const early=fs.readFileSync(new URL('../app/src/main/assets/www/android-launch-early.js',import.meta.url),'utf8');
test('native early launch never opens the legacy modal and forwards saved motion preferences',()=>{
  for(const settings of [{},{animations:false},{launchAnimation:false}]){
    let opened=0;const configs=[],classes=[];
    const sandbox={document:{documentElement:{classList:{add:c=>classes.push(c)}},getElementById:()=>{opened++;}},localStorage:{getItem:()=>JSON.stringify(settings)},OndaAndroid:{nativeLaunchAvailable:()=>true,nativeLaunchConfigure:(...x)=>configs.push(x)},matchMedia:()=>({matches:false})};
    vm.runInNewContext(early,sandbox);
    assert.equal(opened,0);assert.deepEqual(classes,['native-launch']);
    assert.deepEqual(configs,[[settings.animations!==false,settings.launchAnimation!==false,false]]);
  }
});
test('native launch skips only on command and emits exactly one completion for welcome',()=>{
  const dialog=new EventTarget();dialog.open=false;dialog.hidden=true;
  dialog.showModal=()=>assert.fail('duplicated web intro');
  const systemMotion=new EventTarget();systemMotion.matches=false;
  let skipped=0,closed=0,listenerRemoved=0;
  dialog.addEventListener('close',()=>closed++);
  const remove=systemMotion.removeEventListener.bind(systemMotion);
  systemMotion.removeEventListener=(...args)=>{listenerRemoved++;remove(...args);};
  globalThis.OndaAndroid={nativeLaunchAvailable:()=>true,nativeLaunchConfigure(){},nativeLaunchSkip(){skipped++;}};
  try{
    const launch=setupLaunchIntro({dialog,systemMotion,motionEnabled:()=>true});
    assert.equal(launch.active,true);
    launch.finish();assert.equal(skipped,1);assert.equal(closed,0);assert.equal(launch.active,true);
    globalThis.__ondaNativeLaunchFinished();globalThis.__ondaNativeLaunchFinished();
    assert.equal(launch.active,false);assert.equal(closed,1);assert.equal(listenerRemoved,1);
  }finally{delete globalThis.OndaAndroid;delete globalThis.__ondaNativeLaunchFinished;}
});
test('browser early opening stays available as visual reference',()=>{
  let opened=0;
  const dialog={showModal(){opened++;}};
  vm.runInNewContext(early,{document:{hidden:false,getElementById:()=>dialog},localStorage:{getItem:()=>'{}'},performance:{now:()=>123},window:{}});
  assert.equal(opened,1);
});
