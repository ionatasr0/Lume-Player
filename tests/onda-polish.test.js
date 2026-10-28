import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {folderTree,treeNode,subtreeTracks,sortFolderTracks,totalDuration,folderShelf,loadRecentFolders,rememberFolder,FOLDER_SORTS} from '../app/src/main/assets/www/android-folders.js';
import {humanName} from '../app/src/main/assets/www/android-explorer.js';

const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const www=file=>readFileSync(path.join(root,'app/src/main/assets/www',file),'utf8');
const storage=()=>{const m=new Map();return {getItem:k=>m.get(k)??null,setItem:(k,v)=>m.set(k,String(v))};};
const t=(id,extra={})=>({id,title:id,duration:60,...extra});
const groups=[
  {id:'g-music',storage:'Armazenamento interno',path:'Music',tracks:[t('solta')]},
  {id:'g-mpb',storage:'Armazenamento interno',path:'Music/MPB',tracks:[t('sina',{fileName:'02 Sina.flac',trackNumber:2,addedAt:1}),t('flor',{fileName:'01 Flor.flac',trackNumber:1,addedAt:3})]},
  {id:'g-elis',storage:'Armazenamento interno',path:'Music/MPB/Elis',tracks:[t('aguas'),t('so')]},
  {id:'g-sd',storage:'Cartão SD',path:'Viagem',tracks:[t('trem')]}
];

test('Pastas: "Tocar com subpastas" junta a pasta e todas as de dentro',()=>{
  const roots=folderTree(groups),music=treeNode(roots,['Armazenamento interno','Music']);
  assert.deepEqual(subtreeTracks(music).map(x=>x.id).sort(),['aguas','flor','sina','so','solta']);
  assert.deepEqual(subtreeTracks(treeNode(roots,['Armazenamento interno','Music','MPB','Elis'])).map(x=>x.id),['aguas','so']);
  assert.deepEqual(subtreeTracks(null),[]);
});

test('Pastas: ordem por nome do arquivo, número da faixa ou mais recentes, sem mexer na lista original',()=>{
  const list=groups[1].tracks;
  assert.deepEqual(sortFolderTracks(list,'name').map(x=>x.id),['flor','sina']);
  assert.deepEqual(sortFolderTracks(list,'track').map(x=>x.id),['flor','sina']);
  assert.deepEqual(sortFolderTracks(list,'recent').map(x=>x.id),['flor','sina']);
  assert.deepEqual(sortFolderTracks([t('b',{fileName:'10.mp3'}),t('a',{fileName:'9.mp3'})]).map(x=>x.id),['a','b'],'ordem numérica natural');
  assert.deepEqual(list.map(x=>x.id),['sina','flor']);
  assert.deepEqual(Object.keys(FOLDER_SORTS),['name','track','recent']);
});

test('Pastas: duração total legível',()=>{
  assert.equal(totalDuration([]),'');
  assert.equal(totalDuration([{duration:20}]),'1 min');
  assert.equal(totalDuration([{duration:1500},{duration:1500}]),'50 min');
  assert.equal(totalDuration([{duration:3600},{duration:720}]),'1 h 12 min');
});

test('Suas pastas: fixadas primeiro, depois as tocadas há pouco; sem nenhuma, as maiores',()=>{
  const s=storage();
  assert.deepEqual(loadRecentFolders(s),[]);
  rememberFolder('g-sd',s);rememberFolder('g-elis',s);rememberFolder('g-sd',s);
  assert.deepEqual(loadRecentFolders(s),['g-sd','g-elis']);
  assert.deepEqual(folderShelf(groups,{pinned:['g-mpb'],recent:loadRecentFolders(s)}).map(f=>f.id),['g-mpb','g-sd','g-elis']);
  assert.deepEqual(folderShelf(groups,{pinned:['sumiu'],recent:[]}).map(f=>f.id)[0],'g-mpb','pasta apagada não aparece; cai nas maiores');
  assert.equal(folderShelf(groups,{pinned:[],recent:[],limit:2}).length,2);
  s.setItem('onda:recent-folders','quebrado');assert.deepEqual(loadRecentFolders(s),[]);
});

