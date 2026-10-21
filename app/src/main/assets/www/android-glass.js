// Onda Glass: passa a capa atual para o fundo desfocado do player (variável CSS --onda-art).
// Só observa o atributo src da capa; não toca no player, na fila nem no áudio.
const art=document.getElementById('expanded-art');
const root=document.documentElement;
function sync(){
  const src=art?.getAttribute('src');
  if(!src){root.style.removeProperty('--onda-art');return;}
  const url=new URL(src,location.href).href;
  root.style.setProperty('--onda-art',`url("${url.replace(/["\\\n]/g,'')}")`);
}
if(art){sync();new MutationObserver(sync).observe(art,{attributes:true,attributeFilter:['src']});}
