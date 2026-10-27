// Onda 0.14.2.4 — ferramentas do player: "Playlist" (adicionar a uma playlist) e "Mais"
// (compartilhar, velocidade, cortar áudio, informações). Também o resumo da fila (faixas e tempo).

export const SPEEDS=[.5,.75,1,1.25,1.5,2];
export const cleanSpeed=value=>{const v=Number(value);return Number.isFinite(v)?Math.max(.5,Math.min(2,Math.round(v*100)/100)):1;};
/** 1× · 1,25× · 0,5× */
export const speedLabel=value=>`${String(cleanSpeed(value)).replace('.',',')}×`;

/** 48 min · 1 h 05 min · menos de 1 min */
export function formatLength(seconds){
  const minutes=Math.round(Math.max(0,Number(seconds)||0)/60);
  if(minutes<1)return (Number(seconds)||0)>0?'menos de 1 min':'0 min';
  const h=Math.floor(minutes/60),m=minutes%60;
  return h?`${h} h ${String(m).padStart(2,'0')} min`:`${m} min`;
}
/** Quantas faixas, tempo total e o que falta depois da atual. */
export function queueSummary(tracks,currentId){
  const list=(tracks||[]).filter(Boolean),index=list.findIndex(t=>t.id===currentId);
  const total=list.reduce((sum,t)=>sum+(Number(t.duration)||0),0);
  const after=index>=0?list.slice(index+1):list;
  const remaining=after.reduce((sum,t)=>sum+(Number(t.duration)||0),0);
  const count=list.length,plural=n=>`${n} ${n===1?'faixa':'faixas'}`;
  const label=count?`${plural(count)} · ${formatLength(total)}`:'Fila vazia';
  const detail=count&&index>=0?(after.length?`Depois desta: ${plural(after.length)} · ${formatLength(remaining)}`:'Esta é a última da fila'):'';
  return {count,total,remaining,upcoming:after.length,label,detail};
}

// 0.200: Forçar volume — 100% a 300% da faixa original.
export const BOOSTS=[1,1.5,2,2.5,3];
export const boostLabel=value=>`${Math.round((Number(value)||1)*100)}%`;

const SPEED_KEY='onda-speed';
const readSpeed=()=>{try{return cleanSpeed(localStorage.getItem(SPEED_KEY)||1);}catch{return 1;}};
const writeSpeed=value=>{try{localStorage.setItem(SPEED_KEY,String(value));}catch{}};

export function setupPlayerTools({sheet,more,playlist,getTrack,media,actions={},notify=()=>{}}){
  if(!sheet||!more)return null;
  const $=s=>sheet.querySelector(s);
  // Navegador: guarda a escolha aqui. Android: o serviço guarda e devolve pelo estado.
  // (defaultPlaybackRate faz a velocidade valer também para as próximas músicas.)
  if(!media.setSpeed){const saved=readSpeed();if(saved!==1){media.defaultPlaybackRate=saved;media.playbackRate=saved;}}
  const current=()=>cleanSpeed(media.playbackRate||1);
  function setSpeed(value){
    const next=cleanSpeed(value);
    if(media.setSpeed)media.setSpeed(next);else{media.defaultPlaybackRate=next;media.playbackRate=next;writeSpeed(next);}
    render();
  }
  const boost=()=>media.audioExtras?.().boost||1;
  function render(){
    const speed=current(),label=more.querySelector('span'),extra=boost();
    // O botão Mais mostra o que está fora do normal: velocidade primeiro, depois o volume forçado.
    more.setAttribute('aria-pressed',String(speed!==1||extra>1));
    if(label)label.textContent=speed!==1?speedLabel(speed):extra>1?boostLabel(extra):'Mais';
    more.setAttribute('aria-label',`Mais opções${speed!==1?`. Velocidade ${speedLabel(speed)}`:''}${extra>1?`. Volume ${boostLabel(extra)}`:''}`);
    const boostBox=sheet.querySelector('.player-boost');
    if(boostBox){
      for(const chip of boostBox.querySelectorAll('[data-boost]')){chip.setAttribute('aria-pressed',String(Number(chip.dataset.boost)===extra));chip.disabled=!media.setBoost;}
      const status=boostBox.querySelector('[data-boost-status]');boostBox.classList.toggle('is-forced',extra>1);
      status.textContent=!media.setBoost?'Forçar volume funciona no app Android.':extra>1?`Volume em ${boostLabel(extra)}. Acima de 100% o som distorce: o Onda não garante a qualidade. Cuidado com fones no volume alto.`:'Volume original da faixa (100%).';
    }
    for(const chip of sheet.querySelectorAll('[data-speed]')){const on=cleanSpeed(chip.dataset.speed)===speed;chip.setAttribute('aria-pressed',String(on));}
    const track=getTrack(),local=track&&track.kind!=='video'&&!track.online;
    $('[data-player-tools-title]').textContent=track?.title||'Nada tocando';
    $('[data-player-tools-artist]').textContent=track?track.artist||'':'Escolha uma música';
    const art=$('[data-player-tools-art]');if(art){art.hidden=!track?.artwork;if(track?.artwork)art.src=track.artwork;}
    for(const button of sheet.querySelectorAll('[data-player-option]'))button.disabled=!track||(button.dataset.playerOption==='trim'&&!local);
    $('[data-speed-status]').textContent=speed===1?'Velocidade normal':`Tocando em ${speedLabel(speed)}${speed<1?' (mais devagar)':' (mais rápido)'}`;
  }
  more.addEventListener('click',()=>{render();sheet.showModal();});
  playlist?.addEventListener('click',()=>{const track=getTrack();if(!track){notify('Escolha uma música primeiro.');return;}actions.playlist?.(track);});
  for(const chip of sheet.querySelectorAll('[data-speed]'))chip.addEventListener('click',()=>setSpeed(chip.dataset.speed));
  for(const chip of sheet.querySelectorAll('[data-boost]'))chip.addEventListener('click',()=>{media.setBoost?.(Number(chip.dataset.boost));render();});
  media.addEventListener?.('audioextraschange',render);
  for(const button of sheet.querySelectorAll('[data-player-option]'))button.addEventListener('click',()=>{
    const key=button.dataset.playerOption,track=getTrack();
    const shortcuts={lyrics:'[data-lyrics-toggle]',sleep:'[data-sleep-timer]',playlist:'[data-player-playlist]'};
    if(shortcuts[key]){sheet.close();document.querySelector('#expanded-player '+shortcuts[key])?.click();return;}
    if(key==='folder'||key==='artist'){sheet.close();if(track)globalThis.__ondaNativePlayerAction?.(key,track.id);return;}
    const action=actions[key];if(!action)return;
    sheet.close();action(track);
  });
  media.addEventListener?.('ratechange',render);
  render();
  return {render,setSpeed,get speed(){return current();}};
}
