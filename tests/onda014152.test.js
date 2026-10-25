// Onda 0.14.15.2 — estética e velocidade: abertura, deslizar entre telas, nome rolante, vídeo e "Abrir com Onda".
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {MARQUEE_PAUSE,marqueeDuration} from '../app/src/main/assets/www/android-marquee.js';
import {formatClock,nextSpeed,speedText,sideOf,resumeAt,loadPositions,savePosition,VIDEO_SPEEDS,POSITIONS_KEY} from '../app/src/main/assets/www/android-video.js';
import {setupSectionNavigation} from '../app/src/main/assets/www/navigation.js';

const root=fileURLToPath(new URL('..',import.meta.url));
const read=file=>readFileSync(path.join(root,file),'utf8'),www=file=>read('app/src/main/assets/www/'+file);

test('nome rolante: espera 6,5 s no começo e rola numa velocidade de leitura',()=>{
  assert.equal(MARQUEE_PAUSE,6500);
  assert.equal(marqueeDuration(340),10000);assert.equal(marqueeDuration(10),1200,'mínimo para não dar tranco');assert.equal(marqueeDuration(-5),1200);
  const css=www('android-fluid.css');
  assert.match(css,/\.marquee-inner\[data-text\]:not\(\[data-text=""\]\)::after\{content:attr\(data-text\)/,'a cópia vem do ::after (texto do título fica intacto)');
  assert.match(css,/h2#expanded-title\{display:block;-webkit-line-clamp:unset;white-space:nowrap/);
  assert.match(css,/#media-stage\{width:min\(80%,42dvh,330px\)/,'capa menor');
  assert.match(www('app.js'),/bindMarquee\(\$\('expanded-title'\),\{active:\(\)=>state\.expanded,motion:motionAllowed/);
});

test('player de vídeo: tempo, velocidade, toque duplo e continuar de onde parou',()=>{
  assert.equal(formatClock(0),'0:00');assert.equal(formatClock(75.9),'1:15');assert.equal(formatClock(3725),'1:02:05');assert.equal(formatClock(NaN),'0:00');
  assert.deepEqual(VIDEO_SPEEDS,[1,1.25,1.5,2,0.5,0.75]);assert.equal(nextSpeed(1),1.25);assert.equal(nextSpeed(.75),1);assert.equal(nextSpeed(3),1);
  assert.equal(speedText(1.25),'1,25×');
  assert.equal(sideOf(20,400),-1);assert.equal(sideOf(200,400),0);assert.equal(sideOf(380,400),1);assert.equal(sideOf(10,0),0);
  assert.equal(resumeAt(3,100),0,'começo: do início');assert.equal(resumeAt(40,100),40);assert.equal(resumeAt(97,100),0,'quase no fim: do início');assert.equal(resumeAt(12,0),12);
  const store=new Map(),storage={getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,v)};
  savePosition('v1',40,100,storage);assert.equal(loadPositions(storage).v1.t,40);
  savePosition('v1',99,100,storage);assert.equal(loadPositions(storage).v1,undefined,'terminou: esquece');
  for(let i=0;i<70;i++)savePosition('x'+i,30,100,storage);assert.equal(Object.keys(JSON.parse(store.get(POSITIONS_KEY))).length,60,'guarda no máximo 60');
  storage.setItem(POSITIONS_KEY,'{quebrado');assert.deepEqual(loadPositions(storage),{});
});

test('deslizar entre telas: a tela segue o dedo, resiste na borda e volta ao lugar',()=>{
  const panel=()=>({hidden:false,inert:false,style:{},classList:{set:new Set(),add(c){this.set.add(c);},remove(c){this.set.delete(c);},toggle(){}},setAttribute(){},focus(){},animate:()=>({finished:Promise.resolve(),cancel(){}})});
  // 2026: Início · Pastas · Biblioteca · Configurações · Pesquisar (as três da biblioteca dividem uma tela).
  const library=panel(),panels={home:panel(),folders:library,files:library,settings:panel(),search:library};
  const nav=setupSectionNavigation({panels,buttons:[],motionEnabled:()=>false,onChange(){},readScroll:()=>0,writeScroll(){}});
  globalThis.innerWidth=400;
  nav.drag(-100);assert.equal(panels.home.style.transform,'translateX(-55.0px)');assert.ok(Number(panels.home.style.opacity)<1);assert.ok(panels.home.classList.set.has('is-dragging'));
  nav.release();assert.equal(panels.home.style.transform,'');assert.equal(panels.home.style.opacity,'');assert.equal(panels.home.classList.set.has('is-dragging'),false);
  nav.drag(-120);assert.equal(nav.step(1,{dragged:-120}),true);assert.equal(nav.active,'folders');assert.equal(panels.home.style.transform,'','a tela antiga não fica deslocada');
  nav.drag(100);assert.equal(nav.step(-1,{dragged:100}),true);assert.equal(nav.active,'home');
  nav.drag(80);assert.equal(panels.home.style.transform,'translateX(12.8px)','sem vizinha à esquerda: resiste');
  nav.step(-1,{dragged:80});assert.equal(nav.active,'home');assert.equal(panels.home.style.transform,'');
  const js=www('navigation.js');assert.match(js,/addEventListener\('lostpointercapture',event=>\{if\(event\.target!==surface\)return;/,'captura do filho não cancela o deslize');
  assert.match(www('interface-motion.js'),/lostpointercapture',event=>\{if\(event\.target===surface\)gesture=null;\}/);
  assert.match(www('android-fluid.css'),/#navigation-swipe\{touch-action:pan-y pinch-zoom\}/);
});

test('abertura começa no primeiro quadro e o app aparece por baixo',()=>{
  const html=www('index.html');
  assert.ok(html.indexOf('<dialog id="launch-intro"')<html.indexOf('<script src="android-launch-early.js"></script>'));
  assert.ok(html.indexOf('android-launch-early.js')<html.indexOf('<div class="app-shell"'),'logo no começo do body');
  assert.match(www('android-launch-early.js'),/settings\.animations===false/);assert.match(www('android-launch-early.js'),/prefers-reduced-motion: reduce/);
  assert.match(www('android-launch.js'),/const early=dialog\.open&&Number\.isFinite\(startedAt\);/);
  // 2026: o app aparece em cascata (ou num único movimento, se a entrada dos ícones estiver desligada).
  assert.match(www('app.js'),/reveal:\(\)=>\{if\(!cascadeAllowed\(\)\|\|!cascadeIn\(\)\)\$\('navigation-swipe'\)\.animate/);
  // A abertura anima só transform/opacity: nada de traço desenhado (stroke-dashoffset) nem blur.
  const launch=www('android-launch.css');assert.match(launch,/@keyframes onda-launch-run\{to\{transform:translateX\(-50%\)\}\}/);
  assert.doesNotMatch(launch+www('android-fluid.css'),/stroke-dashoffset|filter:blur|onda-launch-draw/);
  assert.match(www('android-launch-early.js'),/settings\.launchAnimation===false/);
});

test('Vídeos e "Abrir com Onda": tipos aceitos, vídeo à parte da música e áudio de fora fora da biblioteca',()=>{
  const manifest=read('app/src/main/AndroidManifest.xml');
  assert.match(manifest,/android:name="\.MainActivity" android:exported="true" android:launchMode="singleTask"/);
  for(const type of ['audio/\\*','video/\\*','application/ogg','application/x-flac'])assert.match(manifest,new RegExp(`<data android:mimeType="${type}" />`));
  assert.match(manifest,/<action android:name="android\.intent\.action\.VIEW" \/>/);
  const app=www('app.js'),html=www('index.html');
  assert.match(app,/if\(record\.kind==='video'\)\{libraryVideos\.push\(materialize\(record\)\);continue;\}/,'vídeos ficam fora de state.tracks');
  assert.match(app,/const libraryVisible=\(\)=>visibleLibraryTracks\(state\.tracks\.filter\(t=>!t\.external\)/);
  assert.match(app,/globalThis\.__ondaExternalOpen=\(\)=>\{handleExternalOpen\(\);\};/);
  assert.doesNotMatch(html,/data-collection="videos"/);assert.match(html,/id="video-add"/);assert.match(html,/android-video\.css/);
  const main=read('app/src/main/java/com/interbus/ondaplayer/MainActivity.java');
  assert.match(main,/public synchronized String consumeExternalOpen\(\)/);assert.match(main,/public void videoMode\(boolean on\)/);assert.match(main,/www\/native-thumb\//);
  assert.match(main,/new String\[\]\{"video\/\*"\}/,'Escolher vídeos pede só vídeo');
  assert.match(read('app/src/main/kotlin/com/interbus/ondaplayer/OndaAudioController.kt'),/val external = ExternalOpen\.uri\(id\)/);
  assert.match(www('music-discovery-ui.js'),/chooseVideos:async\(\)=>/);
  assert.match(www('music-discovery-ui.js'),/autoScan[\s\S]*allowVideos:false/,'busca automática continua só de áudio');
});
