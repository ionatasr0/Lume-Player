import {bindCardLiquidMotion} from './card-liquid-motion.js';
// Onda 0.14.2.4 — desenhos animados dos cartões do Início.
// Labs: frasco com notas musicais borbulhando. Sua Onda: fone boiando numa onda, com notas subindo.
// Só SVG + CSS (transform/opacity): leve, sem rede, para quando o cartão sai da tela e respeita "Animações".

/** Nota musical (colcheia) com cabeça, haste e bandeirinha. `d` = atraso da animação em segundos. */
export function note(x,y,{d=0,s=1,cls='card-note',double=false}={}){
  const head=`<ellipse cx="0" cy="0" rx="4.6" ry="3.5" transform="rotate(-20)"/>`;
  const body=double
    ?`${head}<ellipse cx="11" cy="-3" rx="4.6" ry="3.5" transform="rotate(-20 11 -3)"/><path d="M4 -1V-17L15 -20V-4" fill="none"/><path d="M4 -17L15 -20V-16L4 -13Z"/>`
    :`${head}<path d="M4 -1V-17" fill="none"/><path d="M4 -17c4 1 7 4 6 9c-1-3-3-4-6-4Z"/>`;
  return `<g class="${cls}" style="--d:${d}s;--x:${x}px;--y:${y}px;--s:${s}"><g class="card-note-body">${body}</g></g>`;
}

export function labsArt(){
  const bubbles=[[62,112,3,0],[74,118,2.2,.9],[84,108,2.8,1.7],[70,104,1.8,2.4],[90,116,2.4,.4],[66,96,2,1.3]]
    .map(([x,y,r,d])=>`<circle class="lab-bubble" cx="${x}" cy="${y}" r="${r}" style="--d:${d}s"/>`).join('');
  const notes=[note(70,38,{d:0}),note(86,40,{d:1.1,s:.85,double:true}),note(64,40,{d:2.2,s:.75}),note(80,36,{d:3.1,s:.9})].join('');
  return `<svg class="card-art labs-art" viewBox="0 0 160 140" aria-hidden="true" focusable="false">
    <defs><clipPath id="lab-flask-clip"><path d="M66 46h28v20l26 44a10 10 0 0 1-9 15H49a10 10 0 0 1-9-15l26-44Z"/></clipPath></defs>
    <ellipse class="lab-glow" cx="80" cy="112" rx="52" ry="16"/>
    <g clip-path="url(#lab-flask-clip)">
      <g class="lab-surface"><g class="lab-liquid"><path d="M10 92q15-6 30 0t30 0t30 0t30 0t30 0t30 0t30 0V140H10Z"/></g>
      ${bubbles}</g>
    </g>
    <path class="lab-flask" d="M66 46h28v20l26 44a10 10 0 0 1-9 15H49a10 10 0 0 1-9-15l26-44Z"/>
    <path class="lab-flask" d="M62 46h36"/>
    <path class="lab-shine" d="M52 108l14-24"/>
    ${notes}
  </svg>`;
}

/** Compact V2 flask; deliberately static, without glow, blur or continuous animation. */
export function compactLabsArt(){
  return `<svg class="v2-labs-flask" width="76" height="84" viewBox="0 0 100 110" aria-hidden="true" focusable="false">
    <path class="v2-labs-liquid" d="M27 68Q38 61 50 68T73 68L82 92Q85 99 76 99H24Q15 99 18 92Z"/>
    <g class="v2-labs-bubbles"><circle cx="44" cy="82" r="3"/><circle cx="56" cy="76" r="4"/><circle cx="38" cy="90" r="2"/></g>
    <path class="v2-labs-glass" d="M34 8H66M40 8V42L16 92Q12 102 24 102H76Q88 102 84 92L60 42V8"/>
  </svg>`;
}

export function ondaArt(){
  // A onda atravessa o cartão inteiro (dois períodos a mais à direita): desliza um período e recomeça, sem emenda.
  const wave=(y,amp)=>`M0 ${y}`+Array.from({length:12},(_,i)=>`q20 ${i%2?amp:-amp} 40 0`).join('')+`V160H0Z`;
  const notes=[note(282,62,{d:.3,cls:'card-note onda-note'}),note(304,58,{d:1.5,s:.8,double:true,cls:'card-note onda-note'}),note(266,66,{d:2.6,s:.75,cls:'card-note onda-note'})].join('');
  return `<svg class="card-art onda-art" viewBox="0 0 360 150" preserveAspectRatio="xMaxYMax meet" aria-hidden="true" focusable="false">
    <g class="onda-surface"><g class="onda-wave onda-wave-back"><path d="${wave(122,8)}"/></g>
    <g class="onda-float">
      <g class="onda-phones">
        <path class="onda-band" d="M268 104v-8a22 22 0 0 1 44 0v8"/>
        <rect class="onda-cup" x="261" y="98" width="13" height="22" rx="6"/>
        <rect class="onda-cup" x="306" y="98" width="13" height="22" rx="6"/>
      </g>
    </g>
    <g class="onda-wave onda-wave-front"><path d="${wave(130,6)}"/></g></g>
    ${notes}
  </svg>`;
}

/** Pausa as animações dos cartões fora da tela (economia de bateria). */
export function watchCardArt(root,doc=document){
  if(!root)return null;
  bindCardLiquidMotion(root,{doc});
  if(typeof IntersectionObserver!=='function')return null;
  const observer=new IntersectionObserver(entries=>{for(const e of entries)e.target.classList.toggle('is-idle',!e.isIntersecting);},{threshold:.15});
  const scan=()=>root.querySelectorAll('.card-art').forEach(svg=>{if(!svg.dataset.watched){svg.dataset.watched='1';observer.observe(svg);}});
  new MutationObserver(scan).observe(root,{childList:true,subtree:true});scan();
  return observer;
}
