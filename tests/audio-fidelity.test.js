import test from 'node:test';
import assert from 'node:assert/strict';
import {diagnosticRows,normalizationText,decimal} from '../app/src/main/assets/www/audio-fidelity.js';

const base={decoder:'c2.android.flac.decoder',decoderOutput:'PCM float 32 bits',path:'fiel',blocker:'',mixerSampleRate:48000,
  source:{mime:'audio/flac',sampleRate:96000,channels:2,bits:24,bitrate:0},output:{encoding:'PCM float 32 bits',bits:24,sampleRate:96000},
  device:{type:'USB (DAC ou fone USB)',name:'DAC X',sampleRates:[44100,48000,96000],bitPerfectAvailable:true},verdict:'Entregue ao Android sem reduzir bits'};

test('diagnostic rows describe file, decoder, PCM, path, mixer and output without claiming bit-perfect',()=>{
  const rows=Object.fromEntries(diagnosticRows(base));
  assert.equal(rows['Arquivo'],'FLAC · 96 kHz · 24 bits · 2 canais');
  assert.equal(rows['Decodificador'],'c2.android.flac.decoder');
  assert.equal(rows['Entregue ao Android'],'PCM float 32 bits · 96 kHz');
  assert.equal(rows['Caminho do Onda'],'Fiel (sem processamento do Onda)');
  assert.equal(rows['Mixer do Android'],'48 kHz · o Android converte 96 kHz para 48 kHz');
  assert.match(rows['Saída'],/USB .*DAC X.*aceita 44,1 kHz, 48 kHz, 96 kHz/);
  assert.equal(rows['Bit-perfect do Android'],'Disponível nesta saída (o Onda ainda não usa)');
  assert.doesNotMatch(JSON.stringify(rows),/bit-perfect garantido|bit perfect ativo/i);
});
test('processed path shows the reason and the 24→16 reduction; idle shows a hint',()=>{
  const rows=Object.fromEntries(diagnosticRows({...base,path:'processado',blocker:'Forçar volume acima de 100%',decoderOutput:'PCM 16 bits',output:{encoding:'PCM 16 bits',bits:16,sampleRate:96000},verdict:'Processado pelo Onda (Forçar volume, Audio Lab ou velocidade)'}));
  assert.equal(rows['Caminho do Onda'],'Processado · Forçar volume acima de 100%');
  assert.equal(rows['Saída do decodificador'],'PCM 16 bits');
  assert.deepEqual(diagnosticRows({idle:true}),[['Reprodução','Toque uma música para ver o diagnóstico']]);
  const mp3=Object.fromEntries(diagnosticRows({...base,source:{mime:'audio/mpeg',sampleRate:44100,channels:2,bits:0,bitrate:192000},output:{encoding:'PCM 16 bits',sampleRate:44100},mixerSampleRate:44100}));
  assert.equal(mp3['Arquivo'],'MP3 · 44,1 kHz · 2 canais · 192 kbps');assert.equal(mp3['Mixer do Android'],'44,1 kHz');
});
test('shared fixture: the native Compose screen (PlaybackDiagnosticsState.kt) must show these same rows',async()=>{
  const {readFileSync}=await import('node:fs');
  const samples=JSON.parse(readFileSync(new URL('./fixtures/playback-diagnostics-parity.json',import.meta.url),'utf8'));
  assert.ok(samples.length>=8);
  for(const {input,rows} of samples)assert.deepEqual(diagnosticRows(input),rows);
});
test('Objetivo 3: normalização é ganho no volume e aparece no diagnóstico sem bloquear o caminho fiel',()=>{
  assert.equal(decimal(-5.24),'-5,2');assert.equal(decimal(-0.04),'0');assert.equal(decimal(-12),'-12');assert.equal(decimal(NaN),'0');
  assert.equal(normalizationText({enabled:false,source:'off'}),'Desligada');
  assert.equal(normalizationText({enabled:true,source:'measured',gainDb:-6,lufs:-10}),'-10 LUFS (medida pelo Onda) · -6 dB no volume, sem alterar o áudio');
  assert.match(normalizationText({enabled:true,source:'replaygain',gainDb:0,lufs:-20}),/ReplayGain do arquivo.*sem corte/);
  const rows=Object.fromEntries(diagnosticRows({...base,normalization:{enabled:true,source:'measured',gainDb:-6,lufs:-10}}));
  assert.equal(rows['Caminho do Onda'],'Fiel (sem processamento do Onda)');
  assert.match(rows['Normalização'],/no volume/);
});
