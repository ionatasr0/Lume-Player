// Onda 0.14.2.4 — compartilhar o que está tocando, cortar áudio, playlist e velocidade no player,
// próximas músicas mais legíveis, segurar faixa para ver opções e Onda Labs.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {clampRange,trimName,MIN_SECONDS,MAX_SECONDS} from '../app/src/main/assets/www/android-trim.js';
import {wrapLines,STORY_WIDTH,STORY_HEIGHT} from '../app/src/main/assets/www/android-story.js';
import {SPEEDS,cleanSpeed,speedLabel,formatLength,queueSummary} from '../app/src/main/assets/www/android-player-tools.js';
import {cleanExperiment,sortExperiments,LAB_STATUS} from '../app/src/main/assets/www/android-labs.js';
import {trackIdOf,HOLD_MS,HOLD_SLOP,TRACK_SELECTOR} from '../app/src/main/assets/www/android-long-press.js';
import {createNativeMedia} from '../app/src/main/assets/www/android-media.js';

const root=fileURLToPath(new URL('..',import.meta.url));
const read=file=>readFileSync(path.join(root,file),'utf8');
const www=file=>read('app/src/main/assets/www/'+file);
const java=file=>read('app/src/main/java/com/interbus/ondaplayer/'+file);

test('cortar: trecho entre 1 s e 30 min, sempre dentro da música',()=>{
  assert.equal(MIN_SECONDS,1);assert.equal(MAX_SECONDS,1800);
  assert.deepEqual(clampRange(10,40,200,'start'),{start:10,end:40});
  assert.deepEqual(clampRange(195,240,200,'start'),{start:195,end:200},'fim não passa da música');
  assert.deepEqual(clampRange(199.8,200,200,'start'),{start:199,end:200},'início deixa 1 s antes do fim');
  assert.deepEqual(clampRange(50,50.5,200,'end'),{start:49.5,end:50.5},'mover o fim empurra o início');
  assert.deepEqual(clampRange(30,10,200,'start'),{start:30,end:31},'mover o início empurra o fim');
  assert.deepEqual(clampRange(0,0.4,200,'end'),{start:0,end:1});
  assert.deepEqual(clampRange(0,3600,4000,'end'),{start:1800,end:3600},'no máximo 30 min');
  assert.deepEqual(clampRange(-5,'x',0,'end'),{start:0,end:0},'sem duração, nada a cortar');
  assert.equal(trimName({title:'Horizonte'},62,92),'Horizonte (1.02–1.32)','sem dois-pontos no nome do arquivo');
  assert.equal(trimName(null,0,30),'Trecho (0.00–0.30)');
});

test('cartão story: 1080×1920 e textos longos cabem com reticências',()=>{
  assert.deepEqual([STORY_WIDTH,STORY_HEIGHT],[1080,1920]);
  const measure=t=>t.length*10;
  assert.deepEqual(wrapLines(measure,'Uma música curta',500,2),['Uma música curta']);
  assert.deepEqual(wrapLines(measure,'um dois tres quatro cinco seis sete oito nove dez',100,2),['um dois','tres…']);
  assert.deepEqual(wrapLines(measure,'Supercalifragilisticexpialidocious',100,1),['Supercali…']);
  assert.deepEqual(wrapLines(measure,'',100,2),[]);
});

test('velocidade: de 0,5× a 2×, com rótulo em português',()=>{
  assert.deepEqual(SPEEDS,[.5,.75,1,1.25,1.5,2]);
  assert.equal(cleanSpeed(3),2);assert.equal(cleanSpeed(.1),.5);assert.equal(cleanSpeed('x'),1);assert.equal(cleanSpeed(1.333),1.33);
  assert.equal(speedLabel(1),'1×');assert.equal(speedLabel(1.25),'1,25×');assert.equal(speedLabel(.5),'0,5×');
});

