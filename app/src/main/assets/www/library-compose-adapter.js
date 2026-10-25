// Presentation/data bridge only. New UI and decisions live in Kotlin/Compose.
export function setupLibraryCompose({getModel,onAction,native=globalThis.OndaAndroid,doc=document}){
  if(typeof native?.libraryOverview!=='function')return {refresh(){},mode(){}};
  let frame=0,last='',closed=false;
  function refresh(){if(closed||frame)return;frame=requestAnimationFrame(()=>{
    frame=0;const model=getModel(),placeholder=doc.getElementById('library-collection');
    const active=model.visible&&!doc.hidden&&!doc.querySelector('dialog[open]');
    if(active){
      placeholder.classList.add('is-compose-placeholder');
      const top=placeholder.getBoundingClientRect().top,bottom=Math.min(innerHeight,...[...doc.querySelectorAll('#onda-navigation,.bottom-nav,#player-bar:not([hidden])')].map(n=>n.getBoundingClientRect()).filter(r=>r.width&&r.height&&r.top>top).map(r=>r.top));
      placeholder.style.height=`${Math.max(150,bottom-top-8)}px`;
    }else placeholder?.classList.remove('is-compose-placeholder');
    const rect=placeholder?.getBoundingClientRect();
    const payload=active&&rect?{...model,visible:true,viewport:innerWidth,rect:{left:rect.left,top:Math.max(0,rect.top),width:rect.width,height:Math.max(1,Math.min(rect.bottom,innerHeight)-Math.max(0,rect.top))}}:{visible:false};
    const serialized=JSON.stringify(payload);if(last!==serialized){last=serialized;native.libraryOverview(serialized);}
  });}
  globalThis.__ondaIntegratedEvent=event=>{onAction(event);refresh();};
  const observer=new MutationObserver(refresh);observer.observe(doc.body,{attributes:true,attributeFilter:['class','data-section']});
  observer.observe(doc.documentElement,{attributes:true,attributeFilter:['data-theme']});
  for(const dialog of doc.querySelectorAll('dialog'))observer.observe(dialog,{attributes:true,attributeFilter:['open']});
  addEventListener('resize',refresh);addEventListener('scroll',refresh,{passive:true});doc.addEventListener('visibilitychange',refresh);
  refresh();return {refresh,mode:()=>native.showLibraryMode(doc.documentElement.dataset.theme||'dark'),destroy(){closed=true;observer.disconnect();native.libraryOverview('{"visible":false}');}};
}
