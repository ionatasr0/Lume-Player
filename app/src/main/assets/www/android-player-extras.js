// Onda 0.14.2.1 — controles extras do player.
// 1) Segurar Anterior/Próxima: volta/avança 5 s e continua enquanto o dedo fica no botão; o toque curto troca de faixa como antes.
// 2) Temporizador: a música para sozinha depois de X minutos ou no fim da faixa atual (no Android quem conta é o serviço nativo).

export const HOLD_DELAY=420;     // ms até o primeiro salto (toque mais curto = troca de faixa)
export const HOLD_REPEAT=380;    // ms entre saltos enquanto segura
export const HOLD_STEP=5;        // segundos por salto
export const HOLD_SLOP=14;       // px de movimento que cancelam o "segurar" (é rolagem/arraste)

/** Novo tempo ao pular `step` segundos, sem passar do começo nem do fim (para 0,5 s antes do fim). */
export function holdTarget(current,duration,step){
  const now=Math.max(0,Number(current)||0);
  if(!Number.isFinite(duration)||duration<=0)return null;
  return Math.max(0,Math.min(Math.max(0,duration-.5),now+step));
}
export const holdLabel=total=>`${total<0?'−':'+'}${Math.abs(Math.round(total))} s`;

export function setupHoldSeek({media,buttons,onSeek,delay=HOLD_DELAY,repeat=HOLD_REPEAT,step=HOLD_STEP}){
  const groups=[[buttons.back||[],-step],[buttons.forward||[],step]];
  const all=new Set(groups.flatMap(([list])=>list.filter(Boolean)));
  const pill=document.createElement('div');pill.className='hold-seek-pill';pill.setAttribute('role','status');pill.setAttribute('aria-live','polite');pill.hidden=true;
  document.body.append(pill);
  let hold=null,suppressUntil=0,hideTimer=null;
  function show(button,total){
    clearTimeout(hideTimer);
    if(pill.hidden){
      // Uma leitura de layout por gesto (não por quadro): posiciona a bolha acima do botão.
      const rect=button.getBoundingClientRect();
      pill.style.setProperty('--x',`${Math.round(rect.left+rect.width/2)}px`);pill.style.setProperty('--y',`${Math.round(rect.top)}px`);
      pill.hidden=false;pill.classList.remove('is-leaving');
    }
    pill.textContent=holdLabel(total);
  }
  function hide(){hideTimer=setTimeout(()=>{pill.classList.add('is-leaving');hideTimer=setTimeout(()=>{pill.hidden=true;pill.classList.remove('is-leaving');},180);},450);}
  function fire(){
    if(!hold)return;
    const target=holdTarget(media.currentTime,media.duration,hold.step);
    if(target!==null){
      const before=Number(media.currentTime)||0;
      media.currentTime=target;hold.total+=target-before;onSeek?.();
    }
    hold.fired=true;show(hold.button,hold.total);
    hold.timer=setTimeout(fire,repeat);
  }
  function stop(fired){
    if(!hold)return;
    clearTimeout(hold.timer);
    if(hold.fired||fired){suppressUntil=performance.now()+500;hide();}
    hold.button.classList.remove('is-holding');hold=null;
  }
  for(const [list,delta] of groups)for(const button of list){
    if(!button)continue;
    button.addEventListener('pointerdown',event=>{
      if(event.button>0||event.isPrimary===false||button.disabled)return;
      stop(false);
      hold={button,step:delta,x:event.clientX,y:event.clientY,total:0,fired:false,id:event.pointerId,timer:setTimeout(fire,delay)};
      button.classList.add('is-holding');
    });
    button.addEventListener('pointermove',event=>{
      if(!hold||hold.button!==button||hold.fired||event.pointerId!==hold.id)return;
      if(Math.hypot(event.clientX-hold.x,event.clientY-hold.y)>HOLD_SLOP)stop(false);
    },{passive:true});
    for(const name of ['pointerup','pointercancel','pointerleave','lostpointercapture'])button.addEventListener(name,()=>{if(hold?.button===button)stop(false);});
    // Segurar no Android abriria o menu de contexto/seleção do WebView.
    button.addEventListener('contextmenu',event=>event.preventDefault());
  }
  // O toque que terminou um "segurar" não troca de faixa (fase de captura: antes dos cliques do app).
  document.addEventListener('click',event=>{
    if(performance.now()>=suppressUntil)return;
    const button=event.target.closest?.('button');
    if(button&&all.has(button)){event.preventDefault();event.stopImmediatePropagation();suppressUntil=0;}
  },true);
  return {get holding(){return !!hold;}};
}

