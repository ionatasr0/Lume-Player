export const THEME_ID = 'interbus_onda_limited_2026';
export const SEVEN_DAYS = 7 * 24 * 60 * 60 * 1000;
export class PolicyError extends Error {
  constructor(code) { super(code); this.code = code; }
}
export function campaignState(campaign, now) {
  if (!campaign || campaign.enabled !== true) return 'unavailable';
  const start = campaign.startsAt?.toMillis?.(), end = campaign.endsAt?.toMillis?.();
  if (!Number.isSafeInteger(start) || !Number.isSafeInteger(end) || end - start !== SEVEN_DAYS) return 'unavailable';
  return now < start ? 'scheduled' : now >= end ? 'ended' : 'available';
}
export async function redeem({db, uid, now, timestamp, assertActive}) {
  if (!uid) throw new PolicyError('unauthenticated');
  const user = db.doc(`users/${uid}`), campaign = db.doc(`campaigns/${THEME_ID}`);
  const entitlement = user.collection('entitlements').doc(THEME_ID);
  return db.runTransaction(async tx => {
    const [profile, event, owned] = await Promise.all([tx.get(user), tx.get(campaign), tx.get(entitlement)]);
    // Check Auth inside each transaction attempt: account deletion/revocation must
    // not be bypassed by an old token or a transaction retry after cleanup.
    await assertActive(uid);
    if (profile.data()?.status === 'deleting') throw new PolicyError('permission-denied');
    if (owned.exists) return {...owned.data(), alreadyOwned: true};
    if (campaignState(event.data(), now()) !== 'available') throw new PolicyError('failed-precondition');
    const value = {themeId: THEME_ID, campaignId: THEME_ID, redeemedAt: timestamp(), permanent: true};
    tx.set(user, {status: 'active'}, {merge: true});
    tx.create(entitlement, value);
    return {...value, alreadyOwned: false};
  });
}
