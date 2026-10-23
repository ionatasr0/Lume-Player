import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,mkdtempSync,writeFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {execFileSync} from 'node:child_process';
import path from 'node:path';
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

test('native launch backgrounds match the web palette and classic survives native normalization',()=>{
 const target=mkdtempSync(path.join(tmpdir(),'onda-theme-'));
 try{
  const check=path.join(target,'ThemeProbe.java');writeFileSync(check,'package com.interbus.ondaplayer; public class ThemeProbe { public static void main(String[] a) { for(String t:a)System.out.println(OndaTheme.clean(t)+":"+Integer.toHexString(OndaTheme.background(t))); } }');
  const source=new URL('../app/src/main/java/com/interbus/ondaplayer/OndaTheme.java',import.meta.url);
  execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',target,source.pathname,check]);
  const lines=execFileSync('java',['-cp',target,'com.interbus.ondaplayer.ThemeProbe',...OFFICIAL_THEMES,'amoled'],{encoding:'utf8'}).trim().split(/\r?\n/);
  for(let i=0;i<3;i++)assert.equal(lines[i],OFFICIAL_THEMES[i]+':ff'+palette(OFFICIAL_THEMES[i]).bg.toLowerCase());
  assert.equal(lines[3],'dark:ff000000');
 }finally{rmSync(target,{recursive:true,force:true});}
});