// ---- Temporizador ----
export const SLEEP_OPTIONS=[15,30,45,60,90,120];
export function formatSleep(state){
  if(!state)return 'Timer';
  if(state.mode==='track')return 'Fim da música';
  const minutes=Math.max(1,Math.ceil((Number(state.remaining)||0)/60));
  if(minutes<60)return `${minutes} min`;
  const hours=Math.floor(minutes/60),rest=minutes%60;
  return rest?`${hours} h ${String(rest).padStart(2,'0')}`:`${hours} h`;
}
export const optionLabel=minutes=>minutes<60?`${minutes} min`:minutes%60?`${Math.floor(minutes/60)} h ${minutes%60}`:`${minutes/60} h`;

/** Alternativa do navegador (sem o serviço nativo): conta no próprio JS e pausa. */
function webSleep(media){
  let state=null,timer=null,at=0;const target=new EventTarget();
  const clear=()=>{clearTimeout(timer);timer=null;state=null;};
  media.addEventListener?.('ended',()=>{if(state?.mode==='track'){clear();setTimeout(()=>media.pause(),0);target.dispatchEvent(new Event('sleepchange'));}});
  return {
    events:target,
    set(value){
      clear();
      if(value?.mode==='time'){state={mode:'time',remaining:value.minutes*60};at=performance.now();timer=setTimeout(()=>{media.pause();clear();target.dispatchEvent(new Event('sleepchange'));},value.minutes*60000);}
      else if(value?.mode==='track')state={mode:'track'};
      target.dispatchEvent(new Event('sleepchange'));
    },
    get(){return state?.mode==='time'?{mode:'time',remaining:Math.max(0,state.remaining-(performance.now()-at)/1000)}:state;}
  };
}

export function setupSleepTimer({media,buttons,dialog,notify}){
  if(!dialog||!buttons.length)return null;
  const native=typeof media.setSleep==='function';
  const web=native?null:webSleep(media);
  const read=()=>native?media.sleepState?.():web.get();
  const set=value=>native?media.setSleep(value):web.set(value);
  const status=dialog.querySelector('[data-sleep-status]'),off=dialog.querySelector('[data-sleep-off]');
  let label=null,wasActive=false,ticker=null,quiet=false;
  function render(){
    const state=read(),text=formatSleep(state),active=!!state;
    if(text===label&&active===wasActive)return;
    label=text;
    for(const button of buttons){
      const label=button.querySelector('span');if(label)label.textContent=text;
      button.setAttribute('aria-pressed',String(active));
      button.setAttribute('aria-label',active?`Temporizador: ${state.mode==='track'?'para no fim da música':`para em ${text}`}. Toque para mudar.`:'Temporizador');
    }
    if(status)status.textContent=!state?'Escolha quando a música deve parar. O volume desce devagar antes de pausar.':state.mode==='track'?'Para quando esta música acabar.':`Para em ${text}.`;
    if(off)off.hidden=!active;
    if(active!==wasActive){
      if(wasActive&&!quiet&&media.paused)notify?.('Temporizador: a música foi pausada. Bom descanso.');
      // Com a música pausada não chegam atualizações: o rótulo se renova sozinho a cada 20 s.
      clearInterval(ticker);ticker=active?setInterval(render,20000):null;
    }
    wasActive=active;
  }
  for(const button of buttons)button.addEventListener('click',()=>{render();dialog.showModal();});
  for(const option of dialog.querySelectorAll('[data-sleep-minutes]'))option.addEventListener('click',()=>{
    const minutes=Number(option.dataset.sleepMinutes);set({mode:'time',minutes});dialog.close();
    notify?.(`Temporizador: a música para em ${optionLabel(minutes)}.`);render();
  });
  dialog.querySelector('[data-sleep-track]')?.addEventListener('click',()=>{set({mode:'track'});dialog.close();notify?.('Temporizador: para no fim desta música.');render();});
  off?.addEventListener('click',()=>{quiet=true;set(null);render();quiet=false;dialog.close();notify?.('Temporizador desligado.');});
  (native?media:web.events).addEventListener('sleepchange',render);
  media.addEventListener?.('timeupdate',()=>{if(read())render();});
  render();
  return {render,get state(){return read();}};
}
