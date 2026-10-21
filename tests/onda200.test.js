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

test('tema automático: segue o celular; Branco/AMOLED escolhidos continuam',()=>{
  assert.deepEqual(cleanAppearance({theme:'auto'}),{theme:'auto',glass:false});
  assert.equal(resolveTheme('auto','light'),'light');assert.equal(resolveTheme('auto','dark'),'dark');assert.equal(resolveTheme('amoled','light'),'amoled');
  assert.equal(systemTheme({OndaAndroid:{systemTheme:()=>'light'}}),'light');
  assert.equal(systemTheme({matchMedia:()=>({matches:true})}),'light');assert.equal(systemTheme({}),'dark');
  const root={dataset:{}};applyAppearance(root,{theme:'auto'},'light');assert.deepEqual(root.dataset,{theme:'light',glass:'false',themeSetting:'auto'});
  applyAppearance(root,{theme:'dark'});assert.deepEqual(root.dataset,{theme:'dark',glass:'false'});
  assert.match(www('index.html'),/<option value="auto">Automático · igual ao celular<\/option>/);
  assert.match(www('app.js'),/if\(saved\.themeVersion!==2&&\(!saved\.theme\|\|saved\.theme==='dark'\)\)state\.theme='auto';/,'só quem estava no Escuro padrão migra');
  assert.match(java('MainActivity.java'),/UI_MODE_NIGHT_MASK/);assert.match(java('MainActivity.java'),/__ondaSystemTheme/);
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
  assert.match(www('app.js'),/const libraryFilters=\['all','favorites','imports','albums','folders','playlists'\];/);
  assert.match(www('index.html'),/id="tab-folders"[^>]*>Pastas <span id="folder-count">/);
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
  assert.match(fadeCurve(3,true),/Volume sobe em 3 s/);assert.match(fadeCurve(3,false),/sem fade/);
  const service=java('PlaybackService.java'),loud=java('OndaLoudness.java');
  assert.match(service,/case "boost":/);assert.match(service,/case "fade":/);assert.match(service,/sleepGain\*fadeGain\*equalizer\.volumeScale\(\)/);
  assert.match(service,/onIsPlayingChanged/);assert.match(loud,/MAX_BOOST=3f/);assert.match(loud,/Math\.pow\(10,gainDb\/20\)\*boost/);
  assert.match(java('LoudnessAudioProcessor.java'),/softLimit/,'picos limitados: distorce, mas não estoura');
  assert.match(www('index.html'),/data-boost="3"[^>]*>300%/);
  assert.match(www('app.js'),/registerFade\(\{labs,media:audio,notify:toast\}\)/);
});
