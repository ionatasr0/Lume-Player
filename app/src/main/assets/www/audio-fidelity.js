// Operação FLAC nativo / Objetivo 3 — Configurações › Seu som: o diagnóstico do que está tocando
// (formato do arquivo, decodificador, PCM entregue ao Android, caminho, normalização, mixer e saída).
// Objetivo 3: não há mais chave "Saída em alta resolução"; o caminho fiel é automático e a
// normalização é um ganho no volume, que não muda o áudio. Os números vêm do aparelho; nada é estimado.

const khz=rate=>rate>0?`${(rate/1000).toLocaleString('pt-BR',{maximumFractionDigits:1})} kHz`:'';
/** Número pt-BR com até uma casa ("-5,2", "0"); nunca "-0". Igual ao PlaybackDiagnosticsState.kt. */
export const decimal=value=>{const r=Math.round(Number(value)*10)/10;return (r===0||!Number.isFinite(r)?0:r).toLocaleString('pt-BR',{maximumFractionDigits:1,useGrouping:false});};
/** Linha "Normalização" a partir de d.normalization (VolumeNormalizer.snapshot). */
export function normalizationText(n){
  if(!n)return '';
  if(!n.enabled||n.source==='off')return 'Desligada';
  if(n.source==='interim')return `Medindo esta música · ganho provisório de ${decimal(n.gainDb)} dB no volume`;
  if(n.source==='measured'||n.source==='replaygain'){
    if(n.lufs===null||n.lufs===undefined)return 'Silêncio · sem ganho';
    const origin=n.source==='replaygain'?'ReplayGain do arquivo':'medida pelo Onda';
    return `${decimal(n.lufs)} LUFS (${origin}) · ${Math.round(n.gainDb*10)<0?`${decimal(n.gainDb)} dB no volume, sem alterar o áudio`:'no alvo ou abaixo dele, sem corte'}`;
  }
  return 'Sem ganho';
}
const mimeName=mime=>({'audio/flac':'FLAC','audio/mpeg':'MP3','audio/mp4a-latm':'AAC','audio/opus':'Opus','audio/vorbis':'Vorbis','audio/raw':'PCM','audio/alac':'ALAC'})[mime]||String(mime||'').replace(/^audio\//,'').toUpperCase();

/** Process-only timing, from separate JS/native clocks; never a physical-output claim. */
export function explorerLatencyRows(d){
  const samples=d?.explorerLatency?.samples;if(!samples?.length)return [];
  const last=samples.at(-1),n=last.nativeMs||{},rows=[['Explorer · amostras',String(samples.length)]];
  if(Number.isFinite(last.webTapToCommandMs))rows.push(['Explorer · toque → comando',`${decimal(last.webTapToCommandMs)} ms (WebView)`]);
  if(Number.isFinite(n.previewReady)&&Number.isFinite(n.previewStart))rows.push(['Explorer · resolver arquivo',`${decimal(n.previewReady-n.previewStart)} ms`]);
  rows.push(['Explorer · ponte → áudio',Number.isFinite(n.audioAdvancing)?`${decimal(n.audioAdvancing)} ms (Media3; sem medir saída física)`:n.error!==undefined?'Falha nesta tentativa':'Ainda sem evento de áudio']);
  return rows;
}

/** Linhas do diagnóstico [rótulo, valor] a partir do JSON de playbackDiagnostics(). */
export function diagnosticRows(d){
  if(!d||d.idle||!d.source)return [['Reprodução','Toque uma música para ver o diagnóstico'],...explorerLatencyRows(d)];
  const s=d.source,o=d.output||{},rows=[];
  rows.push(['Arquivo',[mimeName(s.mime),khz(s.sampleRate),s.bits?`${s.bits} bits`:'',s.channels?`${s.channels} ${s.channels===1?'canal':'canais'}`:'',!s.bits&&s.bitrate>0?`${Math.round(s.bitrate/1000)} kbps`:''].filter(Boolean).join(' · ')]);
  rows.push(['Decodificador',d.decoder||'—']);
  if(d.decoderCompatibility)rows.push(['Compatibilidade',d.decoderCompatibility]);
  rows.push(['Saída do decodificador',d.decoderOutput||'—']);
  rows.push(['Entregue ao Android',[o.encoding,khz(o.sampleRate)].filter(Boolean).join(' · ')||'—']);
  rows.push(['Caminho do Onda',d.path==='fiel'?'Fiel (sem processamento do Onda)':`Processado${d.blocker?` · ${d.blocker}`:''}`]);
  if(d.normalization)rows.push(['Normalização',normalizationText(d.normalization)]);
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
  rows.push(...explorerLatencyRows(d));
  return rows;
}

export function setupAudioFidelity({root,bridge=globalThis.OndaAndroid,doc=globalThis.document}={}){
  if(!root||typeof bridge?.playbackDiagnostics!=='function')return null;
  const read=()=>{try{return JSON.parse(bridge.playbackDiagnostics()||'{}');}catch{return {};}};
  const panel=doc.createElement('details');panel.className='settings-diagnostics';panel.id='settings-playback-diagnostics';
  panel.innerHTML='<summary>Diagnóstico da reprodução</summary><p class="diagnostics-note">Alta resolução é automática: o Onda entrega os bits do arquivo ao Android sempre que nada precisa recalcular o áudio (Audio Lab, Forçar volume acima de 100% ou velocidade diferente de 1×).</p><dl class="diagnostics-list"></dl><div class="diagnostics-actions"><button type="button" class="subtle-button" data-diagnostics-refresh>Atualizar</button></div>';
  // Objetivo 2: o mesmo diagnóstico em tela nativa (Compose), quando o APK oferece.
  if(typeof bridge.openPlaybackDiagnostics==='function'){
    const full=doc.createElement('button');full.type='button';full.className='subtle-button';full.dataset.diagnosticsFull='';full.textContent='Tela cheia';
    full.addEventListener('click',()=>{const t=doc.documentElement.dataset.theme;let ok=false;try{ok=!!bridge.openPlaybackDiagnostics(['dark','classic','light'].includes(t)?t:'dark');}catch{}if(!ok)render();});
    panel.querySelector('.diagnostics-actions').append(full);
  }
  root.after(panel);
  const list=panel.querySelector('dl');
  let timer=0;
  function render(){
    const data=read();
    list.replaceChildren(...diagnosticRows(data).flatMap(([label,value])=>{const dt=doc.createElement('dt'),dd=doc.createElement('dd');dt.textContent=label;dd.textContent=value;return [dt,dd];}));
  }
  panel.addEventListener('toggle',()=>{clearInterval(timer);if(panel.open){render();timer=setInterval(()=>{if(doc.hidden||!panel.isConnected)return;render();},2000);}});
  panel.querySelector('[data-diagnostics-refresh]').addEventListener('click',render);
  render();
  return {render,panel};
}
