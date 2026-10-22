export const INTERBUS_THEME = 'interbus_onda_limited_2026';
export const THEMES = Object.freeze([
  {id:'default', name:'Onda Original', kind:'standard', requiresEntitlement:false},
  {id:INTERBUS_THEME, campaignId:INTERBUS_THEME, name:'InterBus × Onda', kind:'limited', badge:'InterBus × Onda — Edição Original 2026'}
]);
export function ownsTheme(account, id, campaignId = id) {
  return !!account?.user?.uid && Array.isArray(account.entitlements) && account.entitlements.some(right =>
    right.themeId === id && right.campaignId === campaignId && right.permanent === true && Number.isSafeInteger(right.redeemedAt) && right.redeemedAt > 0);
}
export function themeStatus(account, active = 'default') {
  if (ownsTheme(account, INTERBUS_THEME)) return active === INTERBUS_THEME ? 'active' : 'owned';
  if (account.busy) return 'loading';
  if (!account.configured || account.error || account.campaign === 'unavailable') return 'unavailable';
  if (account.campaign === 'ended') return 'ended';
  if (account.campaign === 'scheduled') return 'scheduled';
  if (!account.user?.uid) return 'login';
  return account.campaign === 'available' ? 'available' : 'unavailable';
}
export function createThemeEngine({root, storage, themes = THEMES}) {
  let preferred = 'default', active = 'default';
  try { preferred = storage.getItem('onda:collection-theme') || 'default'; } catch { }
  const apply = id => {
    active = id; root.dataset.edition = id;
    return active;
  };
  const allowed = (id, account) => {
    const theme = themes.find(entry => entry.id === id);
    return !!theme && (id === 'default' || (theme.kind === 'standard' && theme.requiresEntitlement === false)
      || ownsTheme(account, id, theme.campaignId || id));
  };
  return {
    get active() { return active; },
    reconcile(account) { return apply(allowed(preferred, account) ? preferred : 'default'); },
    activate(id, account) {
      if (!allowed(id, account)) return false;
      preferred = id;
      try { storage.setItem('onda:collection-theme', id); } catch { }
      apply(id); return true;
    },
    preview(account, id = INTERBUS_THEME) { if (!account.development || !themes.some(theme => theme.id === id)) return false; apply(id); return true; }
  };
}
