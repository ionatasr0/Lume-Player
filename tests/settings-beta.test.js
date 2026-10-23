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
