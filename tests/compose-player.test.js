import test from 'node:test';
import assert from 'node:assert/strict';
import {composePlayerEnabled} from '../app/src/main/assets/www/android-compose-player.js';
test('Compose player is automatic whenever this build exposes native capability',()=>{
 assert.equal(composePlayerEnabled({}),false);
 assert.equal(composePlayerEnabled({OndaAndroid:{composePlayerAvailable:()=>false}}),false);
 for(const value of ['0','1',null])assert.equal(composePlayerEnabled({localStorage:{getItem:()=>value},OndaAndroid:{composePlayerAvailable:()=>true}}),true);
});
test('Storage cannot disable the migrated native player',()=>{
 assert.equal(composePlayerEnabled({localStorage:{getItem(){throw Error('unavailable');}},OndaAndroid:{composePlayerAvailable:()=>true}}),true);
});
