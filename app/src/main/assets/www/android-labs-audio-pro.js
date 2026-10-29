// Audio Lab Pro (Etapa 4) — controles funcionais no tema neutro do Labs. Editor, FFT e efeitos usam o mesmo PCM nativo.
// Layout estável durante o arraste: status curto numa linha, detalhes em linha de altura fixa, colunas de largura fixa.
import {proConfig,asParametric,graphicFrequency,clamp,proResponse,shortHz,curvePaths} from './audio-lab-pro-config.js';

import {createAnalyzer} from './audio-lab-analyzer.js';
import {mountPresets} from './audio-lab-presets.js';
import {bindCurveEditor} from './audio-lab-curve-editor.js';

const signed=v=>`${v>0?'+':v<0?'−':''}${Math.abs(Math.round(v*10)/10).toLocaleString('pt-BR')}`;
const fmt=f=>f<1000?`${Math.round(f*10)/10} hertz`:`${Math.round(f/100)/10} quilohertz`;
const TYPES=[['peak','Pico'],['lowShelf','Prateleira grave'],['highShelf','Prateleira aguda']];
const icon={x:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18"/></svg>',plus:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 5v14M5 12h14"/></svg>'};

/** Operação Labs 29/10 — Slowed e Speed Up (0,50× a 2,00×), com o tom preservado ou acompanhando. */
export const SPEED_PRESETS=[[.8,'Slowed'],[.9,'Slowed leve'],[1,'Normal'],[1.25,'Speed Up'],[1.5,'Speed Up+']];
export const cleanLabSpeed=value=>{const v=Number(value);return Number.isFinite(v)?Math.max(.5,Math.min(2,Math.round(v*100)/100)):1;};
export const labSpeedLabel=value=>`${cleanLabSpeed(value).toLocaleString('pt-BR',{minimumFractionDigits:2,maximumFractionDigits:2})}×`;
function speedMarkup(speed,mode){
  return `<section class="pro-gains pro-speed" data-pro-speed><strong>Slowed e Speed Up</strong>
    <label class="pro-range"><span>Velocidade <b data-speed-value>${labSpeedLabel(speed)}</b></span><input data-speed type="range" min="0.5" max="2" step="0.01" value="${cleanLabSpeed(speed)}" aria-label="Velocidade da reprodução" aria-valuetext="${labSpeedLabel(speed)}"></label>
    <div class="audiolab-presets" role="group" aria-label="Velocidades prontas">${SPEED_PRESETS.map(([v,t])=>`<button type="button" data-speed-preset="${v}" aria-pressed="${cleanLabSpeed(speed)===v}">${t} · ${labSpeedLabel(v)}</button>`).join('')}</div>
    <div class="pro-ab-top"><span><strong>Tom</strong><small data-speed-mode-note></small></span>
      <div class="pro-segmented" role="group" aria-label="Tom ao mudar a velocidade"><button type="button" data-speed-mode="preserve" aria-pressed="${mode!=='vary'}">Manter</button><button type="button" data-speed-mode="vary" aria-pressed="${mode==='vary'}">Acompanhar</button></div></div>
    <small>Vale para todo o player (também no menu Mais), com o Pro ligado ou não. Fora de 1,00× o som é recalculado: a saída deixa de ser fiel ao arquivo.</small>
  </section>`;
}

export function registerAudioLabPro({labs,media,notify=()=>{}}){
  if(!labs||typeof media?.setAudioLab!=='function'||typeof media?.audioLabAB!=='function')return false;
  let dispose=()=>{};
  // Na build Labs o Pro concentra as ferramentas avançadas (inclui Slowed/Speed Up); a Standard fica como era.
  const labsBuild=media.buildFlavor==='labs'&&typeof media.setSpeed==='function';
  return labs.register({id:'audio-lab-pro',title:'Audio Lab Pro',description:labsBuild?'16/31 bandas, filtros paramétricos, A/B, ambiência e Slowed/Speed Up.':'16/31 bandas, filtros paramétricos e comparação A/B. 64 bandas experimentais.',status:'beta',icon:'volume',order:2,
    open(stage){
      dispose();let config=proConfig(media.audioLabState?.()),timer=0,closed=false,waitingLayout=false,waitingBasic=false,confirmed='OFF',rate=48000,analyzer=null,analyzerOn=false,editor=null;
      const $=s=>stage.querySelector(s),event=(el,name,fn)=>el.addEventListener(name,fn);
      const root=()=>$('.audiolab-pro');
      function pending(){const r=root();if(!r)return;r.dataset.status='pending';
        // Text only changes when nothing is confirmed yet; while active, the pulsing dot marks the unconfirmed edit.
        if(confirmed!=='ACTIVE'||!config.enabled)$('[data-pro-status]').textContent='Aguardando aplicação na reprodução.';}
      function send(){clearTimeout(timer);timer=0;if(closed)return;media.setAudioLab(config);pending();}
      function schedule(){clearTimeout(timer);timer=setTimeout(send,48);}
      function ab(operation,slot){if(timer||operation==='copy'&&!media.audioLabState?.()?.pro)send();waitingLayout=operation==='select';media.audioLabAB(operation,slot);}
      function drawCurve(){const [line,area]=curvePaths(proResponse(config,rate));$('.audiolab-line').setAttribute('d',line);$('.audiolab-area').setAttribute('d',area);
        editor?.update();
        const top=Math.min(20000,.45*rate);for(const label of stage.querySelectorAll('[data-axis]'))label.style.left=`${Math.log(label.dataset.axis/20)/Math.log(top/20)*100}%`;}
      function status(){
        const s=media.audioLabState?.()||{};
        if(waitingBasic&&!s.pro){waitingBasic=false;labs.openExperiment('audio-lab');return;}
        if(s.requestError){notify(s.requestError);$('[data-pro-status]').textContent=s.requestError;return;}
        if(waitingLayout&&s.pro){config=proConfig(s);waitingLayout=false;render();}
        if(s.sampleRate>0)rate=s.sampleRate;
        const held=confirmed==='ACTIVE'&&s.status==='PENDING'&&s.pro&&config.enabled;
        confirmed=held?'ACTIVE':s.status||'OFF';
        for(const button of stage.querySelectorAll('[data-pro-slot]'))button.setAttribute('aria-pressed',String(s.activeSlot===button.dataset.proSlot));
        const video=media.nativeBacked===false;
        root().dataset.status=video?'video':!s.pro?'off':String(s.status||'OFF').toLowerCase();
        $('[data-pro-status]').textContent=video?'Vídeos usam o som original.':!s.pro?'Pro pronto. Ative para aplicar seus ajustes.':confirmed==='ACTIVE'?`Ativo · ${s.bands} bandas`:confirmed==='OFF'?'Desligado. Ajustes preservados.':confirmed==='BYPASSED_UNSUPPORTED'?'Formato não suportado pelo Pro.':'Aguardando aplicação na reprodução.';
        const used=Number(s.activeFilters)||0;
        $('[data-pro-meta]').textContent=s.pro&&confirmed==='ACTIVE'?`${used} ${used===1?'filtro':'filtros'} em uso · margem ${signed(Number(s.headroomDb)||0)} dB · ${(rate/1000).toLocaleString('pt-BR')} kHz`:' ';
        for(const input of stage.querySelectorAll('[data-pro-band]')){input.disabled=graphicFrequency(config.bandCount,Number(input.dataset.proBand))>.45*rate;input.title=input.disabled?'Indisponível nesta taxa de amostragem':'';}
        for(const row of stage.querySelectorAll('[data-filter-row]'))filterState(row);
        drawCurve();
      }
      function filterState(row){const b=config.filters[Number(row.dataset.filterRow)];if(!b)return;const out=b.frequency>.45*rate;
        row.querySelector('[data-filter-valid]').textContent=out?'Fora da taxa atual':b.enabled?'Ligado':'Desligado';row.dataset.off=String(!b.enabled||out);}
      const shown=(v,d)=>Math.round(v*10**d)/10**d;
      function bandsMarkup(){
        const n=config.bandCount;
        return `<div class="pro-band-scroll${n>10?' is-scroll':''}"><div class="audiolab-bands pro-bands" style="--count:${n}">${config.gains.map((gain,i)=>{const f=graphicFrequency(n,i);
          return `<label><output data-pro-db="${i}">${gain?signed(gain):'0'}</output><input data-pro-band="${i}" type="range" min="-12" max="12" step="0.5" value="${gain}" aria-label="${fmt(f)}" aria-valuetext="${gain} dB"><small>${shortHz(f)}</small></label>`;}).join('')}</div></div>`;
      }
      function filtersMarkup(){
        return `<div class="pro-filters">${config.filters.map((b,i)=>`<fieldset class="pro-filter" data-filter-row="${i}" aria-label="Filtro ${i+1}">
          <div class="pro-filter-head"><strong>Filtro ${i+1}</strong><span data-filter-valid></span>
            <input class="pro-mini-switch" data-filter="enabled" data-i="${i}" type="checkbox" role="switch" aria-label="Filtro ${i+1} ligado"${b.enabled?' checked':''}>
            <button type="button" class="pro-icon-button" data-pro-remove="${i}" aria-label="Remover filtro ${i+1}">${icon.x}</button></div>
          <label class="pro-field"><span>Tipo</span><select data-filter="type" data-i="${i}">${TYPES.map(([v,t])=>`<option value="${v}"${b.type===v?' selected':''}>${t}</option>`).join('')}</select></label>
          <div class="pro-filter-grid">
            <label class="pro-field"><span>Frequência (Hz)</span><input data-filter="frequency" data-i="${i}" type="number" inputmode="decimal" min="20" max="20000" step="any" value="${shown(b.frequency,1)}"></label>
            <label class="pro-field"><span>Ganho (dB)</span><input data-filter="gain" data-i="${i}" type="number" inputmode="decimal" min="-24" max="24" step="0.25" value="${b.gain}"></label>
            <label class="pro-field"><span>Q</span><input data-filter="q" data-i="${i}" type="number" inputmode="decimal" min="0.2" max="10" step="0.01" value="${shown(b.q,2)}"></label>
          </div></fieldset>`).join('')}
          <button class="pro-add" data-pro-add type="button">${icon.plus}Adicionar filtro</button></div>`;
      }
      function render(){
        analyzer?.dispose();analyzer=null;editor=null;
        stage.innerHTML=`<div class="audiolab audiolab-pro" data-enabled="${config.enabled}">
          <label class="audiolab-switch"><span><strong>Audio Lab Pro</strong><small><i aria-hidden="true"></i><span data-pro-status role="status" aria-live="polite"></span></small></span><input data-pro-enabled type="checkbox" role="switch"></label>
          <div class="pro-toolbar">
            <label class="pro-field"><span>Modo</span><select data-pro-mode><option value="graphic">Gráfico</option><option value="parametric">Paramétrico</option></select></label>
            ${config.mode==='graphic'?`<label class="pro-field"><span>Resolução</span><select data-pro-count>${[10,16,31,64].map(n=>`<option value="${n}"${n===64&&!config.experimental64?' disabled':''}>${n} bandas${n===64?' · experimental':''}</option>`).join('')}</select></label>`:''}
          </div>
          <div class="audiolab-graph"><svg class="audiolab-curve" viewBox="0 0 320 84" preserveAspectRatio="none" aria-hidden="true"><line x1="0" y1="42" x2="320" y2="42"/><path class="audiolab-area"/><path class="audiolab-line"/></svg>
            <div class="audiolab-axis" aria-hidden="true">${[20,100,1000,10000].map(hz=>`<span data-axis="${hz}">${shortHz(hz)}</span>`).join('')}</div>
            <p class="pro-meta" data-pro-meta> </p></div>
          <p class="pro-meta">Pontos: ganho ±12 dB no gráfico; frequência arrastável no paramétrico. Curva de EQ sem pré/efeitos.</p>
          <section class="pro-analyzer"><label class="pro-experimental"><span><strong>Analisador FFT</strong><small>PCM real · apenas com o painel visível</small></span><input data-pro-analyzer type="checkbox" role="switch"></label><canvas data-pro-spectrum width="640" height="160" aria-label="Espectro de saída em dBFS"></canvas><p class="pro-meta" data-spectrum-status>Analisador desligado</p></section>
          ${config.mode==='graphic'?bandsMarkup():filtersMarkup()}
          <div class="pro-gains">
            <label class="pro-range"><span>Pré-amplificador <b data-pro-preamp-value>${signed(config.preampDb)} dB</b></span><input data-pro-preamp type="range" min="-24" max="12" step="0.5" value="${config.preampDb}"></label>
            <label class="pro-range"><span>Graves <b data-pro-bass-value>${signed(config.bassDb)} dB</b></span><input data-pro-bass type="range" min="0" max="6" step="0.5" value="${config.bassDb}"></label>
          </div>
          <section class="pro-gains"><strong>Ambiência e fones</strong>
            <label class="pro-range"><span>Reverb <b data-fx-value="reverb">${Math.round(config.effects.reverb*100)}%</b></span><input data-fx="reverb" type="range" min="0" max="0.5" step="0.01" value="${config.effects.reverb}"></label>
            <label class="pro-range"><span>Crossfeed <b data-fx-value="crossfeed">${Math.round(config.effects.crossfeed*100)}%</b></span><input data-fx="crossfeed" type="range" min="0" max="0.6" step="0.01" value="${config.effects.crossfeed}"></label>
            <small>Reverb de sala (cauda nominal 0,8 s). Crossfeed mistura graves entre canais para fones; não simula HRTF. Em mono, crossfeed não se aplica.</small>
          </section>${labsBuild?speedMarkup(media.playbackRate,media.speedMode?.()):''}<section class="pro-presets" data-pro-presets></section>
          <div class="pro-ab">
            <div class="pro-ab-top"><span><strong>Comparar A e B</strong><small>Duas versões completas da curva, guardadas no aparelho.</small></span>
              <div class="pro-segmented" role="group" aria-label="Ouvir memória"><button data-pro-slot="A" type="button" aria-label="Ouvir A">A</button><button data-pro-slot="B" type="button" aria-label="Ouvir B">B</button></div></div>
            <div class="pro-ab-save"><button data-pro-copy="A" type="button">Guardar atual em A</button><button data-pro-copy="B" type="button">Guardar atual em B</button></div>
          </div>
          <label class="pro-experimental"><span><strong>Mais de 31 filtros</strong><small>Experimental · ainda sem teste no aparelho</small></span><input data-pro-experimental type="checkbox" role="switch"></label>
          <p class="audiolab-note">Trocar a resolução ou voltar ao modo gráfico começa uma curva neutra: guarde a anterior em A ou B. Pré-amplificação positiva pode acionar o limitador de picos (não é true-peak). ${labsBuild?'FLAC de 24 bits é processado em float, sem cair para 16 bits; os demais formatos usam PCM de 16 bits.':'Caminho PCM de 16 bits.'}</p>
          <button class="pro-basic" data-pro-basic type="button">${labsBuild?'Voltar ao equalizador básico do Labs':'Voltar ao Audio Lab de 10 bandas'}</button></div>`;
        $('[data-pro-enabled]').checked=config.enabled;$('[data-pro-mode]').value=config.mode;$('[data-pro-experimental]').checked=config.experimental64;
        if($('[data-pro-count]'))$('[data-pro-count]').value=String(config.bandCount);
        event($('[data-pro-enabled]'),'change',e=>{config.enabled=e.target.checked;root().dataset.enabled=String(config.enabled);send();});
        event($('[data-pro-mode]'),'change',e=>{if(timer)send();config=e.target.value==='parametric'?asParametric(config):{...config,mode:'graphic',bandCount:16,gains:Array(16).fill(0)};render();status();send();});
        if($('[data-pro-count]'))event($('[data-pro-count]'),'change',e=>{config={...config,bandCount:Number(e.target.value),gains:Array(Number(e.target.value)).fill(0)};render();status();send();});
        event($('[data-pro-experimental]'),'change',e=>{
          if(!e.target.checked&&(config.mode==='graphic'?config.bandCount:config.filters.length)>31){e.target.checked=true;notify('Reduza para até 31 filtros antes de sair do modo experimental.');return;}
          config.experimental64=e.target.checked;render();status();send();
        });
        for(const b of stage.querySelectorAll('[data-pro-slot]'))event(b,'click',()=>ab('select',b.dataset.proSlot));
        for(const b of stage.querySelectorAll('[data-pro-copy]'))event(b,'click',()=>ab('copy',b.dataset.proCopy));
        for(const input of stage.querySelectorAll('[data-pro-band]')){
          event(input,'input',()=>{const i=Number(input.dataset.proBand),v=Number(input.value);config.gains[i]=v;$(`[data-pro-db="${i}"]`).textContent=v?signed(v):'0';input.setAttribute('aria-valuetext',`${v} dB`);drawCurve();schedule();});
          event(input,'change',send);
        }
        for(const input of stage.querySelectorAll('[data-filter]'))event(input,'change',()=>{const key=input.dataset.filter,b=config.filters[Number(input.dataset.i)];b[key]=key==='enabled'?input.checked:key==='type'?input.value:clamp(input.value,key==='frequency'?20:key==='q'?.2:-24,key==='frequency'?20000:key==='q'?10:24,key==='q'?1:0);if(key!=='enabled'&&key!=='type')input.value=shown(b[key],key==='q'?2:1);filterState(input.closest('[data-filter-row]'));drawCurve();send();});
        for(const b of stage.querySelectorAll('[data-pro-remove]'))event(b,'click',()=>{config.filters.splice(Number(b.dataset.proRemove),1);render();status();send();});
        if($('[data-pro-add]'))event($('[data-pro-add]'),'click',()=>{if(config.filters.length>=(config.experimental64?64:31)){notify('Limite de filtros atingido.');return;}config.filters.push({type:'peak',frequency:1000,gain:0,q:1,enabled:true});render();status();send();});
        for(const [selector,key,min,max] of [['[data-pro-preamp]','preampDb',-24,12],['[data-pro-bass]','bassDb',0,6]]){
          const out=$(selector.replace(']','-value]'));
          event($(selector),'input',e=>{config[key]=clamp(e.target.value,min,max);out.textContent=`${signed(config[key])} dB`;drawCurve();schedule();});
          event($(selector),'change',e=>{config[key]=clamp(e.target.value,min,max);e.target.value=config[key];out.textContent=`${signed(config[key])} dB`;drawCurve();send();});
        }
        event($('[data-pro-basic]'),'click',()=>{if(timer)send();waitingBasic=true;media.audioLabAB('basic');});
        editor=bindCurveEditor({svg:$('.audiolab-curve'),getConfig:()=>config,getRate:()=>rate,commit:send,edited(index){
          if(config.mode==='graphic'){const input=$(`[data-pro-band="${index}"]`);input.value=config.gains[index];input.setAttribute('aria-valuetext',`${config.gains[index]} dB`);$(`[data-pro-db="${index}"]`).textContent=signed(config.gains[index]);}
          else for(const field of ['frequency','gain'])$(`[data-filter="${field}"][data-i="${index}"]`).value=shown(config.filters[index][field],1);
          drawCurve();schedule();
        }});
        for(const input of stage.querySelectorAll('[data-fx]')){
          const edit=()=>{const key=input.dataset.fx;config.effects[key]=clamp(input.value,0,key==='reverb'?.5:.6);$(`[data-fx-value="${key}"]`).textContent=`${Math.round(config.effects[key]*100)}%`;};
          event(input,'input',()=>{edit();schedule();});event(input,'change',()=>{edit();send();});
        }
        if(labsBuild)bindSpeed();
        mountPresets({host:$('[data-pro-presets]'),media,getConfig:()=>config,flush:()=>{if(timer)send();},notify,apply(value){if(timer)send();config=value;render();status();send();}});
        if(typeof media.audioLabSpectrum==='function'&&globalThis.Worker){
          analyzer=createAnalyzer({media,canvas:$('[data-pro-spectrum]'),status:$('[data-spectrum-status]'),notify,onEnabled(value){analyzerOn=value;if($('[data-pro-analyzer]'))$('[data-pro-analyzer]').checked=value;}});
          $('[data-pro-analyzer]').checked=analyzerOn;analyzer.setEnabled(analyzerOn);
          event($('[data-pro-analyzer]'),'change',e=>{analyzerOn=analyzer.setEnabled(e.target.checked);e.target.checked=analyzerOn;});
        }else{$('[data-pro-analyzer]').disabled=true;$('[data-spectrum-status]').textContent='Analisador disponível no Android com worker.';}
        drawCurve();
      }
      function speedState(){
        const host=$('[data-pro-speed]');if(!host)return;
        const speed=cleanLabSpeed(media.playbackRate),mode=media.speedMode?.()==='vary'?'vary':'preserve';
        const input=host.querySelector('[data-speed]');if(document.activeElement!==input)input.value=speed;
        input.setAttribute('aria-valuetext',labSpeedLabel(speed));host.querySelector('[data-speed-value]').textContent=labSpeedLabel(speed);
        for(const b of host.querySelectorAll('[data-speed-preset]'))b.setAttribute('aria-pressed',String(cleanLabSpeed(b.dataset.speedPreset)===speed));
        for(const b of host.querySelectorAll('[data-speed-mode]'))b.setAttribute('aria-pressed',String(b.dataset.speedMode===mode));
        host.querySelector('[data-speed-mode-note]').textContent=mode==='vary'?'Tom acompanha a velocidade: mais grave no Slowed, mais agudo no Speed Up (efeito clássico).':'Tom mantido: só o andamento muda (time-stretch).';
      }
      let speedTimer=0;
      function bindSpeed(){
        const host=$('[data-pro-speed]');if(!host)return;
        const input=host.querySelector('[data-speed]');
        event(input,'input',()=>{const v=cleanLabSpeed(input.value);host.querySelector('[data-speed-value]').textContent=labSpeedLabel(v);clearTimeout(speedTimer);speedTimer=setTimeout(()=>media.setSpeed(v),120);});
        event(input,'change',()=>{clearTimeout(speedTimer);media.setSpeed(cleanLabSpeed(input.value));speedState();});
        for(const b of host.querySelectorAll('[data-speed-preset]'))event(b,'click',()=>{clearTimeout(speedTimer);media.setSpeed(cleanLabSpeed(b.dataset.speedPreset));speedState();});
        for(const b of host.querySelectorAll('[data-speed-mode]'))event(b,'click',()=>{media.setSpeedMode?.(b.dataset.speedMode);speedState();});
        speedState();
      }
      const onState=()=>{if(!closed)status();},onVisibility=()=>{if(document.hidden&&timer)send();},onRate=()=>{if(!closed)speedState();};
      media.addEventListener('audiolabchange',onState);media.addEventListener('loadedmetadata',onState);document.addEventListener('visibilitychange',onVisibility);
      if(labsBuild)media.addEventListener('ratechange',onRate);
      dispose=()=>{if(timer)send();closed=true;clearTimeout(timer);clearTimeout(speedTimer);analyzer?.dispose();media.removeEventListener('audiolabchange',onState);media.removeEventListener('loadedmetadata',onState);if(labsBuild)media.removeEventListener('ratechange',onRate);document.removeEventListener('visibilitychange',onVisibility);};
      render();status();
    },close(){dispose();dispose=()=>{};}
  });
}