test('fila: total, o que falta depois da atual e tempo legível',()=>{
  assert.equal(formatLength(0),'0 min');assert.equal(formatLength(20),'menos de 1 min');assert.equal(formatLength(48*60),'48 min');assert.equal(formatLength(65*60),'1 h 05 min');
  const t=(id,d)=>({id,duration:d});
  const summary=queueSummary([t('a',180),t('b',240),t('c',120),undefined],'b');
  assert.equal(summary.count,3);assert.equal(summary.total,540);assert.equal(summary.upcoming,1);assert.equal(summary.remaining,120);
  assert.equal(summary.label,'3 faixas · 9 min');assert.equal(summary.detail,'Depois desta: 1 faixa · 2 min');
  assert.equal(queueSummary([t('a',60)],'a').detail,'Esta é a última da fila');
  assert.equal(queueSummary([],'a').label,'Fila vazia');
});

test('velocidade vai ao serviço nativo e volta pelo estado (letras sincronizadas usam playbackRate)',()=>{
  const commands=[];
  globalThis.OndaAndroid={command:json=>commands.push(JSON.parse(json)),hasTrack:()=>true,snapshot:()=>'{}',playbackSpeed:()=>1.25,consumeNativeModes:()=>'{}',pendingSleep:()=>'null'};
  try{
    const element=Object.assign(new EventTarget(),{pause(){},play:async()=>{},load(){},getAttribute:()=>null,removeAttribute(){},playbackRate:1});
    const media=createNativeMedia(element);let changes=0;media.addEventListener('ratechange',()=>changes++);
    assert.equal(media.playbackRate,1.25,'velocidade guardada já na abertura');
    media.setSpeed(1.5);assert.deepEqual(commands.at(-1),{action:'speed',value:1.5});assert.equal(media.playbackRate,1.5);
    media.playbackRate=9;assert.deepEqual(commands.at(-1),{action:'speed',value:2},'limite de 2×');
    globalThis.__ondaNativeState({id:'a',playing:true,position:1,duration:100,speed:.75});
    assert.equal(media.playbackRate,.75);assert.equal(element.defaultPlaybackRate,.75,'vídeos também');assert.ok(changes>=3);
    assert.equal(typeof media.entry,'function');assert.deepEqual(Object.keys(media.entry({id:'x',title:'X'})).sort(),['album','artist','asset','demo','duration','favorite','id','title','video']);
  }finally{delete globalThis.OndaAndroid;delete globalThis.__ondaNativeState;delete globalThis.__ondaEqualizerState;}
});

test('Onda Labs: experimentos validados e em ordem (prontos, beta, em breve)',()=>{
  assert.deepEqual(Object.keys(LAB_STATUS),['ready','beta','soon']);
  assert.equal(cleanExperiment({id:'X Y',title:'a'}),null);assert.equal(cleanExperiment({id:'mix',title:'  '}),null);assert.equal(cleanExperiment(null),null);
  const x=cleanExperiment({id:'onda-mix',title:'Onda Mix',status:'??',icon:'<svg>'});
  assert.equal(x.status,'soon');assert.equal(x.icon,'flask');assert.equal(x.open,null);
  const list=sortExperiments([cleanExperiment({id:'cc',title:'C',status:'soon'}),cleanExperiment({id:'b2',title:'B',status:'beta'}),cleanExperiment({id:'a2',title:'A',status:'ready',open(){}})]);
  assert.deepEqual(list.map(e=>e.id),['a2','b2','cc']);
});

