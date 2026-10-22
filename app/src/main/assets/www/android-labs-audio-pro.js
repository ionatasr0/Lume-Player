// Functional Stage 3 controls. The advanced curve editor, FFT, user preset manager and FX follow later.
import {proConfig,asParametric,graphicFrequency,clamp} from './audio-lab-pro-config.js';
export function registerAudioLabPro({labs,media,notify=()=>{}}){
  if(!labs||typeof media?.setAudioLab!=='function'||typeof media?.audioLabAB!=='function')return false;
  let dispose=()=>{};
  return labs.register({id:'audio-lab-pro',title:'Audio Lab Pro',description:'16/31 bandas, filtros paramétricos e comparação A/B. 64 bandas experimentais.',status:'beta',icon:'volume',order:2,
    open(stage){
      dispose();let config=proConfig(media.audioLabState?.()),timer=0,closed=false,waitingLayout=false,waitingBasic=false;
      const $=s=>stage.querySelector(s),event=(el,name,fn)=>el.addEventListener(name,fn);
      const fmt=f=>f<1000?`${Math.round(f*10)/10} Hz`:`${Math.round(f/100)/10} kHz`;
      function send(){clearTimeout(timer);timer=0;if(closed)return;media.setAudioLab(config);$('[data-pro-status]').textContent='Aguardando aplicação na reprodução.';}
      function schedule(){clearTimeout(timer);timer=setTimeout(send,48);}
      function ab(operation,slot){if(timer||operation==='copy'&&!media.audioLabState?.()?.pro)send();waitingLayout=operation==='select';media.audioLabAB(operation,slot);}
      function status(){
        const s=media.audioLabState?.()||{};
        if(waitingBasic&&!s.pro){waitingBasic=false;labs.openExperiment('audio-lab');return;}
        if(s.requestError){notify(s.requestError);$('[data-pro-status]').textContent=s.requestError;return;}
        if(waitingLayout&&s.pro){config=proConfig(s);waitingLayout=false;render();}
        for(const button of stage.querySelectorAll('[data-pro-slot]'))button.setAttribute('aria-pressed',String(s.activeSlot===button.dataset.proSlot));
        $('[data-pro-status]').textContent=media.nativeBacked===false?'Vídeos usam o som original.':!s.pro?'Pro pronto. Ative para aplicar seus ajustes.':s.status==='ACTIVE'?`Ativo · ${s.bands} bandas válidas · ${s.activeFilters} filtros em uso · margem ${Number(s.headroomDb).toFixed(1)} dB`:s.status==='OFF'?'Desligado. Ajustes preservados.':s.status==='BYPASSED_UNSUPPORTED'?'Formato não suportado pelo Pro.':'Aguardando aplicação na reprodução.';
        const rate=s.sampleRate||48000;
        for(const input of stage.querySelectorAll('[data-pro-band]')){input.disabled=graphicFrequency(config.bandCount,Number(input.dataset.proBand))>.45*rate;input.title=input.disabled?'Indisponível nesta taxa de amostragem':'';}
        for(const row of stage.querySelectorAll('[data-filter-row]')){const b=config.filters[Number(row.dataset.filterRow)];row.querySelector('[data-filter-valid]').textContent=b.frequency>.45*rate?'Fora da taxa atual':b.enabled?'Filtro ligado':'Filtro desligado';}
      }
      function render(){
        stage.innerHTML=`<div class="audiolab audiolab-pro">
          <label class="audiolab-switch"><span><strong>Audio Lab Pro</strong><small data-pro-status role="status" aria-live="polite"></small></span><input data-pro-enabled type="checkbox" role="switch"></label>
          <div class="pro-toolbar"><label>Modo<select data-pro-mode><option value="graphic">Gráfico</option><option value="parametric">Paramétrico</option></select></label>
          ${config.mode==='graphic'?`<label>Bandas<select data-pro-count>${[10,16,31,64].map(n=>`<option value="${n}"${n===64&&!config.experimental64?' disabled':''}>${n}${n===64?' · experimental':''}</option>`).join('')}</select></label>`:''}</div>
          <label class="pro-experimental"><input data-pro-experimental type="checkbox">Permitir mais de 31 filtros (experimental)</label>
          <div class="audiolab-presets" role="group" aria-label="Comparação A e B"><button data-pro-slot="A" type="button">Ouvir A</button><button data-pro-slot="B" type="button">Ouvir B</button><button data-pro-copy="A" type="button">Copiar atual para A</button><button data-pro-copy="B" type="button">Copiar atual para B</button></div>
          ${config.mode==='graphic'?`<div class="pro-band-scroll"><div class="audiolab-bands" style="grid-template-columns:repeat(${config.bandCount},minmax(38px,1fr));min-width:${config.bandCount*38}px">${config.gains.map((gain,i)=>`<label><output data-pro-db="${i}">${gain} dB</output><input data-pro-band="${i}" type="range" min="-12" max="12" step="0.5" value="${gain}" aria-label="${fmt(graphicFrequency(config.bandCount,i))}"><small>${fmt(graphicFrequency(config.bandCount,i))}</small></label>`).join('')}</div></div>`:
          `<div class="pro-filters">${config.filters.map((b,i)=>`<fieldset data-filter-row="${i}"><legend>Filtro ${i+1} · <span data-filter-valid></span></legend><label><input data-filter="enabled" data-i="${i}" type="checkbox"${b.enabled?' checked':''}>Ligado</label><label>Tipo<select data-filter="type" data-i="${i}"><option value="peak"${b.type==='peak'?' selected':''}>Pico</option><option value="lowShelf"${b.type==='lowShelf'?' selected':''}>Prateleira grave</option><option value="highShelf"${b.type==='highShelf'?' selected':''}>Prateleira aguda</option></select></label><label>Frequência (Hz)<input data-filter="frequency" data-i="${i}" type="number" min="20" max="20000" step="any" value="${b.frequency}"></label><label>Ganho (dB)<input data-filter="gain" data-i="${i}" type="number" min="-24" max="24" step="0.25" value="${b.gain}"></label><label>Q<input data-filter="q" data-i="${i}" type="number" min="0.2" max="10" step="0.1" value="${b.q}"></label><button type="button" data-pro-remove="${i}">Remover</button></fieldset>`).join('')}<button class="subtle-button" data-pro-add type="button">Adicionar filtro</button></div>`}
          <div class="pro-toolbar"><label>Pré-amplificador (dB)<input data-pro-preamp type="number" min="-24" max="12" step="0.5" value="${config.preampDb}"></label><label>Graves (dB)<input data-pro-bass type="number" min="0" max="6" step="0.5" value="${config.bassDb}"></label></div>
          <p class="audiolab-note">A/B guarda duas configurações completas. Trocar a resolução ou voltar ao gráfico inicia uma curva neutra; guarde a anterior em A/B. Desligar o Pro restaura o equalizador anterior. Pré-amplificação positiva pode acionar o limitador. Proteção de picos de amostra; não é true-peak. PCM de 16 bits. 64 filtros ainda exigem testes no aparelho.</p>
          <button class="subtle-button" data-pro-basic type="button">Voltar ao Audio Lab de 10 bandas</button></div>`;
        $('[data-pro-enabled]').checked=config.enabled;$('[data-pro-mode]').value=config.mode;$('[data-pro-experimental]').checked=config.experimental64;
        if($('[data-pro-count]'))$('[data-pro-count]').value=String(config.bandCount);
        event($('[data-pro-enabled]'),'change',e=>{config.enabled=e.target.checked;send();});
        event($('[data-pro-mode]'),'change',e=>{if(timer)send();config=e.target.value==='parametric'?asParametric(config):{...config,mode:'graphic',bandCount:16,gains:Array(16).fill(0)};render();send();});
        if($('[data-pro-count]'))event($('[data-pro-count]'),'change',e=>{config={...config,bandCount:Number(e.target.value),gains:Array(Number(e.target.value)).fill(0)};render();send();});
        event($('[data-pro-experimental]'),'change',e=>{
          if(!e.target.checked&&(config.mode==='graphic'?config.bandCount:config.filters.length)>31){e.target.checked=true;notify('Reduza para até 31 filtros antes de sair do modo experimental.');return;}
          config.experimental64=e.target.checked;render();send();
        });
        for(const b of stage.querySelectorAll('[data-pro-slot]'))event(b,'click',()=>ab('select',b.dataset.proSlot));
        for(const b of stage.querySelectorAll('[data-pro-copy]'))event(b,'click',()=>ab('copy',b.dataset.proCopy));
        for(const input of stage.querySelectorAll('[data-pro-band]')){event(input,'input',()=>{const i=Number(input.dataset.proBand);config.gains[i]=Number(input.value);$(`[data-pro-db="${i}"]`).textContent=`${input.value} dB`;schedule();});event(input,'change',send);}
        for(const input of stage.querySelectorAll('[data-filter]'))event(input,'change',()=>{const key=input.dataset.filter,b=config.filters[Number(input.dataset.i)];b[key]=key==='enabled'?input.checked:key==='type'?input.value:clamp(input.value,key==='frequency'?20:key==='q'?.2:-24,key==='frequency'?20000:key==='q'?10:24,key==='q'?1:0);input.value=b[key];send();});
        for(const b of stage.querySelectorAll('[data-pro-remove]'))event(b,'click',()=>{config.filters.splice(Number(b.dataset.proRemove),1);render();send();});
        if($('[data-pro-add]'))event($('[data-pro-add]'),'click',()=>{if(config.filters.length>=(config.experimental64?64:31)){notify('Limite de filtros atingido.');return;}config.filters.push({type:'peak',frequency:1000,gain:0,q:1,enabled:true});render();send();});
        for(const [selector,key,min,max] of [['[data-pro-preamp]','preampDb',-24,12],['[data-pro-bass]','bassDb',0,6]])event($(selector),'change',e=>{config[key]=clamp(e.target.value,min,max);e.target.value=config[key];send();});
        event($('[data-pro-basic]'),'click',()=>{if(timer)send();waitingBasic=true;media.audioLabAB('basic');});
      }
      const onState=()=>{if(!closed)status();},onVisibility=()=>{if(document.hidden&&timer)send();};
      media.addEventListener('audiolabchange',onState);media.addEventListener('loadedmetadata',onState);document.addEventListener('visibilitychange',onVisibility);
      dispose=()=>{if(timer)send();closed=true;clearTimeout(timer);media.removeEventListener('audiolabchange',onState);media.removeEventListener('loadedmetadata',onState);document.removeEventListener('visibilitychange',onVisibility);};
      render();status();
    },close(){dispose();dispose=()=>{};}
  });
}
