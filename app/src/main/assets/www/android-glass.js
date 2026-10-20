// Fundo dinâmico do player: passa a capa atual para a camada desfocada (variável CSS --onda-art).
// Só observa o atributo src da capa; não toca no player, na fila nem no áudio.
// 0.14.1: ao trocar de faixa com o player aberto, a capa desfocada some (0,2 s) e volta com a nova (0,38 s).
const art=document.getElementById('expanded-art');
const panel=document.getElementById('expanded-player');
const root=document.documentElement;
let timer=null,current='';
const reduced=()=>matchMedia('(prefers-reduced-motion: reduce)').matches||document.body.classList.contains('reduce-motion');
function apply(value){if(value)root.style.setProperty('--onda-art',value);else root.style.removeProperty('--onda-art');current=value;}
function sync(){
  const src=art?.getAttribute('src');
  const next=src?`url("${new URL(src,location.href).href.replace(/["\\\n]/g,'')}")`:'';
  if(next===current)return;
  clearTimeout(timer);
  const visible=panel?.classList.contains('is-expanded')&&!document.hidden&&root.dataset.dynamicBg!=='off';
  if(!visible||!current||reduced()){panel&&delete panel.dataset.artFading;apply(next);return;}
  panel.dataset.artFading='true';
  timer=setTimeout(()=>{apply(next);requestAnimationFrame(()=>{delete panel.dataset.artFading;});},200);
}
if(art){sync();new MutationObserver(sync).observe(art,{attributes:true,attributeFilter:['src']});}
