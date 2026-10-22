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
  return {version:2,pro:true,mode:pro&&value.mode==='parametric'?'parametric':'graphic',enabled:pro&&value.enabled===true,bandCount:count,
    gains:Array.from({length:count},(_,i)=>clamp(pro?value.gains?.[i]:0,-12,12)),filters,bassDb:clamp(pro?value.bassDb:0,0,6),preampDb:clamp(pro?value.preampDb:0,-24,12),experimental64:pro&&value.experimental64===true,preset:'custom'};
}
export function asParametric(config){
  return {...config,mode:'parametric',filters:config.gains.map((gain,i)=>({type:'peak',frequency:graphicFrequency(config.bandCount,i),gain,q:graphicQ(config.bandCount),enabled:true}))};
}
