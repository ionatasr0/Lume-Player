// Onda Labs — primeiro experimento (0.200): Fade in e fade out.
// A música entra subindo o volume e sai descendo antes de acabar. Quem faz é o serviço de áudio do
// Android, então vale com a tela apagada, pela notificação e pelo Bluetooth.
export const FADE_MIN=0.5,FADE_MAX=12;
export const fadeLabel=seconds=>`${String(Math.round(seconds*10)/10).replace('.',',')} s`;

/** Desenho da curva: sobe no começo, desce no fim. `seconds` muda a largura das rampas. */
export function fadeCurve(seconds,enabled=true){
  const w=320,h=90,ramp=enabled?Math.max(12,Math.min(110,seconds/FADE_MAX*110)):0,top=18,base=78;
  const rise=ramp?`C${ramp*.55} ${base} ${ramp*.45} ${top} ${ramp} ${top}`:`L0 ${top}`;
  const fall=ramp?`C${w-ramp*.45} ${top} ${w-ramp*.55} ${base} ${w} ${base}`:`L${w} ${top}L${w} ${base}`;
  return `<svg class="labs-fade-curve" viewBox="0 0 ${w} ${h}" role="img" aria-label="${enabled?`Volume sobe em ${fadeLabel(seconds)} e desce em ${fadeLabel(seconds)}`:'Volume constante, sem fade'}">
    <path class="labs-fade-area" d="M0 ${base}${rise}L${w-ramp} ${top}${fall}Z"/>
    <path class="labs-fade-line" d="M0 ${ramp?base:top}${rise}L${w-ramp} ${top}${fall}"/>
    <text x="6" y="${h-2}">início</text><text x="${w-6}" y="${h-2}" text-anchor="end">fim</text></svg>`;
}

export function registerFade({labs,media,notify=()=>{}}){
  if(!labs)return false;
  return labs.register({
    id:'fade',title:'Fade in e fade out',status:'beta',icon:'volume',order:0,
    description:'A música entra e sai devagar, sem cortes secos.',
    open(stage){
      const native=typeof media?.setFade==='function';
      const state=()=>media?.audioExtras?.()||{fade:false,fadeMs:3000};
      stage.innerHTML=`<div class="labs-fade">
        <p class="labs-fade-intro">Quando liga, cada música começa subindo o volume e termina descendo antes do fim. Também vale ao voltar da pausa. Funciona com a tela apagada, pela notificação e no Bluetooth.</p>
        <label class="labs-fade-switch"><span><strong>Fade in e fade out</strong><small data-fade-summary></small></span><input type="checkbox" role="switch" data-fade-enabled${native?'':' disabled'}></label>
        <div class="labs-fade-graph" data-fade-graph></div>
        <label class="labs-fade-length"><span>Duração <b data-fade-value></b></span><input type="range" min="${FADE_MIN}" max="${FADE_MAX}" step="0.5" data-fade-ms${native?'':' disabled'} aria-label="Duração do fade em segundos"></label>
        <p class="labs-fade-note">${native?'Experimento: pode mudar nas próximas versões.':'O fade funciona no app Android.'}</p>
      </div>`;
      const $=s=>stage.querySelector(s),toggle=$('[data-fade-enabled]'),range=$('[data-fade-ms]');
      function render(){
        const s=state(),seconds=(s.fadeMs||3000)/1000;
        toggle.checked=!!s.fade;range.value=String(seconds);range.disabled=!native||!s.fade;
        $('[data-fade-value]').textContent=fadeLabel(seconds);
        $('[data-fade-summary]').textContent=s.fade?`Ligado · ${fadeLabel(seconds)} na entrada e na saída`:'Desligado';
        $('[data-fade-graph]').innerHTML=fadeCurve(seconds,!!s.fade);
      }
      toggle.addEventListener('change',()=>{media.setFade(toggle.checked,Number(range.value)*1000);render();notify(toggle.checked?'Fade ligado. Vale a partir da próxima música ou do próximo play.':'Fade desligado.');});
      range.addEventListener('input',()=>{$('[data-fade-value]').textContent=fadeLabel(Number(range.value));$('[data-fade-graph]').innerHTML=fadeCurve(Number(range.value),true);});
      range.addEventListener('change',()=>{media.setFade(true,Number(range.value)*1000);render();});
      media?.addEventListener?.('audioextraschange',render);
      render();
    }
  });
}
