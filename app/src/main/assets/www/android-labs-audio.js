// Stage 2: the basic Audio Lab panel. The Pro editor and FFT belong to later stages.
// Layout follows the Onda Labs neutral theme: status switch, real response curve, ten bands, bass, profiles.
import {EQ_FREQUENCIES,cleanEqualizer,frequencyLabel} from './equalizer.js';
import {EQ_PRESETS} from './android-equalizer.js';

const LAB_PRESETS=['flat','warm','voice'];
const PRESET_NAMES={flat:'Neutro',warm:'Graves suaves',voice:'Voz'};
const signed=value=>`${value>0?'+':value<0?'−':''}${Math.abs(value).toLocaleString('pt-BR')}`;

/** RBJ magnitude of the same sections the native cascade builds (peak Q 1.4, shelf at 100 Hz), for drawing only. */
export function labResponse(gains,bassDb,rate=48000,points=64){
  const sections=[];
  EQ_FREQUENCIES.forEach((hz,i)=>{
    const g=Number(gains[i])||0;if(!g||hz>.45*rate)return;
    const w=2*Math.PI*hz/rate,a=10**(g/40),c=Math.cos(w),alpha=Math.sin(w)/2.8;
    sections.push([1+alpha*a,-2*c,1-alpha*a,1+alpha/a,-2*c,1-alpha/a]);
  });
  if(bassDb>0){
    const a=10**(bassDb/40),w=2*Math.PI*Math.min(100,.2*rate)/rate,c=Math.cos(w);
    const alpha=Math.sin(w)/2*Math.sqrt((a+1/a)*(1/.7-1)+2),r=2*Math.sqrt(a)*alpha;
    sections.push([a*((a+1)-(a-1)*c+r),2*a*((a-1)-(a+1)*c),a*((a+1)-(a-1)*c-r),(a+1)+(a-1)*c+r,-2*((a-1)+(a+1)*c),(a+1)+(a-1)*c-r]);
  }
  const top=Math.min(20000,.45*rate),out=[];
  for(let k=0;k<points;k++){
    const f=20*(top/20)**(k/(points-1)),w=2*Math.PI*f/rate;let mag=1;
    for(const [b0,b1,b2,a0,a1,a2] of sections){
      const nr=b0+b1*Math.cos(w)+b2*Math.cos(2*w),ni=-b1*Math.sin(w)-b2*Math.sin(2*w);
      const dr=a0+a1*Math.cos(w)+a2*Math.cos(2*w),di=-a1*Math.sin(w)-a2*Math.sin(2*w);
      mag*=Math.sqrt((nr*nr+ni*ni)/(dr*dr+di*di));
    }
    out.push(20*Math.log10(mag));
  }
  return out;
}

