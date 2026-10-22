import test from 'node:test';
import assert from 'node:assert/strict';

test('callable handlers: server ownership, restoration, clock, expiry, revoked token and deletion', async () => {
  assert.ok(process.env.FIRESTORE_EMULATOR_HOST && process.env.FIREBASE_AUTH_EMULATOR_HOST, 'Emulators required; never run against production');
  // Isolate this test from the parallel security-rules project.
  process.env.GCLOUD_PROJECT = 'demo-onda-flow';
  process.env.FIREBASE_CONFIG = JSON.stringify({projectId:'demo-onda-flow'});
  const {ondaCollection, ondaRedeem, ondaDeleteAccount} = await import('../functions.js');
  const {getAuth} = await import('firebase-admin/auth');
  const {getFirestore, Timestamp} = await import('firebase-admin/firestore');
  const {THEME_ID, SEVEN_DAYS} = await import('../policy.js');
  const db = getFirestore(), auth = getAuth(), uid = 'flow-alice', other = 'flow-bob';
  // .run exercises our handler, not the Firebase HTTP/App Check token verifier.
  const request = id => ({auth:{uid:id,token:{auth_time:Math.floor(Date.now()/1000)}},data:{}});
  for (const id of [uid,other]) {
    try { await auth.deleteUser(id); } catch { }
    await db.recursiveDelete(db.doc(`users/${id}`));
    await auth.createUser({uid:id});
  }
  const start = Date.now() - 1000;
  const campaign = db.doc(`campaigns/${THEME_ID}`);
  await campaign.set({enabled:true,startsAt:Timestamp.fromMillis(start),endsAt:Timestamp.fromMillis(start+SEVEN_DAYS)});
  await assert.rejects(ondaRedeem.run({data:{uid}}),{code:'unauthenticated'});
  const alice = request(uid), bob = request(other);
  const result = await ondaRedeem.run({...alice,data:{uid:other,themeId:'forged',redeemedAt:0}});
  assert.equal(result.entitlement.themeId,THEME_ID);
  assert.equal((await db.doc(`users/${other}/entitlements/${THEME_ID}`).get()).exists,false);
  assert.equal((await ondaRedeem.run(alice)).alreadyOwned,true);
  const restored = await ondaCollection.run({...alice,data:{uid:other}});
  assert.deepEqual(restored.entitlements,[result.entitlement]);
  await campaign.set({enabled:true,startsAt:Timestamp.fromMillis(start-SEVEN_DAYS),endsAt:Timestamp.fromMillis(start)});
  assert.equal((await ondaRedeem.run(alice)).alreadyOwned,true);
  await assert.rejects(ondaRedeem.run({...bob,data:{now:start-SEVEN_DAYS+1}}),{code:'failed-precondition'});
  await auth.revokeRefreshTokens(other);
  await assert.rejects(ondaCollection.run({auth:{uid:other,token:{auth_time:Math.floor(Date.now()/1000)-60}},data:{}}),{code:'unauthenticated'});
  await assert.rejects(ondaDeleteAccount.run({auth:{uid,token:{auth_time:Math.floor(Date.now()/1000)-600}},data:{}}),{code:'failed-precondition'});
  assert.deepEqual(await ondaDeleteAccount.run(alice),{deleted:true});
  assert.equal((await db.doc(`users/${uid}`).get()).exists,false);
  assert.equal((await db.collection(`users/${uid}/entitlements`).get()).size,0);
  await assert.rejects(auth.getUser(uid),{code:'auth/user-not-found'});
  await assert.rejects(ondaRedeem.run(alice),{code:'unauthenticated'});
  // Deletion and a new claim can overlap. The lock/Auth checks must prevent
  // orphan rights from being recreated after cleanup, regardless of winner.
  const race = 'flow-race';
  try { await auth.deleteUser(race); } catch { }
  await db.recursiveDelete(db.doc(`users/${race}`));
  await auth.createUser({uid:race});
  const raceStart = Date.now() - 1000;
  await campaign.set({enabled:true,startsAt:Timestamp.fromMillis(raceStart),endsAt:Timestamp.fromMillis(raceStart+SEVEN_DAYS)});
  const raceRequest = request(race);
  const outcomes = await Promise.allSettled([ondaRedeem.run(raceRequest),ondaDeleteAccount.run(raceRequest)]);
  assert.equal(outcomes[1].status,'fulfilled');
  assert.equal((await db.doc(`users/${race}`).get()).exists,false);
  assert.equal((await db.collection(`users/${race}/entitlements`).get()).size,0);
  await assert.rejects(auth.getUser(race),{code:'auth/user-not-found'});
  await auth.deleteUser(other);
});
