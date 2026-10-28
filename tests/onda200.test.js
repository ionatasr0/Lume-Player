// Onda 0.200.21.10b1 — tema automático, Pastas, deslizar sem travar, Forçar volume e Fade in/out (Labs).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {folderOf,groupFolders,fromAbsolutePath,missingFolderIds} from '../app/src/main/assets/www/android-folders.js';
import {cleanAppearance,resolveTheme,systemTheme,applyAppearance} from '../app/src/main/assets/www/appearance.js';
import {cleanExtras} from '../app/src/main/assets/www/android-media.js';
import {BOOSTS,boostLabel} from '../app/src/main/assets/www/android-player-tools.js';
import {fadeLabel,fadeCurve,FADE_MIN,FADE_MAX} from '../app/src/main/assets/www/android-labs-fade.js';

const root=fileURLToPath(new URL('..',import.meta.url));
const read=file=>readFileSync(path.join(root,file),'utf8');
const www=file=>read('app/src/main/assets/www/'+file),java=file=>read('app/src/main/java/com/interbus/ondaplayer/'+file);

test('três temas explícitos preservam escolha e migram Automático uma vez',()=>{
  assert.deepEqual(cleanAppearance({theme:'auto'},'light'),{theme:'light'});
  assert.equal(resolveTheme('auto','light'),'light');assert.equal(resolveTheme('auto','dark'),'dark');assert.equal(resolveTheme('amoled','light'),'dark');
  assert.equal(systemTheme({OndaAndroid:{systemTheme:()=>'light'}}),'light');
  assert.equal(systemTheme({matchMedia:()=>({matches:true})}),'light');assert.equal(systemTheme({}),'dark');
  const root={dataset:{}};applyAppearance(root,{theme:'classic'},'light');assert.deepEqual(root.dataset,{theme:'classic'});
  applyAppearance(root,{theme:'dark'},'light');assert.deepEqual(root.dataset,{theme:'dark'});
  for(const theme of ['dark','classic','light'])assert.ok(www('index.html').includes('value="'+theme+'"'));
  assert.doesNotMatch(www('index.html'),/<option value="auto">/);
  assert.doesNotMatch(www('app.js'),/state\.theme='auto'/,'a escolha explícita não volta ao automático');
  assert.match(read('app/src/main/kotlin/com/interbus/ondaplayer/WebViewPresentation.kt'),/UI_MODE_NIGHT_MASK/);
  assert.match(java('MainActivity.java'),/WebViewPresentation.systemTheme/);
  assert.match(read('app/src/main/AndroidManifest.xml'),/configChanges="[^"]*uiMode/,'trocar o tema do celular não recria a tela');
});

