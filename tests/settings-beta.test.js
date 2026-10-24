import test from 'node:test';
import assert from 'node:assert/strict';
import {FAQ,readDeviceInfo,versionLabel,deviceRows,deviceReport} from '../app/src/main/assets/www/settings-beta.js';

test('device rows show only what the phone reports',()=>{
  const info={manufacturer:'samsung',model:'SM-A546E',release:'15',sdk:35,versionName:'1.0 beta',versionCode:33,output:'Bluetooth'};
  assert.deepEqual(deviceRows(info,{trackCount:55}).map(r=>r.value),['Samsung SM-A546E','15 · API 35','1.0 beta (33)','55','Bluetooth']);
  assert.equal(deviceRows({manufacturer:'Google',model:'Google Pixel 8'})[0].value,'Google Pixel 8');
  const empty=deviceRows({},{trackCount:-3});assert.deepEqual(empty.map(r=>r.value),['Indisponível','Indisponível','Indisponível','0','Indisponível']);
  assert.equal(deviceRows({},{fallbackVersion:'0.200.22.10b2'})[2].value,'0.200.22.10b2');
});
test('version label and copied report',()=>{
  assert.equal(versionLabel({versionName:'1.0 beta',versionCode:33}),'Versão 1.0 beta · build 33');
  assert.equal(versionLabel({},'0.200.22.10b2'),'Versão 0.200.22.10b2');assert.equal(versionLabel({}),'Versão indisponível');
  assert.equal(deviceReport([{label:'Android',value:'15'}]),'Onda — informações do aparelho\nAndroid: 15');
});
test('device info tolerates a missing or broken bridge',()=>{
  assert.deepEqual(readDeviceInfo(undefined),{});assert.deepEqual(readDeviceInfo({deviceInfo:()=>'{oops'}),{});
  assert.deepEqual(readDeviceInfo({deviceInfo:()=>'{"model":"X"}'}),{model:'X'});
});
test('FAQ answers keep the beta rules',()=>{
  assert.equal(FAQ.length,4);assert.match(FAQ[0].a,/Nenhuma música entra sozinha/);assert.match(FAQ[1].a,/para a direita/);
});

test('native information snapshot shares the same display/report contract as the web fallback',async()=>{
  const {readFile}=await import('node:fs/promises');
  const cases=JSON.parse(await readFile(new URL('./fixtures/device-info-parity.json',import.meta.url),'utf8'));
  for(const sample of cases)assert.deepEqual(deviceRows(sample.info,{trackCount:sample.trackCount}).map(row=>row.value),sample.values);
});

test('native details receive the current theme/count and leave web information and navigation intact',async()=>{
  const {JSDOM}=await import('jsdom');const {setupSettingsBeta}=await import('../app/src/main/assets/www/settings-beta.js');
  const dom=new JSDOM('<html data-theme="classic"><body><section class="app-screen"><div id="settings"><h2 class="dialog-heading">Configurações</h2></div></section></body></html>');
  const root=dom.window.document.getElementById('settings'),calls=[],messages=[];let count=55;
  const bridge={deviceInfo:()=>JSON.stringify({model:'SM-M346B'}),version:()=> '1.0.2',openDeviceInfo:(...args)=>{calls.push(args);return true;},command:()=>{throw Error('transport must not be touched');}};
  setupSettingsBeta({root,bridge,trackCount:()=>count,toast:text=>messages.push(text)});
  const details=root.querySelector('.settings-device-details');assert.ok(details);assert.equal(details.getAttribute('aria-label'),'Abrir informações do dispositivo');
  details.click();count=99;details.click();assert.deepEqual(calls,[['classic',55],['classic',99]]);
  assert.equal(root.querySelectorAll('.settings-device-row').length,5);assert.ok(root.querySelector('.settings-copy:not(.settings-device-details)'));
  assert.equal(root.closest('.app-screen').hidden,false);assert.deepEqual(messages,[]);dom.window.close();
});

test('older bridges retain the fallback; rejected native launches keep information visible',async()=>{
  const {JSDOM}=await import('jsdom');const {setupSettingsBeta}=await import('../app/src/main/assets/www/settings-beta.js');
  for(const open of [undefined,()=>false,()=>{throw Error('not available');}]){
    const dom=new JSDOM('<html data-theme="invalid"><body><div id="settings"><h2 class="dialog-heading">Configurações</h2></div></body></html>');
    const root=dom.window.document.getElementById('settings'),messages=[];
    setupSettingsBeta({root,bridge:{openDeviceInfo:open},trackCount:()=>-20,toast:text=>messages.push(text)});
    const button=root.querySelector('.settings-device-details');
    if(!open)assert.equal(button,null);else{button.click();assert.equal(messages.length,1);}
    assert.equal(root.querySelectorAll('.settings-device-row').length,5);dom.window.close();
  }
});
