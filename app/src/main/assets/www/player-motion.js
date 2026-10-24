export function classifySwipe({dx,dy,elapsed=400,expanded=false,velocity=null,threshold=72}) {
  if(!Number.isFinite(dx)||!Number.isFinite(dy)||Math.abs(dy)<28||Math.abs(dy)<Math.abs(dx)*1.35)return null;
  const distance=Math.abs(dy),speed=velocity===null?distance/Math.max(1,elapsed):Math.sign(velocity)===Math.sign(dy)?Math.abs(velocity):0;
  if(distance<Math.max(28,threshold)&&speed<.5)return null;
  if(!expanded&&dy<0)return 'expand';
  if(expanded&&dy>0)return 'collapse';
  return null;
}

export function bindVerticalSwipe(surface,{isExpanded,onDrag,onEnd,onStart=()=>{},canStart=()=>true,threshold=()=>72}) {
  let gesture=null,suppressUntil=0;
  const blocked='input,select,textarea,video,a,button:not([data-toggle-view]),[data-no-player-swipe],[data-queue-drag]';
  function start(point,input){
    if(point.isPrimary===false||point.button>0||document.querySelector('dialog[open]')||!canStart(point))return;
    // WebView can cancel its PointerEvent stream when native scrolling starts.
    // A real touch stream owns the gesture until touchend/touchcancel instead.
    if(gesture&&!(input==='touch'&&gesture.input==='pointer'&&gesture.pointerType==='touch'))return;
    const handle=point.target.closest('[data-swipe-handle]'),zone=point.target.closest('[data-player-drag]');
    if(point.pointerType==='mouse'&&!handle&&!zone)return;
    if(!handle&&point.target.closest(blocked))return;
    gesture={input,pointerType:point.pointerType,id:point.pointerId,x:point.clientX,y:point.clientY,start:point.timeStamp,expanded:isExpanded(),dx:0,dy:0,dragging:false,horizontal:false,samples:[{y:point.clientY,time:point.timeStamp}]};
    onStart({expanded:gesture.expanded});
  }
  function sample(point){
    gesture.samples.push({y:point.clientY,time:point.timeStamp});
    while(gesture.samples.length>2&&point.timeStamp-gesture.samples[0].time>100)gesture.samples.shift();
  }
  function speed(){const samples=gesture.samples,first=samples[0],last=samples.at(-1);return (last.y-first.y)/Math.max(1,last.time-first.time);}
  function move(point,input,event){
    if(!gesture||gesture.input!==input||gesture.id!==point.pointerId)return;
    gesture.dx=point.clientX-gesture.x;gesture.dy=point.clientY-gesture.y;sample(point);
    if(!gesture.dragging&&Math.abs(gesture.dx)>10&&Math.abs(gesture.dx)>Math.abs(gesture.dy)*1.2)gesture.horizontal=true;
    if(gesture.horizontal)return;
    if(!gesture.dragging&&Math.abs(gesture.dy)>6&&Math.abs(gesture.dy)>Math.abs(gesture.dx)*1.2){
      if(gesture.expanded&&gesture.dy<0)return;
      gesture.dragging=true;
      if(input==='pointer')try{surface.setPointerCapture(point.pointerId);}catch{}
    }
    if(gesture.dragging){if(event.cancelable)event.preventDefault();onDrag({dy:gesture.dy,expanded:gesture.expanded,velocity:speed()});}
  }
  function finish(point,input,cancelled=false,event=null){
    if(!gesture||gesture.input!==input||gesture.id!==point.pointerId)return;
    if(Number.isFinite(point.clientY))sample(point);
    const velocity=speed(),previous=gesture;gesture=null;
    const dx=point.clientX-previous.x,dy=point.clientY-previous.y;
    const action=cancelled||previous.horizontal?null:classifySwipe({dx,dy,elapsed:point.timeStamp-previous.start,expanded:previous.expanded,velocity,threshold:threshold()});
    if(previous.dragging||action){suppressUntil=performance.now()+450;if(event?.cancelable)event.preventDefault();}
    onEnd({action,dy:Number.isFinite(dy)?dy:previous.dy,velocity,expanded:previous.expanded,dragging:previous.dragging,cancelled});
    if(input==='pointer')try{surface.releasePointerCapture(point.pointerId);}catch{}
  }
  surface.addEventListener('pointerdown',event=>start(event,'pointer'));
  surface.addEventListener('pointermove',event=>move(event,'pointer',event),{passive:false});
  surface.addEventListener('pointerup',event=>finish(event,'pointer',false,event));
  surface.addEventListener('pointercancel',event=>finish(event,'pointer',true));
  surface.addEventListener('lostpointercapture',event=>{if(gesture?.input==='pointer')finish({pointerId:event.pointerId,clientX:gesture.x,clientY:gesture.y,timeStamp:gesture.start},'pointer',true);});
  const point=(event,touch)=>({target:event.target,pointerType:'touch',pointerId:touch.identifier,clientX:touch.clientX,clientY:touch.clientY,timeStamp:event.timeStamp,button:0,isPrimary:true});
  surface.addEventListener('touchstart',event=>{
    if(event.touches.length!==1){if(gesture)finish({pointerId:gesture.id,clientX:gesture.x,clientY:gesture.y,timeStamp:event.timeStamp},gesture.input,true);return;}
    start(point(event,event.touches[0]),'touch');
  },{passive:true});
  surface.addEventListener('touchmove',event=>{
    if(gesture?.input!=='touch')return;
    const touch=[...event.touches].find(touch=>touch.identifier===gesture.id);if(touch)move(point(event,touch),'touch',event);
  },{passive:false});
  for(const name of ['touchend','touchcancel'])surface.addEventListener(name,event=>{
    if(gesture?.input!=='touch')return;
    const touch=[...event.changedTouches].find(touch=>touch.identifier===gesture.id);if(touch)finish(point(event,touch),'touch',name==='touchcancel',event);
  },{passive:false});
  surface.addEventListener('click',event=>{if(performance.now()<suppressUntil){event.preventDefault();event.stopImmediatePropagation();}},true);
}

export function sheetPull(dy,height=700){
  const distance=Math.max(0,dy),limit=Math.max(200,height);
  const offset=distance<=limit*.65?distance:limit*.65+(distance-limit*.65)*.35;
  const progress=Math.min(1,offset/limit);
  return {offset,progress,scale:1-progress*.035,radius:Math.min(30,progress*100)};
}

export function animateSheet(element,{opening=true,fromOffset=null,fromTransform=null,fromRadius=null,velocity=0,reduced=false}={}) {
  if(reduced||typeof element.animate!=='function')return null;
  const distance=Math.max(element.getBoundingClientRect().height+30,100);
  const from=fromOffset===null?opening?distance:0:Math.max(0,fromOffset);
  return element.animate([{transform:fromTransform||`translateY(${from}px)`,borderRadius:fromRadius||(from>0?'28px 28px 0 0':'0px'),opacity:opening&&fromOffset===null?.93:1},{transform:`translateY(${opening?0:distance}px)`,borderRadius:opening?'0px':'32px 32px 0 0',opacity:opening?1:.86}],{duration:opening?340:Math.max(180,300-Math.max(0,velocity)*65),easing:opening?'cubic-bezier(.18,1.06,.3,1)':'cubic-bezier(.3,0,.65,.4)',fill:'both'});
}
