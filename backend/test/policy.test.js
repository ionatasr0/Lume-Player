import test from 'node:test';
import assert from 'node:assert/strict';
import {campaignState, redeem, THEME_ID, SEVEN_DAYS} from '../policy.js';

const stamp = n => ({toMillis: () => n});
const campaign = {enabled:true, startsAt:stamp(1000), endsAt:stamp(1000 + SEVEN_DAYS)};
function database(event = campaign) {
  const records = new Map([[`campaigns/${THEME_ID}`, event]]);
  const doc = path => ({path, collection: name => ({doc: id => doc(`${path}/${name}/${id}`)})});
  let queue = Promise.resolve();
  return {records, doc, runTransaction(fn) {
    const work = queue.then(() => {
      const writes = [];
      return Promise.resolve(fn({
        get: async ref => ({exists:records.has(ref.path), data: () => records.get(ref.path)}),
        set: (ref,value) => writes.push([ref.path,value]),
        create: (ref,value) => { assert.equal(records.has(ref.path), false); writes.push([ref.path,value]); }
      })).then(value => { for (const [path,data] of writes) records.set(path,data); return value; });
    }); queue = work.catch(() => {}); return work;
  }};
}
const claim = (db, extra = {}) => redeem({db, uid:'alice', now:() => 1000, timestamp:() => stamp(1000), assertActive:async () => {}, ...extra});

test('campaign is closed without an explicitly enabled, exact seven-day interval', () => {
  for (const input of [null, {}, {...campaign,enabled:false}, {...campaign,endsAt:stamp(1000+SEVEN_DAYS-1)}, {...campaign,endsAt:stamp(1000+SEVEN_DAYS+1)}]) assert.equal(campaignState(input,1000),'unavailable');
});
test('start inclusive, end exclusive, including millisecond boundaries', () => {
  assert.equal(campaignState(campaign,999),'scheduled');
  assert.equal(campaignState(campaign,1000),'available');
  assert.equal(campaignState(campaign,999+SEVEN_DAYS),'available');
  assert.equal(campaignState(campaign,1000+SEVEN_DAYS),'ended');
});
test('unauthenticated callers cannot redeem', async () => {
  await assert.rejects(claim(database(), {uid:null}), {code:'unauthenticated'});
});
test('new entitlement uses server timestamp, permanent state and fixed campaign', async () => {
  const db = database(), right = await claim(db);
  assert.equal(right.permanent,true); assert.equal(right.themeId,THEME_ID);
  assert.equal(right.campaignId,THEME_ID); assert.equal(right.redeemedAt.toMillis(),1000);
  assert.equal(right.alreadyOwned,false);
});
test('retries and parallel requests produce exactly one entitlement', async () => {
  const db = database(); const results = await Promise.all(Array.from({length:20}, () => claim(db)));
  assert.equal(results.filter(r => !r.alreadyOwned).length,1);
  assert.equal([...db.records.keys()].filter(k => k.includes('/entitlements/')).length,1);
});
test('expired campaign preserves earlier owners and rejects new users', async () => {
  const db = database(); await claim(db);
  assert.equal((await claim(db,{now:() => 1000+SEVEN_DAYS})).alreadyOwned,true);
  await assert.rejects(claim(db,{uid:'bob',now:() => 1000+SEVEN_DAYS}),{code:'failed-precondition'});
});
test('device/client time cannot be used to claim outside server window', async () => {
  const db = database();
  await assert.rejects(claim(db,{now:() => 1000+SEVEN_DAYS, deviceTime:1000}),{code:'failed-precondition'});
});
test('deleting accounts and revoked/deleted identities cannot claim', async () => {
  const db = database(); db.records.set('users/alice',{status:'deleting'});
  await assert.rejects(claim(db),{code:'permission-denied'});
  await assert.rejects(claim(database(),{assertActive:async () => { throw new Error('deleted'); }}),/deleted/);
});
test('auth/backend failure leaves existing rights intact', async () => {
  const db = database(); await claim(db); const before = db.records.size;
  await assert.rejects(claim(db,{assertActive:async () => { throw new Error('offline'); }}),/offline/);
  assert.equal(db.records.size,before);
});
