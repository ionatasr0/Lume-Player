import {graphicFrequency,clamp} from './audio-lab-pro-config.js';
/** Gestures alter actual filter parameters. Numeric cards remain the accessible frequency/Q alternative. */
export function bindCurveEditor({svg,getConfig,getRate,edited,commit}){
  const ns='http://www.w3.org/2000/svg',group=document.createElementNS(ns,'g');group.dataset.proHandles='';svg.append(group);
  svg.removeAttribute('aria-hidden');svg.setAttribute('role','group');svg.setAttribute('aria-label','Curva de equalização: arraste os pontos ou use as setas.');
  let drag=-1,signature='';
  function bands(){const c=getConfig();return c.mode==='graphic'?c.gains.map((gain,i)=>({frequency:graphicFrequency(c.bandCount,i),gain,enabled:true})):c.filters;}
  function update(){const list=bands(),c=getConfig(),key=c.mode+list.length;
    if(signature!==key){group.replaceChildren();signature=key;list.forEach((b,i)=>{const dot=document.createElementNS(ns,'circle');dot.dataset.handle=i;dot.setAttribute('r','4');dot.setAttribute('tabindex','0');dot.setAttribute('role','slider');dot.setAttribute('aria-valuemin',c.mode==='graphic'?'-12':'-24');dot.setAttribute('aria-valuemax',c.mode==='graphic'?'12':'24');group.append(dot);});}
    const top=Math.min(20000,.45*getRate());
    for(let i=0;i<list.length;i++){const b=list[i],dot=group.children[i];dot.style.display=b.frequency>top?'none':'';dot.dataset.off=String(!b.enabled);
      dot.setAttribute('cx',320*Math.log(b.frequency/20)/Math.log(top/20));dot.setAttribute('cy',42-clamp(b.gain,-12,12)*3.4);dot.setAttribute('aria-label',`Filtro ${i+1}, ${Math.round(b.frequency)} Hz, ganho em dB`);dot.setAttribute('aria-valuenow',b.gain);}
  }
  function set(index,gain,frequency){const c=getConfig();if(c.mode==='graphic')c.gains[index]=clamp(gain,-12,12);else{c.filters[index].gain=clamp(gain,-24,24);if(frequency!==undefined)c.filters[index].frequency=frequency;}edited(index);}
  const down=e=>{const dot=e.target.closest?.('[data-handle]');if(!dot)return;drag=Number(dot.dataset.handle);svg.setPointerCapture?.(e.pointerId);e.preventDefault();};
  const move=e=>{if(drag<0)return;const rect=svg.getBoundingClientRect();if(!rect.width||!rect.height)return;const x=clamp((e.clientX-rect.left)/rect.width,0,1),y=clamp((e.clientY-rect.top)/rect.height,0,1),top=Math.min(20000,.45*getRate());set(drag,Math.round(((42-y*84)/3.4)*2)/2,20*(top/20)**x);};
  const up=()=>{if(drag>=0){drag=-1;commit();}};
  const key=e=>{const dot=e.target.closest?.('[data-handle]');if(!dot||!['ArrowUp','ArrowDown','ArrowLeft','ArrowRight'].includes(e.key))return;e.preventDefault();const i=Number(dot.dataset.handle),b=bands()[i];if(e.key==='ArrowUp'||e.key==='ArrowDown')set(i,b.gain+(e.key==='ArrowUp'?.5:-.5));else if(getConfig().mode==='parametric')set(i,b.gain,clamp(b.frequency*(e.key==='ArrowRight'?1.03:1/1.03),20,Math.min(20000,.45*getRate())));commit();};
  svg.addEventListener('pointerdown',down);svg.addEventListener('pointermove',move);svg.addEventListener('pointerup',up);svg.addEventListener('pointercancel',up);svg.addEventListener('lostpointercapture',up);svg.addEventListener('keydown',key);update();return {update};
}
