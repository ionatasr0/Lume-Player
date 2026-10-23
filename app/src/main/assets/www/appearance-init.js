// Script síncrono anterior aos estilos: evita um quadro com o tema errado na abertura.
(()=>{
  const root=document.documentElement;
  root.dataset.theme='dark';root.dataset.glass='false';
  try{
    const settings=JSON.parse(localStorage.getItem('onda:settings')||'{}')||{};
    let theme=settings.theme;
    if(theme==='auto'){
      let system='';try{system=window.OndaAndroid?.systemTheme?.();}catch{}
      theme=system==='light'||system==='dark'?system:window.matchMedia?.('(prefers-color-scheme: light)').matches?'light':'dark';
    }
    root.dataset.theme=['dark','classic','light'].includes(theme)?theme:'dark';
    root.dataset.glass=String(settings.glass===true);
  }catch{}
  try{if(localStorage.getItem('onda:identify-dismissed')==='1')root.dataset.identifyDismissed='true';}catch{}
})();
