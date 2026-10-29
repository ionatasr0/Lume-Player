// Operação Labs 29/10 — Etapa 1: aleatório com histórico real (SH-01 a SH-08, no nível das regras da fila).
import test from 'node:test';
import assert from 'node:assert/strict';
import {shuffledQueue,previousInQueue,followInShuffle,rememberPlayed,removeFromQueue,moveInQueue,cleanQueue} from '../app/src/main/assets/www/queue.js';
import {nextId,upcomingIds} from '../app/src/main/assets/www/core.js';
import {readFileSync} from 'node:fs';

const seeded=seed=>()=>{seed=(seed*1103515245+12345)%2147483648;return seed/2147483648;};
const ids=Array.from({length:10},(_,i)=>`t${i}`);

/** O mesmo caminho do app.js: escolher, avançar e voltar mexendo só na fila e no histórico. */
function player({queue,current,shuffle=true,repeat='off'}){
  const s={queue:[...queue],base:[...ids],current,shuffle,repeat,played:[current]};
  const last=()=>s.played[s.played.length-2]??null;
  const go=id=>{if(s.shuffle&&!s.queue.includes(id))return;if(s.shuffle)s.queue=followInShuffle(s.queue,s.current,id);s.current=id;s.played=rememberPlayed(s.played,id);};
  return {s,
    next(){const id=nextId(s.queue,s.current,{repeat:s.repeat});if(id&&id!==s.current)go(id);return id;},
    previous(){const id=previousInQueue(s.queue,s.current,{shuffle:s.shuffle,repeat:s.repeat,lastPlayed:last()});if(id&&id!==s.current){s.current=id;s.played=rememberPlayed(s.played,id);}return id;},
    pick(id){go(id);},
    toggle(){s.shuffle=!s.shuffle;s.queue=s.shuffle?shuffledQueue(s.queue,s.current,s.played,seeded(7)):[...s.base];},
  };
}

test('SH-01/SH-02: dez músicas no aleatório, três Anteriores e três Próximas seguem o histórico e a fila não esvazia',()=>{
  const p=player({queue:shuffledQueue(ids,'t3',[],seeded(1)),current:'t3'});
  const heard=[p.s.current];for(let i=0;i<5;i++){p.next();heard.push(p.s.current);}
  const queueBefore=[...p.s.queue];
  for(let i=0;i<3;i++){p.previous();assert.equal(p.s.current,heard[heard.length-2-i],'Anterior volta para a música que tocou antes');}
  assert.ok(upcomingIds(p.s.queue,p.s.current).length>=3,'ainda há músicas a seguir');
  assert.deepEqual(p.s.queue,queueBefore,'voltar não sorteia nem limpa a fila');
  for(let i=0;i<3;i++)p.next();
  assert.equal(p.s.current,heard[heard.length-1],'avançar refaz a mesma sequência');
  assert.equal(p.s.queue.length,10);
});

test('o bug: Anterior na primeira música do aleatório recomeça a faixa em vez de saltar para o fim da fila',()=>{
  const queue=shuffledQueue(ids,'t5',[],seeded(2));
  assert.equal(queue[0],'t5');
  assert.equal(previousInQueue(queue,'t5',{shuffle:true}),null,'sem histórico, recomeça a atual');
  assert.equal(previousInQueue(queue,'t5',{shuffle:true,repeat:'all',lastPlayed:'t9'}),null,'Repetir tudo só volta ao fim se o fim tocou antes');
  assert.equal(previousInQueue(queue,'t5',{shuffle:true,repeat:'all',lastPlayed:queue.at(-1)}),queue.at(-1));
  assert.equal(previousInQueue(['a','b','c'],'a'),'c','o modo sequencial continua como antes');
});

