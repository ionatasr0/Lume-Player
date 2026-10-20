import {EQ_FREQUENCIES,cleanEqualizer,frequencyLabel} from './equalizer.js';

export const EQ_PRESETS=Object.freeze([
  {id:'flat',name:'Neutro',gains:[0,0,0,0,0,0,0,0,0,0]},
  {id:'warm',name:'Graves suaves',gains:[4,3,2,1,0,-1,-1,0,1,1]},
  {id:'voice',name:'Voz em destaque',gains:[-3,-2,-1,0,2,3,3,1,0,-1]},
  {id:'detail',name:'Mais detalhes',gains:[-1,-1,0,0,0,1,2,2,3,2]}
]);
export const equalizerHeadroom=value=>-Math.max(0,...cleanEqualizer(value).gains);
const db=value=>`${value>0?'+':''}${Number(value).toLocaleString('pt-BR')} dB`;

export function setupEqualizer({media,initial,onChange=()=>{}}){
  const $=id=>document.getElementById(id),dialog=$('equalizer-dialog');
  const saved=media.equalizerState?.();
  let value=cleanEqualizer(saved?.saved?saved:initial),timer=0;
  $('equalizer-bands').innerHTML=EQ_FREQUENCIES.map((frequency,index)=>`<label><output for="eq-band-${index}">${db(value.gains[index])}</output><input id="eq-band-${index}" type="range" min="-12" max="12" step="0.5" value="${value.gains[index]}" data-eq-band="${index}" aria-label="${frequency} hertz"><small>${frequencyLabel(frequency)}<span class="sr-only"> hertz</span></small></label>`).join('');
  $('equalizer-preset').innerHTML=EQ_PRESETS.map(p=>`<option value="${p.id}">${p.name}</option>`).join('')+'<option value="custom">Personalizado</option>';
  function status(){
    const native=media.equalizerState?.(),video=media.nativeBacked===false;
    let message=!value.enabled?'Desligado. Seus ajustes ficam guardados.':video?'O equalizador atua nas músicas. Vídeos usam o som original.':native?.status==='unavailable'?'O aparelho não disponibilizou o efeito. O som continua sem EQ.':native?.status==='compatibility'?`Ativo em modo compatível · ${native.bands} bandas do aparelho.`:native?.status==='active'?'Ativo · 10 bandas na reprodução atual.':'Pronto. Os ajustes serão aplicados ao reproduzir uma música.';
    $('equalizer-status').textContent=message;
    $('equalizer-status').dataset.state=value.enabled&&!video?native?.status||'waiting':'off';
    document.querySelectorAll('.player-eq-button').forEach(b=>{b.dataset.eqOn=String(!!value.enabled);b.setAttribute('aria-label',value.enabled?'Equalizador ligado. Abrir equalizador':'Abrir equalizador');});
    $('equalizer-summary').textContent=value.enabled&&native?.status==='unavailable'?'Indisponível neste aparelho':value.enabled?'Ligado · seus ajustes salvos':'Desligado · toque para ajustar';
    for(const button of document.querySelectorAll('[data-open-equalizer]')){
      button.classList.toggle('active',value.enabled);
      button.setAttribute('aria-label',value.enabled?'Abrir equalizador ligado':'Abrir equalizador');
    }
  }
  function render(){
    $('equalizer-enabled').checked=value.enabled;
    const preset=EQ_PRESETS.find(p=>p.gains.every((gain,i)=>gain===value.gains[i]));
    $('equalizer-preset').value=preset?.id||'custom';
    for(const input of $('equalizer-bands').querySelectorAll('input')){
      const gain=value.gains[Number(input.dataset.eqBand)];input.value=gain;
      input.previousElementSibling.value=db(gain);input.setAttribute('aria-valuetext',db(gain));
      input.style.setProperty('--eq-level',`${(gain+12)/24*100}%`);
    }
    $('equalizer-headroom').textContent=`Margem automática: ${db(value.enabled?equalizerHeadroom(value):0)}`;
    dialog.dataset.enabled=String(value.enabled);status();
  }
  function flush(){clearTimeout(timer);timer=0;media.setEqualizer?.(cleanEqualizer(value));onChange(cleanEqualizer(value));}
  function change(next,{immediate=true}={}){value=cleanEqualizer(next);render();clearTimeout(timer);if(immediate)flush();else timer=setTimeout(flush,48);}
  $('equalizer-enabled').addEventListener('change',event=>change({...value,enabled:event.target.checked}));
  $('equalizer-preset').addEventListener('change',event=>{const preset=EQ_PRESETS.find(p=>p.id===event.target.value);if(preset)change({...value,enabled:true,gains:[...preset.gains]});});
  $('equalizer-reset').addEventListener('click',()=>change({...value,gains:Array(10).fill(0)}));
  $('equalizer-bands').addEventListener('input',event=>{
    const index=Number(event.target.dataset.eqBand);if(!Number.isInteger(index)||index<0||index>9)return;
    const gains=[...value.gains];gains[index]=Number(event.target.value);change({...value,enabled:true,gains},{immediate:false});
  });
  $('equalizer-bands').addEventListener('change',flush);
  dialog.addEventListener('close',()=>{if(timer)flush();});
  document.addEventListener('visibilitychange',()=>{if(document.hidden&&timer)flush();});
  media.addEventListener('equalizerchange',status);media.addEventListener('loadedmetadata',status);
  render();
  // Persist the first web preference once; native settings own widget/cold-start playback.
  if(!saved?.saved)flush();else onChange(value);
  return {get value(){return cleanEqualizer(value);},flush};
}