test('Explorer: nomes que a pessoa entende',()=>{
  assert.equal(humanName('Cartão SD · 082C-DEA0'),'Cartão SD');
  assert.equal(humanName('082c-dea0'),'Cartão SD');
  assert.equal(humanName('external_primary'),'Armazenamento interno');
  assert.equal(humanName('Music'),'Music');
  assert.equal(humanName(''),'Pasta');
});

test('Explorer: cores só pelo tema, uma ação principal, resto no "⋯"',()=>{
  const css=www('android-explorer.css');
  assert.doesNotMatch(css,/#f4f4f4|#d0e89d|background:#000\b|#171717|#252525/i,'sem cores fixas do tema escuro');
  assert.match(css,/var\(--text\)/);assert.match(css,/var\(--panel\)/);
  const js=www('android-explorer.js');
  // 1.0.3: a seleção saiu; a ação da pasta é a estrela (favoritar = pôr na biblioteca).
  assert.doesNotMatch(js,/explorer-select-all|explorer-import-selected/,'sem seleção por caixas');
  assert.match(js,/id="explorer-play-all" class="primary-button"/);assert.match(js,/id="explorer-favorite" class="subtle-button explorer-favorite"/);
  assert.match(js,/menu\('Mais opções do Explorer','<button[^']*id="explorer-pick"/,'Selecionar arquivos fica no menu');
  assert.match(js,/<summary>Saiba mais<\/summary>/,'explicação longa recolhida');
  assert.match(js,/getElementById\('files-screen'\)\.append\(panel\)/,'Explorer mora dentro de Pastas');
});

test('Explorador antigo sai da interface; boas-vindas abrem o novo Explorer',()=>{
  const html=www('index.html'),app=www('app.js'),welcome=www('android-welcome.js');
  assert.doesNotMatch(html,/data-identify-music|class="identify-music"/);
  assert.doesNotMatch(welcome,/openWithDeviceScan|openFolders/);
  assert.match(welcome,/choice==='device'\)explorer\.device\?\.\(\);else explorer\.folders\?\.\(\)/);
  assert.match(app,/explorer:\{device:\(\)=>globalThis\.__ondaExplorerDevice\?\.\(\),folders:\(\)=>globalThis\.__ondaExplorerAuthorize\?\.\(\)\}/);
  assert.match(app,/__ondaExplorerDevice=async\(\)=>\{globalThis\.__ondaOpenExplorer\(\);/);
  assert.match(app,/composePastasAvailable\?\.\(\)\)\{globalThis\.OndaAndroid\.composePastasPermission\(\);return;\}/,'APK usa o pedido nativo de Pastas');
  assert.match(app,/if\(await explorerControls\?\.permission\?\.\(\)&&state\.autoAddDevice&&!globalThis\.OndaAndroid\?\.configureCatalogDiscovery\)musicDiscoveryControls\?\.autoScan\?\.\(\);/,'fallback web preserva o comportamento anterior');
  // A busca em segundo plano e o seletor de arquivos continuam.
  assert.match(app,/musicDiscoveryControls\?\.autoScan\?\.\(\)/);assert.match(app,/chooseNativeFiles\(\{allFormats:true\}\)/);
});

