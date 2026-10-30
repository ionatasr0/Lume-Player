// Onda 0.14.15.2 — a abertura começa no primeiro quadro, antes do app terminar de carregar por trás.
// Só abre o diálogo; o tempo, a saída e o "pular" ficam com android-launch.js.
(()=>{try{
  if(globalThis.OndaAndroid?.nativeLaunchAvailable?.()){
    document.documentElement.classList.add('native-launch');
    const settings=JSON.parse(localStorage.getItem('onda:settings')||'{}');
    globalThis.OndaAndroid.nativeLaunchConfigure(settings.animations!==false,settings.launchAnimation!==false,!!globalThis.matchMedia?.('(prefers-reduced-motion: reduce)').matches);
    return;
  }
  const dialog=document.getElementById('launch-intro');if(!dialog||typeof dialog.showModal!=='function'||document.hidden)return;
  const settings=JSON.parse(localStorage.getItem('onda:settings')||'{}');
  if(settings.animations===false||settings.launchAnimation===false||(window.matchMedia&&window.matchMedia('(prefers-reduced-motion: reduce)').matches))return;
  dialog.hidden=false;dialog.showModal();window.__ondaLaunchStartedAt=performance.now();
}catch{}})();

