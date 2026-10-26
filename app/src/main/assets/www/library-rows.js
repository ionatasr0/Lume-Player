/** Reconcile the visible prefix by stable identity. Unchanged rows retain focus, images and gestures. */
export function reconcileLibraryRows(target,items,render){
 const old=new Map([...target.children].map(node=>[node.dataset.track,node]));
 const wanted=[];
 for(let i=0;i<items.length;i++){
  const item=items[i],html=render(item,i),previous=old.get(String(item.id));
  let node=previous;
  if(!node||node.__ondaRowHtml!==html){
   const template=target.ownerDocument.createElement('template');template.innerHTML=html;
   node=template.content.firstElementChild;node.__ondaRowHtml=html;
  }
  wanted.push(node);
 }
 const keep=new Set(wanted);
 for(const node of [...target.children])if(!keep.has(node))node.remove();
 for(let i=0;i<wanted.length;i++)if(target.children[i]!==wanted[i])target.insertBefore(wanted[i],target.children[i]||null);
}

export function appendLibraryRows(target,items,render,start){
 const fragment=target.ownerDocument.createDocumentFragment();
 for(let i=0;i<items.length;i++){
  const html=render(items[i],start+i),template=target.ownerDocument.createElement('template');
  template.innerHTML=html;const node=template.content.firstElementChild;node.__ondaRowHtml=html;fragment.append(node);
 }
 target.append(fragment);
}
