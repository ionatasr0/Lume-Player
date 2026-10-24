// Operação FLAC nativo — Configurações › Seu som: "Saída em alta resolução" e o diagnóstico do que
// está tocando (formato do arquivo, decodificador, PCM entregue ao Android, caminho, mixer e saída).
// Os números vêm dos eventos do Media3 no aparelho; nada aqui é estimado.

const khz=rate=>rate>0?`${(rate/1000).toLocaleString('pt-BR',{maximumFractionDigits:1})} kHz`:'';
const mimeName=mime=>({'audio/flac':'FLAC','audio/mpeg':'MP3','audio/mp4a-latm':'AAC','audio/opus':'Opus','audio/vorbis':'Vorbis','audio/raw':'PCM','audio/alac':'ALAC'})[mime]||String(mime||'').replace(/^audio\//,'').toUpperCase();

/** Linhas do diagnóstico [rótulo, valor] a partir do JSON de playbackDiagnostics(). */
export function diagnosticRows(d){
  if(!d||d.idle||!d.source)return [['Reprodução','Toque uma música para ver o diagnóstico']];
  const s=d.source,o=d.output||{},rows=[];
  rows.push(['Arquivo',[mimeName(s.mime),khz(s.sampleRate),s.bits?`${s.bits} bits`:'',s.channels?`${s.channels} ${s.channels===1?'canal':'canais'}`:'',!s.bits&&s.bitrate>0?`${Math.round(s.bitrate/1000)} kbps`:''].filter(Boolean).join(' · ')]);
  rows.push(['Decodificador',d.decoder||'—']);
  if(d.decoderCompatibility)rows.push(['Compatibilidade',d.decoderCompatibility]);
  rows.push(['Saída do decodificador',d.decoderOutput||'—']);
  rows.push(['Entregue ao Android',[o.encoding,khz(o.sampleRate)].filter(Boolean).join(' · ')||'—']);
  rows.push(['Caminho do Onda',d.path==='fiel'?'Fiel (sem processamento do Onda)':`Processado${d.blocker?` · ${d.blocker}`:''}`]);
  if(d.mixerSampleRate>0){
    const resample=o.sampleRate>0&&o.sampleRate!==d.mixerSampleRate;
    rows.push(['Mixer do Android',`${khz(d.mixerSampleRate)}${resample?` · o Android converte ${khz(o.sampleRate)} para ${khz(d.mixerSampleRate)}`:''}`]);
  }
  if(d.device){
    const dv=d.device,rates=(dv.sampleRates||[]).filter(r=>r>0);
    rows.push(['Saída',[dv.type,dv.name&&dv.name!=='null'?dv.name:'',rates.length?`aceita ${rates.map(khz).join(', ')}`:''].filter(Boolean).join(' · ')]);
    if(dv.bitPerfectAvailable!==undefined)rows.push(['Bit-perfect do Android',dv.bitPerfectAvailable?'Disponível nesta saída (o Onda ainda não usa)':'Não disponível nesta saída']);
  }
  rows.push(['Resultado',d.verdict||'—']);
  return rows;
}

export function setupAudioFidelity({root,bridge=globalThis.OndaAndroid,doc=globalThis.document}={}){
  if(!root||typeof bridge?.playbackDiagnostics!=='function')return null;
  const read=()=>{try{return JSON.parse(bridge.playbackDiagnostics()||'{}');}catch{return {};}};
  const row=doc.createElement('label');row.className='settings-row';
  row.innerHTML='<span><strong>Saída em alta resolução</strong><small>Preserva os bits quando o decodificador permite. No Galaxy M34, FLAC usa PCM 16 bits por compatibilidade. A normalização é opcional. A alta resolução requer normalização e Audio Lab desligados, Forçar volume em 100% e velocidade 1×. Ao mudar, a música dá uma pausa curta.</small></span><input id="settings-hires" type="checkbox" role="switch">';
  const panel=doc.createElement('details');panel.className='settings-diagnostics';panel.id='settings-playback-diagnostics';
  panel.innerHTML='<summary>Diagnóstico da reprodução</summary><dl class="diagnostics-list"></dl><div class="diagnostics-actions"><button type="button" class="subtle-button" data-diagnostics-refresh>Atualizar</button></div>';
  // Objetivo 2: o mesmo diagnóstico em tela nativa (Compose), quando o APK oferece.
  if(typeof bridge.openPlaybackDiagnostics==='function'){
    const full=doc.createElement('button');full.type='button';full.className='subtle-button';full.dataset.diagnosticsFull='';full.textContent='Tela cheia';
    full.addEventListener('click',()=>{const t=doc.documentElement.dataset.theme;let ok=false;try{ok=!!bridge.openPlaybackDiagnostics(['dark','classic','light'].includes(t)?t:'dark');}catch{}if(!ok)render();});
    panel.querySelector('.diagnostics-actions').append(full);
  }
  root.after(row,panel);
  const toggle=row.querySelector('input'),list=panel.querySelector('dl');
  let timer=0;
  function render(){
    const data=read();toggle.checked=!!data.hiRes;
    list.replaceChildren(...diagnosticRows(data).flatMap(([label,value])=>{const dt=doc.createElement('dt'),dd=doc.createElement('dd');dt.textContent=label;dd.textContent=value;return [dt,dd];}));
  }
  toggle.addEventListener('change',()=>{try{bridge.command(JSON.stringify({action:'hires',enabled:toggle.checked}));}catch{}setTimeout(render,800);});
  panel.addEventListener('toggle',()=>{clearInterval(timer);if(panel.open){render();timer=setInterval(()=>{if(doc.hidden||!panel.isConnected)return;render();},2000);}});
  panel.querySelector('[data-diagnostics-refresh]').addEventListener('click',render);
  render();
  return {render,toggle,panel};
}
