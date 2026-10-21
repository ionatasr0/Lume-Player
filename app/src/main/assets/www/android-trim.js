// Onda 0.14.2.4 — Cortar áudio: escolhe início e fim, ouve o trecho e salva como música nova (Música/Onda).
// Opcional: também usar como toque do celular. O arquivo original nunca muda; o corte é feito no aparelho.
import {formatTime} from './core.js';

export const MIN_SECONDS=1,MAX_SECONDS=30*60;
/** Mantém início < fim, dentro da música, com pelo menos 1 s e no máximo 30 min. */
export function clampRange(start,end,duration,moved='end'){
  const d=Math.max(0,Number(duration)||0);let s=Math.max(0,Math.min(Number(start)||0,d)),e=Math.max(0,Math.min(Number(end)||0,d));
  if(moved==='start'){s=Math.min(s,Math.max(0,d-MIN_SECONDS));if(e-s<MIN_SECONDS)e=Math.min(d,s+MIN_SECONDS);if(e-s>MAX_SECONDS)e=s+MAX_SECONDS;}
  else{e=Math.max(e,Math.min(d,MIN_SECONDS));if(e-s<MIN_SECONDS)s=Math.max(0,e-MIN_SECONDS);if(e-s>MAX_SECONDS)s=e-MAX_SECONDS;}
  return {start:Math.round(s*10)/10,end:Math.round(e*10)/10};
}
export const trimName=(track,start,end)=>`${track?.title||'Trecho'} (${formatTime(start)}–${formatTime(end)})`.replace(/:/g,'.');

export function setupTrim({dialog,getTrack,media,seek,play,pause,entry,notify}){
  if(!dialog)return null;
  const $=s=>dialog.querySelector(s);
  const startInput=$('[data-trim-start]'),endInput=$('[data-trim-end]'),label=$('[data-trim-label]'),region=$('[data-trim-region]');
  const listen=$('[data-trim-listen]'),save=$('[data-trim-save]'),ringtone=$('[data-trim-ringtone]'),status=$('[data-trim-status]'),progress=$('[data-trim-progress]');
  const setRing=$('[data-trim-set-ringtone]');
  let track=null,duration=0,range={start:0,end:0},requestId='',previewing=false;
  function render(){
    startInput.max=endInput.max=String(duration);startInput.value=String(range.start);endInput.value=String(range.end);
    const a=duration?range.start/duration*100:0,b=duration?range.end/duration*100:100;
    region.style.setProperty('--a',`${a}%`);region.style.setProperty('--b',`${b}%`);
    label.textContent=`${formatTime(range.start)} – ${formatTime(range.end)} · ${formatTime(range.end-range.start)}`;
  }
  function open(){
    track=getTrack();if(!track){notify?.('Escolha uma música primeiro.');return;}
    if(track.kind==='video'||track.online){notify?.('Só dá para cortar músicas do aparelho.');return;}
    duration=Number(media.duration)||track.duration||0;if(duration<MIN_SECONDS){notify?.('Esta música é curta demais para cortar.');return;}
    // Começa no ponto atual, com 30 s (o tamanho comum de um toque).
    const now=Number(media.currentTime)||0;range=clampRange(now,now+30,duration,'start');
    $('[data-trim-title]').textContent=track.title;status.textContent='';progress.hidden=true;setRing.hidden=true;save.disabled=false;
    render();dialog.showModal();
  }
  startInput.addEventListener('input',()=>{range=clampRange(Number(startInput.value),range.end,duration,'start');render();});
  endInput.addEventListener('input',()=>{range=clampRange(range.start,Number(endInput.value),duration,'end');render();});
  for(const button of dialog.querySelectorAll('[data-trim-nudge]'))button.addEventListener('click',()=>{
    const [which,delta]=button.dataset.trimNudge.split(':');
    range=which==='start'?clampRange(range.start+Number(delta),range.end,duration,'start'):clampRange(range.start,range.end+Number(delta),duration,'end');render();
  });
  // Ouvir trecho: toca do início e pausa no fim (usa o player de sempre).
  listen.addEventListener('click',()=>{previewing=true;seek(range.start);play();status.textContent='Tocando o trecho…';});
  media.addEventListener('timeupdate',()=>{if(previewing&&Number(media.currentTime)>=range.end){previewing=false;pause();status.textContent='';}});
  dialog.addEventListener('close',()=>{previewing=false;});
  globalThis.__ondaTrimEvent=event=>{
    if(event?.requestId!==requestId)return;
    if(event.type==='progress'){progress.hidden=false;progress.value=Number(event.progress)||0;status.textContent='Cortando…';return;}
    if(event.type==='done'){
      save.disabled=false;progress.hidden=true;requestId=event.message==='ringtone-permission'?requestId:'';
      status.textContent=`Salvo em Música/Onda: ${event.name||'trecho'}.`+(event.message==='ringtone-set'?' Agora é o toque do celular.':'');
      setRing.hidden=event.message!=='ringtone-permission';
      if(event.message==='ringtone-permission')status.textContent+=' Para virar toque, permita "Alterar configurações do sistema" e toque em Definir como toque.';
      notify?.('Trecho salvo em Música/Onda.');return;
    }
    if(event.type==='ringtone-set'){setRing.hidden=true;status.textContent='Pronto: agora é o toque do celular.';notify?.('Toque do celular definido.');return;}
    if(event.type==='ringtone-permission'){status.textContent='Permita "Alterar configurações do sistema" para o Onda e toque em Definir como toque de novo.';return;}
    save.disabled=false;progress.hidden=true;status.textContent=event.message||'Não foi possível cortar.';
  };
  save.addEventListener('click',()=>{
    if(!track)return;
    if(!globalThis.OndaAndroid?.trimAudio){status.textContent='Cortar áudio funciona no app Android.';return;}
    requestId=`trim-${Date.now()}`;save.disabled=true;status.textContent='Preparando…';
    OndaAndroid.trimAudio(requestId,JSON.stringify(entry(track)),range.start,range.end,!!ringtone.checked,trimName(track,range.start,range.end));
  });
  setRing.addEventListener('click',()=>{if(requestId)OndaAndroid.trimRingtone?.(requestId);});
  return {open};
}
