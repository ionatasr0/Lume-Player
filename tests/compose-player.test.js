import test from 'node:test';
import assert from 'node:assert/strict';
import {composePlayerEnabled} from '../app/src/main/assets/www/android-compose-player.js';
test('Compose player requires both native capability and explicit opt-in',()=>{
 const localStorage={getItem:()=> '1'};
 assert.equal(composePlayerEnabled({localStorage}),false);
 assert.equal(composePlayerEnabled({localStorage,OndaAndroid:{composePlayerAvailable:()=>false}}),false);
 assert.equal(composePlayerEnabled({localStorage,OndaAndroid:{composePlayerAvailable:()=>true}}),true);
 assert.equal(composePlayerEnabled({localStorage:{getItem:()=> '0'},OndaAndroid:{composePlayerAvailable:()=>true}}),false);
});
test('Unavailable storage leaves the original player accessible',()=>{
 assert.equal(composePlayerEnabled({localStorage:{getItem(){throw Error('unavailable');}},OndaAndroid:{composePlayerAvailable:()=>true}}),false);
});
