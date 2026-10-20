// Onda 0.14.2.1 Alpha — Aleatório/Favoritar na notificação, segurar para pular 5 s e Temporizador.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,mkdtempSync,rmSync} from 'node:fs';
import {execFileSync} from 'node:child_process';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {holdTarget,holdLabel,HOLD_DELAY,HOLD_REPEAT,HOLD_STEP,formatSleep,optionLabel,SLEEP_OPTIONS} from '../app/src/main/assets/www/android-player-extras.js';
import {createNativeMedia} from '../app/src/main/assets/www/android-media.js';

const root=fileURLToPath(new URL('..',import.meta.url));
const read=file=>readFileSync(path.join(root,file),'utf8');
const java=file=>read('app/src/main/java/com/interbus/ondaplayer/'+file);

test('segurar Anterior/Próxima pula 5 s sem passar do começo nem do fim',()=>{
  assert.equal(HOLD_STEP,5);assert.ok(HOLD_DELAY>=350&&HOLD_DELAY<=600,'toque curto continua trocando de faixa');assert.ok(HOLD_REPEAT>=250);
  assert.equal(holdTarget(20,200,5),25);assert.equal(holdTarget(20,200,-5),15);
  assert.equal(holdTarget(3,200,-5),0,'não vai antes do início');
  assert.equal(holdTarget(198,200,5),199.5,'para meio segundo antes do fim (não pula de faixa)');
  assert.equal(holdTarget(10,NaN,5),null,'sem duração conhecida, não pula');
  assert.equal(holdLabel(10),'+10 s');assert.equal(holdLabel(-15),'−15 s');
});

test('rótulos do temporizador',()=>{
  assert.deepEqual(SLEEP_OPTIONS,[15,30,45,60,90,120]);
  assert.equal(formatSleep(null),'Timer');assert.equal(formatSleep({mode:'track'}),'Fim da música');
  assert.equal(formatSleep({mode:'time',remaining:1500}),'25 min');assert.equal(formatSleep({mode:'time',remaining:61}),'2 min');
  assert.equal(formatSleep({mode:'time',remaining:3}),'1 min');assert.equal(formatSleep({mode:'time',remaining:5400}),'1 h 30');assert.equal(formatSleep({mode:'time',remaining:3600}),'1 h');
  assert.equal(optionLabel(30),'30 min');assert.equal(optionLabel(60),'1 h');assert.equal(optionLabel(90),'1 h 30');assert.equal(optionLabel(120),'2 h');
});

function fakeBridge(changes={}){
  const commands=[];let pending=changes;
  return {commands,bridge:{
    command:json=>commands.push(JSON.parse(json)),hasTrack:()=>true,snapshot:()=>'{}',
    consumeNativeModes:()=>{const out=JSON.stringify(pending);pending={};return out;},pendingSleep:()=>'null'
  }};
}
const element=()=>Object.assign(new EventTarget(),{pause(){},play:async()=>{},load(){},getAttribute:()=>null,removeAttribute(){}});

test('a fila enviada ao serviço leva aleatório, ordem original e favoritas',async()=>{
  const {commands,bridge}=fakeBridge();globalThis.OndaAndroid=bridge;
  try{
    const media=createNativeMedia(element());media.favoriteOf=id=>id==='b';
    media.restoreNativeSession();
    media.setQueue([{id:'a',title:'A'},{id:'b',title:'B'}],'off',{shuffle:true,order:['b','a']});
    const queue=commands.filter(c=>c.action==='queue').at(-1);
    assert.equal(queue.shuffle,true);assert.deepEqual(queue.order,['b','a']);
    assert.deepEqual(queue.queue.map(t=>[t.id,t.favorite]),[['a',false],['b',true]]);
    media.setFavorite('a',true);assert.deepEqual(commands.at(-1),{action:'favorite',id:'a',favorite:true});
    media.setTrack({id:'a',title:'A'});await media.play();
    const play=commands.filter(c=>c.action==='play').at(-1);assert.equal(play.shuffle,true);assert.deepEqual(play.order,['b','a']);
  }finally{delete globalThis.OndaAndroid;}
});

test('mudanças feitas na notificação chegam ao app uma vez (inclusive com o app fechado)',()=>{
  const {bridge}=fakeBridge({favorites:{a:true},shuffle:true,order:['a','b','c'],queue:['b','c','a']});globalThis.OndaAndroid=bridge;
  try{
    const media=createNativeMedia(element()),seen=[];media.onNativeModes=changes=>seen.push(changes);
    media.restoreNativeSession();
    assert.equal(seen.length,1,'na abertura do app');assert.deepEqual(seen[0].favorites,{a:true});assert.deepEqual(seen[0].queue,['b','c','a']);
    globalThis.__ondaNativeState({id:'a',playing:true,position:1,duration:100,modesChanged:false});
    assert.equal(seen.length,1,'sem pendência, nada a aplicar');
  }finally{delete globalThis.OndaAndroid;delete globalThis.__ondaNativeState;}
});

