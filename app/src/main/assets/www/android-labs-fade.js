// Onda Labs — primeiro experimento: Fade de saída (0.200 b2: só na saída, a pedido).
// Nos últimos segundos a música vai descendo o volume até acabar; a próxima começa normal. Quem faz é o serviço de áudio do
// Android, então vale com a tela apagada, pela notificação e pelo Bluetooth.
export const FADE_MIN=0.5,FADE_MAX=12;
export const fadeLabel=seconds=>`${String(Math.round(seconds*10)/10).replace('.',',')} s`;

/** Desenho da curva: volume reto e, no fim, a descida. `seconds` muda a largura da rampa. */
export function fadeCurve(seconds,enabled=true){
  const w=320,h=90,ramp=enabled?Math.max(12,Math.min(150,seconds/FADE_MAX*150)):0,top=18,base=78;
  const fall=ramp?`C${w-ramp*.45} ${top} ${w-ramp*.55} ${base} ${w} ${base}`:`L${w} ${top}L${w} ${base}`;
  return `<svg class="labs-fade-curve" viewBox="0 0 ${w} ${h}" role="img" aria-label="${enabled?`Volume normal e, nos últimos ${fadeLabel(seconds)}, descendo até o fim`:'Volume constante, sem fade'}">
    <path class="labs-fade-area" d="M0 ${base}L0 ${top}L${w-ramp} ${top}${fall}Z"/>
    <path class="labs-fade-line" d="M0 ${top}L${w-ramp} ${top}${fall}"/>
    <text x="6" y="${h-2}">início</text><text x="${w-6}" y="${h-2}" text-anchor="end">fim</text></svg>`;
}

export function registerFade({labs,media,notify=()=>{}}){
  if(!labs)return false;
  let dispose=()=>{};
  return labs.register({
    id:'fade',title:'Fade de saída',status:'beta',icon:'volume',order:0,
    description:'A música termina descendo o volume, sem corte seco.',
    open(stage){
      dispose();
      const native=typeof media?.setFade==='function';
      const state=()=>media?.audioExtras?.()||{fade:false,fadeMs:3000};
      stage.innerHTML=`<div class="labs-fade">
        <p class="labs-fade-intro">Quando liga, nos últimos segundos de cada música o volume vai descendo até o fim. O começo da música não muda. Funciona com a tela apagada, pela notificação e no Bluetooth.</p>
        <label class="labs-fade-switch"><span><strong>Fade de saída</strong><small data-fade-summary></small></span><input type="checkbox" role="switch" data-fade-enabled${native?'':' disabled'}></label>
        <div class="labs-fade-graph" data-fade-graph></div>
        <label class="labs-fade-length"><span>Duração <b data-fade-value></b></span><input type="range" min="${FADE_MIN}" max="${FADE_MAX}" step="0.5" data-fade-ms${native?'':' disabled'} aria-label="Duração do fade em segundos"></label>
        <p class="labs-fade-note">${native?'Experimento: pode mudar nas próximas versões.':'O fade funciona no app Android.'}</p>
      </div>`;
      const $=s=>stage.querySelector(s),toggle=$('[data-fade-enabled]'),range=$('[data-fade-ms]');
      function render(){
        const s=state(),seconds=(s.fadeMs||3000)/1000;
        toggle.checked=!!s.fade;range.value=String(seconds);range.disabled=!native||!s.fade;
        $('[data-fade-value]').textContent=fadeLabel(seconds);
        $('[data-fade-summary]').textContent=s.fade?`Ligado · desce nos últimos ${fadeLabel(seconds)}`:'Desligado';
        $('[data-fade-graph]').innerHTML=fadeCurve(seconds,!!s.fade);
      }
      toggle.addEventListener('change',()=>{media.setFade(toggle.checked,Number(range.value)*1000);render();notify(toggle.checked?'Fade de saída ligado.':'Fade de saída desligado.');});
      range.addEventListener('input',()=>{$('[data-fade-value]').textContent=fadeLabel(Number(range.value));$('[data-fade-graph]').innerHTML=fadeCurve(Number(range.value),true);});
      range.addEventListener('change',()=>{media.setFade(true,Number(range.value)*1000);render();});
      media?.addEventListener?.('audioextraschange',render);
      dispose=()=>media?.removeEventListener?.('audioextraschange',render);
      render();
    },
    close(){dispose();dispose=()=>{};}
  });
}
