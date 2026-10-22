export const GRAPHIC_COUNTS=[10,16,31,64];
const basic=[31,63,125,250,500,1000,2000,4000,8000,16000];
const thirds=[20,25,31.5,40,50,63,80,100,125,160,200,250,315,400,500,630,800,1000,1250,1600,2000,2500,3150,4000,5000,6300,8000,10000,12500,16000,20000];
export const clamp=(v,min,max,fallback=0)=>Number.isFinite(Number(v))?Math.max(min,Math.min(max,Number(v))):fallback;
export const graphicFrequency=(count,i)=>count===10?basic[i]:count===31?thirds[i]:20*1000**(i/(count-1));
export const graphicQ=count=>count===10?1.4:1/(2*Math.sinh(Math.log(1000)/(2*(count-1))));
export function proConfig(value={}){
  value=value||{};
  const pro=value.pro===true;
  const count=pro&&GRAPHIC_COUNTS.includes(value.bandCount)?value.bandCount:16;
  const filters=pro&&Array.isArray(value.filters)?value.filters.slice(0,64).map(b=>({type:['peak','lowShelf','highShelf'].includes(b.type)?b.type:'peak',frequency:clamp(b.frequency,20,20000,1000),gain:clamp(b.gain,-24,24),q:clamp(b.q,.2,10,1),enabled:b.enabled!==false})):[];
  return {version:3,pro:true,effects:{reverb:clamp(pro?value.effects?.reverb:0,0,.5),crossfeed:clamp(pro?value.effects?.crossfeed:0,0,.6)},mode:pro&&value.mode==='parametric'?'parametric':'graphic',enabled:pro&&value.enabled===true,bandCount:count,
    gains:Array.from({length:count},(_,i)=>clamp(pro?value.gains?.[i]:0,-12,12)),filters,bassDb:clamp(pro?value.bassDb:0,0,6),preampDb:clamp(pro?value.preampDb:0,-24,12),experimental64:pro&&value.experimental64===true,preset:'custom'};
}
export function asParametric(config){
  return {...config,mode:'parametric',filters:config.gains.map((gain,i)=>({type:'peak',frequency:graphicFrequency(config.bandCount,i),gain,q:graphicQ(config.bandCount),enabled:true}))};
}
/** Magnitude (dB) of the same sections the native Pro cascade builds, for drawing only. Preamp excluded. */
export function proResponse(config,rate=48000,points=96){
  const sections=[],top=Math.min(20000,.45*rate);
  const peak=(f,g,q)=>{const w=2*Math.PI*f/rate,a=10**(g/40),c=Math.cos(w),al=Math.sin(w)/(2*q);return [1+al*a,-2*c,1-al*a,1+al/a,-2*c,1-al/a];};
  const shelf=(f,g,q,high)=>{const a=10**(g/40),w=2*Math.PI*f/rate,c=Math.cos(w),r=Math.sqrt(a)*Math.sin(w)/q;
    return high?[a*((a+1)+(a-1)*c+r),-2*a*((a-1)+(a+1)*c),a*((a+1)+(a-1)*c-r),(a+1)-(a-1)*c+r,2*((a-1)-(a+1)*c),(a+1)-(a-1)*c-r]
      :[a*((a+1)-(a-1)*c+r),2*a*((a-1)-(a+1)*c),a*((a+1)-(a-1)*c-r),(a+1)+(a-1)*c+r,-2*((a-1)+(a+1)*c),(a+1)+(a-1)*c-r];};
  const bands=config.mode==='parametric'?config.filters:config.gains.map((gain,i)=>({type:'peak',frequency:graphicFrequency(config.bandCount,i),gain,q:graphicQ(config.bandCount),enabled:true}));
  for(const b of bands){if(!b.enabled||!b.gain||b.frequency>.45*rate)continue;sections.push(b.type==='peak'?peak(b.frequency,b.gain,b.q):shelf(b.frequency,b.gain,b.q,b.type==='highShelf'));}
  if(config.bassDb>0){const a=10**(config.bassDb/40),w=2*Math.PI*Math.min(100,.2*rate)/rate,c=Math.cos(w),al=Math.sin(w)/2*Math.sqrt((a+1/a)*(1/.7-1)+2),r=2*Math.sqrt(a)*al;
    sections.push([a*((a+1)-(a-1)*c+r),2*a*((a-1)-(a+1)*c),a*((a+1)-(a-1)*c-r),(a+1)+(a-1)*c+r,-2*((a-1)+(a+1)*c),(a+1)+(a-1)*c-r]);}
  const out=[];
  for(let k=0;k<points;k++){
    const f=20*(top/20)**(k/(points-1)),w=2*Math.PI*f/rate,c1=Math.cos(w),s1=Math.sin(w),c2=Math.cos(2*w),s2=Math.sin(2*w);let db=0;
    for(const [b0,b1,b2,a0,a1,a2] of sections){const nr=b0+b1*c1+b2*c2,ni=b1*s1+b2*s2,dr=a0+a1*c1+a2*c2,di=a1*s1+a2*s2;db+=10*Math.log10((nr*nr+ni*ni)/(dr*dr+di*di));}
    out.push(db);
  }
  return out;
}
/** Short axis label that never wraps: 32, 126, 1,3k, 12,5k. */
export const shortHz=f=>f<1000?String(Math.round(f)):`${(Math.round(f/100)/10).toLocaleString('pt-BR')}k`;
/** SVG path pair (line, area) for a dB curve in a 320×84 box, ±12 dB visible. */
export function curvePaths(db){
  const n=db.length-1,pts=db.map((v,k)=>`${(k/n*320).toFixed(1)},${(42-Math.max(-12,Math.min(12,v))*3.4).toFixed(1)}`);
  return ['M'+pts.join('L'),'M0,42L'+pts.join('L')+'L320,42Z'];
}