test('segurar faixa: atalho para as opções em biblioteca, fila, recentes e histórico',()=>{
  assert.ok(HOLD_MS>=400&&HOLD_MS<=650);assert.ok(HOLD_SLOP>=8);
  assert.equal(trackIdOf({dataset:{track:'a'}}),'a');assert.equal(trackIdOf({dataset:{queueItem:'b'}}),'b');
  assert.equal(trackIdOf({dataset:{recentTrack:'c'}}),'c');assert.equal(trackIdOf({dataset:{historyTrack:'d'}}),'d');assert.equal(trackIdOf({dataset:{}}),null);
  for(const s of ['[data-track]','[data-queue-item]','[data-recent-track]','[data-history-track]'])assert.ok(TRACK_SELECTOR.includes(s));
  const js=www('android-long-press.js');
  assert.match(js,/\[data-queue-drag\]/,'a alça de arrastar da fila continua só arrastando');
  assert.match(js,/contextmenu/);assert.match(js,/held\?\.contains\(event\.target\)/,'só o toque da própria faixa é ignorado');
  assert.match(www('app.js'),/bindLongPress\(document\.body,\{onHold:id=>\{if\(state\.tracks\.some\(t=>t\.id===id\)\)playlists\.openTrackMenu\(id\);\}\}\)/);
});

test('tela e estilos: Playlist e Mais no player, diálogos novos, Labs no Início',()=>{
  const html=www('index.html');
  assert.match(html,/<div class="expanded-bottom-tools"><button type="button" data-lyrics-toggle[^]*?data-sleep-timer[^]*?data-player-playlist[^]*?data-player-more/);
  for(const id of ['player-tools','story-dialog','trim-dialog'])assert.match(html,new RegExp(`<dialog id="${id}"`));
  for(const v of ['0.5','0.75','1','1.25','1.5','2'])assert.match(html,new RegExp(`data-speed="${v}"`));
  assert.match(html,/<div class="home-cards" id="home-cards"><div id="home-labs" class="home-labs" hidden><\/div><\/div>/); // V2: Labs compacto, Sua Onda pelo logo.
  assert.doesNotMatch(html,/id="home-sua-onda"/);
  for(const icon of ['share','scissors','speed','flask'])assert.match(html,new RegExp(`<symbol id="i-${icon}"`));
  const links=[...html.matchAll(/<link rel="stylesheet" href="([^"]+)">/g)].map(m=>m[1]);
  assert.ok(links.indexOf('android-player-tools.css')>links.indexOf('android-player-extras.css'));assert.equal(links.at(-2),'android-motion.css');assert.equal(links.at(-1),'design-tokens.css');
  const app=www('app.js');
  for(const name of ['setupStory','setupTrim','setupPlayerTools','bindLongPress','setupLabs'])assert.match(app,new RegExp(`import \\{[^}]*${name}`));
  assert.match(www('queue-ui.js'),/is-played/);assert.match(www('queue-ui.js'),/revealCurrent/);
  assert.match(www('android-share.js'),/previous\?\.\(event\)/,'Onda Share da letra repassa respostas que não são dele');
});