export function registerAudioLab({labs,media,notify=()=>{}}){
  if(!labs||typeof media?.setAudioLab!=='function')return false;
  let dispose=()=>{};
  // Operação Labs 29/10: na build Labs o Audio Lab simples vira o equalizador básico do próprio Labs
  // (fixo no topo da página, sem cartão próprio); as ferramentas avançadas ficam todas no Audio Lab Pro.
  const basic=media.buildFlavor==='labs'&&typeof labs.setFeature==='function';
  const name=basic?'Equalizador':'Audio Lab';
  const experiment={
    id:'audio-lab',title:'Audio Lab',description:'Dez bandas reais e reforço de graves no som do Onda.',status:'beta',icon:'volume',order:1,
    open(stage){
      dispose();let timer=0,closed=false,confirmed='OFF';
      const initial=media.audioLabState?.()||{};
      if(initial.pro){
        stage.innerHTML='<div class="audiolab"><div class="audiolab-handoff"><strong>O Audio Lab Pro está no comando</strong><p>Suas dez bandas ficam guardadas. Para editar a curva atual, abra o Pro; para voltar às dez bandas, use o botão no fim do Pro.</p><button type="button" class="pro-basic is-primary" data-open-pro>Abrir Audio Lab Pro</button></div></div>';
        stage.querySelector('[data-open-pro]').addEventListener('click',()=>labs.openExperiment('audio-lab-pro'));return;
      }

      let value={...cleanEqualizer(initial),bassDb:Number(initial.bassDb)||0,preset:initial.preset||'custom'};
      stage.innerHTML=`<div class="audiolab">
        <label class="audiolab-switch"><span><strong>${name}</strong><small><i aria-hidden="true"></i><span data-lab-status role="status" aria-live="polite"></span></small></span><input data-lab-enabled type="checkbox" role="switch"></label>
        <div class="audiolab-graph"><svg class="audiolab-curve" viewBox="0 0 320 84" preserveAspectRatio="none" aria-hidden="true"><line x1="0" y1="42" x2="320" y2="42"/><path class="audiolab-area"/><path class="audiolab-line"/></svg>
          <div class="audiolab-axis" aria-hidden="true">${[20,100,1000,10000].map(hz=>`<span data-axis="${hz}">${hz<1000?hz:hz/1000+'k'}</span>`).join('')}</div></div>
        <div class="audiolab-bands">${EQ_FREQUENCIES.map((hz,i)=>`<label><output data-db="${i}"></output><input type="range" data-band="${i}" min="-12" max="12" step="0.5" aria-label="${hz} hertz"><small>${frequencyLabel(hz)}</small></label>`).join('')}</div>
        <label class="audiolab-bass"><span>Graves <b data-bass-value></b></span><input data-lab-bass type="range" min="0" max="6" step="0.5" aria-label="Reforço de graves em decibéis"><small>Reforço abaixo de 100 Hz, fora das 10 bandas.</small></label>
        <div class="audiolab-presets" role="group" aria-label="Perfis">${LAB_PRESETS.map(id=>`<button type="button" data-lab-preset-id="${id}" aria-pressed="false">${PRESET_NAMES[id]}</button>`).join('')}<button type="button" data-lab-reset>Zerar</button></div>
        ${typeof labs.openExperiment==='function'?`<button type="button" class="pro-basic" data-open-pro>${basic?'Mais bandas, filtros, efeitos, Slowed e Speed Up · Audio Lab Pro':'Mais bandas, filtros paramétricos e A/B · Audio Lab Pro'}</button>`:''}
        <p class="audiolab-note">${basic?'Continua ligado com a tela fechada e em segundo plano. Ao ligar, o equalizador do sistema fica guardado e volta quando você desligar. FLAC de 24 bits é processado em float, sem cair para 16 bits; desligado, o som segue intacto. Vídeos usam o som original.':'Continua ligado com a tela fechada e nas músicas em segundo plano. Ao ligar, o equalizador anterior fica guardado e volta quando você desligar. Caminho PCM de 16 bits; vídeos usam o som original.'}</p></div>`;
      const root=stage.querySelector('.audiolab'),$=selector=>stage.querySelector(selector);
      let rate=48000;
      const status=()=>{
        const state=media.audioLabState?.()||{},video=media.nativeBacked===false;
        if(state.sampleRate>0)rate=state.sampleRate;
        for(const input of stage.querySelectorAll('[data-band]')){
          const unavailable=state.sampleRate>0&&EQ_FREQUENCIES[Number(input.dataset.band)]>.45*state.sampleRate;
          input.disabled=unavailable;input.title=unavailable?'Indisponível nesta taxa de amostragem':'';
          if(unavailable)$(`[data-db="${input.dataset.band}"]`).textContent='—';
        }
        const margin=Number(state.headroomDb)<0?` · margem ${signed(Math.round(state.headroomDb*10)/10)} dB`:'';
        confirmed=state.status||'OFF';root.dataset.status=video?'video':String(confirmed).toLowerCase();
        $('[data-lab-status]').textContent=video?'Vídeos usam o som original.':state.status==='ACTIVE'?`Ativo · ${state.bands} bandas${margin}`:state.status==='BYPASSED_UNSUPPORTED'?'Formato não suportado pelo Lab. Reprodução sem seus filtros.':state.status==='OFF'?'Desligado. Seus ajustes ficam salvos.':'Aguardando aplicação na reprodução.';
        drawCurve();
      };
      function drawCurve(){
        const db=labResponse(value.gains,value.bassDb,rate),n=db.length-1;
        const pts=db.map((v,k)=>`${(k/n*320).toFixed(1)},${(42-Math.max(-10,Math.min(10,v))*4).toFixed(1)}`);
        const top=Math.min(20000,.45*rate);for(const label of stage.querySelectorAll('[data-axis]'))label.style.left=`${Math.log(label.dataset.axis/20)/Math.log(top/20)*100}%`;
        $('.audiolab-line').setAttribute('d','M'+pts.join('L'));$('.audiolab-area').setAttribute('d','M0,42L'+pts.join('L')+'L320,42Z');
      }
      function render(){
        root.dataset.enabled=String(value.enabled);$('[data-lab-enabled]').checked=value.enabled;
        for(const button of stage.querySelectorAll('[data-lab-preset-id]'))button.setAttribute('aria-pressed',String(button.dataset.labPresetId===value.preset));
        for(const input of stage.querySelectorAll('[data-band]')){const i=Number(input.dataset.band);input.value=value.gains[i];if(!input.disabled)$(`[data-db="${i}"]`).textContent=value.gains[i]?signed(value.gains[i]):'0';input.setAttribute('aria-valuetext',`${value.gains[i]} dB`);}
        $('[data-lab-bass]').value=value.bassDb;$('[data-bass-value]').textContent=`${signed(value.bassDb)} dB`;
        drawCurve();
      }
      // While active, an edit only pulses the dot: swapping the status text on every response made the panel jump.
      function send(){clearTimeout(timer);timer=0;if(!closed){media.setAudioLab({...value,gains:[...value.gains]});if(confirmed!=='ACTIVE'||!value.enabled)$('[data-lab-status]').textContent='Aguardando aplicação na reprodução.';root.dataset.status='pending';}}
      function edited(immediate=false){render();clearTimeout(timer);if(immediate)send();else timer=setTimeout(send,48);}
      $('[data-lab-enabled]').addEventListener('change',e=>{value.enabled=e.target.checked;edited(true);});
      for(const button of stage.querySelectorAll('[data-lab-preset-id]'))button.addEventListener('click',()=>{const preset=EQ_PRESETS.find(p=>p.id===button.dataset.labPresetId);if(!preset)return;value={...value,enabled:true,gains:[...preset.gains],bassDb:0,preset:preset.id};edited(true);});
      for(const input of stage.querySelectorAll('[data-band]'))input.addEventListener('input',e=>{value.gains[Number(e.target.dataset.band)]=Number(e.target.value);value.preset='custom';edited();});
      $('[data-lab-bass]').addEventListener('input',e=>{value.bassDb=Number(e.target.value);value.preset='custom';edited();});
      $('[data-open-pro]')?.addEventListener('click',()=>labs.openExperiment('audio-lab-pro'));
      $('[data-lab-reset]').addEventListener('click',()=>{value={...value,gains:Array(10).fill(0),bassDb:0,preset:'flat'};edited(true);});
      stage.addEventListener('change',event=>{if(event.target.matches('[data-band],[data-lab-bass]'))send();});
      const onState=()=>{if(!closed)status();};
      const onVisibility=()=>{if(document.hidden&&timer)send();};
      media.addEventListener('audiolabchange',onState);media.addEventListener('loadedmetadata',onState);document.addEventListener('visibilitychange',onVisibility);
      dispose=()=>{if(timer)send();closed=true;clearTimeout(timer);media.removeEventListener('audiolabchange',onState);media.removeEventListener('loadedmetadata',onState);document.removeEventListener('visibilitychange',onVisibility);};
      render();status();
    },
    close(){dispose();dispose=()=>{};}
  };
  if(basic)return labs.setFeature({...experiment,title:name,description:'Dez bandas, graves e perfis essenciais.',mount:host=>experiment.open(host),unmount:()=>experiment.close()});
  return labs.register(experiment);
}
