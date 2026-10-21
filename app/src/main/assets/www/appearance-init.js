(()=>{try{const settings=JSON.parse(localStorage.getItem('onda:settings')||'{}');
  // 0.200: quem ainda não escolheu na versão nova passa a seguir o tema do celular.
  let theme=settings.themeVersion!==2&&(!settings.theme||settings.theme==='dark')?'auto':settings.theme;
  if(theme==='auto'){let system='';try{system=window.OndaAndroid&&window.OndaAndroid.systemTheme&&window.OndaAndroid.systemTheme();}catch{}
    if(system!=='light'&&system!=='dark')system=window.matchMedia&&window.matchMedia('(prefers-color-scheme: light)').matches?'light':'dark';theme=system;}
  document.documentElement.dataset.theme=['light','amoled'].includes(theme)?theme:'dark';document.documentElement.dataset.glass=String(settings.glass===true);}catch{}try{if(localStorage.getItem('onda:identify-dismissed')==='1')document.documentElement.dataset.identifyDismissed='true';}catch{}})();
