import {totalDuration} from './android-folders.js';
export const menuIcon=name=>`<svg aria-hidden="true"><use href="#i-${name}"/></svg>`;
export const menuEscape=value=>String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
export function closeOnBackdrop(dialog){dialog.addEventListener('click',e=>{if(e.target!==dialog)return;const r=dialog.getBoundingClientRect();if(e.clientX<r.left||e.clientX>r.right||e.clientY<r.top||e.clientY>r.bottom)dialog.close();});}
export function showMenuDetails(title,rows,doc=globalThis.document){
 let d=doc.getElementById('v2-menu-details');if(!d){d=doc.createElement('dialog');d.id='v2-menu-details';d.className='v2-action-details';d.setAttribute('aria-labelledby','v2-menu-details-title');doc.body.append(d);closeOnBackdrop(d);}
 d.innerHTML=`<div class="dialog-heading"><h2 id="v2-menu-details-title">${menuEscape(title)}</h2><button type="button" class="icon-button" aria-label="Fechar detalhes">${menuIcon('close')}</button></div><dl>${rows.filter(([,v])=>v!==undefined&&v!==null&&v!=='').map(([k,v])=>`<dt>${menuEscape(k)}</dt><dd>${menuEscape(v)}</dd>`).join('')}</dl>`;
 d.querySelector('button').onclick=()=>d.close();d.showModal();return d;
}
export function setupFolderMenu({doc=globalThis.document,describe,onAction,notify=()=>{}}={}){
 const d=doc.createElement('dialog');d.id='folder-action-menu';d.className='v2-action-menu';d.setAttribute('aria-labelledby','folder-action-title');doc.body.append(d);closeOnBackdrop(d);
 let folder=null,serial=0,busy=false;
 const action=(id,label,ico)=>`<button type="button" data-folder-menu-action="${id}">${menuIcon(ico)}<span>${label}</span></button>`;
 function render(){
  const tracks=folder.tracks||[],star=!!folder.favorite,pin=!!folder.pinned;
  d.innerHTML=`<section class="v2-folder-preview"><div class="v2-folder-heading"><div><h2 id="folder-action-title">${menuEscape(folder.name)}</h2><p>${tracks.length} faixas${totalDuration(tracks)?' · '+menuEscape(totalDuration(tracks)):''}${folder.path?' · '+menuEscape(folder.path):''}</p></div><strong>${tracks.length}</strong></div><ul class="v2-folder-peek">${tracks.slice(0,3).map(t=>`<li>${t.artwork?`<img src="${menuEscape(t.artwork)}" alt="">`:`<span class="v2-peek-placeholder">${menuIcon('music')}</span>`}<strong>${menuEscape(t.title||t.name)}</strong><small>${menuEscape(t.artist||'Artista desconhecido')}</small></li>`).join('')}</ul></section><div class="v2-menu-quick v2-folder-quick">${action('play','Tocar','play')}${action('shuffle','Aleatório','shuffle')}</div><div class="v2-menu-list">${action('next','Tocar a seguir','queue-next')}${action('queue','Adicionar ao fim da fila','queue-end')}${action('favorite',star?'Tirar da biblioteca':'Adicionar à biblioteca','star')}${action('pin',pin?'Desafixar da Início':'Fixar na Início','pin')}${action('details','Detalhes da pasta','info')}</div><button type="button" class="v2-menu-close" data-folder-menu-action="close">Fechar</button>`;
  const fav=d.querySelector('[data-folder-menu-action=favorite]');fav.setAttribute('aria-pressed',String(star));fav.classList.toggle('is-favorite',star);if(star)fav.insertAdjacentHTML('beforeend','<small>as faixas ficam</small>');
  d.querySelector('[data-folder-menu-action=pin]').setAttribute('aria-pressed',String(pin));
  for(const id of ['play','shuffle','next','queue'])d.querySelector(`[data-folder-menu-action=${id}]`).disabled=!tracks.length;
 }
 async function open(value){
  const ticket=++serial;folder={...value,tracks:value.tracks||[]};render();if(!d.open)d.showModal();
  d.setAttribute('aria-busy','true');for(const b of d.querySelectorAll('button:not([data-folder-menu-action=close])'))b.disabled=true;
  try{const full=await describe(value);if(ticket!==serial||!d.open)return;folder={...folder,...full};render();}
  catch(e){if(ticket===serial&&d.open){notify(e.message||'Não foi possível ler a pasta.');d.close();}}
  finally{if(ticket===serial)d.setAttribute('aria-busy','false');}
 }
 d.addEventListener('close',()=>{serial++;folder=null;});
 d.addEventListener('click',async e=>{
  const b=e.target.closest('[data-folder-menu-action]');if(!b||busy)return;const a=b.dataset.folderMenuAction;
  if(a==='close'){d.close();return;}if(!folder)return;
  if(a==='details'){showMenuDetails('Detalhes da pasta',[['Nome',folder.name],['Caminho',folder.path],['Faixas',folder.tracks.length],['Duração',totalDuration(folder.tracks)]],doc);return;}
  busy=true;const ticket=serial;d.setAttribute('aria-busy','true');for(const button of d.querySelectorAll('button'))button.disabled=true;
  try{const result=await onAction(a,folder);if(ticket!==serial)return;if(a==='favorite'||a==='pin'){Object.assign(folder,result);render();}else d.close();}
  catch(err){notify(err.message||'Não foi possível concluir esta ação.');if(ticket===serial)render();}
  finally{busy=false;if(ticket===serial){d.setAttribute('aria-busy','false');d.querySelector('[data-folder-menu-action=close]').disabled=false;}}
 });
 return {open,dialog:d};
}
