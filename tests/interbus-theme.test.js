import test from 'node:test';
import assert from 'node:assert/strict';
import {createThemeEngine, ownsTheme, themeStatus, INTERBUS_THEME} from '../app/src/main/assets/www/theme-engine.js';
const right = {themeId:INTERBUS_THEME,campaignId:INTERBUS_THEME,redeemedAt:1000,permanent:true};
const owner = {configured:true,user:{uid:'alice'},entitlements:[right],campaign:'ended'};
function fixture(initial) {
  const values = new Map(initial ? [['onda:collection-theme',initial]] : []);
  const root = {dataset:{theme:'light',glass:'true'}};
  return {root,engine:createThemeEngine({root,storage:{getItem:k=>values.get(k),setItem:(k,v)=>values.set(k,v)}})};
}
test('theme activation requires a confirmed entitlement and stable identity', () => {
  const {engine,root} = fixture();
  for (const account of [{}, {...owner,user:null}, {...owner,entitlements:[{...right,permanent:false}]}, {...owner,entitlements:[{...right,redeemedAt:null}]}]) assert.equal(engine.activate(INTERBUS_THEME,account),false);
  assert.equal(engine.activate(INTERBUS_THEME,owner),true);
  assert.equal(root.dataset.edition,INTERBUS_THEME);
  assert.deepEqual([root.dataset.theme,root.dataset.glass],['light','true']);
});
test('saved preference alone never proves ownership; verified offline cache restores', () => {
  const {engine} = fixture(INTERBUS_THEME);
  assert.equal(engine.reconcile({}), 'default');
  assert.equal(engine.reconcile(owner),INTERBUS_THEME);
  assert.equal(engine.reconcile({...owner,error:'UNAVAILABLE'}),INTERBUS_THEME);
  assert.equal(engine.reconcile({...owner,user:null}), 'default');
});
test('preview is explicitly development-only and does not persist or own a theme', () => {
  const {engine} = fixture();
  assert.equal(engine.preview({development:false}),false);
  assert.equal(engine.preview({development:true}),true);
  assert.equal(ownsTheme({development:true},INTERBUS_THEME),false);
  assert.equal(engine.reconcile(owner),'default');
});
test('all campaign UI states and existing ownership after ending are explicit', () => {
  for (const [account,status] of [
    [{configured:true,campaign:'available'},'login'],
    [{configured:true,campaign:'available',user:{uid:'a'}},'available'],
    [{configured:true,campaign:'ended'},'ended'],
    [{configured:true,campaign:'scheduled'},'scheduled'],
    [{configured:true,busy:true},'loading'],
    [{configured:false},'unavailable'],
    [owner,'owned']
  ]) assert.equal(themeStatus(account),status);
  assert.equal(themeStatus(owner,INTERBUS_THEME),'active');
});
test('the same engine accepts a future special theme with a separate campaign', () => {
  const root = {dataset:{}}, themes = [{id:'default',kind:'standard'}, {id:'special',kind:'special',campaignId:'campaign-2'}];
  const engine = createThemeEngine({root,storage:{getItem:()=>null,setItem(){}},themes});
  assert.equal(engine.activate('special',owner),false);
  assert.equal(engine.activate('unknown',owner),false);
  assert.equal(engine.activate('special',{user:{uid:'a'},entitlements:[{themeId:'special',campaignId:'campaign-2',redeemedAt:1000,permanent:true}]}),true);
  assert.equal(root.dataset.edition,'special');
});
