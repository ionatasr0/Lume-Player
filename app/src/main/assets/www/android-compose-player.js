// Explicit, reversible presentation opt-in. No audio ownership or copied playback state.
export function composePlayerEnabled(win=globalThis){
  try{return win.OndaAndroid?.composePlayerAvailable?.()===true&&win.localStorage.getItem('onda:compose-player')==='1';}catch{return false;}
}
export function setupComposePlayer({doc=document,win=window}={}){
  if(!win.OndaAndroid?.composePlayerAvailable?.())return;
  const section=doc.getElementById('settings-swipe')?.closest('.settings-section');if(!section)return;
  const row=doc.createElement('label');row.className='settings-row';
  row.innerHTML='<span><strong>Player em Compose · experimental</strong><small>Use o player nativo. Desative para voltar ao player original. O modo vinil continua no player original.</small></span><input type="checkbox" role="switch" id="settings-compose-player">';
  const toggle=row.querySelector('input');toggle.checked=composePlayerEnabled(win);
  toggle.onchange=()=>{try{win.localStorage.setItem('onda:compose-player',toggle.checked?'1':'0');}catch{toggle.checked=false;}};
  section.append(row);
}