test('nativo: story vira JPEG 1080×1920, corte pelo Media3 Transformer, nada do usuário é alterado',()=>{
  const share=java('NativeShare.java'),trim=java('NativeTrimmer.java'),saver=java('MediaSaver.java'),main=java('MainActivity.java'),service=read('app/src/main/kotlin/com/interbus/ondaplayer/PlaybackService.kt');
  assert.match(share,/data:image\/jpeg;base64,/);assert.match(share,/STORY_WIDTH/);assert.match(share,/MediaSaver\.saveImage/);
  assert.match(trim,/setAudioMimeType\(MimeTypes\.AUDIO_AAC\)/);assert.match(trim,/ClippingConfiguration/);assert.match(trim,/setRemoveVideo\(true\)/);
  assert.match(trim,/OndaAudioController\.sourceUri/,'lê pelo mesmo caminho do player (sem cópia)');
  assert.match(saver,/RELATIVE_PATH/);assert.match(saver,/IS_PENDING/);assert.match(saver,/FOLDER="Onda"/);
  assert.doesNotMatch(saver,/\.delete\((?!uri)/,'só desfaz o próprio arquivo pendente');
  const tools=read('app/src/main/kotlin/com/interbus/ondaplayer/NativePlayerTools.kt');assert.match(tools,/share\.story\(/);assert.match(tools,/trimmer\.start\(/);assert.doesNotMatch(main,/public void (shareStory|trimAudio)\(/);assert.match(main,/@JavascriptInterface public double playbackSpeed\(\)/);
  assert.match(service,/"speed"\s*->/);assert.match(service,/setPlaybackSpeed\(speed\(this\)\)/);
  const manifest=read('app/src/main/AndroidManifest.xml');
  assert.match(manifest,/WRITE_EXTERNAL_STORAGE" android:maxSdkVersion="28"/);assert.match(manifest,/WRITE_SETTINGS/);
  assert.match(read('app/build.gradle'),/media3-transformer:\$media3Version/);
});

test('música removida não volta sozinha (id, conteúdo ou endereço), e dá para trazer de volta',async()=>{
  const {loadRemoved,rememberRemoved,isRemoved,withoutRemoved,clearRemoved}=await import('../app/src/main/assets/www/android-removed.js');
  const data=new Map(),storage={getItem:k=>data.get(k)??null,setItem:(k,v)=>data.set(k,String(v)),removeItem:k=>data.delete(k)};
  assert.deepEqual(loadRemoved(storage),[]);
  rememberRemoved({id:'demo-x',demo:true},storage);assert.deepEqual(loadRemoved(storage),[],'demonstrações não entram');
  const list=rememberRemoved({id:'a',title:'Life Goes On',artist:'BTS',contentHash:'h1',nativeSource:{uri:'content://x/a'}},storage);
  assert.equal(list.length,1);assert.equal(isRemoved(list,{id:'a'}),true);
  assert.equal(isRemoved(list,{id:'novo-id',contentHash:'h1'}),true,'mesmo conteúdo com outro id');
  assert.equal(isRemoved(list,{id:'b',nativeSource:{uri:'content://x/a'}}),true,'mesmo arquivo');
  assert.equal(isRemoved(list,{id:'b',contentHash:'h2'}),false);
  assert.deepEqual(withoutRemoved([{id:'a'},{id:'b'}],list).map(e=>e.id),['b']);
  rememberRemoved({id:'a',contentHash:'h1'},storage);assert.equal(loadRemoved(storage).length,1,'sem duplicar');
  clearRemoved(storage);assert.deepEqual(loadRemoved(storage),[]);
  data.set('onda:removed','{quebrado');assert.deepEqual(loadRemoved(storage),[],'dado ruim não quebra');
  const app=www('app.js');
  assert.match(app,/async function applyLibraryBatch\(entries\)\{\n  entries=withoutRemoved\(entries,loadRemoved\(\)\);/,'atualização das pastas pula as removidas');
  assert.match(app,/if\(automatic\)entries=withoutRemoved\(entries,removed\);/,'"Todo o aparelho" automático pula as removidas');
  assert.match(www('music-discovery-ui.js'),/onConfirm\(resolved\.items,\{automatic:true\}\)/);
  assert.match(app,/rememberRemoved\(track\);updateRemovedSetting\(\);/);
});

test('Início: playlists em fileira no lugar dos cartões grandes; Últimas tocadas em duas colunas',()=>{
  const html=www('index.html'),shell=www('android-shell.js'),css=www('android-card-art.css');
  assert.doesNotMatch(html,/home-favorite-playlist|home-favorite-artist/);assert.doesNotMatch(shell,/highlight-card/);
  assert.ok(html.indexOf('id="home-cards"')<html.indexOf('id="home-playlists"')&&html.indexOf('id="home-playlists"')<html.indexOf('id="home-recent"'));
  assert.match(html,/<h2 id="home-playlists-title">Suas playlists favoritas<\/h2>/);
  assert.match(css,/#home-recent\.recent-grid\{grid-template-columns:repeat\(2,minmax\(0,1fr\)\)/);
});

