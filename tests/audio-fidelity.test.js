import test from 'node:test';
import assert from 'node:assert/strict';
import {diagnosticRows} from '../app/src/main/assets/www/audio-fidelity.js';

const base={hiRes:true,decoder:'c2.android.flac.decoder',decoderOutput:'PCM float 32 bits',path:'fiel',blocker:'',mixerSampleRate:48000,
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
  const rows=Object.fromEntries(diagnosticRows({...base,path:'processado',blocker:'Normalização de volume ligada',decoderOutput:'PCM 16 bits',output:{encoding:'PCM 16 bits',bits:16,sampleRate:96000},verdict:'Processado pelo Onda (normalização, volume ou Audio Lab)'}));
  assert.equal(rows['Caminho do Onda'],'Processado · Normalização de volume ligada');
  assert.equal(rows['Saída do decodificador'],'PCM 16 bits');
  assert.deepEqual(diagnosticRows({idle:true,hiRes:false}),[['Reprodução','Toque uma música para ver o diagnóstico']]);
  const mp3=Object.fromEntries(diagnosticRows({...base,source:{mime:'audio/mpeg',sampleRate:44100,channels:2,bits:0,bitrate:192000},output:{encoding:'PCM 16 bits',sampleRate:44100},mixerSampleRate:44100}));
  assert.equal(mp3['Arquivo'],'MP3 · 44,1 kHz · 2 canais · 192 kbps');assert.equal(mp3['Mixer do Android'],'44,1 kHz');
});
test('shared fixture: the native Compose screen (PlaybackDiagnosticsState.kt) must show these same rows',async()=>{
  const {readFileSync}=await import('node:fs');
  const samples=JSON.parse(readFileSync(new URL('./fixtures/playback-diagnostics-parity.json',import.meta.url),'utf8'));
  assert.ok(samples.length>=8);
  for(const {input,rows} of samples)assert.deepEqual(diagnosticRows(input),rows);
});
