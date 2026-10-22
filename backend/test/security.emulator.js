import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {initializeTestEnvironment, assertSucceeds, assertFails} from '@firebase/rules-unit-testing';
import {doc, getDoc, setDoc, deleteDoc} from 'firebase/firestore';
import {initializeApp, deleteApp} from 'firebase-admin/app';
import {getFirestore, Timestamp} from 'firebase-admin/firestore';
import {redeem, THEME_ID, SEVEN_DAYS} from '../policy.js';

test('Firestore denies self-grants, other users and anonymous access; transaction is idempotent', async () => {
  assert.ok(process.env.FIRESTORE_EMULATOR_HOST, 'Run with the Firestore emulator; never against production');
  const projectId = 'demo-onda-account';
  const environment = await initializeTestEnvironment({projectId, firestore:{rules:readFileSync(new URL('../firestore.rules',import.meta.url),'utf8')}});
  const adminApp = initializeApp({projectId}, 'onda-rule-test');
  try {
    await environment.clearFirestore();
    const db = getFirestore(adminApp), right = `users/alice/entitlements/${THEME_ID}`;
    await db.doc(`campaigns/${THEME_ID}`).set({enabled:true,startsAt:Timestamp.fromMillis(1000),endsAt:Timestamp.fromMillis(1000+SEVEN_DAYS)});
    const results = await Promise.all(Array.from({length:12},() => redeem({db,uid:'alice',now:()=>1000,timestamp:()=>Timestamp.fromMillis(1000),assertActive:async()=>{}})));
    assert.equal(results.filter(r=>!r.alreadyOwned).length,1);
    assert.equal((await db.collection('users/alice/entitlements').get()).size,1);
    const alice = environment.authenticatedContext('alice').firestore();
    const bob = environment.authenticatedContext('bob').firestore();
    const anon = environment.unauthenticatedContext().firestore();
    await assertSucceeds(getDoc(doc(alice,right)));
    await assertFails(getDoc(doc(bob,right)));
    await assertFails(getDoc(doc(anon,right)));
    await assertFails(setDoc(doc(alice,right),{permanent:true}));
    await assertFails(deleteDoc(doc(alice,right)));
    await assertFails(setDoc(doc(alice,`campaigns/${THEME_ID}`),{enabled:true}));
  } finally { await environment.cleanup(); await deleteApp(adminApp); }
});
