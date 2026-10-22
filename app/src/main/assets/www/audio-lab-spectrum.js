/** Radix-2 FFT; magnitude is channel-power average, so anti-phase stereo does not disappear. */
export function spectrum(samples,rate){
  const n=samples.length/2;if(n<2||(n&(n-1)))throw new Error('FFT exige potência de dois.');
  const power=new Float64Array(n/2+1);let windowSum=0;
  for(let channel=0;channel<2;channel++){
    const re=new Float64Array(n),im=new Float64Array(n);
    for(let i=0;i<n;i++){const w=.5-.5*Math.cos(2*Math.PI*i/(n-1));re[i]=samples[2*i+channel]/32768*w;if(channel===0)windowSum+=w;}
    for(let i=1,j=0;i<n;i++){let bit=n>>1;for(;j&bit;bit>>=1)j^=bit;j^=bit;if(i<j)[re[i],re[j]]=[re[j],re[i]];}
    for(let length=2;length<=n;length*=2){const angle=-2*Math.PI/length,cr=Math.cos(angle),ci=Math.sin(angle);
      for(let start=0;start<n;start+=length){let wr=1,wi=0;
        for(let k=0;k<length/2;k++){const a=start+k,b=a+length/2,tr=wr*re[b]-wi*im[b],ti=wr*im[b]+wi*re[b];re[b]=re[a]-tr;im[b]=im[a]-ti;re[a]+=tr;im[a]+=ti;const r=wr*cr-wi*ci;wi=wr*ci+wi*cr;wr=r;}
      }
    }
    for(let i=0;i<power.length;i++){const scale=(i===0||i===n/2?1:2)/windowSum;power[i]+=(re[i]**2+im[i]**2)*scale**2/2;}
  }
  return {rate,size:n,db:Float32Array.from(power,p=>Math.max(-120,10*Math.log10(Math.max(1e-12,p))))};
}