test('Pastas abre a lista de pastas; Biblioteca sem busca nem faixa de pastas no topo',()=>{
  const app=www('app.js'),html=www('index.html'),css=www('android-design.css');
  assert.match(app,/panels:\{home:\$\('home-screen'\),folders:\$\('files-screen'\)/);
  assert.match(app,/const strip=false;\$\('library-folder-strip'\)\.hidden=true;/);
  assert.match(app,/homeShell\?\.renderFolders\(\{folders,favorites,pinned:folderPrefs\.pinned/); // V2 prioriza favoritas na grade.
  assert.match(html,/id="home-folders-all"/);assert.match(html,/id="folder-menu"/);assert.match(html,/id="folder-search"/);
  assert.match(html,/<details class="onda-menu library-filter-menu"[\s\S]*?id="library-engine-flac"/,'Somente FLAC no menu');
  assert.match(css,/body\[data-section=files\] #library \.library-toolbar/);
  // Tocar uma música na pasta: a fila é a pasta.
  assert.match(app,/state\.filter==='folders' \? \(folderSelection\?[^:]+:treeList\|\|\[\]\)/);
});

test('Library 2: catálogo automático respeita opt-out e Explorer mantém reprodução temporária',()=>{
  const app=www('app.js'),welcome=www('android-welcome.js'),js=www('android-explorer.js'),html=www('index.html');
  // Novas instalações usam descoberta automática; opt-out persistido continua desligado.
  assert.match(app,/autoAddDevice:saved\.autoAddDevice!==false/);
  assert.match(welcome,/profile\.scope!=='device'\|\|!autoAdd\(\)\|\|scanning/);
  assert.match(app,/if\(state\.autoAddDevice&&!globalThis\.OndaAndroid\?\.configureCatalogDiscovery\)musicDiscoveryControls\?\.autoScan\?\.\(\);/);
  assert.match(html,/id="settings-auto-add" role="switch">/);assert.doesNotMatch(html,/id="settings-auto-add"[^>]*checked/);
  // 1.0.3: Pastas sem as abas "Na biblioteca / No aparelho" (abre direto no aparelho).
  assert.doesNotMatch(html,/id="folder-source"/);
  // Tocar do aparelho: registro temporário no nativo, faixas externas (fora das contagens e da biblioteca).
  assert.match(js,/preview:typeof native\.explorerPreview==='function'/);
  assert.match(js,/kind:'everything'/);assert.match(js,/all:true/);
  assert.match(app,/const track=\{\.\.\.record,url:`native:\$\{record\.id\}`,artwork:[^;]*?external:true/);
  assert.match(app,/set\('collection-all',state\.tracks\.filter\(t=>!t\.external&&t\.kind!=='video'\)\.length\)/);
  const native=readFileSync(path.join(root,'app/src/main/java/com/interbus/ondaplayer/NativeExplorer.java'),'utf8');
  assert.match(native,/void preview\(String request,String json\)/);assert.match(native,/JSONObject record=file\(/,'só locais validados tocam');
  assert.doesNotMatch(native.slice(native.indexOf('void preview'),native.indexOf('void list(')),/register\(context/,'tocar não grava referência na biblioteca');
});

test('Abertura 2026.2: fone cai, onda como água, frase e assinatura JoojDevs; sem flash azul ao tocar',()=>{
  const html=www('index.html'),css=www('android-launch.css'),design=www('android-design.css');
  assert.match(html,/class="launch-fall"[\s\S]*?class="launch-phone"/);assert.match(html,/class="launch-splash"/);assert.match(html,/class="launch-water"/);
  assert.match(html,/<span id="launch-message">Aperte o play\. Desligue o resto\.<\/span><span class="launch-sign">JoojDevs<\/span>/);
  for(const k of ['fall','land','fill','ring','drop','sign'])assert.match(css,new RegExp('@keyframes onda-launch-'+k+'\\{'));
  // Só transform/opacity: nada de desenhar traço, desfocar ou mexer em layout.
  const frames=[...css.matchAll(/@keyframes[^{]+\{([\s\S]*?\})\}/g)].map(m=>m[1]).join('');
  assert.doesNotMatch(frames,/(?:^|[{;])\s*(?:top|left|width|height|margin|stroke|filter)\s*:/);
  // Nada visível antes da hora (preenchimento "both" usa o primeiro quadro durante o atraso).
  assert.match(css,/@keyframes onda-launch-ring\{0%\{opacity:0;/);assert.match(css,/@keyframes onda-launch-drop\{0%\{opacity:0;/);
  assert.match(www('android-launch.js'),/duration=2400,/);
  assert.match(design,/html,html \*\{-webkit-tap-highlight-color:transparent\}/);
});