test('temporizador: o app pede ao serviço e mostra o que o serviço conta',()=>{
  const {commands,bridge}=fakeBridge();globalThis.OndaAndroid=bridge;
  try{
    const media=createNativeMedia(element());let changes=0;media.addEventListener('sleepchange',()=>changes++);
    media.setSleep({mode:'time',minutes:30});assert.deepEqual(commands.at(-1),{action:'sleep',mode:'time',minutes:30});
    assert.equal(media.sleepState().mode,'time');assert.ok(media.sleepState().remaining>1790);
    media.setSleep({mode:'track'});assert.deepEqual(commands.at(-1),{action:'sleep',mode:'track'});
    media.setSleep(null);assert.deepEqual(commands.at(-1),{action:'sleep',mode:'off'});assert.equal(media.sleepState(),null);
    media.restoreNativeSession();
    globalThis.__ondaNativeState({id:'a',playing:true,position:1,duration:100,sleep:{mode:'time',remaining:600}});
    assert.equal(Math.round(media.sleepState().remaining),600);
    globalThis.__ondaNativeState({id:'a',playing:false,position:1,duration:100,sleep:null});
    assert.equal(media.sleepState(),null,'o serviço desligou ao pausar');assert.ok(changes>=5);
  }finally{delete globalThis.OndaAndroid;delete globalThis.__ondaNativeState;}
});

test('regras nativas: aleatório preserva a faixa atual e volta à ordem; fade e prazo do temporizador',()=>{
  const out=mkdtempSync(path.join(tmpdir(),'onda-modes-java-'));
  try{
    execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',out,path.join(root,'app/src/main/java/com/interbus/ondaplayer/PlayerModesPolicy.java'),path.join(root,'tests/java/PlayerModesPolicyTest.java')],{stdio:'pipe'});
    assert.match(execFileSync('java',['-cp',out,'com.interbus.ondaplayer.PlayerModesPolicyTest'],{encoding:'utf8',stdio:['ignore','pipe','pipe']}),/Player modes policy passed/);
  }finally{rmSync(out,{recursive:true,force:true});}
});

test('notificação: Aleatório e Favoritar como ações da sessão (13+) e da notificação (8–12); motor continua MediaPlayer',()=>{
  const service=java('PlaybackService.java');
  assert.match(service,/new PlaybackState\.CustomAction\.Builder\(ACTION_SHUFFLE/);assert.match(service,/new PlaybackState\.CustomAction\.Builder\(ACTION_FAVORITE/);
  assert.match(service,/onCustomAction\(String action,Bundle extras\)/);
  assert.match(service,/action\("shuffle_toggle",5\)[\s\S]*"Anterior"[\s\S]*"Próxima"[\s\S]*action\("favorite_toggle",6\)/,'Aleatório | Anterior | Play | Próxima | Favoritar');
  assert.match(service,/setShowActionsInCompactView\(1,2,3\)/);
  assert.match(service,/sleepGain\*equalizer\.volumeScale\(\)/,'fade do temporizador no volume');
  assert.match(service,/if\(sleepAfterTrack\)\{finishTrackForSleep\(\);return;\}/);
  assert.match(service,/new MediaPlayer\(\)/);assert.doesNotMatch(service,/ExoPlayer|media3/i);
  for(const icon of ['ic_notify_shuffle','ic_notify_shuffle_on','ic_notify_favorite','ic_notify_favorite_on'])assert.match(read(`app/src/main/res/drawable/${icon}.xml`),/<vector/);
  const activity=java('MainActivity.java');
  assert.match(activity,/public String consumeNativeModes\(\)/);assert.match(activity,/public String pendingSleep\(\)/);
  assert.match(java('NativeModeStore.java'),/putBoolean\("pending",false\)/,'pendência lida uma vez só');
});

test('timer ao lado de Letras e diálogo com as opções',()=>{
  const html=read('app/src/main/assets/www/index.html');
  assert.match(html,/<div class="expanded-bottom-tools"><button type="button" data-lyrics-toggle[^]*?<\/button><button type="button" data-sleep-timer/);
  for(const minutes of [15,30,45,60,90,120])assert.match(html,new RegExp(`data-sleep-minutes="${minutes}"`));
  assert.match(html,/data-sleep-track>Fim desta música/);assert.match(html,/data-sleep-off hidden>Desligar temporizador/);
  assert.match(html,/<symbol id="i-sleep"/);
});
