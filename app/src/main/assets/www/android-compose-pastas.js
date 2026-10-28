// Shell geometry only. The folder graph, navigation, permissions and rendering live in Kotlin.
export function setupComposePastas({doc=document,win=window,bridge=win.OndaAndroid}={}){
 if(!bridge?.composePastasAvailable?.())return null;
 const screen=doc.getElementById('files-screen'),stage=doc.getElementById('navigation-swipe');if(!screen||!stage)return null;
 let frame=0,revision=0,last='',hidden=[];
 const restore=()=>{for(const n of hidden){n.style.visibility='';n.inert=false;}hidden=[];doc.body.classList.remove('compose-pastas-active');};
 win.__ondaPastasAck=(id,active)=>{if(id!==revision)return;if(doc.body.dataset.section==='folders'&&!doc.hidden){hidden=[doc.getElementById('library'),doc.getElementById('explorer-screen')].filter(Boolean);for(const n of hidden){n.style.visibility='hidden';n.inert=true;}doc.body.classList.toggle('compose-pastas-active',active);}else restore();};
 function publish(){frame=0;const visible=doc.body.dataset.section==='folders'&&!doc.hidden;const active=visible&&!doc.querySelector('dialog[open],#expanded-player.is-expanded,.queue-panel.open');let value={active,visible};
  if(active){const anchor=stage.getBoundingClientRect(),inset=parseFloat(win.getComputedStyle(stage.parentElement).paddingRight)||20;const left=anchor.left+stage.clientLeft+screen.offsetLeft-stage.scrollLeft,top=Math.max(0,anchor.top+stage.clientTop+screen.offsetTop-stage.scrollTop),x=Math.max(0,left-inset),right=Math.min(win.innerWidth,left+screen.offsetWidth+inset);
   const nav=doc.getElementById('onda-navigation')?.getBoundingClientRect(),mini=doc.getElementById('player-bar'),mr=mini?.getBoundingClientRect(),parent=mini?.offsetParent,mt=parent?parent.getBoundingClientRect().top+mini.offsetTop:mr?.top;
   let clearance=nav?.width>win.innerWidth*.4&&nav.top>top?nav.top:win.innerHeight;if(mr?.height>0&&mt>top&&!doc.body.classList.contains('native-mini-collapsed'))clearance=Math.min(clearance,mt);
   value={...value,rect:{x,y:top,width:right-x,height:win.innerHeight-top},scale:win.devicePixelRatio||1,contentInset:inset,bottomInset:Math.max(24,win.innerHeight-clearance+12),navigation:nav?{x:nav.x,y:nav.y,width:nav.width,height:nav.height}:null,motion:!!doc.getElementById('settings-animations')?.checked&&!win.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches,swipe:!!doc.getElementById('settings-swipe')?.checked,transition:win.__ondaNativeNavigation||null};
  }
  const raw=JSON.stringify(value);if(raw===last)return;last=raw;bridge.composePastasUpdate(JSON.stringify({...value,revision:++revision}));if(!visible)restore();
 }
 function schedule(){if(!frame)frame=win.requestAnimationFrame(publish);}
 const observer=new win.MutationObserver(schedule);observer.observe(doc.body,{subtree:true,childList:true,attributes:true,attributeFilter:['data-section','hidden','open','class']});
 const resize=typeof win.ResizeObserver==='function'?new win.ResizeObserver(schedule):null;resize?.observe(stage);
 win.addEventListener('resize',schedule);doc.addEventListener('visibilitychange',schedule);schedule();
 return {refresh:schedule,destroy(){observer.disconnect();resize?.disconnect();win.cancelAnimationFrame(frame);win.removeEventListener('resize',schedule);doc.removeEventListener('visibilitychange',schedule);restore();}};
}
