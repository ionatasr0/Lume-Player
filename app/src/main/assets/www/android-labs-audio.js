// Stage 2: a small, functional test panel. The Pro editor and FFT belong to later stages.
import {EQ_FREQUENCIES,cleanEqualizer,frequencyLabel} from './equalizer.js';
import {EQ_PRESETS} from './android-equalizer.js';

export function registerAudioLab({labs,media,notify=()=>{}}){
  if(!labs||typeof media?.setAudioLab!=='function')return false;
  let dispose=()=>{};
  return labs.register({
    id:'audio-lab',title:'Audio Lab',description:'Dez bandas reais e reforço de graves no som do Onda.',status:'beta',icon:'volume',order:1,
    open(stage){
      dispose();let timer=0,closed=false;
      const initial=media.audioLabState?.()||{};
      let value={...cleanEqualizer(initial),bassDb:Number(initial.bassDb)||0,preset:initial.preset||'custom'};
      stage.innerHTML=`<div class="labs-fade"><p>Equalizador experimental de 10 bandas. Funciona nas músicas, inclusive com a tela apagada. Ao ligar, o equalizador anterior fica guardado.</p>
        <label class="equalizer-toggle"><strong>Ativar Audio Lab</strong><input data-lab-enabled type="checkbox" role="switch"></label>
        <p data-lab-status role="status" aria-live="polite"></p>
        <label class="equalizer-presets">Perfil <select data-lab-preset><option value="flat">Neutro</option><option value="warm">Graves suaves</option><option value="voice">Voz em destaque</option><option value="custom">Personalizado</option></select></label>
        <div class="equalizer-bands">${EQ_FREQUENCIES.map((hz,i)=>`<label><output data-db="${i}"></output><input type="range" data-band="${i}" min="-12" max="12" step="0.5" aria-label="${hz} hertz"><small>${frequencyLabel(hz)}</small></label>`).join('')}</div>
        <label class="labs-fade-length"><span>Reforço de graves <b data-bass-value></b></span><input data-lab-bass type="range" min="0" max="6" step="0.5" aria-label="Reforço de graves em decibéis"></label>
        <button class="subtle-button" data-lab-reset type="button">Zerar ajustes</button>
        <p>Beta · caminho PCM de 16 bits. A margem automática pode reduzir o volume ao reforçar frequências. Desligar restaura o equalizador anterior.</p></div>`;
      const $=selector=>stage.querySelector(selector);
      const status=()=>{
        const state=media.audioLabState?.()||{},video=media.nativeBacked===false;
        for(const input of stage.querySelectorAll('[data-band]')){
          const unavailable=state.sampleRate>0&&EQ_FREQUENCIES[Number(input.dataset.band)]>.45*state.sampleRate;
          input.disabled=unavailable;input.title=unavailable?'Indisponível nesta taxa de amostragem':'';
          if(unavailable)$(`[data-db="${input.dataset.band}"]`).textContent='—';
        }
        $('[data-lab-status]').textContent=video?'Vídeos usam o som original.':state.status==='ACTIVE'?`Ativo · ${state.bands} bandas · margem ${state.headroomDb} dB`:state.status==='BYPASSED_UNSUPPORTED'?'Formato não suportado pelo Lab. Reprodução sem seus filtros.':state.status==='OFF'?'Desligado. Seus ajustes ficam salvos.':'Aguardando aplicação na reprodução.';
      };
      function render(){
        $('[data-lab-enabled]').checked=value.enabled;$('[data-lab-preset]').value=value.preset;
        for(const input of stage.querySelectorAll('[data-band]')){const i=Number(input.dataset.band);input.value=value.gains[i];$(`[data-db="${i}"]`).textContent=`${value.gains[i]} dB`;input.setAttribute('aria-valuetext',`${value.gains[i]} dB`);}
        $('[data-lab-bass]').value=value.bassDb;$('[data-bass-value]').textContent=`${value.bassDb} dB`;
      }
      function send(){clearTimeout(timer);timer=0;if(!closed){media.setAudioLab({...value,gains:[...value.gains]});$('[data-lab-status]').textContent='Aguardando aplicação na reprodução.';}}
      function edited(immediate=false){render();clearTimeout(timer);if(immediate)send();else timer=setTimeout(send,48);}
      $('[data-lab-enabled]').addEventListener('change',e=>{value.enabled=e.target.checked;edited(true);});
      $('[data-lab-preset]').addEventListener('change',e=>{const preset=EQ_PRESETS.find(p=>p.id===e.target.value);if(!preset)return;value={...value,enabled:true,gains:[...preset.gains],bassDb:0,preset:preset.id};edited(true);});
      for(const input of stage.querySelectorAll('[data-band]'))input.addEventListener('input',e=>{value.gains[Number(e.target.dataset.band)]=Number(e.target.value);value.preset='custom';edited();});
      $('[data-lab-bass]').addEventListener('input',e=>{value.bassDb=Number(e.target.value);value.preset='custom';edited();});
      $('[data-lab-reset]').addEventListener('click',()=>{value={...value,gains:Array(10).fill(0),bassDb:0,preset:'flat'};edited(true);});
      stage.addEventListener('change',event=>{if(event.target.matches('[data-band],[data-lab-bass]'))send();});
      const onState=()=>{if(!closed)status();};
      const onVisibility=()=>{if(document.hidden&&timer)send();};
      media.addEventListener('audiolabchange',onState);media.addEventListener('loadedmetadata',onState);document.addEventListener('visibilitychange',onVisibility);
      dispose=()=>{if(timer)send();closed=true;clearTimeout(timer);media.removeEventListener('audiolabchange',onState);media.removeEventListener('loadedmetadata',onState);document.removeEventListener('visibilitychange',onVisibility);};
      render();status();
    },
    close(){dispose();dispose=()=>{};}
  });
}