test('SH-03: ligar e desligar o aleatório não perde músicas, mantém o histórico e restaura a ordem',()=>{
  const p=player({queue:ids,current:'t0',shuffle:false});
  p.next();p.next();p.next(); // t0 t1 t2 t3
  p.toggle();
  assert.deepEqual(p.s.queue.slice(0,4),['t0','t1','t2','t3'],'o que já tocou fica antes da atual');
  assert.deepEqual([...p.s.queue].sort(),[...ids].sort(),'nenhuma faixa some nem duplica');
  assert.equal(p.previous(),'t2');
  p.toggle();
  assert.deepEqual(p.s.queue,ids,'desligar volta à ordem original');assert.equal(p.s.current,'t2');
});

test('pular adiante no aleatório: o Anterior volta para a que tocava e as puladas continuam na fila',()=>{
  const p=player({queue:['a','b','c','d','e'],current:'a'});
  p.pick('d');
  assert.deepEqual(p.s.queue,['a','d','b','c','e']);
  assert.equal(p.previous(),'a');
  assert.deepEqual(followInShuffle(['a','b','c'],'a','b'),['a','b','c'],'a próxima natural não muda a ordem');
  assert.deepEqual(followInShuffle(['a','b','c'],'c','a'),['a','b','c'],'voltar no histórico não reordena');
});

test('SH-04: remover e reorganizar com reprodução ativa não gera índice inválido',()=>{
  let queue=shuffledQueue(ids,'t4',['t1','t2'],seeded(3));
  queue=removeFromQueue(queue,'t2');
  assert.equal(previousInQueue(queue,'t4',{shuffle:true}),'t1');
  queue=moveInQueue(queue,'t4',{direction:1});
  assert.ok(queue.includes(previousInQueue(queue,'t4',{shuffle:true})??'t4'));
  assert.equal(previousInQueue(removeFromQueue(queue,'t4'),'t4',{shuffle:true}),removeFromQueue(queue,'t4')[0],'atual ausente cai no começo, como nextId');
  assert.equal(previousInQueue([],'t4',{shuffle:true}),null);
});

test('SH-05: playlists com repetidas viram uma entrada por id, estável',()=>{
  const tracks=['a','b','c'].map(id=>({id}));
  const clean=cleanQueue(['a','b','a','c','b'],tracks);
  assert.deepEqual(clean,['a','b','c']);
  const queue=shuffledQueue(['a','b','a','c'],'b',['a','b','a'],seeded(4));
  assert.equal(queue.length,3);assert.deepEqual(queue.slice(0,2),['a','b']);
  assert.deepEqual(rememberPlayed(['a'],'a'),['a'],'a mesma faixa seguida conta uma vez');
  assert.equal(rememberPlayed(ids,'x',5).length,5);
});

test('SH-08: fila com uma música — Anterior recomeça, Próxima não inventa faixa',()=>{
  assert.equal(previousInQueue(['solo'],'solo',{shuffle:true}),null);
  assert.equal(previousInQueue(['solo'],'solo',{shuffle:false}),'solo');
  assert.deepEqual(shuffledQueue(['solo'],'solo',['solo']),['solo']);
  assert.equal(nextId(['solo'],'solo',{automatic:true}),null);
});

test('o app usa as regras novas no Anterior, no botão Aleatório e na troca de faixa vinda do nativo',()=>{
  const app=readFileSync(new URL('../app/src/main/assets/www/app.js',import.meta.url),'utf8');
  assert.match(app,/function previous\(\) \{[\s\S]{0,200}previousInQueue\(/);
  assert.match(app,/function previousTrack\(\) \{[\s\S]{0,120}previousInQueue\(/);
  assert.match(app,/shuffledQueue\(state\.queue,state\.currentId,playedHistory\)/);
  assert.match(app,/audio\.onNativeTrack=[\s\S]{0,2000}followInShuffle\(/);
  const service=readFileSync(new URL('../app/src/main/kotlin/com/interbus/ondaplayer/PlaybackService.kt',import.meta.url),'utf8');
  assert.match(service,/shufflePreviousIndex\(/);assert.match(service,/PlayerModesPolicy\.restore\(ids, order\)/);
  assert.doesNotMatch(service,/order\.addAll\(next\)/,'a ordem original não é trocada pela sorteada');
});