test('pastas: caminho do arquivo vira pasta (aparelho, cartão SD, MediaStore antigo)',()=>{
  assert.deepEqual(folderOf({id:'a',nativeSource:{documentId:'primary:Music/Rock/a.mp3'}}),{key:'Armazenamento interno|Music/Rock',name:'Rock',path:'Music/Rock',storage:'Armazenamento interno'});
  assert.equal(folderOf({id:'b',nativeSource:{documentId:'1234-ABCD:Forro/b.mp3'}}).storage,'Cartão SD');
  assert.equal(folderOf({id:'c',nativeSource:{provider:'mediastore',relativePath:'Download/WhatsApp Audio/',volume:'external_primary'}}).name,'WhatsApp Audio');
  assert.equal(folderOf({id:'d',nativeSource:{provider:'mediastore'}}),null);
  assert.equal(folderOf({id:'d',nativeSource:{provider:'mediastore'}},{d:{storage:'Armazenamento interno',parts:['Music','Antigas']}}).path,'Music/Antigas');
  assert.equal(folderOf({id:'x',demo:true}),null);assert.equal(folderOf({id:'e',nativeSource:{documentId:'msf:42'}}),null,'arquivo escolhido sem caminho');
  assert.equal(folderOf({id:'r',nativeSource:{documentId:'primary:solta.mp3'}}).name,'Raiz do aparelho');
  assert.deepEqual(fromAbsolutePath('/storage/emulated/0/Music/Rock/x.mp3'),{storage:'Armazenamento interno',parts:['Music','Rock']});
  const t=(id,doc,extra={})=>({id,title:id,duration:60,nativeSource:{documentId:doc},...extra});
  const groups=groupFolders([t('1','primary:Music/A/CD1/1.mp3'),t('2','primary:Music/B/CD1/2.mp3'),t('3','primary:Music/B/CD1/3.mp3'),t('4','primary:Music/B/v.mp4',{kind:'video'})]);
  assert.deepEqual(groups.map(g=>g.label),['A/CD1','B/CD1'],'nomes iguais mostram a pasta de cima');
  assert.equal(groups[1].tracks.length,2);assert.equal(groups[1].duration,120);
  assert.deepEqual(groupFolders([t('1','primary:Music/Rock/1.mp3'),t('2','primary:Music/Pop/2.mp3')],{},'rock').map(g=>g.name),['Rock']);
  assert.deepEqual(missingFolderIds([{id:'m',nativeSource:{provider:'mediastore'}},{id:'n',nativeSource:{provider:'mediastore',relativePath:'Music/'}},{id:'o',demo:true}]),['m']);
  // V2: Pastas abre pelo Início; a categoria Pastas favoritadas permanece na Biblioteca.
  assert.match(www('app.js'),/const libraryFilters=\['all','albums','artists','starred','favorites','playlists','videos','imports'\];/);
  assert.doesNotMatch(www('index.html'),/id="section-(folders|search)"/);
  assert.match(www('index.html'),/id="home-folders-all"/);
  assert.match(java('AndroidMusicDiscovery.java'),/put\("relativePath"/,'músicas novas já guardam a pasta');
  assert.match(java('NativeFolders.java'),/RELATIVE_PATH/);assert.doesNotMatch(java('NativeFolders.java'),/\.(delete|update|insert)\(/,'só leitura');
});

test('deslizar a capa: sem a imagem seguir o dedo; troca como o botão',()=>{
  const js=www('android-track-gestures.js'),code=js.replace(/\/\/.*$/gm,'');
  assert.doesNotMatch(code,/style\.transform\s*=/,'nada de transform por movimento do dedo');
  assert.doesNotMatch(code,/trackSwipe/,'sem animação própria do gesto');
  assert.match(code,/if\(decision==='next'\)onNext\?\.\(\);else if\(decision==='previous'\)onPrevious\?\.\(\);/);
  assert.match(www('app.js'),/const swipeNext=\(\)=>\{if\(!current\(\)\)return;markDirection\(1\);next\(\);\}/,'mesma direção/animação do botão Próxima');
});

test('Forçar volume (até 300%) e Fade in/out: limites, rótulos e nativo',()=>{
  assert.deepEqual(BOOSTS,[1,1.5,2,2.5,3]);assert.equal(boostLabel(2.5),'250%');
  assert.deepEqual(cleanExtras({boost:9,fade:'sim',fadeMs:50}),{boost:3,fade:false,fadeMs:500});
  assert.deepEqual(cleanExtras({boost:.5,fade:true,fadeMs:60000}),{boost:1,fade:true,fadeMs:12000});
  assert.equal(fadeLabel(2.5),'2,5 s');assert.equal(FADE_MIN,.5);assert.equal(FADE_MAX,12);
  assert.match(fadeCurve(3,true),/nos últimos 3 s, descendo/);assert.match(fadeCurve(3,false),/sem fade/);
  const service=read('app/src/main/kotlin/com/interbus/ondaplayer/PlaybackService.kt'),loud=read('app/src/main/kotlin/com/interbus/ondaplayer/OndaLoudness.kt');
  assert.match(service,/"boost"\s*->/);assert.match(service,/"fade"\s*->/);assert.match(service,/sleepGain\s*\*\s*fadeGain\s*\*\s*equalizer!!\.volumeScale\(\)/);
  assert.match(service,/onIsPlayingChanged/);assert.match(loud,/MAX_BOOST\s*=\s*3f/);assert.match(loud,/Math\.pow\(10\.0,\s*gainDb \/ 20\)\.toFloat\(\) \* boost/);
  assert.match(java('LoudnessAudioProcessor.java'),/softLimit/,'picos limitados: distorce, mas não estoura');
  assert.match(www('index.html'),/data-boost="3"[^>]*>300%/);
  assert.match(www('app.js'),/registerFade\(\{labs,media:audio,notify:toast\}\)/);
});

test('b2 — pastas: ordem escolhida, mover e fixar no Início',async()=>{
  const {orderFolders,moveFolder,togglePin,loadFolderPrefs,saveFolderPrefs}=await import('../app/src/main/assets/www/android-folders.js');
  const list=[{id:'a'},{id:'b'},{id:'c'}];
  assert.deepEqual(orderFolders(list,['c','a']).map(f=>f.id),['c','a','b'],'as ordenadas primeiro; novas no fim');
  assert.deepEqual(moveFolder(list,'c',-1),['a','c','b']);assert.deepEqual(moveFolder(list,'a',-1),['a','b','c'],'não passa do topo');
  let prefs={order:[],pinned:[]};prefs=togglePin(prefs,'b');assert.deepEqual(prefs.pinned,['b']);prefs=togglePin(prefs,'b');assert.deepEqual(prefs.pinned,[]);
  const data=new Map(),storage={getItem:k=>data.get(k)??null,setItem:(k,v)=>data.set(k,v)};
  saveFolderPrefs({order:['x'],pinned:['y']},storage);assert.deepEqual(loadFolderPrefs(storage),{order:['x'],pinned:['y']});
  data.set('onda:folder-prefs','{ruim');assert.deepEqual(loadFolderPrefs(storage),{order:[],pinned:[]});
  const html=www('index.html');
  assert.ok(html.indexOf('id="tab-folders"')<html.indexOf('id="tab-favorites"'),'aba Pastas logo depois de Todas');
  assert.match(html,/id="library-folder-strip"/);assert.match(html,/id="folder-organize"/);assert.match(html,/id="folder-pin"/);assert.match(html,/id="home-folders-section"/);
});

test('b2 — fade só na saída',()=>{
  // Objetivo 2: FadePolicy em Kotlin (mesma assinatura vista do Java).
  const fade=readFileSync(new URL('../app/src/main/kotlin/com/interbus/ondaplayer/FadePolicy.kt',import.meta.url),'utf8');
  assert.match(fade,/@JvmStatic fun gain\(position: Long, duration: Long, fadeMs: Int\): Float/);assert.doesNotMatch(fade,/sinceStart/);
  assert.doesNotMatch(read('app/src/main/kotlin/com/interbus/ondaplayer/PlaybackService.kt'),/fadeGain\s*=\s*0f/,'nunca começa a música em silêncio');
  assert.match(www('android-labs-fade.js'),/title:'Fade de saída'/);
});

test('b2 — desempenho: trocar de música e abrir/fechar o player não refazem a página inteira',()=>{
  const app=www('app.js');
  const playing=app.slice(app.indexOf('function updatePlaying()'),app.indexOf('function patchLibraryPlayback()'));
  assert.doesNotMatch(playing,/renderLibrary\(\)/,'play/pausa/troca só corrige as linhas que mudaram');assert.match(playing,/patchLibraryPlayback\(\)/);
  assert.match(app,/if\(state\.expanded&&libraryLoaded\)\{libraryDirty=true;return;\}/,'biblioteca escondida atrás do player não é redesenhada');
  assert.match(app,/function renderHome\(\) \{if\(state\.expanded\|\|state\.section!=='home'\)\{homeDirty=true;return;\}/,'o Início também espera enquanto outra aba está visível');
  const expanded=app.slice(app.indexOf('function applyExpanded('),app.indexOf('function setExpanded('));
  assert.doesNotMatch(expanded,/el\.inert=true/,'sem inert no fundo (recalculava o estilo de tudo)');
  assert.match(app,/document\.body\.classList\.toggle\('bar-hidden',!miniPlayerVisible\(\{section:state\.section,expanded:false/,'abrir o player não mexe na variável herdada da página');
  assert.match(www('queue-ui.js'),/if\(!force&&!visible\(\)\)\{dirty=true;/,'fila escondida não é redesenhada');
  assert.match(www('track-metadata.js'),/const albumKeys=new WeakMap\(\);/);
  assert.match(www('android-motion.js'),/tokensAt>3000/);
});

