import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {cleanAppearance,applyAppearance,OFFICIAL_THEMES} from '../app/src/main/assets/www/appearance.js';

const web=new URL('../app/src/main/assets/www/',import.meta.url);
const tokens=readFileSync(new URL('design-tokens.css',web),'utf8');
const palette=theme=>Object.fromEntries([...tokens.match(new RegExp(':root\\[data-theme='+theme+'\\]\\{([^}]+)'))[1].matchAll(/--color-([\w-]+):#([\da-fA-F]{6});/g)].map(m=>[m[1],m[2]]));
function luminance(hex){return [0,2,4].map(i=>parseInt(hex.slice(i,i+2),16)/255).map(v=>v<=.04045?v/12.92:((v+.055)/1.055)**2.4).reduce((n,v,i)=>n+v*[.2126,.7152,.0722][i],0);}
function ratio(a,b){const x=luminance(a),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}

test('text, secondary labels and play icons retain accessible palette contrast in each official theme',()=>{
 for(const theme of OFFICIAL_THEMES){const p=palette(theme);
  for(const surface of ['bg','surface','surface-2','surface-3','player-bg','player-surface','player-chip'])for(const text of ['text','text-2','text-3'])assert.ok(ratio(p[text],p[surface])>=4.5,`${theme}: ${text}/${surface}`);
  assert.ok(ratio(p.action,p['on-action'])>=7,theme+' play button');
  assert.ok(ratio(p.brand,p.bg)>=3,theme+' wordmark');
 }
});

test('first paint and module hydration agree on saved, legacy, missing and malformed preferences',()=>{
 const boot=readFileSync(new URL('appearance-init.js',web),'utf8');
 for(const raw of ['{}','null','{broken',...['dark','classic','light','amoled','auto','unknown'].map(theme=>JSON.stringify({theme,glass:true}))])for(const system of ['dark','light']){
  const root={dataset:{}},win={OndaAndroid:{systemTheme:()=>system},matchMedia:()=>({matches:system==='light'})};
  const box={document:{documentElement:root},localStorage:{getItem:key=>key==='onda:settings'?raw:null},window:win};
  vm.runInNewContext(boot,box);
  let saved={};try{saved=JSON.parse(raw)||{};}catch{}
  const hydrated={dataset:{}};const result=applyAppearance(hydrated,saved,system);
  assert.equal(root.dataset.theme,hydrated.dataset.theme,raw+'/'+system);
  assert.equal(root.dataset.glass,hydrated.dataset.glass,raw+'/'+system);
  assert.ok(OFFICIAL_THEMES.includes(result.theme));
 }
 assert.equal(cleanAppearance({theme:'classic'},'light').theme,'classic');
});

test('V2 keeps persisted theme IDs and the approved AMOLED, green and white backgrounds',()=>{
 assert.deepEqual(OFFICIAL_THEMES,['dark','classic','light']);
 assert.equal(palette('dark').bg,'000000');
 assert.equal(palette('classic').bg,'101B16');
 assert.equal(palette('light').bg,'FFFFFF');
 const p=palette('dark');
 assert.deepEqual(['surface','surface-2','surface-3','border','border-strong','text','text-2','brand'].map(k=>p[k]),
  ['161618','1C1C1F','1A1A1D','26262A','2A2A2F','F4F4F5','A1A1AA','C5F06A']);
 for(const theme of OFFICIAL_THEMES){const p=palette(theme);
  for(const surface of ['bg','surface','surface-2','surface-3'])assert.ok(ratio(p['icon-inactive'],p[surface])>=4.5,theme+' usable inactive icon');
 }
});

test('hex and RGB tokens agree so translucent controls use the same palette',()=>{
 for(const theme of OFFICIAL_THEMES){
  const block=tokens.match(new RegExp(':root\\[data-theme='+theme+'\\]\\{([^}]+)'))[1];
  for(const [name,hex] of Object.entries(palette(theme))){
   const rgb=block.match(new RegExp('--color-'+name+'-rgb:([\\d,]+);'))?.[1];
   assert.equal(rgb,[0,2,4].map(i=>parseInt(hex.slice(i,i+2),16)).join(','),theme+'/'+name);
  }
 }
});

test('Inter and Inter Tight use packaged variable WOFF2 fonts, including local licenses',()=>{
 const faces=[...tokens.matchAll(/@font-face\{([^}]+)\}/g)].map(m=>m[1]);
 assert.equal(faces.length,2);
 for(const [i,family] of ['Inter','"Inter Tight"'].entries()){
  const face=faces[i];assert.ok(face.includes('font-family:'+family+';'));
  assert.match(face,/font-weight:100 900;/);assert.match(face,/font-display:swap;/);
  const file=face.match(/src:url\("([^"]+)"\)/)?.[1];
  assert.ok(file?.startsWith('assets/fonts/'));assert.ok(file.endsWith('.woff2'));
  const data=readFileSync(new URL(file,web));assert.equal(data.toString('ascii',0,4),'wOF2');assert.ok(data.length>10000);
  const license=readFileSync(new URL('assets/fonts/OFL-'+(i?'inter-tight':'inter')+'.txt',web),'utf8');
  assert.match(license,/SIL OPEN FONT LICENSE/);
 }
 assert.doesNotMatch(tokens,/@import|https?:\/\/|fonts\.googleapis|fonts\.gstatic/);
 assert.match(tokens,/--font-family-title:"Inter Tight",Inter,/);
 assert.match(tokens,/--font-section:30px;/);assert.match(tokens,/--weight-title:800;/);
});
