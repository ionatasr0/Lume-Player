// Android shell geometry only: no music state, artwork, progress or transport is rendered here.
export function setupNativePlayerChrome({getConfig,win=window,doc=document}={}){
 const bridge=win.OndaAndroid||globalThis.OndaAndroid;if(!bridge?.nativePlayerChromeAvailable?.())return null;
 let frame=0,last='';
 win.__ondaNativeMiniCollapsed=value=>{doc.body.classList.toggle('native-mini-collapsed',!!value);schedule();};
 function publish(){frame=0;const config=getConfig();doc.body.classList.toggle('native-player-chrome',!config.video);const bar=doc.getElementById('player-bar');if(bar)bar.inert=!config.video;
  const nav=doc.getElementById('onda-navigation')?.getBoundingClientRect();const parent=bar?.offsetParent;const anchor=parent?.getBoundingClientRect();const measured=parent&&bar.offsetWidth>0?{left:anchor.left+bar.offsetLeft,top:anchor.top+bar.offsetTop,width:bar.offsetWidth,height:bar.offsetHeight}:bar?.getBoundingClientRect();
  const rect=measured?.width>80&&measured?.height>20?{x:measured.left,y:measured.top,width:measured.width,height:measured.height}:{x:12,y:(nav?.top||win.innerHeight-16)-76,width:win.innerWidth-24,height:64};
  const active=!!config.hasTrack&&!config.video&&doc.body.dataset.homeStyle!=='resumido'&&!doc.hidden&&!doc.querySelector('dialog[open],#expanded-player.is-expanded');
  const value=JSON.stringify({...config,active,rect,scale:win.devicePixelRatio||1});if(value!==last){last=value;bridge.nativePlayerChrome(value);}
 }
 function schedule(){if(!frame)frame=win.requestAnimationFrame(publish);}
 // Fluidez: inline style changes elsewhere (progress, waves, cards) don't move the miniplayer; only its own area does.
 const relevant=r=>r.attributeName!=='style'||r.target===doc.body||r.target.id==='player-bar'||r.target.id==='onda-navigation'||r.target.contains?.(doc.getElementById('player-bar'));
 const observer=new win.MutationObserver(records=>{if(records.some(relevant))schedule();});observer.observe(doc.documentElement,{attributes:true,attributeFilter:['data-theme']});observer.observe(doc.body,{subtree:true,attributes:true,attributeFilter:['class','style','hidden','open','data-section','data-theme','data-home-style']});
 const resize=win.ResizeObserver?new win.ResizeObserver(schedule):null;for(const id of ['player-bar','onda-navigation']){const element=doc.getElementById(id);if(element)resize?.observe(element);}
 for(const event of ['resize','orientationchange','visibilitychange','pageshow','scroll','transitionend','animationend','onda-native-chrome'])win.addEventListener(event,schedule,{passive:true});
 schedule();return{refresh:schedule,destroy(){observer.disconnect();resize?.disconnect();win.cancelAnimationFrame(frame);for(const event of ['resize','orientationchange','visibilitychange','pageshow','scroll','transitionend','animationend','onda-native-chrome'])win.removeEventListener(event,schedule);}};
}
