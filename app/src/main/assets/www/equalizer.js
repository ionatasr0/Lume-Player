// Shared, versioned contract for the web/native ten-band processors.
export const EQ_FREQUENCIES=Object.freeze([31,63,125,250,500,1000,2000,4000,8000,16000]);
export function cleanEqualizer(value={}){
  value=value&&typeof value==='object'?value:{};
  return {version:1,enabled:value.enabled===true,gains:EQ_FREQUENCIES.map((_,index)=>{
    const gain=Number(value.gains?.[index]);return Number.isFinite(gain)?Math.max(-12,Math.min(12,gain)):0;
  })};
}
export const frequencyLabel=value=>value>=1000?`${value/1000}k`:`${value}`;
