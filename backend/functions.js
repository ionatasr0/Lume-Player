import {initializeApp} from 'firebase-admin/app';
import {getAuth} from 'firebase-admin/auth';
import {getFirestore, Timestamp} from 'firebase-admin/firestore';
import {onCall, HttpsError} from 'firebase-functions/v2/https';
import {auth as authTrigger} from 'firebase-functions/v1';
import {THEME_ID, campaignState, redeem, PolicyError} from './policy.js';

initializeApp();
const db = getFirestore(), auth = getAuth();
const options = {region: 'southamerica-east1', enforceAppCheck: true, maxInstances: 2};
async function assertActive(uid, authTime) {
  try {
    const user = await auth.getUser(uid);
    if (user.disabled) throw new Error('disabled');
    const validAfter = Math.floor(Date.parse(user.tokensValidAfterTime) / 1000);
    if (!Number.isFinite(authTime) || authTime < validAfter) throw new Error('revoked');
  } catch { throw new HttpsError('unauthenticated', 'Entre novamente na Conta Onda.'); }
}
const wire = value => ({themeId: value.themeId, campaignId: value.campaignId,
  redeemedAt: value.redeemedAt.toMillis(), permanent: value.permanent === true});

export const ondaCollection = onCall(options, async request => {
  const campaign = (await db.doc(`campaigns/${THEME_ID}`).get()).data();
  let entitlements = [];
  if (request.auth) {
    await assertActive(request.auth.uid, Number(request.auth.token.auth_time));
    const user = db.doc(`users/${request.auth.uid}`);
    if ((await user.get()).data()?.status === 'deleting') throw new HttpsError('permission-denied', 'Exclusão em andamento.');
    entitlements = (await user.collection('entitlements').get()).docs.map(d => wire(d.data()));
  }
  return {campaign: campaignState(campaign, Date.now()), entitlements};
});

export const ondaRedeem = onCall(options, async request => {
  // No UID, theme, timestamp or ownership flag from the client is accepted.
  try {
    const result = await redeem({db, uid: request.auth?.uid, now: Date.now, timestamp: Timestamp.now,
      assertActive: uid => assertActive(uid, Number(request.auth?.token.auth_time))});
    return {entitlement: wire(result), alreadyOwned: result.alreadyOwned};
  } catch (error) {
    if (error instanceof PolicyError) throw new HttpsError(error.code, 'Resgate indisponível neste momento.');
    throw error;
  }
});

export const ondaDeleteAccount = onCall(options, async request => {
  const uid = request.auth?.uid;
  if (!uid) throw new HttpsError('unauthenticated', 'Entre na Conta Onda.');
  const age = Date.now()/1000 - Number(request.auth.token.auth_time);
  if (!Number.isFinite(age) || age < 0 || age > 300) throw new HttpsError('failed-precondition', 'Entre novamente para confirmar a exclusão.');
  const user = db.doc(`users/${uid}`);
  await db.runTransaction(async tx => { await tx.get(user); tx.set(user, {status: 'deleting'}); });
  // Keep the lock until all data is removed. A failure preserves the lock and
  // permits safe retry; onDelete also finishes cleanup after Auth deletion.
  await db.recursiveDelete(user.collection('entitlements'));
  try { await auth.deleteUser(uid); }
  catch (error) { if (error.code !== 'auth/user-not-found') throw error; }
  await db.recursiveDelete(user);
  return {deleted: true};
});

// Covers owner-console/provider deletions and retries failed callable cleanup.
export const ondaDeletedUserCleanup = authTrigger.user().onDelete(async user => {
  await db.recursiveDelete(db.doc(`users/${user.uid}`));
});
