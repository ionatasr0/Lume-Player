// This Android development build always uses its migrated music player.
// Browser-only builds have no native capability; no persisted activation preference is consulted.
export function composePlayerEnabled(win=globalThis){
  return win.OndaAndroid?.composePlayerAvailable?.()===true;
}
