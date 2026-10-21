// Onda 0.14.2.2 Alpha — letras sem "...", pausas invisíveis, [offset:] certo e ajuste de sincronia por música.
import test from 'node:test';
import assert from 'node:assert/strict';
import {parseLrc,cleanLyricText,displayLines,activeLyricIndex,clampShift,formatShift,SHIFT_STEP,isPauseText} from '../app/src/main/assets/www/android-lyrics.js';
import {shareVerses} from '../app/src/main/assets/www/android-share.js';

test('texto do verso sem reticências nem marcas de tempo por palavra',()=>{
  const cases={'Eu sei... que vou':'Eu sei que vou','...Começo':'Começo','Fim...':'Fim','Ação…':'Ação','. . . Oi . . .':'Oi','Lá...lá':'Lá lá','<00:12.00>Eu <00:12.50>sei':'Eu sei','- Oi':'Oi','anti-herói':'anti-herói','Dois... três... já':'Dois três já'};
  for(const [input,output] of Object.entries(cases))assert.equal(cleanLyricText(input),output,input);
  for(const t of ['...','……','( ... )','♪ ♪','- - -','• • •'])assert.ok(isPauseText(cleanLyricText(t)),t);
  assert.deepEqual(parseLrc('[00:01.00]<00:01.00>Eu <00:01.40>sei...').lines.map(l=>l.text),['Eu sei']);
});

test('pausas não aparecem nem recebem destaque; o verso anterior só "descansa"',()=>{
  const parsed=parseLrc('[00:01]Um\n[00:03]...\n[00:04]...\n[00:04.5]♪\n[00:06]Dois\n[00:08]Três\n[00:20]');
  const lines=displayLines(parsed);
  assert.deepEqual(lines.map(l=>[l.time,l.text,l.rest]),[[1,'Um',3],[6,'Dois',null],[8,'Três',20]],'muitos pontos seguidos viram um único descanso');
  assert.equal(lines[activeLyricIndex(lines,4)].text,'Um','na pausa o destaque continua no último verso');
  assert.equal(lines[activeLyricIndex(lines,7)].text,'Dois');
  assert.equal(displayLines(parseLrc('[00:01]...\n[00:02]♪')).length,0,'só pausas: nada para mostrar');
  assert.deepEqual(displayLines(parseLrc('A\n\n...\n\nB\n\n')).map(l=>l.gap?'gap':l.text),['A','gap','B'],'sem tempos: um respiro entre estrofes');
  assert.deepEqual(shareVerses(lines).map(l=>l.text),['Um','Dois','Três']);
});

test('[offset:] segue a especificação LRC: positivo = letra mais cedo',()=>{
  assert.equal(parseLrc('[offset:+700]\n[00:10.00]A').lines[0].time,9.3);
  assert.equal(parseLrc('[offset:-700]\n[00:10.00]A').lines[0].time,10.7);
});

test('ajuste de sincronia por música',()=>{
  assert.equal(SHIFT_STEP,.5);assert.equal(clampShift(99),10);assert.equal(clampShift(-99),-10);assert.equal(clampShift('x'),0);assert.equal(clampShift(.30000000004),.3);
  assert.equal(formatShift(0),'No tempo do arquivo');assert.equal(formatShift(.5),'Letra 0,5 s mais cedo');assert.equal(formatShift(-1.5),'Letra 1,5 s mais tarde');
  // "A letra está atrasada" (+0,5): o verso das 10 s acende às 9,5 s do áudio.
  const lines=displayLines(parseLrc('[00:05]A\n[00:10]B'));
  assert.equal(lines[activeLyricIndex(lines,9.5+.5)].text,'B');assert.equal(lines[activeLyricIndex(lines,9.5)].text,'A');
});
