import {formatTime} from './core.js';
import {formatLength} from './android-player-tools.js';
import {queuePresentation} from './android-queue-pages.js';

export function setupQueueView(surface,{getIds,getTracks,getCurrentId,isPlaying,onPlay,onRemove,onMove,escape,icon,motion=()=>true,announce=()=>{},visible=()=>true,onClear=null,getManualIds=()=>[]}){
  let swipe=null,openedRow=null,drag=null,suppressUntil=0,lastMarkup='',pendingPositions=null,scrollFrame=0,dirty=false;
  let lastTracks=null,lastCurrentIndex=-1,lastPlaying=false,lastCurrentId=null,lastGroups='',automaticContext='',automaticFolder='',upcomingManual=[],manualIds=new Set();
  const v2=surface.dataset.queueView==='v2',section=surface.closest('.expanded-queue-section');
  const clear=section?.querySelector('[data-queue-clear]');
  const clearManual=()=>{closeSwipe();onClear?.([...upcomingManual]);};
  clear?.addEventListener('click',()=>{if(!clear.disabled)clearManual();});
  function presentation(ids,tracks){
    if(!v2)return ids;
    manualIds=new Set(getManualIds());
    const model=queuePresentation(ids,tracks,getCurrentId(),[...manualIds]);upcomingManual=model.manual;const card=section.querySelector('[data-queue-now]');
    card.hidden=!model.current;
    if(model.current){
      card.dataset.trackId=model.current.id;
      const track=model.current,img=card.querySelector('img');
      card.querySelector('[data-queue-now-title]').textContent=track.title;
      card.querySelector('[data-queue-now-artist]').textContent=track.artist||'';
      card.querySelector('[data-queue-now-status]').textContent=isPlaying()?'TOCANDO AGORA':'PAUSADA';
      const art=track.artwork||'assets/icon-512.png';if(img.getAttribute('src')!==art)img.src=art;
      card.dataset.playing=String(isPlaying());
      card.querySelector('.queue-now-equalizer')?.setAttribute('aria-label',isPlaying()?'Reproduzindo':'Pausada');
    }
    automaticFolder=model.folder||'';
    automaticContext=model.folder?`da pasta ${model.folder} · ${model.automatic.length} faixas`:`${model.automatic.length} faixas`;
    const heading=section.querySelector('[data-queue-upcoming-title]');
    heading.textContent=manualIds.has(model.next[0])?'Adicionadas por você':'A seguir';
    heading.dataset.count=String(model.manual.length);
    heading.dataset.kind=manualIds.has(model.next[0])?'manual':'automatic';
    const overview=section.querySelector('[data-queue-overview]');
    if(overview){const byId=new Map(tracks.map(track=>[track.id,track]));const seconds=model.next.reduce((sum,id)=>sum+(Number(byId.get(id)?.duration)||0),0);overview.textContent=`${model.folder?'Tocando da pasta '+model.folder:'Fila de reprodução'} · ${model.next.length} restantes · ${formatLength(seconds)}`;}
    section.querySelector('[data-queue-context]').textContent=model.folder?`da pasta ${model.folder}`:`${model.next.length} próximas faixas`;
    if(heading.dataset.kind==='automatic'&&model.folder)heading.textContent='A seguir de '+model.folder;
    section.querySelector('[data-queue-no-next]').hidden=model.next.length>0;
    if(clear){clear.hidden=!manualIds.has(model.next[0]);clear.disabled=!onClear||!model.manual.length;}
    return model.next;
  }
  function updateGroups(ids){
    if(!v2)return;
    const signature=JSON.stringify([ids,ids.filter(id=>manualIds.has(id)),automaticContext]);
    if(signature===lastGroups)return;lastGroups=signature;
    [...surface.querySelectorAll('[data-queue-item]')].forEach((row,index)=>{
      const id=row.dataset.queueItem,manual=manualIds.has(id),boundary=index>0&&manual!==manualIds.has(ids[index-1]);
      row.dataset.manual=String(manual);
      let heading=row.querySelector('.queue-group-heading');
      if(boundary){
        if(!heading){heading=surface.ownerDocument.createElement('h3');heading.className='queue-group-heading';row.prepend(heading);}
        heading.textContent=manual?'Adicionadas por você':automaticFolder?'A seguir de '+automaticFolder:'A seguir';
        heading.dataset.kind=manual?'manual':'automatic';heading.dataset.count=String(upcomingManual.length);
        if(manual){const button=surface.ownerDocument.createElement('button');button.type='button';button.dataset.queueClearGroup='';button.textContent='Limpar';heading.append(button);}
      }else heading?.remove();
      row.querySelector('.queue-group-context')?.remove();
    });
  }
  const rows=()=>[...surface.querySelectorAll('[data-queue-item]')];
  const positions=()=>new Map(rows().map(row=>[row.dataset.queueItem,row.getBoundingClientRect()]));
  function animatePositions(before,lifted=null){
    if(!motion()||!before)return;
    for(const row of rows()){
      const old=before.get(row.dataset.queueItem),box=row.getBoundingClientRect();
      if(!old||!box.height||!row.animate)continue;
      const dy=old.top-box.top;if(Math.abs(dy)<.5&&row.dataset.queueItem!==lifted)continue;
      row.animate([{transform:`translateY(${dy}px) scale(${row.dataset.queueItem===lifted?1.025:1})`},{transform:'translateY(0px) scale(1)'}],{duration:row.dataset.queueItem===lifted?420:340,easing:'cubic-bezier(.2,1.15,.3,1)'});
    }
  }
  function render(force=false){
    if(drag)return;
    // 0.200 b2: fila escondida não é redesenhada (nem medida) a cada troca de música; desenha ao abrir.
    if(!force&&!visible()){dirty=true;pendingPositions=null;return;}
    dirty=false;
    const sourceTracks=getTracks(),byId=new Map(sourceTracks.map(track=>[track.id,track])),ids=presentation(getIds().filter(id=>byId.has(id)),sourceTracks),currentIndex=ids.indexOf(getCurrentId());
    const trackChanged=lastCurrentId!==getCurrentId();lastCurrentId=getCurrentId();
    const playing=isPlaying(),tracks=ids.map(id=>byId.get(id));
    const sameRows=lastTracks?.length===tracks.length&&tracks.every((track,i)=>{
      const old=lastTracks[i];return old.id===track.id&&old.title===track.title&&old.artist===track.artist&&old.artwork===track.artwork&&old.duration===track.duration;
    });
    if(sameRows){
      // Playback changes only the old/new current rows and the interval of played rows.
      // Keep artwork, focus, scroll and every unaffected node; never measure the entire queue.
      if(currentIndex!==lastCurrentIndex||playing!==lastPlaying){
        const first=Math.max(0,Math.min(lastCurrentIndex,currentIndex)),last=Math.max(lastCurrentIndex,currentIndex);
        for(let i=first;i<=last;i++){
          const row=surface.children[i],active=i===currentIndex,played=currentIndex>=0&&i<currentIndex;
          row.classList.toggle('is-current',active);row.classList.toggle('is-played',played);
          if(active)row.setAttribute('aria-current','true');else row.removeAttribute('aria-current');
          const detail=row.querySelector('.queue-edit-main small'),text=(active?(playing?'Tocando agora · ':'Selecionada · '):'')+(tracks[i].artist??'');
          if(detail.textContent!==text)detail.textContent=text;
        }
      }
      lastCurrentIndex=currentIndex;lastPlaying=playing;pendingPositions=null;updateGroups(ids);return;
    }
    const previousTracks=new Map((lastTracks||[]).map(t=>[t.id,t]));
    const rowMarkup=ids.map((id,index)=>{
      const track=byId.get(id),active=id===getCurrentId();
      // 0.14.2.4: as que já tocaram ficam mais apagadas; a atual vira um cartão em destaque.
      const played=currentIndex>=0&&index<currentIndex;
      if(v2)return `<div class="queue-edit-row${active?' is-current':''}${played?' is-played':''}" data-queue-item="${escape(id)}"${active?' aria-current="true"':''}><div class="queue-row-body"><button class="queue-edit-main" data-queue-action="play" data-id="${escape(id)}" aria-label="Reproduzir ${escape(track.title)}"><img src="${escape(track.artwork||'assets/icon-512.png')}" alt="" loading="lazy"><span><strong>${escape(track.title)}</strong><small>${escape(track.artist||'')}</small></span></button><button class="queue-drag" data-queue-drag data-no-section-swipe data-queue-action="drag" data-id="${escape(id)}" aria-label="Mover ${escape(track.title)}. Arraste ou use as setas do teclado."><svg aria-hidden="true" viewBox="0 0 24 24"><path d="M5 9h14M5 15h14"/></svg></button></div><button type="button" class="queue-swipe-remove" data-queue-action="remove" data-id="${escape(id)}" aria-label="Remover ${escape(track.title)} da fila">Remover</button><div class="queue-keyboard-actions"><button type="button" data-queue-action="up" data-id="${escape(id)}" aria-label="Mover ${escape(track.title)} para cima"${index===0?' disabled':''}>Subir</button><button type="button" data-queue-action="down" data-id="${escape(id)}" aria-label="Mover ${escape(track.title)} para baixo"${index===ids.length-1?' disabled':''}>Descer</button></div></div>`;
      return `<div class="queue-edit-row${active?' is-current':''}${played?' is-played':''}" data-queue-item="${escape(id)}"${active?' aria-current="true"':''}><button class="queue-drag" data-queue-drag data-no-section-swipe data-queue-action="drag" data-id="${escape(id)}" aria-label="Mover ${escape(track.title)}. Arraste ou use as setas do teclado.">${icon('grip')}</button><button class="queue-edit-main" data-queue-action="play" data-id="${escape(id)}" aria-label="Reproduzir ${escape(track.title)}"><img src="${escape(track.artwork)}" alt="" loading="lazy"><span><strong>${escape(track.title)}</strong><small>${active?(playing?'Tocando agora · ':'Selecionada · '):''}${escape(track.artist)}</small></span></button><span class="queue-edit-duration">${formatTime(track.duration)}</span><div class="queue-edit-actions" data-no-section-swipe><button data-queue-action="up" data-id="${escape(id)}" aria-label="Mover ${escape(track.title)} para cima"${index===0?' disabled':''}>${icon('up')}</button><button data-queue-action="down" data-id="${escape(id)}" aria-label="Mover ${escape(track.title)} para baixo"${index===ids.length-1?' disabled':''}>${icon('down')}</button><button data-queue-action="remove" data-id="${escape(id)}" aria-label="Remover ${escape(track.title)} da fila">${icon('close')}</button></div></div>`;
    });
    const markup=rowMarkup.join('');
    lastTracks=tracks.map(({id,title,artist,artwork,duration})=>({id,title,artist,artwork,duration}));
    lastCurrentIndex=currentIndex;lastPlaying=playing;
    if(markup===lastMarkup){pendingPositions=null;return;}
    const before=pendingPositions?.boxes||(motion()&&ids.length>1&&!(v2&&trackChanged)?positions():null),lifted=pendingPositions?.lifted;
    pendingPositions=null;
    const focus=document.activeElement?.closest?.('[data-queue-action]'),focusId=focus?.dataset.id,focusAction=focus?.dataset.queueAction,hadFocus=!!focus&&surface.contains(focus);
    if(v2){
      // Advancing removes played entries from this view. Keep all surviving rows,
      // artwork and focused controls rather than rebuilding a long queue.
      const existing=new Map(rows().map(row=>[row.dataset.queueItem,row])),wanted=new Set(ids);
      for(const [id,row] of existing)if(!wanted.has(id))row.remove();
      if(openedRow&&!openedRow.isConnected)closeSwipe();
      ids.forEach((id,index)=>{
        let row=existing.get(id);const old=previousTracks.get(id),track=byId.get(id);
        if(!row||!old||['title','artist','artwork','duration'].some(key=>old[key]!==track[key])){
          const template=surface.ownerDocument.createElement('template');template.innerHTML=rowMarkup[index];
          const next=template.content.firstElementChild;if(row)row.replaceWith(next);row=next;
        }
        const active=index===currentIndex,played=currentIndex>=0&&index<currentIndex;
        row.classList.toggle('is-current',active);row.classList.toggle('is-played',played);
        if(active)row.setAttribute('aria-current','true');else row.removeAttribute('aria-current');
        row.querySelector('small').textContent=(active?(playing?'Tocando agora · ':'Selecionada · '):'')+(track.artist||'');
        row.querySelector('[data-queue-action=up]').disabled=index===0;
        row.querySelector('[data-queue-action=down]').disabled=index===ids.length-1;
        const at=surface.children[index];if(at!==row)surface.insertBefore(row,at||null);
      });
    }else surface.innerHTML=markup;
    lastMarkup=markup;lastGroups='';updateGroups(ids);
    animatePositions(before,lifted);
    if(focusId&&hadFocus){
      const buttons=[...surface.querySelectorAll('[data-queue-action]')];
      (buttons.find(button=>button.dataset.id===focusId&&button.dataset.queueAction===focusAction&&!button.disabled)||buttons.find(button=>button.dataset.id===focusId&&button.dataset.queueAction==='drag')||buttons.find(button=>button.dataset.queueAction==='drag'))?.focus({preventScroll:true});
    }
  }
  surface.addEventListener('click',event=>{
    if(performance.now()<suppressUntil){event.preventDefault();event.stopPropagation();return;}
    if(event.target.closest('[data-queue-clear-group]')){clearManual();return;}
    const button=event.target.closest('[data-queue-action]');if(!button)return;
    const {id,queueAction:action}=button.dataset;
    if(action==='play'&&openedRow){closeSwipe();return;}
    if(action==='play')onPlay(id);
    if(action==='remove'){closeSwipe();onRemove(id);}
    if(action==='up'||action==='down')onMove(id,{direction:action==='up'?-1:1});
  });
  surface.addEventListener('keydown',event=>{
    const handle=event.target.closest('[data-queue-drag]');
    if(!handle||!['ArrowUp','ArrowDown'].includes(event.key))return;
    event.preventDefault();event.stopPropagation();onMove(handle.dataset.id,{direction:event.key==='ArrowUp'?-1:1});
  });
  function scrollParent(){
    let parent=surface.parentElement;
    while(parent&&parent.scrollHeight<=parent.clientHeight+2)parent=parent.parentElement;
    return parent||document.scrollingElement;
  }
  function scrollDelta(){return (drag.scroll?.scrollTop||0)-drag.scrollStart;}
  function preview(){
    if(!drag?.moved)return;
    const delta=scrollDelta(),dy=drag.y-drag.start+delta,center=drag.box.top+drag.box.height/2+dy;
    const others=drag.entries.filter(item=>item.id!==drag.id);
    let index=others.filter(item=>center>item.box.top+item.box.height/2).length;
    // Coordinates remain useful in a hidden/synthetic layout as well.
    if(!drag.box.height){
      const target=document.elementFromPoint?.(drag.x,drag.y)?.closest('[data-queue-item]');
      if(target&&surface.contains(target)&&target!==drag.row){const at=others.findIndex(item=>item.id===target.dataset.queueItem),box=target.getBoundingClientRect();if(at>=0)index=at+(drag.y>box.top+box.height/2?1:0);}
    }
    if(index!==drag.index){drag.index=index;announce(`${drag.title}, posição ${index+1} de ${drag.entries.length}. Solte para confirmar.`);}
    const order=[...others];order.splice(index,0,drag.entries.find(item=>item.id===drag.id));
    let top=drag.entries[0]?.box.top||0;
    for(const item of order){
      if(item.id===drag.id){drag.slot.style.top=`${top-drag.surfaceTop}px`;drag.slot.style.height=`${item.box.height}px`;}
      else item.row.style.transform=`translateY(${top-item.box.top}px)`;
      top+=item.box.height+drag.gap;
    }
    drag.row.style.transform=`translateY(${dy}px) scale(1.025)`;
    drag.row.style.setProperty('--drag-tilt',`${Math.max(-.7,Math.min(.7,(drag.y-drag.lastY)*.06))}deg`);
    drag.lastY=drag.y;
  }
  function autoScroll(){
    scrollFrame=0;if(!drag?.moved||!drag.scroll)return;
    const scroll=drag.scroll,isPage=scroll===document.scrollingElement||scroll===document.documentElement||scroll===document.body;
    const box=isPage?{top:0,bottom:window.innerHeight}:scroll.getBoundingClientRect();
    const edge=52,dy=drag.y<box.top+edge?-Math.min(14,(box.top+edge-drag.y)*.3):drag.y>box.bottom-edge?Math.min(14,(drag.y-box.bottom+edge)*.3):0;
    if(!dy)return;
    const previous=scroll.scrollTop;scroll.scrollTop=Math.max(0,Math.min(scroll.scrollHeight-scroll.clientHeight,previous+dy));
    if(scroll.scrollTop!==previous){preview();scrollFrame=requestAnimationFrame(autoScroll);}
  }
  surface.addEventListener('pointerdown',event=>{
    const handle=event.target.closest('[data-queue-drag]');
    if(drag||!handle||event.button>0||event.isPrimary===false)return;
    closeSwipe();
    const row=handle.closest('[data-queue-item]'),entries=rows().map(row=>({row,id:row.dataset.queueItem,box:row.getBoundingClientRect()})),box=row.getBoundingClientRect(),scroll=scrollParent();
    const slot=document.createElement('div');slot.className='queue-drag-slot';slot.setAttribute('aria-hidden','true');slot.hidden=true;surface.append(slot);
    drag={id:handle.dataset.id,title:getTracks().find(t=>t.id===handle.dataset.id)?.title||'Faixa',pointer:event.pointerId,start:event.clientY,y:event.clientY,lastY:event.clientY,x:event.clientX,row,handle,entries,box,slot,surfaceTop:surface.getBoundingClientRect().top,moved:false,index:entries.findIndex(item=>item.row===row),scroll,scrollStart:scroll?.scrollTop||0,gap:entries.length>1?Math.max(0,entries[1].box.top-entries[0].box.bottom):0};
    handle.focus({preventScroll:true});try{handle.setPointerCapture(event.pointerId);}catch{}
    event.preventDefault();event.stopPropagation();
  });
  surface.addEventListener('pointermove',event=>{
    if(!drag||drag.pointer!==event.pointerId)return;
    drag.y=event.clientY;drag.x=event.clientX;
    if(!drag.moved&&Math.abs(drag.y-drag.start)<5)return;
    if(!drag.moved){
      drag.moved=true;drag.slot.hidden=false;surface.classList.add('queue-is-sorting');drag.row.classList.add('queue-is-dragging');
      drag.row.style.pointerEvents='none';if(v2)drag.row.querySelector('small').textContent=(getTracks().find(track=>track.id===drag.id)?.artist||'')+' · arrastando';drag.handle.setAttribute('aria-pressed','true');
    }
    preview();if(!scrollFrame)scrollFrame=requestAnimationFrame(autoScroll);
    if(event.cancelable)event.preventDefault();event.stopPropagation();
  },{passive:false});
  function finish(event,cancelled=false){
    if(!drag||drag.pointer!==event.pointerId)return;
    const previous=drag,before=positions(),others=previous.entries.filter(item=>item.id!==previous.id);
    const changed=previous.index!==previous.entries.findIndex(item=>item.id===previous.id);
    drag=null;cancelAnimationFrame(scrollFrame);scrollFrame=0;
    previous.slot.remove();surface.classList.remove('queue-is-sorting');
    for(const item of previous.entries){item.row.classList.remove('queue-is-dragging');item.row.style.removeProperty('transform');item.row.style.removeProperty('pointer-events');item.row.style.removeProperty('--drag-tilt');}
    previous.handle.removeAttribute('aria-pressed');
    if(v2)previous.row.querySelector('small').textContent=getTracks().find(track=>track.id===previous.id)?.artist||'';
    try{previous.handle.releasePointerCapture(event.pointerId);}catch{}
    if(previous.moved)suppressUntil=performance.now()+400;
    if(!cancelled&&previous.moved&&changed){
      const target=others[Math.min(previous.index,others.length-1)];
      if(target){pendingPositions={boxes:before,lifted:previous.id};onMove(previous.id,{targetId:target.id,after:previous.index>=others.length});}
    }else {animatePositions(before,previous.id);render();if(cancelled&&previous.moved)announce('Movimento cancelado. A ordem da fila foi mantida.');}
  }
  surface.addEventListener('pointerup',event=>finish(event));
  surface.addEventListener('pointercancel',event=>finish(event,true));
  surface.addEventListener('lostpointercapture',event=>{if(event.target===drag?.handle)finish(event,true);});
  function closeSwipe(){if(openedRow){openedRow.classList.remove('is-swipe-open');openedRow.style.removeProperty('--queue-swipe');openedRow=null;}}
  if(v2){
    surface.addEventListener('pointerdown',event=>{
      const body=event.target.closest('.queue-edit-main');if(!body||drag||event.button>0||event.isPrimary===false)return;
      const row=body.closest('[data-queue-item]');if(openedRow&&openedRow!==row)closeSwipe();
      swipe={row,body,pointer:event.pointerId,x:event.clientX,y:event.clientY,locked:false,offset:row===openedRow?-64:0};
    });
    surface.addEventListener('pointermove',event=>{
      if(!swipe||swipe.pointer!==event.pointerId)return;
      const dx=event.clientX-swipe.x,dy=event.clientY-swipe.y;
      if(!swipe.locked){if(Math.abs(dy)>Math.abs(dx)&&Math.abs(dy)>8){swipe=null;return;}if(Math.abs(dx)<10||Math.abs(dx)<Math.abs(dy)*1.3)return;swipe.locked=true;try{swipe.body.setPointerCapture(event.pointerId);}catch{}}
      swipe.row.classList.add('is-swiping');swipe.row.style.setProperty('--queue-swipe',`${Math.max(-64,Math.min(0,swipe.offset+dx))}px`);
      if(event.cancelable)event.preventDefault();event.stopPropagation();
    },{passive:false});
    const endSwipe=(event,cancelled=false)=>{
      if(!swipe||swipe.pointer!==event.pointerId)return;const previous=swipe;swipe=null;previous.row.classList.remove('is-swiping');
      if(previous.locked){const open=!cancelled&&previous.offset+event.clientX-previous.x< -38;closeSwipe();if(open){openedRow=previous.row;openedRow.classList.add('is-swipe-open');openedRow.style.setProperty('--queue-swipe','-64px');}else previous.row.style.removeProperty('--queue-swipe');suppressUntil=performance.now()+350;}
      try{previous.body.releasePointerCapture(event.pointerId);}catch{}
    };
    surface.addEventListener('pointerup',event=>endSwipe(event));surface.addEventListener('pointercancel',event=>endSwipe(event,true));surface.addEventListener('lostpointercapture',event=>{if(event.target===swipe?.body)endSwipe(event,true);});
    surface.addEventListener('keydown',event=>{if(event.key==='Escape'){closeSwipe();event.stopPropagation();}});
    surface.addEventListener('focusin',event=>{if(event.target.matches('.queue-swipe-remove')){closeSwipe();openedRow=event.target.closest('[data-queue-item]');openedRow.classList.add('is-swipe-open');openedRow.style.setProperty('--queue-swipe','-64px');}});
  }
  /** Leva a música atual para perto do topo (ao abrir a fila). */
  function revealCurrent({smooth=false}={}){
    const row=surface.querySelector('.queue-edit-row.is-current');if(!row)return;
    const scroll=scrollParent();if(!scroll||scroll===document.scrollingElement)return;
    const top=row.getBoundingClientRect().top-scroll.getBoundingClientRect().top+scroll.scrollTop-12;
    scroll.scrollTo?.({top:Math.max(0,top),behavior:smooth&&motion()?'smooth':'instant'});
  }
  return {render,revealCurrent,flush(){if(dirty)render(true);}};
}
