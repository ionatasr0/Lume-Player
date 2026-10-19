const order=['player','queue'];

// Native scrolling supplies momentum and snap; buttons expose the same pages on PC.
export function setupPlayerPages({viewport,pages,buttons,motionEnabled=()=>true,onChange=()=>{}}){
  let active='player',requested=null;
  function render(){
    for(const id of order){
      const selected=id===active;
      pages[id].inert=!selected;pages[id].setAttribute('aria-hidden',String(!selected));
      for(const button of buttons.filter(button=>button.dataset.playerPage===id)){
        button.classList.toggle('active',selected);
        if(button.getAttribute('role')==='tab'){button.setAttribute('aria-selected',String(selected));button.tabIndex=selected?0:-1;}
      }
    }
    onChange(active);
  }
  function show(id,{animate=true,focus=false}={}){
    if(!order.includes(id))return false;
    const changed=active!==id,hiddenFocus=changed&&pages[active].contains?.(globalThis.document?.activeElement);
    active=id;requested=id;render();
    const left=order.indexOf(id)*viewport.clientWidth;
    if(typeof viewport.scrollTo==='function')viewport.scrollTo({left,top:0,behavior:animate&&motionEnabled()?'smooth':'instant'});
    else viewport.scrollLeft=left;
    if(focus||hiddenFocus)buttons.find(button=>button.dataset.playerPage===id&&button.getAttribute('role')==='tab')?.focus({preventScroll:true});
    return changed;
  }
  viewport.addEventListener('scroll',()=>{
    const width=viewport.clientWidth;if(!width)return;
    const index=Math.max(0,Math.min(1,Math.round(viewport.scrollLeft/width)));
    if(Math.abs(viewport.scrollLeft-index*width)>2)return;
    if(requested&&order[index]!==requested)return;
    requested=null;
    if(active!==order[index]){active=order[index];render();}
  },{passive:true});
  viewport.addEventListener('pointerdown',()=>{requested=null;},{passive:true});
  viewport.addEventListener('touchstart',()=>{requested=null;},{passive:true});
  for(const button of buttons){
    button.addEventListener('click',()=>show(button.dataset.playerPage));
    if(button.getAttribute('role')==='tab')button.addEventListener('keydown',event=>{
      if(!['ArrowLeft','ArrowRight','Home','End'].includes(event.key))return;
      event.preventDefault();event.stopPropagation();
      const index=event.key==='Home'?0:event.key==='End'?1:Math.max(0,Math.min(1,order.indexOf(active)+(event.key==='ArrowRight'?1:-1)));
      show(order[index],{focus:true});
    });
  }
  render();
  return {get active(){return active;},show,refresh:()=>show(active,{animate:false})};
}
