// Onda 2026 — entrada dos ícones: depois da abertura (ou ao abrir sem ela), o Início e a barra
// aparecem em cascata. Só transform/opacity pela Web Animations API; nada muda de layout.

const EASE='cubic-bezier(.2,.8,.2,1)';
const visible=el=>{if(!el||el.hidden)return false;const r=el.getBoundingClientRect();return r.width>0&&r.height>0&&r.top<(globalThis.innerHeight||800)&&r.bottom>0;};

/** Anima em sequência o que está na tela: blocos do Início e os ícones da barra. Devolve quantos animou. */
export function cascadeIn({doc=document,step=45,limit=10}={}){
  const blocks=[...doc.querySelectorAll('#home-screen>header,#home-cards>*,#home-screen>section,#home-screen>div')].filter(visible).slice(0,limit);
  const icons=[...doc.querySelectorAll('.section-navigation>button')].filter(visible);
  let i=0;
  for(const el of blocks)el.animate?.([{opacity:0,transform:'translateY(12px) scale(.97)'},{opacity:1,transform:'none'}],{duration:460,delay:(i++)*step,easing:EASE,fill:'backwards'});
  icons.forEach((el,k)=>el.animate?.([{opacity:0,transform:'translateY(8px) scale(.6)'},{opacity:1,offset:.6},{opacity:1,transform:'none'}],{duration:460,delay:(Math.min(i,4)+k)*step,easing:EASE,fill:'backwards'}));
  return blocks.length+icons.length;
}
