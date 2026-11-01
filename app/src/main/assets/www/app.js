import {setupNativePlayerChrome} from './android-native-chrome.js';
import {nativePlaylists,readNativePlaylistsWithoutLegacy,migrateNativePlaylists,readNativePlaylists,readNativePlaylistTracks,persistNativePlaylist,deleteNativePlaylist,forgetNativePlaylistTrack,syncPlayerCatalog,syncPlayerSelection} from './android-player-library.js';
import {composePlayerEnabled} from './android-compose-player.js';
import {setupComposeHome} from './android-compose-home.js';
import {setupComposeSettings,setupSettingsV2} from './android-compose-settings.js';
import {setupComposeHotbar} from './android-compose-hotbar.js';
import {setupComposeLibrary} from './android-compose-library.js';
import {setupLibraryV2} from './android-library-v2.js';
import {reconcileLibraryRows,appendLibraryRows} from './library-rows.js';
import {trackFormatLabel,setupFolderSourceKeys} from './main-screens.js';
import {bindMiniplayerDrag} from './miniplayer.js';
import {setupPlayerBeta,playbackOrigin} from './player-beta.js';
import {setupSettingsBeta} from './settings-beta.js';
import {setupAudioFidelity} from './audio-fidelity.js';
import {setupDeviceVideos,deviceVideoMeta,sortVideos,filterVideos} from './videos-beta.js';
import {createExplorerPanel,setupExplorer,commitExplorerRecords,createLibraryMutationQueue,explorerThumb as explorerThumbForMenu} from './android-explorer.js';
import {cleanBackground,averageColor} from './android-ambient.js';
import {setupPlayerModes,migratePlayerSettings,cleanCoverStyle} from './android-player-modes.js';
import {setupHoldSeek,setupSleepTimer} from './android-player-extras.js';
import {setupStory} from './android-story.js';
import {setupTrim} from './android-trim.js';
import {setupPlayerTools,queueSummary} from './android-player-tools.js';
import {setupComposePastas} from './android-compose-pastas.js';
import {setupFolderMenu} from './android-folder-menu.js';
import {bindLongPress,setupTrackMenuV2} from './android-long-press.js';
import {setupLabs} from './android-labs.js';
import {registerFade} from './android-labs-fade.js';
import {registerAudioLab} from './android-labs-audio.js';
import {registerAudioLabPro} from './android-labs-audio-pro.js';
import {groupFolders,loadKnownFolders,saveKnownFolders,missingFolderIds,resolveFolders,loadFolderPrefs,saveFolderPrefs,orderFolders,moveFolder,togglePin,folderTree,treeNode,treeChildren,parentPath,subtreeTracks,FOLDER_SORTS,sortFolderTracks,totalDuration,loadRecentFolders,rememberFolder,folderShelf} from './android-folders.js';
import {GROUP_KINDS,groupTracks,groupMembers} from './android-groups.js';
import {STARRED_KIND,starredGroups,starredMembers,deviceLocationOf,starredKey} from './starred-folders.js';
import {loadRemoved,rememberRemoved,withoutRemoved,clearRemoved} from './android-removed.js';
import {bindTrackSwipe} from './android-track-gestures.js';
import {markDirection} from './android-motion.js';
import {setupLibraryEngine,mergeLibraryRecord,visibleLibraryTracks,planLibraryBatch} from './android-library-engine.js';
import {setupPlayerLayout} from './android-player-layout.js';
import {setupAndroidShell} from './android-shell.js';
import {agoraQueue,agoraAutoQueue,agoraSummary,agoraCollections,agoraList,agoraListIds,shuffled} from './android-agora.js';
import {setupVault} from './android-vault.js';
import {setupSuaOnda} from './android-sua-onda.js';
import {setupWelcome} from './android-welcome.js';
import {mergeNativeFormat} from './android-format.js';
import { formatTime, parseFilename, filterTracks, sortTracks, shuffleArray, upcomingIds, nextId, fileSignature, readTags, mediaInfo, formatTechnical } from './core.js';
import {setupOffline} from './android-offline.js';
import {createNativeMedia} from './android-media.js';
import {createAudioEngine,setupWaveform} from './audio-engine.js';
import {bindVerticalSwipe,animateSheet,sheetPull} from './player-motion.js';
import {bindTabSwipe,setupLogoGreeting,latestFrame} from './interface-motion.js';
import {setupPlaylists} from './playlist-ui.js';
import {cleanQueue,restoreQueue,removeFromQueue,moveInQueue,addToQueue,playbackContext,shuffledQueue,previousInQueue,followInShuffle,rememberPlayed} from './queue.js';
import {setupQueueView} from './queue-ui.js';
import {albumKey,groupAlbums,filterAlbums,sortAlbumTracks,hasAlbum,supplementTags,cleanTrackEdit} from './track-metadata.js';
import {setupTrackEditor} from './track-editor.js';
import {setupMusicFile,applyFileResult} from './music-file.js';
import {setupQueuePages,nextQueueTrack,renderQueixo,manualQueueSnapshot,restoreManualQueue} from './android-queue-pages.js';
import {commitDirectTracks,isDirectTrack} from './android-library.js';
import {setupMusicDiscovery} from './music-discovery-ui.js';
import {collectMusic} from './music-discovery.js';
import {hashBlob} from './content-hash.js';
import {applyAppearance,cleanAppearance} from './appearance.js';
import {EQ_FREQUENCIES,cleanEqualizer,frequencyLabel} from './equalizer.js';
import {setupEqualizer} from './android-equalizer.js';
import {setupSectionNavigation,setupResponsiveNavigation,bindSectionSwipe,miniPlayerVisible,mainPlaylist,sectionTab} from './navigation.js';
import {setupLibraryPins} from './android-library-pins.js';
import {bindMarquee} from './android-marquee.js';
import {setupVideoPlayer,formatClock} from './android-video.js';

const $ = id => document.getElementById(id);
const audio = createNativeMedia($('audio'));
const playerBeta = composePlayerEnabled()?(()=>{let origin='Minha Biblioteca';try{origin=localStorage.getItem('onda:playback-origin')||origin;}catch{}return {origin:()=>origin,setOrigin:value=>{origin=String(value||'Minha Biblioteca');try{localStorage.setItem('onda:playback-origin',origin);}catch{}globalThis.dispatchEvent?.(new Event('onda-native-chrome'));}};})():setupPlayerBeta({player:$('expanded-player')});
setupResponsiveNavigation({nav:$('onda-navigation')});
const icon = name => `<svg aria-hidden="true"><use href="#i-${name}"/></svg>`;
const escape = value => String(value ?? '').replace(/[&<>"']/g, c => ({ '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;' }[c]));
let saved = {};
try { saved = JSON.parse(localStorage.getItem('onda:settings') || '{}') || {}; } catch {}
if(saved&&typeof saved==='object'&&Object.prototype.hasOwnProperty.call(saved,'glass')){
  delete saved.glass; // Retire only Glass; retain the theme, queue and unknown preferences.
  try{localStorage.setItem('onda:settings',JSON.stringify(saved));}catch{}
}
const audioEngine=createAudioEngine(audio,{volume:Number.isFinite(saved.volume) ? saved.volume : .75,muted:saved.muted===true});
const demos = [
  { id:'demo-orbita', title:'Órbita', artist:'Estúdio ONDA', album:'Sessão ONDA, Vol. 01', duration:32, url:'audio/orbita.mp3', artwork:'assets/cover-orbita.svg', color:0, demo:true, addedAt:3, description:'Uma pausa no mundo.<br>Um universo no seu fone.' },
  { id:'demo-horizonte', title:'Horizonte', artist:'Estúdio ONDA', album:'Sessão ONDA, Vol. 01', duration:32, url:'audio/horizonte.mp3', artwork:'assets/cover-horizonte.svg', color:1, demo:true, addedAt:2, description:'O dia desacelera.<br>A música encontra o caminho.' },
  { id:'demo-mare', title:'Maré mansa', artist:'Estúdio ONDA', album:'Sessão ONDA, Vol. 01', duration:32, url:'audio/mare.mp3', artwork:'assets/cover-mare.svg', color:2, demo:true, addedAt:1, description:'Respire fundo.<br>Deixe o som ir e vir.' }
];
for(const track of demos)Object.assign(track,{format:'MP3',mime:'audio/mpeg',kind:'audio'});
const trackOverrides={};
for(const track of demos){const edit=saved.trackOverrides?.[track.id];if(edit&&typeof edit==='object'){const clean=cleanTrackEdit(edit,track);if(clean){trackOverrides[track.id]=clean;Object.assign(track,clean);}}}
const storedFavorites = Array.isArray(saved.favorites) ? saved.favorites.filter(id => typeof id === 'string') : [];
const state = { normalize:saved.normalize!==false, dynamicBackground:cleanBackground(saved.dynamicBackground), section:'home', homePlaylistId:typeof saved.homePlaylistId==='string' ? saved.homePlaylistId : null, tracks:[...demos], favorites:new Set(storedFavorites), filter:'collection', query:'', sort:'recent', currentId:null, queue:[], manualQueueIds:[], baseQueue:[], shuffle:false, ...cleanAppearance(saved), equalizer:cleanEqualizer(saved.equalizer), repeat:['off','all','one'].includes(saved.repeat) ? saved.repeat : 'off', importing:false, expanded:false, layoutMode:'expanded', animations:saved.animations!==false,iconCascade:saved.iconCascade!==false,autoAddDevice:saved.autoAddDevice!==false, swipeTabs:saved.swipeTabs!==false, barCollapsed:saved.barCollapsed===true };
// Os três temas são escolhas explícitas. Automático antigo é resolvido uma vez na migração.
globalThis.__ondaSystemTheme=()=>{};
let requestedExpanded=state.expanded;
let modeAnimation=null,modeSerial=0,waveVisualizer=null;
let volumeReturnFocus=null,volumeLimitNotified=false;
let db = null;
let dbReady;
let toastTimer;
let deletionId = null;
let dragDepth = 0;
let queueReturnFocus = null;
let loadingVersion = 0;
let viewReturnFocus = null;
let offlineControls = null;
let musicDiscoveryControls=null;
let progressNodes=null,homeShell=null,libraryOverview=null,libraryPins=null,videoPlayer=null,deviceVideos=null,videosShown=false,libraryVideos=[],videoMenuOpen=null,playerLayout=null,libraryEngine=null,playerModes=null;
let playerView=migratePlayerSettings(saved);
const explorerPanel=createExplorerPanel();
let explorerControls=null,explorerOpen=false,welcomeControls=null;
// A sugestão "Não encontrou suas músicas?" só aparece na Biblioteca, com poucas músicas.
const updateExplorerHint=()=>explorerControls?.showHint(state.section==='files'&&!explorerOpen&&state.tracks.filter(t=>!t.demo).length<10);
const serializeLibraryMutation=createLibraryMutationQueue();
let libraryFlacOnly=false;
let playlists=null,logoGreeting=null,navigation=null,queueViews=[],trackEditor=null,musicFile=null,playerPages=null,albumSelection=null;
const systemMotion=matchMedia('(prefers-reduced-motion: reduce)');
const motionAllowed=()=>state.animations && !systemMotion.matches;
const libraryFilters=['all','albums','artists','starred','favorites','playlists','videos','imports'];
// 2026: Pastas e Pesquisar são abas da barra que usam a tela da Biblioteca; a Biblioteca agrupa por artista e gênero.
const libraryScreen=()=>['files','folders','search'].includes(state.section);
const groupMode=()=>state.filter==='artists'||state.filter==='starred';
// 1.0.3: Gêneros saiu; Pastas favoritadas (estrela em Pastas) usa a mesma tela de grupos.
const groupSpec=kind=>kind==='starred'?STARRED_KIND:GROUP_KINDS[kind];
const groupsOf=(kind,query='')=>kind==='starred'?starredGroups(libraryVisible(),savedExplorerFolders,knownFolders,query):groupTracks(libraryVisible(),kind,query);
const membersOf=(kind,id)=>kind==='starred'?starredMembers(libraryVisible(),savedExplorerFolders,knownFolders,id):groupMembers(libraryVisible(),kind,id);
let groupSelection=null,folderPath=[],treeList=null,treeNodeNow=null,folderQuery='',folderTreeSummary='',folderTreeTitle='Pastas';
let folderSort=(()=>{try{const v=localStorage.getItem('onda:folder-sort');return v in FOLDER_SORTS?v:'name';}catch{return 'name';}})();
// 0.200: Pastas da Biblioteca (a pasta escolhida e o que o Android já informou).
let folderSelection=null,knownFolders=loadKnownFolders(),folderPrefs=loadFolderPrefs(),organizingFolders=false;
// 0.14.15.2: as pastas só mudam quando a biblioteca muda; o Início pede a lista a cada troca de música.
let foldersCache=null;
const libraryFolders=(query='')=>{
  if(query)return orderFolders(groupFolders(libraryVisible(),knownFolders,query),folderPrefs.order);
  const key=[state.tracks,state.tracks.length,knownFolders,folderPrefs,folderPrefs.order,libraryFlacOnly];
  if(!foldersCache||foldersCache.key.some((v,i)=>v!==key[i]))foldersCache={key,value:orderFolders(groupFolders(libraryVisible(),knownFolders,''),folderPrefs.order)};
  return foldersCache.value;
};
let savedExplorerFolders=[],deviceQueueSession=null;
let libraryLoaded = false;
const savedTrackIds = new Set();
const current = () => state.tracks.find(t => t.id === state.currentId);
const viewTracksUnfiltered = () => groupMode() ? (groupSelection===null?[]:filterTracks(membersOf(state.filter,groupSelection),'all',state.query,state.favorites)) : state.filter==='folders' ? (folderSelection?filterTracks(libraryFolders().find(folder=>folder.id===folderSelection)?.tracks||[],'all',state.query,state.favorites):treeList||[]) : state.filter==='albums' ? sortAlbumTracks(filterTracks(state.tracks.filter(track=>track.kind!=='video'&&albumKey(track)===albumSelection),'all',state.query,state.favorites)) : state.filter==='playlists' ? playlists?.tracks(state.query) || [] : sortTracks(filterTracks(state.tracks, state.filter, state.query, state.favorites), state.sort);
// Arquivos abertos de outro app ("Abrir com Onda") tocam, mas não entram na biblioteca.
const libraryVisible=()=>visibleLibraryTracks(state.tracks.filter(t=>!t.external),libraryFlacOnly);
const viewTracks=()=>visibleLibraryTracks(viewTracksUnfiltered().filter(t=>!t.external),libraryFlacOnly);
const isPlaying = () => !audio.paused && !audio.ended;

function saveSettings() {
  // A session-only folder queue must not overwrite the last durable library bookmark.
  const previousSettings=(()=>{try{return JSON.parse(localStorage.getItem('onda:settings')||'{}');}catch{return {};}})();
  const ephemeral=!!deviceQueueSession||state.currentId?.startsWith('ext-');
  const durableIds=ids=>ids.filter(id=>!id.startsWith('ext-'));
  const sound=audioEngine.state();
  try { localStorage.setItem('onda:settings',JSON.stringify({...saved,
    favorites:[...state.favorites],trackOverrides,currentId:ephemeral?previousSettings.currentId:libraryLoaded?state.currentId:saved.currentId,
    queue:ephemeral?previousSettings.queue:libraryLoaded?durableIds(state.queue):saved.queue,baseQueue:ephemeral?previousSettings.baseQueue:libraryLoaded?durableIds(state.baseQueue):saved.baseQueue,shuffle:ephemeral?previousSettings.shuffle:libraryLoaded?state.shuffle:saved.shuffle,
    queueProvenance:ephemeral?previousSettings.queueProvenance:libraryLoaded?manualQueueSnapshot(durableIds(state.queue),state.manualQueueIds):saved.queueProvenance,
    volume:sound.volume,muted:sound.muted,repeat:state.repeat,layoutMode:'expanded',animations:state.animations,iconCascade:state.iconCascade,autoAddDevice:state.autoAddDevice,normalize:state.normalize!==false,swipeTabs:state.swipeTabs,
    barCollapsed:state.barCollapsed,homePlaylistId:state.homePlaylistId,theme:state.theme,themeVersion:3,equalizer:state.equalizer,coverStyle:playerView.coverStyle,lyricsOpen:playerView.lyricsOpen,dynamicBackground:state.dynamicBackground
  })); } catch {}
}

function updateAppearance() {
  applyAppearance(document.documentElement,state);
  globalThis.OndaAndroid?.setAppearance?.(state.theme);
  document.querySelector('meta[name="theme-color"]').content=getComputedStyle(document.documentElement).getPropertyValue('--color-bg').trim();
  $('settings-theme').value=state.theme;$('settings-cover-style').value=playerView.coverStyle;$('settings-background').value=state.dynamicBackground;
}

function toast(message, duration = 3600) {
  clearTimeout(toastTimer);
  $('toast').textContent = message;
  $('toast').hidden = false;
  toastTimer = setTimeout(() => { $('toast').hidden = true; }, duration);
}

function openDatabase() {
  return new Promise(resolve => {
    if (!('indexedDB' in window)) return resolve(null);
    let request;
    try { request = indexedDB.open('onda-music', 2); } catch { return resolve(null); }
    request.onupgradeneeded = () => {
      const database=request.result;
      if(!database.objectStoreNames.contains('tracks'))database.createObjectStore('tracks',{keyPath:'id'});
      if(!database.objectStoreNames.contains('playlists'))database.createObjectStore('playlists',{keyPath:'id'});
    };
    request.onsuccess = () => { db = request.result; db.onversionchange = () => { db.close(); db = null; }; resolve(db); };
    request.onerror = () => resolve(null);
    request.onblocked = () => { toast('Feche as outras abas do ONDA para atualizar e liberar a biblioteca.',7000); };
  });
}

function dbRequest(mode, operation, storeName='tracks') {
  return new Promise((resolve, reject) => {
    if (!db) return reject(new Error('Armazenamento indisponível'));
    let tx;
    try {
      tx = db.transaction(storeName, mode);
      const request = operation(tx.objectStore(storeName));
      tx.oncomplete = () => resolve(request.result);
      tx.onerror = () => reject(tx.error || new Error('Não foi possível salvar'));
      tx.onabort = () => reject(tx.error || new Error('Operação interrompida'));
    } catch(error) { reject(error); }
  });
}

function materialize(record) {
  if(['mediastore','document-tree','document'].includes(record.nativeSource?.provider)&&record.kind==='video')return {...record,url:`native-media/${record.id}`,artwork:`native-thumb/${record.id}.jpg`};
  if(['mediastore','document-tree','document'].includes(record.nativeSource?.provider))return {...record,url:record.kind==='video'?`native-media/${record.id}`:`native:${record.id}`,artwork:`native-art/${record.id}.jpg?v=${encodeURIComponent([record.fileSize||0,record.lastModified||0,record.contentHash||''].join('|'))}`};
  const info=mediaInfo({name:record.fileName || record.file.name || '',type:record.file.type}) || {};
  const normalized={...info,...record};
  const source=normalized.mime && record.file.type!==normalized.mime ? record.file.slice(0,record.file.size,normalized.mime) : record.file;
  return { ...normalized, url:URL.createObjectURL(source), artwork:record.cover ? URL.createObjectURL(record.cover) : normalized.kind==='video' ? 'assets/local-video.svg' : `assets/local-${['orbita','horizonte','mare'][(record.color || 0) % 3]}.svg` };
}

function toRecord(track) {
  const { url, artwork, ...record } = track;
  return record;
}

async function restoreLibrary() {
  db = await openDatabase();
  if (!db) {
    document.querySelector('.local-note small').textContent = 'Arquivos apenas nesta sessão';
    if(nativePlaylists())try{playlists.restore(readNativePlaylistsWithoutLegacy());}catch(error){toast(error.message);}
    libraryLoaded=true;saveSettings();offlineControls?.refreshLibrary();updateSettingsPanel();
    return;
  }
  try {
    const records = await dbRequest('readonly', store => store.getAll());
    for (const record of records) {
      if (['mediastore','document-tree','document'].includes(record.nativeSource?.provider)) {
        if(record.kind==='video'){libraryVideos.push(materialize(record));continue;} // 0.14.15.2: vídeos ficam à parte (Biblioteca → Vídeos), fora da fila de música.
        const referenced=materialize(record);state.tracks.push(referenced);savedTrackIds.add(record.id);
        if(record.storageVersion===3)audio.commitLinkedTrack?.(record.id);
      } else if (record.file instanceof Blob && record.kind!=='video') {
        const info=mediaInfo({name:record.fileName || record.file.name || '',type:record.file.type});
        if (record.tagVersion!==2 || info?.format==='FLAC' && !record.sampleRate) {
          const tags=await readTags(record.file);Object.assign(record,supplementTags(record,tags));if(tags.format==='FLAC')Object.assign(record,mergeNativeFormat(record,{...tags,formatVerified:true,nativeFormatVersion:1}));
          // A legacy Blob is retained until its original has been linked and committed.
        }
        const recovered=materialize(record);
        try { await audio.cacheTrack?.(recovered); } catch {}
        state.tracks.push(recovered);
        savedTrackIds.add(record.id);
      }
    }
    const playlistRecords=await dbRequest('readonly',store=>store.getAll(),'playlists');
    playlists.restore(await migrateNativePlaylists(playlistRecords));
    const stillInitial = loadingVersion === 0;
    if(stillInitial){Object.assign(state,restoreQueue(saved,state.tracks));state.manualQueueIds=restoreManualQueue(saved.queueProvenance,state.queue);loadCurrent();updateModes();}
    renderLibrary(); renderQueue(); updatePresentation();
  } catch(error) { toast(error?.message||'Não foi possível recuperar a biblioteca. Os dados existentes foram mantidos.'); }
  finally {libraryLoaded=true;saveSettings();offlineControls?.refreshLibrary();updateSettingsPanel();}
}

function homeSelection() {
  const record=mainPlaylist(playlists?.records || [],state.homePlaylistId);
  const ids=record ? record.trackIds : state.queue;
  const byId=new Map(state.tracks.map(track=>[track.id,track]));
  return {record,tracks:ids.map(id=>byId.get(id)).filter(Boolean)};
}

function upcomingQueueIds(){return state.queue.includes(state.currentId)?upcomingIds(state.queue,state.currentId,state.repeat):[...state.queue];}

// 0.200 b2: com o player aberto, Início e Biblioteca ficam escondidos atrás dele. Redesenhar os dois a cada troca de
// música era o que travava a passada; agora só marcam "sujo" e redesenham quando o player desce (com o app ocioso).
let homeDirty=false,libraryDirty=false;
const whenIdle=fn=>(globalThis.requestIdleCallback?requestIdleCallback(fn,{timeout:700}):setTimeout(fn,280));
function renderHome() {if(state.expanded||state.section!=='home'){homeDirty=true;return;}homeDirty=false;homeShell?.render();renderHomeFolders();}
function flushHidden(){
  if(state.expanded)return;
  if(libraryDirty){libraryDirty=false;renderLibraryNow();}
  if(homeDirty&&state.section==='home'){homeDirty=false;homeShell?.render();renderHomeFolders();}
}

function commitQueue(ids,{manual=false,addedIds=[],resetManual=false,message='Fila atualizada.'}={}){
  explorerControls?.cancelQueue?.();
  state.queue=cleanQueue(ids,state.tracks);
  state.manualQueueIds=resetManual?[]:manualQueueSnapshot(state.queue,[...state.manualQueueIds,...addedIds]).manual;
  state.baseQueue=manual?[...state.queue]:state.baseQueue.filter(id=>state.queue.includes(id));
  for(const id of state.queue)if(!state.baseQueue.includes(id))state.baseQueue.push(id);
  if(manual)state.shuffle=false;
  updateModes();renderQueue();saveSettings();$('queue-announcement').textContent=message;
}
function removeQueuedTrack(id){
  commitQueue(removeFromQueue(state.queue,id),{message:'Faixa removida da fila.'});
  toast(id===state.currentId?'Retirada da fila. A faixa atual continua tocando.':'Retirada da fila. O arquivo continua na biblioteca.');
}
function moveQueuedTrack(id,options){commitQueue(moveInQueue(state.queue,id,options),{manual:true,message:'Ordem da fila atualizada.'});}
function queueTrack(id,{next=false}={}){
  if(!state.tracks.some(track=>track.id===id))return;
  commitQueue(addToQueue(state.queue,id,{currentId:state.currentId,next}),{manual:true,addedIds:[id],message:next?'Faixa colocada a seguir.':'Faixa adicionada à fila.'});
  if(!current()){state.currentId=id;loadCurrent();}
  toast(next?'Essa toca a seguir.':'Adicionada à fila.');
}

function renderAlbums(data){
  const albums=data.albums;
  const selected=albums.find(album=>album.id===albumSelection);
  if(!selected)albumSelection=null;
  const mode=state.filter==='albums',overview=mode&&!selected;
  $('album-count').textContent=albums.length;
  $('album-browser').hidden=!overview;$('album-detail').hidden=!mode||!selected;
  if(overview){
    const visible=filterAlbums(albums,state.query);
    const unknown=state.tracks.filter(track=>!track.demo&&track.kind!=='video'&&!hasAlbum(track)).length;
    $('album-note').textContent=state.query&&!visible.length?'Nenhum álbum encontrado. Tente outro nome.':`${albums.length} ${albums.length===1?'álbum identificado':'álbuns identificados'} pelos dados dos arquivos.${unknown?` ${unknown} ${unknown===1?'faixa ainda está sem álbum':'faixas ainda estão sem álbum'}. Use “Editar nome e informações” nas opções da faixa para completar.`:''}`;
    $('album-grid').innerHTML=visible.map(album=>`<button class="album-card" data-open-album="${escape(album.id)}" aria-label="Abrir ${escape(album.title)}, ${escape(album.artist)}, ${album.tracks.length} faixas"><img src="${escape(album.artwork+(album.artwork.startsWith('native-art/')?'&size=384':''))}" alt="" loading="lazy"><span><strong>${escape(album.title)}</strong><small>${escape(album.artist)}${album.tracks.find(t=>Number(t.year)>0)?.year?' · '+escape(album.tracks.find(t=>Number(t.year)>0).year):''}</small><em>${album.tracks.length} ${album.tracks.length===1?'faixa':'faixas'}</em></span>${icon('arrow')}</button>`).join('');
  }
  if(selected)$('album-detail-info').textContent=`${selected.artist} · ${selected.tracks.length} ${selected.tracks.length===1?'faixa':'faixas'}`;
  return {overview,selected};
}

function renderFolders(){
  const folders=libraryFolders(),selected=folders.find(folder=>folder.id===folderSelection);
  if(!selected)folderSelection=null;
  const mode=state.filter==='folders',overview=mode&&!selected,visible=overview?libraryFolders(state.query):[];
  if($('folder-count'))$('folder-count').textContent=folders.length;
  $('folder-browser').hidden=!overview;$('folder-detail').hidden=!mode||!selected;
  // Atalho bem visível em "Todas": as pastas logo no topo.
  // 2026: "Suas pastas" saiu da lista de Músicas — virou estante no Início e no topo de Pastas.
  const strip=false;$('library-folder-strip').hidden=true;
  if(strip)$('folder-strip').innerHTML=folders.slice(0,12).map(folder=>`<button type="button" class="folder-chip" data-open-folder="${escape(folder.id)}"><span class="folder-chip-art"><img src="${escape(folder.artwork+(folder.artwork.startsWith('native-art/')?'&size=192':''))}" alt="" loading="lazy"></span><span><strong>${escape(folder.label)}</strong><small>${folder.tracks.length} ${folder.tracks.length===1?'música':'músicas'}</small></span></button>`).join('');
  // 2026 (estilo Musicolet): uma lista só — subpastas e, logo abaixo, as músicas desta pasta. Tocar uma música
  // usa a pasta como fila. Fora da árvore (busca ou organizar) continua a grade de cartões.
  const tree=overview&&!state.query&&!organizingFolders;
  $('folder-up').hidden=true;treeList=null;treeNodeNow=null;
  for(const id of ['folder-path','folder-actions','folder-shelf'])$(id).hidden=true;
  $('folder-search-toggle').hidden=!tree;$('folder-menu').hidden=!tree;
  if(!tree){$('folder-search-field').hidden=true;}
  if(tree){
    const roots=folderTree(folders);
    if(!folderPath.length&&roots.length===1)folderPath=[roots[0].storage];
    let node=treeNode(roots,folderPath);if(folderPath.length&&!node){folderPath=roots.length===1?[roots[0].storage]:[];node=treeNode(roots,folderPath);}
    treeNodeNow=node;
    const minDepth=roots.length===1?1:0;folderTreeTitle=node&&folderPath.length>minDepth?node.name:'Pastas';if(folderPath.length<=minDepth)$('folder-path').hidden=true;
    const q=folderQuery.trim().toLocaleLowerCase('pt-BR'),match=text=>!q||String(text||'').toLocaleLowerCase('pt-BR').includes(q);
    const list=(node?treeChildren(node):roots).filter(child=>match(child.name));
    $('folder-organize').hidden=true;$('folder-grid').classList.remove('is-organizing');$('folder-grid').classList.add('is-tree');
    if(folderPath.length>minDepth){$('folder-up').hidden=false;$('folder-up-label').textContent=folderPath.length-1>minDepth?folderPath.at(-2):'Pastas';}
    // Caminho clicável (some na raiz): Armazenamento › Music › MPB
    if(node&&folderPath.length>minDepth+1){$('folder-path').hidden=false;$('folder-path').innerHTML=folderPath.slice(0,-1).map((part,i)=>`${i?'<i aria-hidden="true">›</i>':''}<button type="button" data-folder-crumb="${i+1}">${escape(part)}</button>`).join('');}
    const songs=node?.group?sortFolderTracks(node.group.tracks,folderSort).filter(t=>match(t.title)||match(t.artist)||match(t.fileName)):[];
    treeList=songs;
    const count=n=>`${n} ${n===1?'música':'músicas'}`,subs=node?node.children.size:0;
    folderTreeSummary=!folders.length?'':node?[subs&&`${subs} ${subs===1?'subpasta':'subpastas'}`,node.group&&count(node.group.tracks.length),node.group&&totalDuration(node.group.tracks)].filter(Boolean).join(' · ')||count(node.count):`${folders.length} ${folders.length===1?'pasta':'pastas'} com música`;
    $('folder-note').textContent=!folders.length?'Suas pastas aparecem aqui quando o Onda encontra músicas.':q&&!list.length&&!songs.length?'Nada com esse nome nesta pasta.':node?'':'Onde estão suas músicas';
    $('folder-actions').hidden=!node||!node.count;
    // Na raiz: estante com as fixadas e as tocadas há pouco.
    const shelf=!node||(roots.length===1&&folderPath.length===1)?folderShelf(folders,{pinned:folderPrefs.pinned,recent:loadRecentFolders()}):[];
    $('folder-shelf').hidden=!shelf.length||!!q;
    if(shelf.length)$('folder-shelf-list').innerHTML=shelf.map(folder=>`<button type="button" class="folder-chip" data-open-folder="${escape(folder.id)}"><span class="folder-chip-art"><img src="${escape(folder.artwork+(folder.artwork.startsWith('native-art/')?'&size=192':''))}" alt="" loading="lazy"></span><span><strong>${escape(folder.label)}</strong><small>${count(folder.tracks.length)}</small></span></button>`).join('');
    const rowMenu=child=>`<details class="onda-menu folder-row-menu"><summary class="icon-button" aria-label="Opções de ${escape(child.name)}"><svg aria-hidden="true"><use href="#i-more"/></svg></summary><div class="onda-menu-list" role="menu">${child.group?`<button type="button" role="menuitem" data-folder-act="play" data-node="${escape(child.name)}">Tocar</button><button type="button" role="menuitem" data-folder-act="shuffle" data-node="${escape(child.name)}">Aleatório</button>`:''}${child.children.size?`<button type="button" role="menuitem" data-folder-act="deep" data-node="${escape(child.name)}">Tocar com subpastas</button>`:''}<button type="button" role="menuitem" data-folder-act="queue" data-node="${escape(child.name)}">Adicionar à fila</button>${child.group?`<button type="button" role="menuitem" data-folder-act="pin" data-node="${escape(child.name)}">${folderPrefs.pinned.includes(child.group.id)?'Tirar do Início':'Fixar no Início'}</button>`:''}</div></details>`;
    $('folder-grid').innerHTML=list.map(child=>{const sub=child.children.size;
      return `<div class="folder-row-wrap"><button type="button" class="folder-row" data-tree-child="${escape(child.name)}" aria-label="Abrir ${escape(child.name)}, ${count(child.count)}"><span class="folder-row-icon">${node?icon('folder'):`<svg aria-hidden="true"><use href="#${child.storage==='Cartão SD'?'n-sd':'n-phone'}"/></svg>`}</span><span><strong>${escape(child.name)}</strong><small>${count(child.count)}${sub?` · ${sub} ${sub===1?'pasta':'pastas'}`:''}</small></span>${icon('arrow')}</button>${node?rowMenu(child):''}</div>`;}).join('')
      +(node?'':`<button type="button" class="folder-row is-own" data-folder-add><span class="folder-row-icon">${icon('plus')}</span><span><strong>Ver tudo no aparelho</strong><small>Ouça sem adicionar e escolha o que entra</small></span>${icon('arrow')}</button>`);
    // Menu "⋯" da pasta atual (ou da raiz).
    const pinned=node?.group&&folderPrefs.pinned.includes(node.group.id);
    $('folder-menu-list').innerHTML=(node?`<button type="button" role="menuitem" data-folder-act="deep">Tocar com subpastas</button><button type="button" role="menuitem" data-folder-act="queue">Adicionar à fila</button>${node.group?`<button type="button" role="menuitem" data-folder-act="pin">${pinned?'Tirar do Início':'Fixar no Início'}</button>`:''}<hr>${Object.entries(FOLDER_SORTS).map(([k,v])=>`<button type="button" role="menuitemradio" aria-checked="${k===folderSort}" data-folder-sort="${k}">${k===folderSort?'✓ ':''}${v}</button>`).join('')}<hr>`:'')
      +`<button type="button" role="menuitem" data-folder-act="add">Ver tudo no aparelho…</button><button type="button" role="menuitem" data-folder-act="authorize">Autorizar outra pasta…</button><button type="button" role="menuitem" data-folder-act="files">Selecionar arquivos…</button>`;
  }else $('folder-grid').classList.remove('is-tree');
  if(overview&&!tree){
    const ordering=organizingFolders&&!state.query;
    $('folder-organize').setAttribute('aria-pressed',String(ordering));$('folder-organize').hidden=folders.length<2||!!state.query;
    $('folder-organize').lastChild.textContent=ordering?' Pronto':' Organizar';
    $('folder-note').textContent=state.query&&!visible.length?'Nenhuma pasta com esse nome.':ordering?'Use as setas para mudar a ordem. Ela fica salva.':folders.length?`${folders.length} ${folders.length===1?'pasta':'pastas'} com música. Escolha uma para ouvir só ela.`:'As pastas aparecem quando o Onda encontra músicas no aparelho ou nas pastas autorizadas.';
    $('folder-grid').classList.toggle('is-organizing',ordering);
    $('folder-grid').innerHTML=visible.map((folder,index)=>`<div class="folder-item" data-folder-id="${escape(folder.id)}"><button class="folder-card" data-open-folder="${escape(folder.id)}" aria-label="Abrir a pasta ${escape(folder.label)}, ${folder.tracks.length} músicas"><span class="folder-art"><img src="${escape(folder.artwork+(folder.artwork.startsWith('native-art/')?'&size=192':''))}" alt="" loading="lazy">${icon('library')}</span><span><strong>${escape(folder.label)}${folderPrefs.pinned.includes(folder.id)?` <span class="folder-pinned" title="Fixada no Início">${icon('home')}</span>`:''}</strong><small>${escape(folder.storage)} › ${escape(folder.path)}</small><em>${folder.tracks.length} ${folder.tracks.length===1?'música':'músicas'} · ${formatTime(folder.duration)}</em></span>${icon('arrow')}</button>${ordering?`<span class="folder-move"><button type="button" data-move-folder="-1" data-id="${escape(folder.id)}" aria-label="Subir ${escape(folder.label)}"${index===0?' disabled':''}>${icon('up')}</button><button type="button" data-move-folder="1" data-id="${escape(folder.id)}" aria-label="Descer ${escape(folder.label)}"${index===visible.length-1?' disabled':''}>${icon('down')}</button></span>`:''}</div>`).join('');
  }
  if(selected){
    $('folder-detail-info').textContent=`${selected.storage} › ${selected.path} · ${selected.tracks.length} ${selected.tracks.length===1?'música':'músicas'}`;
    const pinned=folderPrefs.pinned.includes(selected.id);$('folder-pin').setAttribute('aria-pressed',String(pinned));$('folder-pin').querySelector('span').textContent=pinned?'Fixada no Início':'Fixar no Início';
  }
  return {overview,selected,treeTracks:!!treeList?.length};
}
/** V2: pastas conhecidas, favoritas primeiro; ações usam o Explorer existente. */
function renderHomeFolders(){
  const section=$('home-folders-section');if(!section)return;
  const folders=libraryFolders(),favorites=starredGroups(libraryVisible(),savedExplorerFolders,knownFolders);section.hidden=false;
  for(const g of favorites)if(g.item?.pinned&&!localStorage.getItem('onda:pin-migrated:'+g.id)){folderPrefs={...folderPrefs,pinned:[...new Set([...folderPrefs.pinned,'saved:'+g.id])]};saveFolderPrefs(folderPrefs);localStorage.setItem('onda:pin-migrated:'+g.id,'true');}
  homeShell?.renderFolders({folders,favorites,pinned:folderPrefs.pinned,onOpen:card=>card.item?openSavedExplorerFolder(card.item):openFolder(card.folderId)});
}
function openFolder(id){
  // 1.0.3: a pasta abre em Pastas, direto no aparelho (a página "Na biblioteca" saiu).
  const g=libraryFolders().find(f=>f.id===id),target=deviceLocationOf(g);
  if(target&&explorerControls){openSavedExplorerFolder(target);return;}
  if(!openPastasEntry({root:true}))globalThis.__ondaOpenExplorer?.();
}
async function learnFolders(){
  const ids=missingFolderIds(state.tracks,knownFolders);if(!ids.length)return;
  const found=await resolveFolders(ids);if(!Object.keys(found).length)return;
  knownFolders={...knownFolders,...found};saveKnownFolders(knownFolders);renderLibrary();
}

function renderLibrary() {
  syncPlayerCatalog(state.tracks);
  foldersCache=null; // algo na biblioteca mudou (edição, remoção, novas músicas)
  if(state.expanded&&libraryLoaded){libraryDirty=true;return;}
  libraryDirty=false;renderLibraryNow();
}
// Minha Biblioteca: lista de categorias e, embaixo, Seus fixados (0.14.15); cada categoria abre com "voltar".
function renderCollection(data){
  const show=state.filter==='collection';$('library-collection').hidden=!show;if(!show)return;
  const set=(id,n)=>{$(id).textContent=String(n);};
  set('collection-playlists',playlists?.records.length||0);set('collection-albums',data.albums.length);set('collection-all',state.tracks.filter(t=>!t.external&&t.kind!=='video').length);
  set('collection-artists',data.artists.filter(g=>!g.unknown).length);set('collection-starred',savedExplorerFolders.length);set('collection-favorites',state.tracks.filter(t=>state.favorites.has(t.id)).length);
  libraryPins?.render(); // 0.14.15: Seus fixados (artista, álbum, música e playlist preferidos)
}
// 2026: Biblioteca → Artistas e Gêneros (lista e, ao escolher, as faixas na lista de sempre).
function renderGroups(data){
  const mode=groupMode(),spec=groupSpec(state.filter);
  $('artist-count').textContent=data.artists.filter(g=>!g.unknown).length;$('starred-count').textContent=savedExplorerFolders.length;
  if(!mode){$('group-browser').hidden=true;$('group-detail').hidden=true;return {overview:false,selected:null};}
  const all=state.filter==='artists'?data.artists:groupsOf(state.filter),selected=groupSelection===null?null:all.find(g=>g.id===groupSelection)||null;
  if(groupSelection!==null&&!selected)groupSelection=null;
  const overview=!selected,visible=overview?(state.query?groupsOf(state.filter,state.query):all):[];
  $('group-browser').hidden=!overview;$('group-detail').hidden=overview;
  if(overview){
    const named=all.filter(g=>!g.unknown).length;
    $('group-note').textContent=state.query&&!visible.length?`Nenhum ${spec.one} com esse nome.`:state.filter==='starred'&&!named?'Toque na estrela de uma pasta em Pastas: as músicas dela entram na biblioteca e a pasta aparece aqui.':`${named} ${named===1?spec.one:spec.many} nas suas músicas.`;
    $('group-list').innerHTML=visible.map(g=>`<button type="button" class="group-row${g.item?' is-starred-folder':''}" role="listitem" data-open-group="${escape(g.id)}" aria-label="${escape(g.name)}, ${g.tracks.length} ${g.tracks.length===1?'música':'músicas'}"><img src="${escape(g.artwork+(g.artwork.startsWith('native-art/')?'&size=192':''))}" alt="" loading="lazy"><span><strong>${escape(g.name)}</strong><small>${g.tracks.length} ${g.tracks.length===1?'música':'músicas'}${g.item&&g.path?` · ${escape(g.path)}`:g.albums?` · ${g.albums} ${g.albums===1?'álbum':'álbuns'}`:''}</small></span>${icon('arrow')}</button>`).join('');
  }else{
    $('group-back-label').textContent=spec.back||`Todos os ${spec.many}`;
    $('group-detail-info').textContent=`${selected.tracks.length} ${selected.tracks.length===1?'música':'músicas'}${selected.albums?` · ${selected.albums} ${selected.albums===1?'álbum':'álbuns'}`:''}`;
  }
  return {overview,selected};
}
// 0.14.15.2: Biblioteca → Vídeos (à parte das músicas; tocam no player de vídeo).
const videoMeta=v=>[v.duration?formatClock(v.duration):'',v.format||'',v.fileSize>0?`${(v.fileSize/1048576).toFixed(v.fileSize>104857600?0:1).replace('.',',')} MB`:''].filter(Boolean).join(' · ');
function renderVideos(){
  const videoTotal=(deviceVideos?.count()||0)+libraryVideos.length;$('collection-videos').textContent=videoTotal?String(videoTotal):'';
  const show=state.filter==='videos';$('video-browser').hidden=!show;if(!show){videosShown=false;return false;}
  deviceVideos?.render({query:state.query,libraryVideos:libraryVideos.length,refresh:!videosShown});videosShown=true;
  const q=state.query.trim().toLocaleLowerCase('pt-BR'),list=libraryVideos.filter(v=>!q||`${v.title} ${v.fileName}`.toLocaleLowerCase('pt-BR').includes(q)).sort((a,b)=>(b.addedAt||0)-(a.addedAt||0));
  $('video-note').textContent=libraryVideos.length?`${libraryVideos.length} ${libraryVideos.length===1?'vídeo':'vídeos'} no Onda. Os arquivos continuam onde estão.`:'Vídeo fora da lista? Escolha o arquivo.';
  $('video-grid').innerHTML=list.length?list.map(v=>`<div class="video-card" data-video-id="${escape(v.id)}"><button type="button" class="video-open" data-open-video="${escape(v.id)}" aria-label="Assistir ${escape(v.title)}"><span class="video-thumb"><img src="${escape(v.artwork)}" alt="" loading="lazy" decoding="async" data-video-thumb>${v.duration?`<span class="video-duration">${formatClock(v.duration)}</span>`:''}<span class="video-play">${icon('play')}</span></span><span class="video-text"><strong>${escape(v.title)}</strong><small>${escape(videoMeta(v))}</small></span></button><button type="button" class="video-menu" data-video-menu="${escape(v.id)}" aria-label="Opções de ${escape(v.title)}" aria-expanded="${videoMenuOpen===v.id}">${icon('more')}</button>${videoMenuOpen===v.id?`<button type="button" class="subtle-button video-remove" data-remove-video="${escape(v.id)}">${icon('trash')} Tirar do Onda</button>`:''}</div>`).join('')
    :libraryVideos.length&&q?`<p class="video-empty">Nenhum vídeo adicionado com esse nome.</p>`:'';
  return true;
}
function openVideo(v){
  if(!v)return;
  const entry=x=>({id:x.id,title:x.title,subtitle:videoMeta(x)||x.storageLabel||'',url:x.url,poster:x.artwork,duration:x.duration,audioId:x.id});
  videoPlayer?.open(entry(v),{related:libraryVideos.filter(x=>x.url).map(entry)});
}
// 1.0 beta: vídeos do aparelho viram um registro da sessão só quando abertos (mesmo caminho do "Abrir com Onda").
const deviceVideoEntry=item=>({id:item.id,mediaId:item.mediaId,title:item.title,subtitle:deviceVideoMeta(item),folder:item.folder,poster:item.poster,duration:item.duration,width:item.width,height:item.height});
function resolveVideo(entry){
  if(entry?.url)return entry;if(!entry?.mediaId)return null;
  let id='';try{id=globalThis.OndaAndroid?.openDeviceVideo?.(entry.mediaId)||'';}catch{}
  return id?{...entry,url:`native-media/${id}`,audioId:id}:null;
}
// "Ouvir só o áudio": o mesmo arquivo vai para o player de música, sem entrar na biblioteca.
function listenVideoAudio(entry){
  const id=entry?.audioId;if(!id)return false;
  const track={id,title:entry.title||'Vídeo',artist:entry.folder||'Áudio do vídeo',album:'',kind:'audio',duration:entry.duration||0,url:`native:${id}`,artwork:entry.poster||'assets/local-video.svg',external:true};
  const index=state.tracks.findIndex(t=>t.id===id);if(index>=0)state.tracks[index]=track;else state.tracks.push(track);
  chooseTrack(id,[id],false,{allowDemos:true});return true;
}
async function addVideos(records){
  await dbReady;if(!db)throw Error('O armazenamento está indisponível. Tente novamente.');
  let added=0;
  for(const record of records){
    if(libraryVideos.some(v=>v.id===record.id||(record.contentHash&&v.contentHash===record.contentHash)))continue;
    const saved={...record,kind:'video',addedAt:Date.now()};delete saved.token;delete saved.legacyIds;
    await dbRequest('readwrite',store=>store.put(saved));libraryVideos.push(materialize(saved));added++;
  }
  renderLibrary();return added;
}
async function removeVideo(id){
  const v=libraryVideos.find(x=>x.id===id);if(!v)return;
  try{await dbRequest('readwrite',store=>store.delete(id));}catch{}
  libraryVideos=libraryVideos.filter(x=>x.id!==id);videoMenuOpen=null;
  try{globalThis.OndaAndroid?.removeTrack?.(id);}catch{}
  renderLibrary();toast('Vídeo tirado do Onda. O arquivo continua no aparelho.');
}
// 1.0 beta: com milhares de músicas, montar a lista inteira de uma vez travava a troca de abas, a busca e a rolagem.
// Entram as linhas que cobrem a tela (e a posição atual da rolagem); as próximas só quando a rolagem chega perto do fim.
let trackRowsJob=0,trackRowsObserver=null;
const FIRST_TRACK_ROWS=80,TRACK_ROW_BATCH=120,TRACK_ROW_ESTIMATE=60;
function renderTrackRows(list,row){
  const job=++trackRowsJob,target=$('track-list');
  trackRowsObserver?.disconnect();trackRowsObserver=null;
  const first=Math.max(FIRST_TRACK_ROWS,Math.ceil(((globalThis.scrollY||0)+(globalThis.innerHeight||800)*2)/TRACK_ROW_ESTIMATE));
  const retained=target.children.length;
  const samePrefix=retained>0&&target.firstElementChild?.dataset.track===String(list[0]?.id)&&target.lastElementChild?.dataset.track===String(list[retained-1]?.id);
  let at=Math.min(list.length,samePrefix?Math.max(first,retained):first);
  reconcileLibraryRows(target,list.slice(0,at),row);
  if(at>=list.length)return;
  const more=()=>{
    if(job!==trackRowsJob||at>=list.length)return;
    const end=Math.min(list.length,at+TRACK_ROW_BATCH),start=at;
    appendLibraryRows(target,list.slice(start,end),row,start);
    at=end;watch();
  };
  const watch=()=>{
    trackRowsObserver?.disconnect();if(job!==trackRowsJob||at>=list.length)return;
    if(typeof IntersectionObserver!=='function'){setTimeout(more,16);return;}
    trackRowsObserver=new IntersectionObserver(entries=>{if(entries.some(e=>e.isIntersecting))more();},{rootMargin:'0px 0px 1600px 0px'});
    const last=target.lastElementChild;if(last)trackRowsObserver.observe(last);
  };
  watch();
}
function renderLibraryNow() {
  // One snapshot per render: metadata edits never leave a stale cross-render cache.
  const visible=libraryVisible();let albums,artists;
  const data={get albums(){return albums??=groupAlbums(visible);},get artists(){return artists??=groupTracks(visible,'artists');}};
  updateExplorerHint();renderCollection(data);renderVideos();
  const collectionMode=state.filter==='collection',videoMode=state.filter==='videos';
  $('v2-song-actions').hidden=state.section!=='files'||!['all','favorites'].includes(state.filter);
  $('library-back').hidden=collectionMode;$('library').classList.toggle('is-collection',collectionMode);$('library').dataset.filter=state.filter;$('drop-zone').hidden=collectionMode||videoMode||state.filter==='playlists';
  const albumView=renderAlbums(data),albumMode=state.filter==='albums';
  const folderView=renderFolders(),folderMode=state.filter==='folders';renderSavedExplorerFolders();
  const groupView=renderGroups(data),groupList=groupMode();
  const tracks = collectionMode||videoMode ? [] : viewTracks(); // na coleção (e em Vídeos) a lista de músicas não aparece
  const albumCounts=new Map(data.albums.map(album=>[album.id,album.tracks.length]));
  const playlistMode=state.filter==='playlists';
  $('shuffle-demos').hidden=state.filter!=='demos';
  const playlistView=playlists?.render(state.query);libraryOverview?.render();
  const playlistOverview=playlistMode && !playlistView?.selected;
  $('playlist-detail').hidden=!playlistMode || !playlistView?.selected;
  $('playlist-grid').hidden=!playlistOverview;
  $('files-screen').classList.toggle('is-playlist-page',!!playlistMode&&!!playlistView?.selected);
  if(playlistMode&&playlistView?.selected){
    const record=playlistView.selected,ids=new Set(record.trackIds),seconds=state.tracks.filter(t=>ids.has(t.id)).reduce((n,t)=>n+(Number(t.duration)||0),0);
    const minutes=Math.round(seconds/60);$('playlist-duration').textContent=minutes>=60?`${Math.floor(minutes/60)} h ${minutes%60} min`:`${minutes} min`;
    $('playlist-shuffle').disabled=!record.trackIds.length;
    const pinned=state.homePlaylistId===record.id;$('playlist-pin').setAttribute('aria-pressed',String(pinned));$('playlist-pin').classList.toggle('liked',pinned);$('playlist-pin').querySelector('span').textContent=pinned?'Fixada no início':'Fixar no início';
  }
  $('track-table').hidden=collectionMode||videoMode||playlistOverview||albumView.overview||folderView.overview&&!folderView.treeTracks||groupView.overview;
  $('playlist-create').hidden=!playlistOverview;
  $('sort').closest('label').hidden=playlistMode||albumMode||folderMode||groupList;
  $('library-content').setAttribute('aria-labelledby',collectionMode||folderMode||videoMode?'library-title':`tab-${state.filter==='demos' ? 'all' : state.filter}`);
  $('search').placeholder=playlistOverview ? 'Buscar suas playlists…' : 'Buscar faixas, artistas, álbuns…';
  $('search').setAttribute('aria-label',playlistOverview ? 'Buscar playlists por nome' : 'Buscar faixas por título, artista ou álbum');
  $('all-count').textContent = state.tracks.filter(t=>!t.external).length;
  const favoriteCount = state.tracks.filter(t=>state.favorites.has(t.id)).length;
  $('favorite-count').textContent = favoriteCount;
  $('tab-favorite-count').textContent = favoriteCount;
  $('import-count').textContent = state.tracks.filter(t=>!t.demo).length;
  $('library-title').textContent = { collection:'Biblioteca', all:'Músicas', favorites:'Suas favoritas', imports:'Minha Biblioteca', demos:'Sessão ONDA', videos:'Seus vídeos', albums:albumView.selected?.title||'Seus álbuns',artists:groupView.selected?.name||'Artistas',starred:groupView.selected?.name||'Pastas favoritadas', folders:folderView.selected?.label||(state.filter==='folders'&&folderView.overview&&!state.query&&!organizingFolders?folderTreeTitle:'Suas pastas'), playlists:playlistView?.selected?.name || 'Suas playlists' }[state.filter];
  if(state.section==='search')$('library-title').textContent='Pesquisar';
  // Pastas e Pesquisar são abas da barra: sem a seta que volta para a coleção, e Pesquisar sem a faixa de pastas.
  $('library-back').hidden=collectionMode||state.section==='folders'&&!folderSelection||state.section==='search';
  if(state.section==='search')$('library-folder-strip').hidden=true;
  const videos=tracks.filter(t=>t.kind==='video').length;
  const songs=tracks.length-videos;
  const summary=[songs ? `${songs} ${songs===1 ? 'música' : 'músicas'}` : '', videos ? `${videos} ${videos===1 ? 'vídeo' : 'vídeos'}` : ''].filter(Boolean).join(' · ');
  $('library-summary').textContent = videoMode ? 'Assista no player de vídeo do Onda' : collectionMode ? `${visible.length} músicas · ${data.albums.length} álbuns · ${data.artists.filter(g=>!g.unknown).length} artistas` : folderView.overview ? (folderTreeSummary||'Suas músicas pelas pastas do aparelho') : groupView.overview ? (state.filter==='starred'?'As pastas que você favoritou com a estrela':'Suas músicas por artista') : albumView.overview ? 'Suas músicas reunidas por álbum e artista' : playlistOverview ? `${playlists?.records.length || 0} playlists · Um lugar para cada momento` : summary || 'Nenhuma faixa nesta seleção';
  const focusButton = document.activeElement?.closest?.('[data-track-action]');
  const focusedId = focusButton?.dataset.id;
  const focusedAction = focusButton?.dataset.trackAction;
  const rowHtml = (track, index) => {
    const selected = track.id === state.currentId;
    const liked = state.favorites.has(track.id);
    return `<div class="track-row${selected ? ' selected' : ''}" role="row" data-track="${escape(track.id)}" data-index="${String(index+1).padStart(2,'0')}"${selected ? ' aria-current="true"' : ''}>
      <div role="cell"><button class="track-index" data-track-action="play" data-id="${escape(track.id)}" aria-label="${isPlaying() && selected ? 'Pausar' : 'Reproduzir'} ${escape(track.title)}">${selected && isPlaying() ? '<span class="track-equalizer" aria-hidden="true"><i></i><i></i><i></i></span>' : `<span class="index-number">${String(index+1).padStart(2,'0')}</span><span class="index-play">${icon('play')}</span>`}</button></div>
      <div role="cell"><button class="track-main" data-track-action="play" data-id="${escape(track.id)}" aria-label="${isPlaying() && selected ? 'Pausar' : 'Reproduzir'} ${escape(track.title)}, ${escape(track.artist)}"><img class="track-thumb" src="${escape(track.artwork+(track.artwork.startsWith('native-art/')?'&size=192':''))}" alt="" loading="lazy" decoding="async"><span class="track-details"><strong>${escape(track.title)}</strong><small>${trackFormatLabel(track)?`<span class="track-format${track.format==='FLAC'?' lossless':''}">${escape(trackFormatLabel(track))}</span> `:''}${escape(track.artist)}${state.section==='files'&&hasAlbum(track)?' · '+escape(track.album):''}${globalThis.__ondaVaultIds?.has(track.id)?`<span class="track-vault-badge" title="Protegida no Onda Vault">${icon('vault')}<span class="sr-only">Protegida no Onda Vault</span></span>`:''}${track.availability&&track.availability!=='available'?(globalThis.__ondaVaultIds?.has(track.id)?'<em class="track-vault-fallback"> · Original indisponível — tocando a cópia do Onda Vault</em>':'<em class="track-unavailable"> · Indisponível — confira a pasta e a permissão</em>'):''}</small></span></button></div>
      <span class="track-album" role="cell">${hasAlbum(track)&&track.kind!=='video'?`<button class="track-album-link" data-track-action="album" data-id="${escape(track.id)}" title="Ver ${albumCounts.get(albumKey(track))||1} faixa(s) deste álbum">${escape(track.album)}${(albumCounts.get(albumKey(track))||0)>1?`<small>${albumCounts.get(albumKey(track))} faixas</small>`:''}</button>`:escape(track.album)}</span><span class="track-duration" role="cell">${formatTime(track.duration)}</span>
      <div class="track-actions" role="cell"><button class="${liked ? 'liked' : ''}" data-track-action="favorite" data-id="${escape(track.id)}" aria-label="${liked ? 'Remover' : 'Adicionar'} ${escape(track.title)} ${liked ? 'das' : 'às'} favoritas" aria-pressed="${liked}">${icon('heart')}</button><button class="track-more" data-track-action="menu" data-id="${escape(track.id)}" aria-label="Opções de ${escape(track.title)}. Adicionar a playlist e mais">${icon('more')}</button></div></div>`;
  };
  renderTrackRows(tracks,rowHtml);
  if (focusedId) {
    const buttons = $('track-list').querySelectorAll('[data-track-action]');
    [...buttons].find(b=>b.dataset.id===focusedId && b.dataset.trackAction===focusedAction)?.focus({preventScroll:true});
  }
  const empty=collectionMode||videoMode||albumView.overview||folderView.overview||groupView.overview&&state.filter==='starred' ? false : playlistOverview ? playlistView?.empty!==false : !tracks.length;
  $('empty-state').hidden=!empty;
  if(empty) {
    const values=state.query ? ['Nada por aqui… ainda.',playlistOverview ? 'Tente outro nome de playlist.' : 'Tente outro título, artista ou álbum.'] : playlistMode ? [playlistOverview ? 'Cada momento, uma playlist.' : 'Essa seleção está só começando.',playlistOverview ? 'Junte seu forró, suas descobertas e seus bons momentos.' : 'Edite a playlist para escolher as faixas da biblioteca.'] : state.filter==='favorites' ? ['Guarde suas boas descobertas.','Toque no coração de uma música para encontrá-la aqui.'] : ['Sua trilha começa aqui.','Importe os arquivos do seu aparelho e dê play.'];
    $('empty-title').textContent=values[0];$('empty-description').textContent=values[1];
    $('empty-action').hidden=!!state.query || playlistMode || state.filter==='favorites';
    $('empty-create').hidden=!playlistMode || !!state.query;
    $('empty-create').innerHTML=`${icon('plus')} ${playlistOverview ? 'Criar playlist' : 'Adicionar faixas'}`;
  }
  document.querySelectorAll('[data-filter]').forEach(button=>{
    const active = button.dataset.filter === state.filter;
    button.classList.toggle('active', active); button.setAttribute('aria-selected', String(active)); button.tabIndex = active ? 0 : -1;
  });
  if (state.filter === 'demos') document.querySelector('[data-filter="all"]').tabIndex = 0;
  document.querySelectorAll('[data-view]').forEach(button=>{
    const active = libraryScreen() && (button.dataset.view === state.filter || (button.dataset.view === 'all' && ['imports','demos','videos','albums','folders'].includes(state.filter)));
    button.classList.toggle('active', active); if (active) button.setAttribute('aria-current','page'); else button.removeAttribute('aria-current');
  });
  renderHome();
  document.dispatchEvent(new Event('onda-library-rendered'));
}

function renderQueue() {
  // 0.14.2.1: aleatório e a ordem original vão junto, para o botão Aleatório da notificação.
  // 0.14.15.2: um mapa por id (antes era uma busca na biblioteca inteira para cada faixa da fila).
  const byId=new Map(state.tracks.map(t=>[t.id,t])),queued=state.queue.map(id=>byId.get(id));
  audio.setQueue?.(queued.filter(Boolean),state.repeat,{shuffle:state.shuffle,order:state.baseQueue,temporary:!!deviceQueueSession});
  if(composePlayerEnabled()){deferUi(refreshPlayingViews);return;}
  $('expanded-queue-count').textContent=state.queue.length;
  {const summary=queueSummary(queued,state.currentId);
   $('expanded-queue-time').textContent=summary.count?` · ${summary.label.split(' · ')[1]}`:'';
   $('expanded-queue-remaining').textContent=summary.detail;$('expanded-queue-remaining').hidden=!summary.detail;}
  renderQueixo($('player-queixo'),nextQueueTrack(state.queue,state.currentId,state.repeat,state.tracks));
  $('expanded-queue-empty').hidden=state.queue.length>0;
  queueViews.forEach(view=>view.render());renderHome();libraryOverview?.updatePlaying();
}

function updateFavorites() {
  const track = current();
  if (!track) return;
  const liked = state.favorites.has(track.id);
  for (const id of ['player-like','expanded-like']) {
    $(id).classList.toggle('liked', liked);
    $(id).setAttribute('aria-pressed', String(liked));
    $(id).setAttribute('aria-label', `${liked ? 'Remover' : 'Adicionar'} ${track.title} ${liked ? 'das' : 'às'} favoritas`);
  }
  document.querySelectorAll('[data-current-favorite]').forEach(button=>{button.classList.toggle('liked',liked);button.setAttribute('aria-pressed',String(liked));button.setAttribute('aria-label',`${liked ? 'Remover' : 'Adicionar'} ${track.title} ${liked ? 'das' : 'às'} favoritas`);});
}

function updatePlaying() {
  const playing = isPlaying();
  if(composePlayerEnabled()&&current()?.kind!=='video'){document.body.classList.toggle('is-playing',playing);document.title=`${current()?.title||'O seu som'} · ONDA`;patchLibraryPlayback();libraryOverview?.updatePlaying();return;}
  document.body.classList.toggle('is-playing', playing);
  renderQueixo($('player-queixo'),nextQueueTrack(state.queue,state.currentId,state.repeat,state.tracks));
  $('play').innerHTML = icon(playing ? 'pause' : 'play');
  $('play').setAttribute('aria-label', playing ? 'Pausar' : 'Reproduzir');
  const toggleIcon=icon(playing ? 'pause' : 'play');document.querySelectorAll('[data-play-toggle]').forEach(button=>{if(button.innerHTML!==toggleIcon)button.innerHTML=toggleIcon;button.setAttribute('aria-label',playing ? 'Pausar' : 'Reproduzir');});
  $('expanded-play').setAttribute('aria-label',playing ? 'Pausar' : 'Reproduzir');
  queueViews.forEach(view=>view.render());
  $('expanded-play').innerHTML=`${icon(playing ? 'pause' : 'play')}<span>${playing ? 'Pausar' : current()?.kind==='video' ? 'Assistir agora' : 'Ouvir agora'}</span>`;
  $('expanded-status').textContent=playing ? 'TOCANDO AGORA' : 'PRONTO PARA O PLAY';
  if (!audio.nativeBacked && 'mediaSession' in navigator) navigator.mediaSession.playbackState = playing ? 'playing' : 'paused';
  document.title = `${current()?.title || 'O seu som'} · ONDA`;
  patchLibraryPlayback();libraryOverview?.updatePlaying();
}

// 0.200 b2: tocar/pausar/trocar de música só mexe nas duas linhas que mudaram (antes refazia a biblioteca inteira).
function patchLibraryPlayback(){
  const list=$('track-list');if(!list)return;
  const playing=isPlaying(),id=state.currentId;
  for(const row of list.querySelectorAll('.track-row.selected,.track-row[aria-current]'))if(row.dataset.track!==id){row.classList.remove('selected');row.removeAttribute('aria-current');paintIndex(row,false,playing);}
  if(!id)return;
  // 0.14.15.2: acha a linha direto (ids do Onda são [A-Za-z0-9_-]); sem varrer a lista inteira a cada troca.
  const rows=/^[\w-]+$/.test(id)?[list.querySelector(`.track-row[data-track="${id}"]`)].filter(Boolean):[...list.querySelectorAll('.track-row')].filter(row=>row.dataset.track===id);
  for(const row of rows){row.classList.add('selected');row.setAttribute('aria-current','true');paintIndex(row,true,playing);}
}
function paintIndex(row,selected,playing){
  const button=row.querySelector('.track-index'),track=state.tracks.find(t=>t.id===row.dataset.track);if(!button||!track)return;
  const html=selected&&playing?'<span class="track-equalizer" aria-hidden="true"><i></i><i></i><i></i></span>':`<span class="index-number">${row.dataset.index||''}</span><span class="index-play">${icon('play')}</span>`;
  if(button.dataset.painted!==html){button.innerHTML=html;button.dataset.painted=html;}
  const label=`${playing&&selected?'Pausar':'Reproduzir'} ${track.title}`;button.setAttribute('aria-label',label);row.querySelector('.track-main')?.setAttribute('aria-label',`${label}, ${track.artist}`);
}

function renderEmptyPlayer(){
  $('expanded-title').textContent='Seu próximo play';$('expanded-artist').textContent='Escolha uma música em Minha Biblioteca.';
  $('expanded-art').src='assets/icon-512.png';$('expanded-art').alt='Onda Player';
  $('expanded-play').disabled=true;$('play').disabled=true;
  document.querySelectorAll('[data-play-toggle]').forEach(button=>button.disabled=true);
  updatePlayerBar();renderQueue();
}

function seekTo(seconds){
  if(!Number.isFinite(seconds)||!Number.isFinite(audio.duration)||audio.duration<=0)return;
  audio.currentTime=Math.max(0,Math.min(seconds,audio.duration));updateProgress();
}

function updateProgress() {
  if(composePlayerEnabled()&&current()?.kind!=='video')return;
  const duration = Number.isFinite(audio.duration) && audio.duration > 0 ? audio.duration : current()?.duration || 0;
  const time = Number.isFinite(audio.currentTime) ? audio.currentTime : 0;
  const percent = duration > 0 ? Math.min(100, time / duration * 100) : 0;
  $('onda-progress').style.setProperty('--progress',`${percent}%`);
  $('seek').value = percent;
  $('seek').style.setProperty('--progress', `${percent}%`);
  $('seek').setAttribute('aria-valuetext', `${formatTime(time)} de ${formatTime(duration)}`);
  $('current-time').textContent = formatTime(time);
  $('duration').textContent = duration > 0 ? formatTime(duration) : '–:––';
  // 0.14.15.2: esses elementos são fixos no HTML; procura uma vez só (isto roda várias vezes por segundo).
  progressNodes??={time:[...document.querySelectorAll('[data-current-time]')],duration:[...document.querySelectorAll('[data-duration]')],seek:[...document.querySelectorAll('[data-seek]')]};
  const timeText=formatTime(time),durationText=duration>0 ? formatTime(duration) : '–:––',valueText=`${timeText} de ${formatTime(duration)}`;
  for(const element of progressNodes.time)if(element.textContent!==timeText)element.textContent=timeText;
  for(const element of progressNodes.duration)if(element.textContent!==durationText)element.textContent=durationText;
  for(const slider of progressNodes.seek){slider.value=percent;slider.style.setProperty('--progress',`${percent}%`);slider.setAttribute('aria-valuetext',valueText);}
  if (!audio.nativeBacked && 'mediaSession' in navigator && navigator.mediaSession.setPositionState && Number.isFinite(audio.duration) && audio.duration > 0) {
    try { navigator.mediaSession.setPositionState({ duration:audio.duration, playbackRate:audio.playbackRate, position:Math.min(audio.currentTime,audio.duration) }); } catch {}
  }
}

function updateCurrentMetadata(track=current()) {
  if(!track)return;
  if(composePlayerEnabled()&&track.kind!=='video')return;
  updatePresentation();
  $('player-art').src=track.artwork+(track.artwork.startsWith('native-art/')?'&size=192':'');$('player-art').alt=`Capa de ${track.title}`;
  $('player-title').textContent=track.title;$('player-artist').textContent=track.artist;
  if (!audio.nativeBacked && 'mediaSession' in navigator && 'MediaMetadata' in window) {
    try { navigator.mediaSession.metadata = new MediaMetadata({ title:track.title, artist:track.artist, album:track.album, artwork:[{src:new URL(track.artwork,location.href).href}] }); } catch {}
  }
}

function loadCurrent() {
  const track = current();
  if (!track) {renderEmptyPlayer();return;}
  $('play').disabled=false;$('expanded-play').disabled=false;document.querySelectorAll('[data-play-toggle]').forEach(button=>button.disabled=false);
  loadingVersion++;
  $('media-problem').hidden=true;
  updatePresentation();
  audio.setTrack?.(track);
  syncPlayerSelection({...track,favorite:state.favorites.has(track.id)});
  audio.src = track.url;
  audio.load();
  updateCurrentMetadata(track);
  updateFavorites(); updateProgress(); updatePlaying(); renderQueue(); updatePlayerBar();
  // Settings stay persisted synchronously (queue provenance must never lag); only screen refreshes are deferred.
  saveSettings();
}
// Non-essential UI work coalesced after the current task, so a tap reaches the player sooner.
var deferredUi=deferredUi||new Set(),deferredUiTimer=deferredUiTimer||0; // var: loadCurrent can run before this line is evaluated.
function deferUi(task){if(!deferredUi)deferredUi=new Set();deferredUi.add(task);if(!deferredUiTimer)deferredUiTimer=setTimeout(()=>{deferredUiTimer=0;const tasks=[...deferredUi];deferredUi.clear();for(const run of tasks){try{run();}catch(error){console.error(error);}}},0);}
function refreshPlayingViews(){renderHome();libraryOverview?.updatePlaying();}

async function playAudio() {
  if(!current()){navigation?.show('files');toast('Escolha uma música em Minha Biblioteca.');return;}
  const selectedId = state.currentId;
  audioEngine.activate().then(()=>waveVisualizer?.refresh());
  try { await audio.play(); }
  catch(error) {
    if (selectedId !== state.currentId || error.name === 'AbortError') return;
    if (error.name === 'NotAllowedError') toast('Toque em play para começar a ouvir.');
    else showMediaProblem(error);
    updatePlaying();
  }
}

function togglePlay() { if(!current()){playAudio();return;}loadingVersion++; if (isPlaying()) audio.pause(); else playAudio(); }

// Operação Labs 29/10: o que tocou desde a última escolha de lista/pasta (só nesta sessão do app).
let playedHistory=[];
const lastPlayed=()=>playedHistory[playedHistory.length-2]??null;
function notePlayed(id){playedHistory=rememberPlayed(playedHistory,id);}

function markPlaybackOrigin(device=false){playedHistory=[];libraryOverview?.clearSource();state.manualQueueIds=[];if(!device){deviceQueueSession=null;explorerControls?.cancelQueue?.();}playerBeta?.setOrigin(playbackOrigin({section:state.section,title:$('library-title')?.textContent}));}

function rememberLibrarySelection(){
  if(state.filter==='playlists'&&playlists?.active)libraryOverview?.setSource('playlist',playlists.active.id,state.queue);
  else if(state.filter==='starred'&&groupSelection!==null)libraryOverview?.setSource('folder',groupSelection,state.queue);
  else if(state.filter==='favorites')libraryOverview?.setSource('favorites','@favorites',state.queue);
}

function chooseTrack(id, context = null, toggleSame = true,{allowDemos=false,device=false,resume=false}={}) {
  if (!state.tracks.some(t=>t.id===id)) return;
  if (context?.length) {
    if(!device){deviceQueueSession=null;explorerControls?.cancelQueue?.();}
    markPlaybackOrigin(device);
    const selected=allowDemos?cleanQueue(context,state.tracks):playbackContext(context,state.tracks,id);
    state.baseQueue=[...selected];
    state.queue=state.shuffle?[id,...shuffleArray(selected.filter(value=>value!==id))]:[...selected];
  }
  if (id === state.currentId && toggleSame) { renderQueue(); if(!(resume&&isPlaying()))togglePlay(); return; }
  if(!state.queue.includes(id)){state.queue.push(id);state.baseQueue.push(id);}
  // Aleatório: escolher uma faixa adiante a traz para logo depois da atual, sem descartar as puladas.
  else if(!context?.length&&state.shuffle&&state.currentId)state.queue=followInShuffle(state.queue,state.currentId,id);
  state.currentId = id;
  notePlayed(id);
  loadCurrent();
  playAudio();
}

function next(automatic = false) {
  const id = nextId(state.queue, state.currentId, { automatic, repeat:state.repeat });
  if (!id) { updatePlaying(); updateProgress(); toast('Fim da fila. Mais uma volta? Aperte play.'); return; }
  if (id === state.currentId) { audio.currentTime = 0; playAudio(); } else chooseTrack(id, null, false);
}

// 0.14.2.3: deslizar para a direita sempre volta para a faixa anterior (sem o "volta ao início" do botão).
function previousTrack() {
  const id = previousInQueue(state.queue, state.currentId, {shuffle:state.shuffle,repeat:state.repeat,lastPlayed:lastPlayed()});
  if (id && id!==state.currentId) chooseTrack(id, null, false); else { audio.currentTime = 0; updateProgress(); }
}

function previous() {
  if (audio.currentTime > 3) { audio.currentTime = 0; updateProgress(); return; }
  const id = previousInQueue(state.queue, state.currentId, {shuffle:state.shuffle,repeat:state.repeat,lastPlayed:lastPlayed()});
  if (id && id!==state.currentId) chooseTrack(id, null, false); else { audio.currentTime = 0; updateProgress(); }
}

function toggleFavorite(id) {
  const track = state.tracks.find(t=>t.id===id);
  if (!track) return;
  if (state.favorites.has(id)) state.favorites.delete(id); else state.favorites.add(id);
  audio.setFavorite?.(id,state.favorites.has(id));
  saveSettings(); updateFavorites(); renderLibrary();
}

function setFilter(filter,scroll=false,{direction=0}={}) {
  navigation?.show(filter==='folders'?'folders':state.section==='search'&&filter==='all'?'search':'files');
  if(filter!==state.filter)groupSelection=null;
  const previous=state.filter;state.filter=filter;renderLibrary();
  const tab=document.querySelector(`[data-filter="${filter==='demos' ? 'all' : filter}"]`);
  if(tab)document.querySelector('.library-tabs').scrollTo({left:Math.max(0,tab.offsetLeft-tab.parentElement.offsetLeft-12),behavior:motionAllowed() ? 'smooth' : 'instant'});
  if(previous!==filter && motionAllowed()) {
    const panel=$('library-content');panel.classList.remove('library-panel-enter');panel.style.setProperty('--tab-offset',`${direction<0 ? -12 : 12}px`);void panel.offsetWidth;panel.classList.add('library-panel-enter');
  }
  if(scroll)$('library').scrollIntoView({behavior:motionAllowed() ? 'smooth' : 'instant',block:'start'});
}


function updateVolume() {
  const volume=audioEngine.state().effectiveVolume;
  const label=`${Math.round(volume*100)}%`;
  document.querySelectorAll('[data-volume-control]').forEach(slider=>{slider.value=volume;slider.style.setProperty('--progress',`${volume*100}%`);slider.setAttribute('aria-valuetext',label);});
  document.querySelectorAll('[data-volume-output]').forEach(output=>{output.textContent=label;});
  document.querySelectorAll('[data-mute]').forEach(button=>{button.innerHTML=icon(volume===0 ? 'muted' : 'volume');button.setAttribute('aria-label',volume===0 ? 'Ativar som' : 'Silenciar');button.setAttribute('aria-pressed',String(volume===0));});
  document.querySelectorAll('[data-volume-step]').forEach(button=>{button.disabled=Number(button.dataset.volumeStep)>0 ? volume>=1 : volume<=0;});
  $('volume-toggle').innerHTML=icon(volume===0 ? 'muted' : 'volume');
  $('volume-toggle').setAttribute('aria-label',`Volume ${label}. Abrir controle de volume`);
}

function userVolume(action) {
  action();updateVolume();saveSettings();
  audioEngine.activate().then(ready=>{
    waveVisualizer?.refresh();
    if(!ready && !audioEngine.state().nativeVolume && !volumeLimitNotified) {volumeLimitNotified=true;toast('Este navegador não liberou o controle de áudio. Use os botões de volume do aparelho.');}
  });
}

function setVolumePopover(open,{focus=true}={}) {
  if(open)volumeReturnFocus=document.activeElement;
  $('volume-popover').hidden=!open;
  $('volume-toggle').setAttribute('aria-expanded',String(open));
  if(open && focus)$('popup-volume').focus({preventScroll:true});
  else if(!open && focus)(volumeReturnFocus?.isConnected ? volumeReturnFocus : $('volume-toggle')).focus({preventScroll:true});
}

function updateModes() {
  renderQueixo($('player-queixo'),nextQueueTrack(state.queue,state.currentId,state.repeat,state.tracks));
  $('shuffle').classList.toggle('active', state.shuffle);
  $('shuffle').setAttribute('aria-pressed', String(state.shuffle));
  $('shuffle').setAttribute('aria-label', `${state.shuffle ? 'Desativar' : 'Ativar'} reprodução aleatória`);
  $('repeat').classList.toggle('active', state.repeat !== 'off');
  $('repeat').setAttribute('aria-pressed', String(state.repeat !== 'off'));
  $('repeat').setAttribute('aria-label', {off:'Repetição desativada. Ativar repetir fila', all:'Repetindo fila. Ativar repetir música', one:'Repetindo esta música. Desativar repetição'}[state.repeat]);
  $('repeat-one').hidden = state.repeat !== 'one';
  for(const button of document.querySelectorAll('[data-shuffle-toggle]')){button.classList.toggle('active',state.shuffle);button.setAttribute('aria-pressed',String(state.shuffle));button.setAttribute('aria-label',`${state.shuffle?'Desativar':'Ativar'} reprodução aleatória`);}
  for(const button of document.querySelectorAll('[data-repeat-toggle]')){button.classList.toggle('active',state.repeat!=='off');button.setAttribute('aria-pressed',String(state.repeat!=='off'));button.setAttribute('aria-label',{off:'Repetição desativada. Ativar repetir fila',all:'Repetindo fila. Ativar repetir música',one:'Repetindo esta música. Desativar repetição'}[state.repeat]);}
  for(const label of document.querySelectorAll('[data-repeat-one]'))label.hidden=state.repeat!=='one';
  for(const label of document.querySelectorAll('[data-queue-repeat-label]'))label.textContent=state.repeat==='one'?'Repetir música':'Repetir fila';
}

function updatePresentation() {
  const track=current();
  if (!track) return;
  const video=track.kind==='video';
  if(composePlayerEnabled()&&!video){$('expanded-player').inert=true;$('expanded-player').setAttribute('aria-hidden','true');return;}
  document.querySelectorAll('[data-current-title]').forEach(element=>element.textContent=track.title);
  document.querySelectorAll('[data-current-artist]').forEach(element=>element.textContent=track.artist);
  document.querySelectorAll('[data-current-art]').forEach(element=>{element.src=track.artwork+(track.artwork.startsWith('native-art/')?'&size=192':'');element.alt=`Capa de ${track.title}`;});
  $('expanded-player').dataset.kind=video ? 'video' : 'audio';
  playerLayout?.refresh();
  $('expanded-art').src=track.artwork;
  $('expanded-art').alt=`Capa de ${track.title}`;
  $('expanded-title').textContent=track.title;
  $('expanded-artist').textContent=track.artist;
  $('expanded-album').textContent=track.album;
  $('expanded-format').textContent=track.format==='FLAC' ? 'FLAC · LOSSLESS' : video ? `VÍDEO · ${track.format || 'LOCAL'}` : track.format || 'Áudio';
  $('expanded-format').classList.toggle('lossless',track.format==='FLAC');
  $('expanded-source').textContent=track.demo ? 'SESSÃO ONDA' : 'SEU ARQUIVO ORIGINAL';
  $('technical-info').textContent=formatTechnical(track);
  $('technical-info').hidden=!$('technical-info').textContent;
  $('expanded-hint').textContent=video ? 'Imagem e som, no seu ritmo.' : 'O mundo pode esperar um pouquinho.';
  // A single, permanent media element serves both layouts. Mode changes never reset its source or time.
  audio.controls=video;
  if (video) audio.poster=track.artwork; else audio.removeAttribute('poster');
  const visible=state.expanded || video;
  $('expanded-player').inert=!visible;
  $('expanded-player').setAttribute('aria-hidden',String(!visible));
  $('expanded-player').setAttribute('aria-label',state.expanded ? 'Player expandido' : 'Prévia de vídeo');
  playerModes?.trackChanged();
}

function applyExpanded(expanded, {focus=true,persist=true}={}) {
  if (expanded && !state.expanded) viewReturnFocus=document.activeElement;
  const wasExpanded=state.expanded;
  state.expanded=!!expanded;
  if(!state.expanded||!wasExpanded)playerPages?.show('player',{animate:false});
  $('player-scrim').hidden=!state.expanded;
  $('player-scrim').classList.remove('is-closing');
  $('player-scrim').style.removeProperty('opacity');
  document.body.classList.toggle('expanded-view',state.expanded);
  $('expanded-player').classList.toggle('is-expanded',state.expanded);
  playerLayout?.setOpen(state.expanded);
  updatePlayerBar();
  $('player-peek').setAttribute('aria-expanded',String(state.expanded));
  $('player-peek').setAttribute('aria-label',state.expanded ? 'Recolher player. Você também pode deslizar para baixo.' : 'Abrir player expandido. Você também pode deslizar para cima.');
  document.querySelectorAll('[data-toggle-view]').forEach(button=>{
    button.setAttribute('aria-expanded',String(state.expanded));
    button.setAttribute('aria-label',state.expanded ? 'Voltar ao app' : 'Abrir tela da música');
  });
  // 0.200 b2: "inert" no fundo recalculava o estilo da biblioteca inteira a cada subida/descida (o player travava).
  // O player cobre a tela; o fundo só fica escondido do leitor de tela (aria-hidden) e o foco do teclado não sai do player.
  const background=[...document.querySelectorAll('.sidebar,.topbar,.page-heading,.bottom-dock,#navigation-swipe')];
  for(const el of background){if(el.inert)el.inert=false;if(state.expanded)el.setAttribute('aria-hidden','true');else el.removeAttribute('aria-hidden');}
  if (state.expanded) {
    updatePresentation();
    if (focus) $('back-to-library').focus({preventScroll:true});
  } else {
    if(homeDirty||libraryDirty)setTimeout(()=>whenIdle(flushHidden),420); // depois da animação de descer
    if (focus) (viewReturnFocus?.isConnected && !viewReturnFocus.closest('#expanded-player') ? viewReturnFocus : $('section-'+sectionTab(state.section))).focus({preventScroll:true});
    updatePresentation();
  }
  if (persist) saveSettings();
  waveVisualizer?.refresh();
  playerModes?.refresh();
}

function setExpanded(expanded,{focus=true,persist=true,animate=true,fromOffset=null,fromTransform=null,fromRadius=null,velocity=0,nativePlayer=composePlayerEnabled()}={}) {
  const next=!!expanded;
  if(nativePlayer && next && current() && current().kind!=='video'){
    try {
      if(!globalThis.OndaAndroid?.openComposePlayer?.(state.theme,playerBeta?.origin()||'Onda Player',JSON.stringify({motion:motionAllowed(),background:state.dynamicBackground,coverStyle:playerView.coverStyle,track:{...audio.entry(current()),format:current().format,sampleRate:current().sampleRate,fileSize:current().fileSize,lastModified:current().lastModified,nativeSource:current().nativeSource}})))toast('Não foi possível abrir o player. Tente novamente.');
    } catch {toast('Não foi possível abrir o player. Tente novamente.');}
    requestedExpanded=false;if(state.expanded)applyExpanded(false,{focus:false});return;
  }
  if(next&&!current()){navigation?.show('files');toast('Escolha uma música para abrir o player.');return;}
  const panel=$('expanded-player');
  const visible=panel.classList.contains('is-expanded');
  if(modeAnimation && requestedExpanded===next && fromOffset===null && animate)return;
  const serial=++modeSerial;
  let offset=fromOffset;
  if(modeAnimation) {
    if(offset===null) {
      try {offset=new DOMMatrixReadOnly(getComputedStyle(panel).transform).m42;} catch {offset=0;}
    }
    modeAnimation.cancel();modeAnimation=null;
  }
  requestedExpanded=next;
  panel.style.removeProperty('transform');
  panel.style.removeProperty('border-radius');
  $('expanded-grabber').style.removeProperty('--pull-progress');
  $('expanded-grabber').querySelector('small').textContent='Deslize para recolher';
  $('player-scrim').style.removeProperty('opacity');
  $('player-scrim').classList.toggle('is-closing',!next);
  const reduced=!animate || !motionAllowed();
  if(next)applyExpanded(true,{focus,persist});
  if(!next && !visible) {applyExpanded(false,{focus,persist});return;}
  const animation=animateSheet(panel,{opening:next,fromOffset:offset,fromTransform,fromRadius,velocity,reduced});
  if(!animation) {if(!next)applyExpanded(false,{focus,persist});return;}
  modeAnimation=animation;
  animation.finished.then(()=>{
    if(serial!==modeSerial)return;
    if(!next)applyExpanded(false,{focus,persist});
    modeAnimation=null;animation.cancel();
  }).catch(()=>{});
}

function releaseDrag(element) {
  const from=element.style.transform;
  element.style.removeProperty('transform');
  if(from && motionAllowed() && element.animate)element.animate([{transform:from},{transform:'translateY(0)'}],{duration:220,easing:'cubic-bezier(.16,1,.3,1)'});
}

function setupPlayerGestures() {
  const panel=$('expanded-player'),grabber=$('expanded-grabber'),scrim=$('player-scrim');
  const hint=grabber.querySelector('small');let gestureHeight=globalThis.innerHeight||700;
  const threshold=()=>Math.max(52,Math.min(96,gestureHeight*.12));
  const drawDrag=({dy,expanded})=>{
    document.body.classList.add('is-dragging-player');
    if(expanded){
      const pull=sheetPull(dy,gestureHeight);
      panel.style.transform=`translateY(${pull.offset}px) scale(${pull.scale})`;
      panel.style.borderRadius=`${pull.radius}px ${pull.radius}px 0 0`;
      // 0.14.2: a variável fica só na alça; no painel ela recalculava o estilo do player inteiro a cada quadro do arraste.
      grabber.style.setProperty('--pull-progress',pull.progress);
      scrim.style.opacity=String(.32*(1-pull.progress));
      const text=dy>=threshold()?'Solte para voltar':'Puxe para voltar';if(hint.textContent!==text)hint.textContent=text;
    }else $('player-bar').style.transform=`translateY(${Math.max(-13,Math.min(0,dy*.15))}px)`;
  };
  const dragFrame=latestFrame(drawDrag);
  const options={isExpanded:()=>requestedExpanded,canStart:()=>!modeAnimation,
    onStart:()=>{dragFrame.cancel();gestureHeight=panel.offsetHeight||globalThis.innerHeight||700;},
    onDrag:value=>dragFrame.schedule(value),onEnd:({action,dy,velocity,expanded,dragging})=>{
    dragFrame.cancel();if(dragging)drawDrag({dy,expanded});
    document.body.classList.remove('is-dragging-player');
    if(!dragging&&!action)return;
    if(expanded){
      const pull=sheetPull(dy,gestureHeight);
      setExpanded(action!=='collapse',{focus:action==='collapse',persist:action==='collapse',fromOffset:pull.offset,fromTransform:panel.style.transform||null,fromRadius:panel.style.borderRadius||null,velocity});
    }else {releaseDrag($('player-bar'));if(action==='expand')setExpanded(true);}
  }};
  for(const id of ['player-peek','now-playing'])bindVerticalSwipe($(id),options);
  bindVerticalSwipe(panel,{...options,threshold,canStart:event=>{
    if(modeAnimation||!requestedExpanded)return false;
    if(event.target.closest('#expanded-grabber,#expanded-header'))return true;
    return playerPages?.active==='player'&&!!event.target.closest('#expanded-main-page')&&$('expanded-main-page').scrollTop<=1;
  }});
}

function showMediaProblem(error=null) {
  const track=current();
  let message='Não foi possível reproduzir este arquivo. Ele pode estar incompleto ou usar um codec incompatível.';
  if(track&&!track.demo&&error?.message)message=error.message;
  else if(track?.nativeSource)message=audio.error?.message||'Esta música está sem acesso ou não pôde ser aberta. Em Pastas › Adicionar músicas, confira a permissão e adicione o arquivo novamente.';
  else if (track?.format==='FLAC' && !audio.canPlayType('audio/flac')) message='Este navegador não oferece suporte a FLAC. Abra o ONDA em um navegador compatível com o formato.';
  else if (track?.kind==='video') message='Este vídeo não pôde ser reproduzido. O codec pode não ser compatível com este navegador; experimente outro arquivo MP4 ou WebM.';
  $('media-problem-text').textContent=message;
  if(!state.expanded)toast(message,7000);
  $('media-problem').hidden=false;
  toast(message,6500);
}

function queueIsOpen(){return state.expanded&&playerPages?.active==='queue';}
function setQueueOpen(open){
  if(composePlayerEnabled()&&open){globalThis.OndaAndroid.openComposePlayer(state.theme,playerBeta.origin(),JSON.stringify({queue:true,motion:motionAllowed(),background:state.dynamicBackground}));return;}
  if(open&&!state.expanded)setExpanded(true,{animate:false,nativePlayer:false});
  playerPages?.show(open?'queue':'player',{focus:true,animate:true});
  $('toggle-queue').setAttribute('aria-expanded',String(open));
}
globalThis.__ondaQueueBack=()=>{if(!queueIsOpen())return false;setQueueOpen(false);return true;};

function probeMedia(url) {
  return new Promise(resolve => {
    const probe = document.createElement('video');
    const finish = value => { clearTimeout(timeout); probe.onloadedmetadata = probe.onerror = null; probe.removeAttribute('src'); probe.load(); resolve(value); };
    const timeout = setTimeout(()=>finish({}), 4500);
    probe.preload = 'metadata';
    probe.playsInline=true;
    probe.onloadedmetadata = () => finish({duration:Number.isFinite(probe.duration) ? probe.duration : 0,width:probe.videoWidth,height:probe.videoHeight});
    probe.onerror = () => finish({});
    probe.src = url;
  });
}

async function importFiles(files) {
  if(state.importing){toast('Aguarde a operação atual terminar.');return;}
  await dbReady;musicDiscoveryControls?.chooseNativeFiles({allFormats:true});
}

async function trackFingerprint(track,{signal}={}){
  if(track.contentHash)return track.contentHash;
  if(!(track.file instanceof Blob))return '';
  const contentHash=await hashBlob(track.file,{signal});
  track.contentHash=contentHash;
  // Hash legacy bytes in memory; do not rewrite their Blob during discovery.
  return contentHash;
}

async function addIdentifiedTracks(entries,{automatic=false}={}){
  return serializeLibraryMutation(()=>addIdentifiedTracksNow(entries,{automatic}));
}
async function addIdentifiedTracksNow(entries,{automatic=false}={}){
  // 0.14.2.4: a busca automática não traz de volta o que você removeu; escolher de novo na revisão traz.
  const removed=loadRemoved();
  if(automatic)entries=withoutRemoved(entries,removed);
  if(!entries.length)return {added:0,linked:0,duplicates:0,failed:0};
  await dbReady;
  if(state.importing)throw Error('Aguarde a operação atual terminar.');
  if(!db)throw Error('O armazenamento dos vínculos está indisponível. Tente novamente.');
  state.importing=true;document.body.classList.add('is-importing');
  try{
    const result=await commitDirectTracks(entries,{
      getTracks:()=>state.tracks,
      persist:record=>dbRequest('readwrite',store=>store.put(record)),
      apply:(record,old)=>{
        const next=materialize({...record,addedAt:record.addedAt||Date.now(),color:record.color??state.tracks.length%3});
        if(old){
          state.tracks[state.tracks.indexOf(old)]=next;
          if(state.currentId===old.id){audio.relinkTrack?.(next);updateCurrentMetadata(next);}
          if(old.kind!=='video'||state.currentId!==old.id)URL.revokeObjectURL(old.url);
          if(old.artwork?.startsWith('blob:'))URL.revokeObjectURL(old.artwork);
        }else{state.tracks.push(next);if(!deviceQueueSession){state.queue.push(next.id);state.baseQueue.push(next.id);}}
        savedTrackIds.add(next.id);
      },
      commitLink:id=>audio.commitLinkedTrack?.(id)
    });
    if(!automatic&&removed.length){
      const committed=entries.filter(entry=>state.tracks.some(t=>!t.demo&&(t.id===entry.id||t.contentHash&&t.contentHash===entry.contentHash)));
      const chosen=new Set(committed.map(e=>e.id)),hashes=new Set(committed.map(e=>e.contentHash).filter(Boolean));
      try{localStorage.setItem('onda:removed',JSON.stringify(removed.filter(x=>!chosen.has(x.id)&&!hashes.has(x.contentHash))));}catch{}
    }
    if(result.added||result.linked){
      if(!state.currentId){state.currentId=state.queue[0];loadCurrent();}
      saveSettings();state.query='';$('search').value='';setFilter('imports',false);renderQueue();updateSettingsPanel();
    }
    return result;
  }finally{state.importing=false;document.body.classList.remove('is-importing');offlineControls?.refreshLibrary();}
}

async function removeTrack() {
  if(explorerControls?.busy){toast('Conclua ou cancele a importação antes de remover músicas.');return;}
  const track = state.tracks.find(t=>t.id===deletionId);
  if (!track || track.demo) return;
  $('confirm-remove').disabled = true;
  try {
    if(db)await new Promise((resolve,reject)=>{
      const tx=db.transaction(['tracks','playlists'],'readwrite');
      tx.objectStore('tracks').delete(track.id);
      for(const record of playlists.withoutTrackRecords(track.id))tx.objectStore('playlists').put(record);
      tx.oncomplete=resolve;tx.onerror=()=>reject(tx.error);tx.onabort=()=>reject(tx.error);
    });
  }
  catch { $('confirm-remove').disabled = false; toast('Não foi possível remover agora. Tente novamente.'); return; }
  const active = track.id===state.currentId;
  const wasPlaying = isPlaying();
  const successor = nextId(state.queue, track.id);
  state.tracks = state.tracks.filter(t=>t.id!==track.id);
  state.queue = state.queue.filter(id=>id!==track.id);
  state.manualQueueIds=state.manualQueueIds.filter(id=>id!==track.id);
  state.baseQueue = state.baseQueue.filter(id=>id!==track.id);
  state.favorites.delete(track.id);
  if(nativePlaylists())forgetNativePlaylistTrack(track.id);
  playlists.forgetTrack(track.id);
  savedTrackIds.delete(track.id);
  if (active) {
    audio.pause();
    state.currentId=successor&&successor!==track.id&&state.queue.includes(successor)?successor:state.queue[0]||null;
    loadCurrent();if(wasPlaying&&state.currentId)playAudio();
  }
  audio.removeCachedTrack?.(track.id);
  URL.revokeObjectURL(track.url);
  if (track.artwork.startsWith('blob:')) URL.revokeObjectURL(track.artwork);
  rememberRemoved(track);updateRemovedSetting();
  saveSettings(); renderLibrary(); renderQueue(); updateFavorites();
  $('remove-dialog').close(); $('confirm-remove').disabled = false; deletionId=null;
  toast('Arquivo removido da biblioteca.');
  $('library-title').setAttribute('tabindex','-1'); $('library-title').focus({preventScroll:true});
  offlineControls?.refreshLibrary();
}

function updatePlayerBar() {
  const hidden=!miniPlayerVisible({section:state.section,expanded:state.expanded,hasTrack:!!current()});
  // 0.200 b2: bar-hidden muda uma variável herdada (--player-clearance) e refaz o layout da página inteira.
  // Com o player aberto o dock já some (expanded-view), então a classe só muda quando não há música.
  document.body.classList.toggle('bar-hidden',!miniPlayerVisible({section:state.section,expanded:false,hasTrack:!!current()}));
  document.body.classList.toggle('mini-stored',state.barCollapsed);
  $('collapsed-player').hidden=hidden||!state.barCollapsed;
  const bar=$('player-bar');bar.inert=hidden||state.barCollapsed;
  if(hidden||state.barCollapsed)bar.setAttribute('aria-hidden','true');else bar.removeAttribute('aria-hidden');
  $('settings-bar').checked=!state.barCollapsed;
  if((hidden||state.barCollapsed) && bar.contains(document.activeElement)) {
    const target=state.expanded ? $('back-to-library') : state.barCollapsed ? $('restore-player') : $('section-home');
    target?.focus({preventScroll:true});
  }
}

// Músicas removidas: ficam fora das buscas até você trazer de volta.
function updateRemovedSetting(){
  const count=loadRemoved().length,button=$('settings-removed');if(!button)return;
  button.hidden=!count;$('settings-removed-summary').textContent=`${count} ${count===1?'música não volta':'músicas não voltam'} nas buscas. Toque para trazer de volta.`;
}
function restoreRemoved(){
  const count=loadRemoved().length;if(!count)return;clearRemoved();updateRemovedSetting();
  toast(`${count} ${count===1?'música volta':'músicas voltam'} na próxima busca. Procurando agora…`,5000);
  libraryEngine?.sync(true,false);if(state.autoAddDevice&&!globalThis.OndaAndroid?.configureCatalogDiscovery)musicDiscoveryControls?.autoScan?.();
}
function updateSettingsPanel() {
  if(composePlayerEnabled())$('settings-cover-style').value=playerView.coverStyle;
  const legacy=state.tracks.filter(t=>!t.demo&&!isDirectTrack(t));
  const linked=state.tracks.filter(t=>!t.demo&&isDirectTrack(t)).length;
  let report={};try{report=JSON.parse(globalThis.OndaAndroid?.storageReport?.()||'{}');}catch{}
  const legacyBytes=legacy.reduce((n,t)=>n+(t.file?.size||0),0)+(report.legacyBytes||0);
  const legacyCount=new Set([...legacy.map(t=>t.id),...(report.legacyIds||[])]).size;
  const summary=document.getElementById('android-storage-summary');
  if(summary)summary.textContent=`${linked} arquivos vinculados · ${legacyCount} faixas ainda têm cópias antigas${legacyBytes?' · '+(legacyBytes/1048576).toFixed(1)+' MB em cópias antigas':''}. Localize os originais para liberar espaço. Se uma cópia estiver tocando, a liberação termina ao trocar de faixa.`;

  $('settings-animations').checked=state.animations;
  $('settings-cascade').checked=state.iconCascade;if($('settings-auto-add'))$('settings-auto-add').checked=state.autoAddDevice;
  $('settings-cascade').disabled=!state.animations;
  $('settings-normalize').checked=state.normalize!==false;
  $('settings-swipe').checked=state.swipeTabs;
  $('settings-bar').checked=!state.barCollapsed;
  $('settings-system-note').hidden=!systemMotion.matches;
  const files=state.tracks.filter(track=>!track.demo).length;
  const selections=playlists?.records.length || 0;
  $('settings-library-summary').textContent=libraryLoaded ? `${files} ${files===1 ? 'arquivo pessoal' : 'arquivos pessoais'} · ${selections} ${selections===1 ? 'playlist' : 'playlists'}${playlists?.temporaryCount ? ' · Há playlists só nesta sessão' : ''}.` : 'Carregando sua biblioteca…';
}


function focusSearch() {
  if(state.expanded)setExpanded(false,{focus:false,animate:false});
  navigation?.show('search',{resetScroll:true});
  state.query='';$('search').value='';setFilter('all');
  $('library').scrollIntoView({behavior:motionAllowed()?'smooth':'instant',block:'start'});
  $('search').focus({preventScroll:true});
}

function requestRemoveTrack(id) {
  const track=state.tracks.find(track=>track.id===id);if(!track || track.demo)return;
  deletionId=id;$('remove-description').textContent=`O arquivo “${track.title}” será removido do ONDA e das suas playlists.`;$('remove-dialog').showModal();
}

globalThis.__ondaNativeLibraryChanged=async()=>{
  if(!nativePlaylists()||!playlists)return;
  await dbReady;
  try{
    const entries=readNativePlaylistTracks().filter(t=>t.nativeSource&&!t.video);
    // IndexedDB is a compatibility projection. Its failure cannot undo a native commit.
    if(entries.length){
      try{if(db)await applyLibraryBatch(entries);}catch(error){console.warn(error.message);}
      const byId=new Map(state.tracks.map((track,index)=>[track.id,index]));
      for(const record of withoutRemoved(entries,loadRemoved())){
        if(!byId.has(record.id)){byId.set(record.id,state.tracks.length);state.tracks.push(materialize(record));savedTrackIds.add(record.id);}
      }
    }
    const records=readNativePlaylists();playlists.restore(records);
    if(db)try{
      const ids=new Set(records.map(record=>record.id));
      const old=await dbRequest('readonly',store=>store.getAll(),'playlists');
      const tx=db.transaction('playlists','readwrite'),store=tx.objectStore('playlists');
      for(const record of old)if(!ids.has(record.id))store.delete(record.id);
      for(const record of records)store.put(record);
      await new Promise((resolve,reject)=>{tx.oncomplete=resolve;tx.onerror=tx.onabort=()=>reject(tx.error);});
    }catch(error){console.warn(error?.message);}
    renderLibrary();updateSettingsPanel();
  }catch(error){toast(error.message);}
};

function setupWorkspace() {
  playlists=setupPlaylists({
    getTracks:()=>state.tracks,getFilter:()=>state.filter,escape,icon,notify:toast,
    persist:async record=>{await dbReady;if(nativePlaylists())Object.assign(record,await persistNativePlaylist(record));if(!db)return nativePlaylists();await dbRequest('readwrite',store=>store.put(record),'playlists');return true;},
    erase:async id=>{await dbReady;if(nativePlaylists())deleteNativePlaylist(id);if(db)await dbRequest('readwrite',store=>store.delete(id),'playlists');},
    onChange:()=>{renderLibrary();updateSettingsPanel();},
    // Novo Onda: there is no library screen; after saving, go back to the Início (its Playlists page reloads).
    onSelect:id=>{playlists.select(id);state.query='';$('search').value='';if(agoraPlaylistReturn){agoraPlaylistReturn=false;navigation.show('home');globalThis.__ondaHomeRefresh?.();}else setFilter('playlists',true);},
    onPlay:ids=>{chooseTrack(ids[0],ids,false,{allowDemos:true});rememberLibrarySelection();},onRemoveTrack:requestRemoveTrack,
    // Nova playlist nativa: faixas escolhidas nas Pastas entram na biblioteca (pelo mesmo caminho da estrela/adicionar).
    importEntries:async entries=>{
      await dbReady;if(!explorerControls?.importNative)throw Error('Atualize o app para usar músicas das pastas.');
      const result=await explorerControls.importNative(entries,false,false);
      const byUri=new Map();for(const track of state.tracks)if(track.nativeSource?.uri&&!track.preview)byUri.set(track.nativeSource.uri,track.id);
      if(result?.ok===false&&!entries.some(entry=>byUri.has(entry.uri)))throw Error(result.error||'Não foi possível adicionar as faixas das pastas.');
      return byUri;
    }
  });
  trackEditor=setupTrackEditor({getTrack:id=>state.tracks.find(track=>track.id===id),
    persist:async track=>{
      if(track.demo){trackOverrides[track.id]=cleanTrackEdit(track,track);try{localStorage.setItem('onda:settings',JSON.stringify({...JSON.parse(localStorage.getItem('onda:settings')||'{}'),trackOverrides}));return true;}catch{return false;}}
      await dbReady;if(!db)return false;
      await dbRequest('readwrite',store=>store.put(toRecord(track)));savedTrackIds.add(track.id);return true;
    },
    onChange:track=>{if(track.id===state.currentId){updateCurrentMetadata(track);audio.updateMetadata?.(track);updateFavorites();document.title=`${track.title} · ONDA`;}renderLibrary();renderQueue();saveSettings();},notify:toast
  });
  // Objetivo 3: no APK, "Editar arquivo" abre a tela nativa (informações no arquivo, renomear, excluir).
  musicFile=setupMusicFile({getTracks:()=>state.tracks});
  $('track-edit').addEventListener('click',()=>{const id=playlists.menuTrack;$('track-menu').close();if(musicFile.open(state.tracks.find(track=>track.id===id)))return;trackEditor.open(id);});
  globalThis.__ondaFileManager=async result=>{
    const track=state.tracks.find(t=>t.id===result?.id);if(!track)return;
    if(result.deleted){
      deletionId=track.id;await removeTrack();
      toast(result.trash?'Arquivo enviado para a lixeira do Android e removido da biblioteca.':'Arquivo excluído do aparelho e removido da biblioteca.');return;
    }
    const next=applyFileResult(track,result);if(!next)return;
    Object.assign(track,next);
    try{await dbReady;if(db){await dbRequest('readwrite',store=>store.put(toRecord(track)));savedTrackIds.add(track.id);}}catch{}
    if(track.id===state.currentId){updateCurrentMetadata(track);audio.updateMetadata?.(track);updateFavorites();document.title=`${track.title} · ONDA`;}
    renderLibrary();renderQueue();saveSettings();
  };
  $('album-grid').addEventListener('click',event=>{const card=event.target.closest('[data-open-album]');if(card){albumSelection=card.dataset.openAlbum;renderLibrary();$('album-back').focus({preventScroll:true});}});
  $('album-back').addEventListener('click',()=>{albumSelection=null;renderLibrary();$('tab-albums').focus({preventScroll:true});});
  $('folder-grid').addEventListener('click',event=>{
    const move=event.target.closest('[data-move-folder]');
    if(move){folderPrefs={...folderPrefs,order:moveFolder(libraryFolders(),move.dataset.id,Number(move.dataset.moveFolder))};saveFolderPrefs(folderPrefs);renderLibrary();renderHome();[...document.querySelectorAll(`[data-move-folder="${move.dataset.moveFolder}"]`)].find(b=>b.dataset.id===move.dataset.id)?.focus({preventScroll:true});return;}
    const child=event.target.closest('[data-tree-child]');
    if(child){folderPath=[...folderPath,child.dataset.treeChild];folderQuery='';$('folder-search').value='';renderLibrary();window.scrollTo({top:0,behavior:'instant'});($('folder-grid').querySelector('button')||$('folder-up')).focus({preventScroll:true});return;}
    const card=event.target.closest('[data-open-folder]');if(card&&!organizingFolders){folderSelection=card.dataset.openFolder;state.query='';$('search').value='';renderLibrary();window.scrollTo({top:0,behavior:'instant'});$('folder-back').focus({preventScroll:true});}
  });
  $('folder-organize').addEventListener('click',()=>{organizingFolders=!organizingFolders;renderLibrary();});
  $('folder-up').addEventListener('click',()=>{folderPath=folderPath.slice(0,-1);renderLibrary();window.scrollTo({top:0,behavior:'instant'});});
  // Pastas 2026: tocar direto, menus "⋯", caminho clicável, busca e ordem dentro da pasta.
  const playable=tracks=>visibleLibraryTracks(tracks.filter(t=>!t.external&&t.kind!=='video'),libraryFlacOnly);
  const playTracks=(tracks,{shuffled=false,folderId=null,label=''}={})=>{const ids=playable(tracks).map(t=>t.id);if(!ids.length){toast('Nenhuma música para tocar aqui.');return;}const order=shuffled?shuffleArray(ids):ids;state.shuffle=!!shuffled;state.baseQueue=[...ids];state.queue=order;updateModes();markPlaybackOrigin();chooseTrack(order[0],null,false);if(folderId)rememberFolder(folderId);if(label)toast(label);};
  const queueTracks=tracks=>{const ids=playable(tracks).map(t=>t.id);if(!ids.length)return;let queue=state.queue;for(const id of ids)queue=addToQueue(queue,id,{currentId:state.currentId,next:false});commitQueue(queue,{manual:true,addedIds:ids,message:'Pasta adicionada à fila.'});if(!current()){state.currentId=ids[0];loadCurrent();}toast(`${ids.length} ${ids.length===1?'música adicionada':'músicas adicionadas'} à fila.`);};
  function folderAction(act,node){
    if(act==='add'){globalThis.__ondaOpenExplorer?.();return;}
    if(act==='authorize'){globalThis.__ondaExplorerAuthorize?.();return;}
    if(act==='files'){globalThis.__ondaChooseNativeFiles?.();return;}
    if(!node)return;const id=node.group?.id;
    if(act==='play')playTracks(node.group?sortFolderTracks(node.group.tracks,folderSort):[],{folderId:id,label:`Tocando ${node.name}.`});
    if(act==='shuffle')playTracks(node.group?.tracks||[],{shuffled:true,folderId:id,label:`Aleatório em ${node.name}.`});
    if(act==='deep')playTracks(subtreeTracks(node),{folderId:id,label:`Tocando ${node.name} com as subpastas.`});
    if(act==='queue')queueTracks(node.group?sortFolderTracks(node.group.tracks,folderSort):subtreeTracks(node));
    if(act==='pin'&&id){folderPrefs=togglePin(folderPrefs,id);saveFolderPrefs(folderPrefs);renderLibrary();renderHome();toast(folderPrefs.pinned.includes(id)?'Pasta fixada no Início.':'Pasta tirada do Início.');}
  }
  // Fecha os menus "⋯" depois de uma escolha ou ao tocar fora.
  document.addEventListener('click',event=>{const item=event.target.closest('.onda-menu-list button');for(const menu of document.querySelectorAll('details.onda-menu[open]'))if(item||!menu.contains(event.target))menu.open=false;},true);
  $('folder-browser').addEventListener('click',event=>{
    const act=event.target.closest('[data-folder-act]');
    if(act){const node=act.dataset.node!==undefined?treeNodeNow?.children.get(act.dataset.node)||(treeNodeNow?null:folderTree(libraryFolders()).find(r=>r.name===act.dataset.node)):treeNodeNow;folderAction(act.dataset.folderAct,node);return;}
    const sort=event.target.closest('[data-folder-sort]');if(sort){folderSort=sort.dataset.folderSort;try{localStorage.setItem('onda:folder-sort',folderSort);}catch{}renderLibrary();return;}
    const crumb=event.target.closest('[data-folder-crumb]');if(crumb){folderPath=folderPath.slice(0,Number(crumb.dataset.folderCrumb));folderQuery='';$('folder-search').value='';renderLibrary();return;}
    if(event.target.closest('[data-folder-add]')){globalThis.__ondaOpenExplorer?.();return;}
    const chip=event.target.closest('#folder-shelf [data-open-folder]');if(chip){const g=libraryFolders().find(f=>f.id===chip.dataset.openFolder);if(g){folderPath=[g.storage,...(g.path&&g.path!=='/'?g.path.split('/'):[])];folderQuery='';renderLibrary();window.scrollTo({top:0,behavior:'instant'});}}
  });
  $('folder-tree-play').addEventListener('click',()=>folderAction(treeNodeNow?.group?'play':'deep',treeNodeNow));
  $('folder-tree-shuffle').addEventListener('click',()=>treeNodeNow?.group?folderAction('shuffle',treeNodeNow):playTracks(subtreeTracks(treeNodeNow),{shuffled:true,folderId:null,label:`Aleatório em ${treeNodeNow?.name||'Pastas'}.`}));
  $('folder-search-toggle').addEventListener('click',()=>{const field=$('folder-search-field'),open=field.hidden;field.hidden=!open;$('folder-search-toggle').setAttribute('aria-expanded',String(open));if(open)$('folder-search').focus();else{folderQuery='';$('folder-search').value='';renderLibrary();}});
  $('folder-search').addEventListener('input',event=>{folderQuery=event.target.value;renderLibrary();});
  // 2026: Artistas e Gêneros.
  $('group-list').addEventListener('click',event=>{const row=event.target.closest('[data-open-group]');if(row&&state.filter==='starred'&&openStarredFolder(groupsOf('starred').find(g=>g.id===row.dataset.openGroup)))return;if(row){groupSelection=row.dataset.openGroup;renderLibrary();window.scrollTo({top:0,behavior:'instant'});$('group-back').focus({preventScroll:true});}});
  $('group-back').addEventListener('click',()=>{groupSelection=null;renderLibrary();$(`tab-${state.filter}`)?.focus({preventScroll:true});});
  const playGroup=shuffled=>{const ids=viewTracks().map(t=>t.id);if(!ids.length)return;const order=shuffled?shuffleArray(ids):ids;state.shuffle=!!shuffled;state.baseQueue=[...ids];state.queue=order;updateModes();markPlaybackOrigin();chooseTrack(order[0],null,false);rememberLibrarySelection();};
  $('group-play').addEventListener('click',()=>playGroup(false));$('group-shuffle').addEventListener('click',()=>playGroup(true));
  $('library-v2-search').addEventListener('click',()=>$('home-search').click());
  for(const button of document.querySelectorAll('[data-v2-library-play]'))button.addEventListener('click',()=>{const ids=viewTracks().map(t=>t.id);if(!ids.length)return;state.shuffle=button.dataset.v2LibraryPlay==='shuffle';const first=state.shuffle?shuffleArray(ids)[0]:ids[0];chooseTrack(first,ids,false);rememberLibrarySelection();updateModes();});
  // Coleção: categorias, voltar e Criar playlist.
  $('library-collection').addEventListener('click',event=>{
    const row=event.target.closest('[data-collection]');if(row){state.query='';$('search').value='';if(row.dataset.collection==='playlists')playlists.select(null);folderSelection=null;albumSelection=null;groupSelection=null;setFilter(row.dataset.collection,true);window.scrollTo({top:0,behavior:'instant'});}
  });
  $('library-back').addEventListener('click',()=>{state.query='';$('search').value='';setFilter('collection');window.scrollTo({top:0,behavior:'instant'});});
  $('playlist-create').addEventListener('click',()=>$('new-playlist').click());
  // Tocar de novo em "Minha Biblioteca" na barra de baixo volta para a coleção.
  $('section-files')?.addEventListener('click',()=>{if(state.section==='files'&&state.filter!=='collection'&&!state.expanded){state.query='';$('search').value='';setFilter('collection');}},true);
  $('folder-strip').addEventListener('click',event=>{const chip=event.target.closest('[data-open-folder]');if(chip)openFolder(chip.dataset.openFolder);});
  $('folder-strip-all').addEventListener('click',()=>{folderSelection=null;setFilter('folders',true);});
  $('folder-pin').addEventListener('click',()=>{if(!folderSelection)return;folderPrefs=togglePin(folderPrefs,folderSelection);saveFolderPrefs(folderPrefs);renderLibrary();renderHome();toast(folderPrefs.pinned.includes(folderSelection)?'Pasta fixada no Início.':'Pasta tirada do Início.');});
  // Início: "No aparelho" abre direto Todas as músicas do aparelho; Voltar retorna ao Início.
  $('home-device').addEventListener('click',()=>{if(!openPastasEntry({all:true}))globalThis.__ondaOpenExplorer?.();});
  $('home-folders-all')?.addEventListener('click',()=>{folderSelection=null;if(!openPastasEntry({root:true}))navigation.show('folders',{resetScroll:true});});
  $('folder-back').addEventListener('click',()=>{folderSelection=null;renderLibrary();$('folder-grid').querySelector('button')?.focus({preventScroll:true});});
  // Ouvir só a pasta: a fila passa a ser as músicas dela (na ordem ou aleatória).
  const playFolder=shuffled=>{const folder=libraryFolders().find(f=>f.id===folderSelection);if(!folder?.tracks.length)return;const ids=folder.tracks.map(t=>t.id),order=shuffled?shuffleArray(ids):ids;state.shuffle=!!shuffled;state.baseQueue=[...ids];state.queue=order;updateModes();markPlaybackOrigin();chooseTrack(order[0],null,false);rememberFolder(folder.id);toast(`Tocando a pasta ${folder.label}.`);};
  $('folder-play').addEventListener('click',()=>playFolder(false));$('folder-shuffle').addEventListener('click',()=>playFolder(true));
  if(!composePlayerEnabled())playerPages=setupQueuePages({viewport:$('expanded-pages'),pages:{player:$('expanded-main-page'),queue:$('expanded-queue-page')},buttons:[...document.querySelectorAll('[data-player-page]')],motionEnabled:motionAllowed,onChange:page=>{const opening=page==='queue'&&$('expanded-player').dataset.page!=='queue';$('expanded-player').dataset.page=page;if(opening){queueViews.forEach(view=>view.flush?.());requestAnimationFrame(()=>queueViews.forEach(view=>view.revealCurrent?.()));}$('player-queixo').setAttribute('aria-expanded',String(page==='queue'));playerModes?.refresh();}});
  const queueOptions={onClear:ids=>commitQueue(state.queue.filter(id=>!ids.includes(id)),{message:'Adições manuais removidas. A faixa atual foi preservada.'}),getManualIds:()=>state.manualQueueIds,getTracks:()=>state.tracks,getCurrentId:()=>state.currentId,isPlaying,onPlay:id=>chooseTrack(id,null,false),onRemove:removeQueuedTrack,onMove:moveQueuedTrack,motion:motionAllowed,announce:message=>{$('queue-announcement').textContent=message;},escape,icon};
  if(!composePlayerEnabled())queueViews=[setupQueueView($('expanded-queue-list'),{...queueOptions,getIds:()=>state.queue,visible:()=>state.expanded&&$('expanded-player').dataset.page==='queue'})];
  updateAppearance();
  $('settings-theme').addEventListener('change',event=>{state.theme=event.target.value;updateAppearance();saveSettings();});
  $('settings-cover-style').addEventListener('change',event=>{playerView={...playerView,coverStyle:cleanCoverStyle(event.target.value)};playerModes?playerModes.setCoverStyle(playerView.coverStyle):saveSettings();});
  $('settings-background').addEventListener('change',event=>{state.dynamicBackground=cleanBackground(event.target.value);playerModes?.setBackground(state.dynamicBackground);saveSettings();});
  setupEqualizer({media:audio,initial:state.equalizer,onChange:value=>{state.equalizer=value;saveSettings();}});
  $('settings-equalizer').addEventListener('click',()=>{$('equalizer-dialog').showModal();});
  for(const [id,next] of [['track-queue-add',false],['track-queue-next',true]])$(id).addEventListener('click',()=>{queueTrack(playlists.menuTrack,{next});$('track-menu').close();});
  $('shuffle-demos').addEventListener('click',()=>{const ids=shuffleArray(demos.map(track=>track.id));state.shuffle=true;state.baseQueue=demos.map(track=>track.id);state.queue=ids;updateModes();markPlaybackOrigin();chooseTrack(ids[0],null,false);});
  logoGreeting=setupLogoGreeting({paths:[...document.querySelectorAll('[data-logo-wave]')],enabled:motionAllowed});
  document.body.classList.toggle('reduce-motion',!state.animations);
  navigation=setupSectionNavigation({
    panels:{home:$('home-screen'),folders:$('files-screen'),files:$('files-screen'),settings:$('settings-screen'),search:$('files-screen')},buttons:[...document.querySelectorAll('button[data-section]')],motionEnabled:motionAllowed,
    onChange:section=>{
      state.section=section;document.body.dataset.section=section;
      $('home-search').hidden=section!=='home';
      if(section==='settings')updateSettingsPanel();
      $('section-breadcrumb').textContent=({settings:'Configurações',home:'Início',files:'Minha Biblioteca',folders:'Pastas',search:'Pesquisar'})[section];
      // Cada aba que usa a tela da Biblioteca abre no filtro dela.
      if(section!=='folders'&&explorerOpen)setExplorerOpen(false);
      // 1.0.3: Pastas é só o aparelho (a página "Na biblioteca" saiu); as favoritadas ficam na Biblioteca.
      if(section==='folders'){if(state.filter!=='folders'){state.query='';$('search').value='';state.filter='folders';}if(!explorerOpen&&!globalThis.OndaAndroid?.composePastasAvailable?.())setExplorerOpen(true);}
      else if(section==='files'){state.query='';$('search').value='';const back=pastasReturnFilter;pastasReturnFilter=null;if(back){folderSelection=null;groupSelection=null;state.filter=back;}else if(state.filter!=='collection'){folderSelection=null;state.filter='collection';}}
      else if(section==='search'){if(!['all','favorites'].includes(state.filter))state.filter='all';(globalThis.requestAnimationFrame||setTimeout)(()=>$('search').focus({preventScroll:true}));}
      if(libraryScreen())renderLibrary();else {updateExplorerHint();if(section==='home'&&homeDirty)renderHome();}
      if(queueIsOpen())setQueueOpen(false);
      if(!$('volume-popover').hidden)setVolumePopover(false,{focus:false});
      updatePlayerBar();
      document.querySelectorAll('[data-view]').forEach(button=>{const active=['files','folders','search'].includes(section) && button.dataset.view===state.filter;button.classList.toggle('active',active);if(active)button.setAttribute('aria-current','page');else button.removeAttribute('aria-current');});
    }
  });
  bindSectionSwipe($('navigation-swipe'),{enabled:()=>state.swipeTabs && !state.expanded && !queueIsOpen() && !document.querySelector('dialog[open]'),onSwipe:(direction,{dx=0}={})=>navigation.step(direction,{dragged:dx}),onDrag:dx=>navigation.drag(dx),onCancel:()=>navigation.release()});
  document.body.classList.remove('compact-view');updatePlayerBar();updateSettingsPanel();
  document.querySelectorAll('[data-play-toggle]').forEach(button=>button.addEventListener('click',togglePlay));
  document.querySelectorAll('[data-next]').forEach(button=>button.addEventListener('click',()=>next()));
  document.querySelectorAll('[data-previous]').forEach(button=>button.addEventListener('click',previous));
  document.querySelectorAll('[data-current-favorite]').forEach(button=>button.addEventListener('click',()=>toggleFavorite(state.currentId)));
  document.querySelectorAll('[data-seek]').forEach(slider=>slider.addEventListener('input',event=>seekTo(Number(event.target.value)/100*audio.duration)));
  $('player-search').addEventListener('click',focusSearch);
  $('home-search').addEventListener('click',focusSearch);
  $('player-bar').addEventListener('click',event=>{if(!event.target.closest('button,input,a'))setExpanded(true);});
  if(!composePlayerEnabled())bindMiniplayerDrag($('player-bar'),{canStart:()=>!state.expanded&&!state.barCollapsed,onCommit:()=>{state.barCollapsed=true;setVolumePopover(false,{focus:false});updatePlayerBar();saveSettings();}});
  if(!composePlayerEnabled())bindMiniplayerDrag($('collapsed-player'),{restore:true,onCommit:()=>{state.barCollapsed=false;updatePlayerBar();saveSettings();$('play').focus({preventScroll:true});}});
  $('hide-player').addEventListener('click',()=>{state.barCollapsed=true;setVolumePopover(false,{focus:false});updatePlayerBar();saveSettings();});
  $('restore-player').addEventListener('click',()=>{state.barCollapsed=false;updatePlayerBar();saveSettings();$('play').focus({preventScroll:true});});
  document.querySelectorAll('[data-close-dialog]').forEach(button=>button.addEventListener('click',()=>{const dialog=$(button.dataset.closeDialog);if(!dialog.hasAttribute('data-busy'))dialog.close();}));
  // 0.14.2.3: Normalização de volume (o volume do app foi aposentado; vale o do Android).
  $('settings-normalize').addEventListener('change',event=>{state.normalize=event.target.checked;saveSettings();globalThis.OndaAndroid?.command?.(JSON.stringify({action:'normalize',enabled:state.normalize}));toast(state.normalize?'Normalização de volume ligada.':'Normalização de volume desligada.');});
  $('settings-animations').addEventListener('change',event=>{
    state.animations=event.target.checked;document.body.classList.toggle('reduce-motion',!state.animations);
    if(modeAnimation){modeAnimation.cancel();modeAnimation=null;modeSerial++;applyExpanded(requestedExpanded,{focus:false});}
    playerLayout?.refreshMotion();waveVisualizer?.refresh();playerModes?.refresh();if(state.animations)logoGreeting.greet();else logoGreeting.reset();
    $('settings-cascade').disabled=!state.animations;saveSettings();
  });
  // Existing icon preference remains stored for compatibility.
  $('settings-cascade').addEventListener('change',event=>{state.iconCascade=event.target.checked;saveSettings();});
  // 2026: nada entra na biblioteca sozinho, a não ser que a pessoa ligue isto.
  $('settings-auto-add')?.addEventListener('change',event=>{state.autoAddDevice=event.target.checked;saveSettings();globalThis.OndaAndroid?.configureCatalogDiscovery?.(state.autoAddDevice);if(state.autoAddDevice)welcomeControls?.autoScan?.(true);});
  $('settings-swipe').addEventListener('change',event=>{state.swipeTabs=event.target.checked;saveSettings();});
  $('settings-bar').addEventListener('change',event=>{state.barCollapsed=!event.target.checked;updatePlayerBar();saveSettings();});
  $('settings-offline').addEventListener('click',()=>{$('offline-button').click();});
  $('settings-about').addEventListener('click',()=>{$('about-dialog').showModal();});
  systemMotion.addEventListener?.('change',()=>{
    if(modeAnimation && !motionAllowed()){modeAnimation.cancel();modeAnimation=null;modeSerial++;applyExpanded(requestedExpanded,{focus:false});}
    updateSettingsPanel();logoGreeting.reset();playerLayout?.refreshMotion();waveVisualizer?.refresh();playerModes?.refresh();
  });
  bindTabSwipe($('library-tabs'),{enabled:()=>state.swipeTabs && !state.expanded && state.filter!=='collection',onSwipe:direction=>{
    const index=Math.max(0,libraryFilters.indexOf(state.filter));
    const next=Math.max(0,Math.min(libraryFilters.length-1,index+direction));
    if(next!==index)setFilter(libraryFilters[next],false,{direction});
  }});
  homeShell=setupAndroidShell({getTracks:()=>state.tracks,getPlaylists:()=>playlists.records,getPreferredPlaylist:()=>state.homePlaylistId,setPreferredPlaylist:id=>{state.homePlaylistId=id;saveSettings();},cover:record=>playlists.cover(record),current,media:audio,escape,icon,notify:toast,
    play:ids=>chooseTrack(ids[0],ids,false,{allowDemos:true}),
    openPlaylist:id=>{playlists.select(id);state.query='';$('search').value='';$('playlist-search').value='';setFilter('playlists',true);},
    openArtist:name=>{state.query=name;$('search').value=name;setFilter('all',true);}
  });
  renderHomeFolders();
  // 0.14.15.2: player de vídeo (abre por cima; pausa a música) e a seção Vídeos.
  videoPlayer=setupVideoPlayer({notify:toast,pauseMusic:()=>{if(isPlaying())audio.pause();},resolve:resolveVideo,listenAudio:listenVideoAudio});
  deviceVideos=setupDeviceVideos({browser:$('video-browser'),notify:toast,open:(item,list)=>videoPlayer.open(deviceVideoEntry(item),{related:list.map(deviceVideoEntry)}),onChange:()=>{if(libraryLoaded)renderLibrary();}});
  $('video-grid').addEventListener('click',event=>{
    const open=event.target.closest('[data-open-video]');if(open){openVideo(libraryVideos.find(v=>v.id===open.dataset.openVideo));return;}
    const menu=event.target.closest('[data-video-menu]');if(menu){videoMenuOpen=videoMenuOpen===menu.dataset.videoMenu?null:menu.dataset.videoMenu;renderLibrary();return;}
    const remove=event.target.closest('[data-remove-video]');if(remove)removeVideo(remove.dataset.removeVideo);
  });
  $('video-add').addEventListener('click',async()=>{
    const button=$('video-add');if(button.disabled)return;
    if(!musicDiscoveryControls?.chooseVideos){toast('Escolher vídeos funciona no app Android.');return;}
    button.disabled=true;
    try{const records=await musicDiscoveryControls.chooseVideos();if(!records.length){toast('Nenhum vídeo escolhido.');return;}const added=await addVideos(records);toast(added?`${added} ${added===1?'vídeo adicionado':'vídeos adicionados'}.`:'Esses vídeos já estavam no Onda.');}
    catch(error){if(error?.name!=='AbortError'&&error?.code!=='cancelled')toast(error?.message||'Não foi possível trazer os vídeos.');}
    finally{button.disabled=false;}
  });
  libraryPins=setupLibraryPins({getTracks:()=>state.tracks,getPlaylists:()=>playlists.records,cover:record=>playlists.cover(record),escape,icon,notify:toast,
    play:(ids,item)=>{chooseTrack(ids[0],ids,false,{allowDemos:true});if(item?.type==='playlist')libraryOverview?.setSource('playlist',item.id,ids);}});
  libraryOverview=setupLibraryV2({getData:()=>({folders:starredGroups(libraryVisible(),savedExplorerFolders,knownFolders),playlists:playlists.records,favorites:libraryVisible().filter(t=>state.favorites.has(t.id)),byId:new Map(state.tracks.map(t=>[t.id,t])),preferredPlaylist:state.homePlaylistId,pinnedPlaylist:libraryPins?.pins().playlist}),getPlayback:()=>({currentId:state.currentId,playing:isPlaying(),queue:state.queue}),cover:record=>playlists.cover(record),escape,icon,notify:toast,
    onOpenFolder:g=>{if(openStarredFolder(g))return;setFilter('starred',true);groupSelection=g.id;renderLibrary();},
    onPlayFolder:(g,shuffled)=>{setFilter('starred');groupSelection=g.id;renderLibrary();$(shuffled?'group-shuffle':'group-play').click();},onDeviceFolder:g=>openSavedExplorerFolder(g.item),
    onUnstarFolder:async g=>{try{await explorerControls?.changeSaved('remove',g.item);toast('Pasta desfavoritada. As faixas ficam na biblioteca.');}catch{toast('Não foi possível alterar a pasta. Confira a permissão.');}},
    onOpenPlaylist:id=>{playlists.select(id);setFilter('playlists',true);},onPlayPlaylist:id=>{playlists.select(id);$('playlist-play').click();libraryOverview.setSource('playlist',id,state.queue);playerBeta?.setOrigin(playlists.active?.name||'Playlist');},onEditPlaylist:id=>playlists.openEditor(id),
    onFavorites:play=>{setFilter('favorites',!play);if(play){const ids=viewTracks().map(t=>t.id);if(ids.length){chooseTrack(ids[0],ids,false);rememberLibrarySelection();}}},onCreate:()=>playlists.openEditor(),onRefresh:()=>renderLibrary()});
  renderLibrary();
  setupVault({getTracks:()=>state.tracks,notify:toast,escape,icon});
  const suaOnda=setupSuaOnda({getTracks:()=>state.tracks,play:ids=>{if(ids.length)chooseTrack(ids[0],ids,false);},escape,icon,notify:toast});
  $('nav-sua-onda').addEventListener('click',()=>{if(typeof globalThis.OndaAndroid?.listeningStats==='function')suaOnda.open();else toast('Suas estatísticas estão disponíveis no app Android.');});
  const syncSuaOnda=()=>{const open=suaOnda.page.open;$('nav-sua-onda').classList.toggle('is-active',open);$('nav-sua-onda').setAttribute('aria-expanded',String(open));};
  new MutationObserver(syncSuaOnda).observe(suaOnda.page,{attributes:true,attributeFilter:['open']});
  suaOnda.page.addEventListener('close',syncSuaOnda);
  document.addEventListener('onda:vault-changed',()=>{if(libraryLoaded)renderLibrary();});
  $('playlist-shuffle').addEventListener('click',()=>{const record=playlists.active;if(!record?.trackIds.length)return;const ids=shuffleArray(record.trackIds);state.shuffle=true;state.baseQueue=[...record.trackIds];state.queue=ids;updateModes();markPlaybackOrigin();chooseTrack(ids[0],null,false);rememberLibrarySelection();});
  $('playlist-pin').addEventListener('click',()=>{if(!playlists.active)return;state.homePlaylistId=state.homePlaylistId===playlists.active.id?'@queue':playlists.active.id;saveSettings();renderLibrary();});
  $('playlist-search-toggle').addEventListener('click',()=>{$('playlist-search-field').hidden=false;$('playlist-search').focus();});
  $('playlist-search').addEventListener('input',event=>{state.query=event.target.value;$('search').value=state.query;renderLibrary();});
  $('playlist-search-close').addEventListener('click',()=>{$('playlist-search-field').hidden=true;$('playlist-search').value='';state.query='';$('search').value='';renderLibrary();$('playlist-search-toggle').focus();});
  // 1.0 beta: o EQ do player abre o Audio Lab (ou o Pro, se estiver no comando); sem Audio Lab, o equalizador de 10 bandas.
  let eqLabs=null;
  for(const button of document.querySelectorAll('[data-open-equalizer]'))button.addEventListener('click',()=>{
    const lab=eqLabs?.list().find(x=>x.id==='audio-lab');
    if(lab){const pro=audio.audioLabState?.()?.pro&&eqLabs.list().some(x=>x.id==='audio-lab-pro');eqLabs.open(pro?'audio-lab-pro':'audio-lab');}
    else $('equalizer-dialog').showModal();
  });
  for(const button of document.querySelectorAll('[data-shuffle-toggle]'))button.addEventListener('click',()=>$('shuffle').click());
  for(const button of document.querySelectorAll('[data-repeat-toggle]'))button.addEventListener('click',()=>$('repeat').click());
  for(const button of document.querySelectorAll('[data-volume-popup]'))button.addEventListener('click',()=>setVolumePopover($('volume-popover').hidden));
  globalThis.__ondaNavigateBack=()=>{
    if(state.section==='folders'&&globalThis.OndaAndroid?.composePastasAvailable?.()){navigation.show('home');return true;}
    if(state.section==='folders'&&explorerOpen){if(explorerControls?.back())return true;navigation.show('home');return true;}
    if(state.section==='folders'&&folderQuery){folderQuery='';$('folder-search').value='';$('folder-search-field').hidden=true;renderLibrary();return true;}
    if(state.section==='folders'&&!folderSelection){const single=folderTree(libraryFolders()).length===1;if(folderPath.length>(single?1:0)){folderPath=folderPath.slice(0,-1);renderLibrary();return true;}navigation.show('home');return true;}

    if(state.section==='search'){navigation.show('home');return true;}
    if(state.section==='files'&&groupMode()&&groupSelection!==null){groupSelection=null;renderLibrary();return true;}if(state.section==='files'&&state.filter!=='collection'&&!folderSelection&&!(state.filter==='playlists'&&playlists.active)&&!(state.filter==='albums'&&albumSelection)){setFilter('collection');return true;}if((state.section==='files'||state.section==='folders')&&state.filter==='folders'&&folderSelection){folderSelection=null;renderLibrary();return true;}if(state.section==='files'&&state.filter==='playlists'&&playlists.active){playlists.select(null);state.query='';$('search').value='';renderLibrary();window.scrollTo({top:0,behavior:'instant'});return true;}if(state.section!=='home'){navigation.show('home');return true;}return false;};
  if(!composePlayerEnabled())playerLayout=setupPlayerLayout({panel:$('expanded-player'),space:$('player-art-space'),stage:$('media-stage'),greeting:$('player-greeting-text'),motionEnabled:motionAllowed});
  if(!composePlayerEnabled()){
  // Gestos de faixa: capa do player (Capa/Vinil/capinha das Letras) e mini player.
  const swipeNext=()=>{if(!current())return;markDirection(1);next();},swipePrevious=()=>{if(!current())return;markDirection(-1);previousTrack();};
  const showTrackInfo=()=>document.querySelector('#expanded-player [data-track-info]')?.click();
  for(const id of ['media-stage','vinyl-scene'])bindTrackSwipe($(id),{changeSignal:$('expanded-art'),onNext:swipeNext,onPrevious:swipePrevious,onTap:showTrackInfo,enabled:()=>state.expanded&&current()?.kind!=='video',motionEnabled:motionAllowed});
  const compact=document.querySelector('#expanded-player .lyrics-compact-cover');
  if(compact)bindTrackSwipe(compact,{changeSignal:compact,onNext:swipeNext,onPrevious:swipePrevious,onTap:showTrackInfo,enabled:()=>state.expanded,motionEnabled:motionAllowed});
  bindTrackSwipe($('now-playing'),{target:document.querySelector('#now-playing .player-art-button'),changeSignal:$('player-title'),onNext:swipeNext,onPrevious:swipePrevious,enabled:()=>!state.expanded&&!!current(),motionEnabled:motionAllowed});
  setupHoldSeek({media:audio,buttons:{back:[...document.querySelectorAll('[data-previous]'),$('previous')],forward:[...document.querySelectorAll('[data-next]'),$('next')]},onSeek:updateProgress});
  setupSleepTimer({media:audio,buttons:[...document.querySelectorAll('[data-sleep-timer]')],dialog:$('sleep-dialog'),hasTrack:()=>!!current(),notify:toast});
  // 0.14.2.4: compartilhar (cartão story), cortar áudio, velocidade, playlist pelo player, segurar faixa e Onda Labs.
  const artAccent=()=>{const v=getComputedStyle($('expanded-player')).getPropertyValue('--art-rgb').trim().split(/\s+/).map(Number);return v.length===3&&v.every(Number.isFinite)?v:null;};
  const story=setupStory({dialog:$('story-dialog'),getTrack:current,media:audio,notify:toast,accent:artAccent});
  const trim=setupTrim({dialog:$('trim-dialog'),getTrack:current,media:audio,seek:seekTo,play:playAudio,pause:()=>audio.pause(),entry:track=>audio.entry?audio.entry(track):track,notify:toast});
  setupPlayerTools({sheet:$('player-tools'),more:document.querySelector('[data-player-more]'),playlist:document.querySelector('[data-player-playlist]'),getTrack:current,media:audio,notify:toast,actions:{
    share:()=>story?.open(),trim:()=>trim?.open(),info:showTrackInfo,playlist:track=>playlists.openTrackMenu(track.id)
  }});
  }
  bindLongPress(document.body,{onHold:id=>{if(state.tracks.some(t=>t.id===id))playlists.openTrackMenu(id);}});
  setupTrackMenuV2({getTrack:id=>state.tracks.find(t=>t.id===id),isFavorite:id=>state.favorites.has(id),toggleFavorite,notify:toast,
    canDelete:t=>!t.demo&&!t.external&&t.kind!=='video'&&typeof globalThis.OndaAndroid?.deleteMusicFile==='function',
    onDelete:t=>globalThis.OndaAndroid.deleteMusicFile(JSON.stringify({id:t.id,title:t.title,fileName:t.fileName,demo:!!t.demo,video:t.kind==='video'}),state.theme),
    onAlbum:t=>{albumSelection=albumKey(t);state.query='';$('search').value='';setFilter('albums',true);renderLibrary();},
    onArtist:t=>{const artist=groupTracks([t],'artists')[0];if(!artist){toast('Artista sem informações.');return;}state.query='';$('search').value='';setFilter('artists',true);groupSelection=artist.id;renderLibrary();},
    onFolder:t=>{let item=deviceLocationOf({tracks:[t]});const source=t.nativeSource;
      if(source?.provider==='document-tree'&&source.treeUri&&source.documentId?.includes('/')){const parent=source.documentId.slice(0,source.documentId.lastIndexOf('/'));item={name:parent.split('/').at(-1).split(':').at(-1)||'Pasta',location:{kind:'tree',treeUri:source.treeUri,documentId:parent}};}
      if(item){openSavedExplorerFolder(item);}else{const group=libraryFolders().find(g=>g.tracks.some(x=>x.id===t.id));if(group)openFolder(group.id);else toast('Pasta de origem indisponível.');}}
  });
  const menuGroup=f=>f.folderId?libraryFolders().find(g=>g.id===f.folderId):null;
  const pinKey=f=>f.item?'saved:'+starredKey(f.item):f.folderId;
  const favorite=f=>!!f.item&&savedExplorerFolders.some(x=>starredKey(x)===starredKey(f.item));
  const resolveFolder=target=>{
    if(target.dataset.menuFolder){try{return JSON.parse(target.dataset.menuFolder);}catch{return null;}}
    const id=target.dataset.v2FolderMenu||target.dataset.v2Folder||target.dataset.openGroup;
    if(id){const g=starredGroups(libraryVisible(),savedExplorerFolders,knownFolders).find(g=>g.id===id);return g?{name:g.name,item:g.item}:null;}
    if(target.dataset.openFolder){const g=libraryFolders().find(g=>g.id===target.dataset.openFolder);return g?{name:g.label,folderId:g.id,item:deviceLocationOf(g)}:null;}
    if(target.dataset.treeChild){const node=treeNodeNow?.children.get(target.dataset.treeChild);if(node?.group)return {name:node.name,folderId:node.group.id,item:deviceLocationOf(node.group)};}
    return null;
  };
  const folderMenu=setupFolderMenu({notify:toast,
    describe:async f=>{const group=menuGroup(f),item=f.item||deviceLocationOf(group);let entries=null,tracks=group?.tracks||[];
      if(item){entries=await explorerControls.menuEntries(item);const known=new Map(state.tracks.filter(t=>t.nativeSource?.uri).map(t=>[t.nativeSource.uri,t]));tracks=entries.map(e=>known.get(e.uri)||{title:e.title||e.name,artist:e.artist,duration:e.duration,fileName:e.name,artwork:explorerThumbForMenu(e)});}
      return {item,entries,tracks,path:item?.location?.path||item?.location?.documentId||group?.path||'',favorite:favorite({...f,item}),pinned:folderPrefs.pinned.includes(pinKey({...f,item}))};},
    onAction:async(action,f)=>{
      if(action==='pin'){folderPrefs=togglePin(folderPrefs,pinKey(f));saveFolderPrefs(folderPrefs);renderHomeFolders();return {pinned:folderPrefs.pinned.includes(pinKey(f))};}
      if(action==='favorite'){if(!f.item)throw Error('A pasta não tem uma referência disponível no aparelho.');await explorerControls.toggleMenuFavorite(f.item);return {favorite:favorite(f)};}
      if(action==='play'||action==='shuffle'){if(f.entries)await explorerControls.playMenuFolder(f.item,f.entries,action==='shuffle');else playTracks(f.tracks,{shuffled:action==='shuffle',folderId:f.folderId});return;}
      const tracks=f.entries?await explorerControls.prepareMenuEntries(f.entries):f.tracks;
      for(const t of tracks)if(!state.tracks.some(x=>x.id===t.id))state.tracks.push(t);
      const ids=tracks.map(t=>t.id);if(!ids.length)throw Error('Esta pasta não tem músicas disponíveis.');
      explorerControls?.cancelQueue();let queue=state.queue;
      for(const id of action==='next'?[...ids].reverse():ids)queue=addToQueue(queue,id,{currentId:state.currentId,next:action==='next'});
      commitQueue(queue,{manual:true,addedIds:ids,message:'Pasta adicionada à fila.'});if(!current()){state.currentId=ids[0];loadCurrent();}
    }
  });
  globalThis.__ondaMenuBack=()=>{for(const id of ['delete-device-dialog','v2-menu-details','track-menu','folder-action-menu']){const d=$(id);if(d?.open){d.close();return true;}}return false;};
  const folderSelector='[data-menu-folder],[data-v2-folder-menu],[data-v2-folder],.is-starred-folder[data-open-group],[data-open-folder],[data-tree-child]';
  bindLongPress(document.body,{selector:folderSelector,idOf:target=>resolveFolder(target)?'folder':null,onHold:(_,target)=>{const f=resolveFolder(target);if(f)folderMenu.open(f);}});
  document.addEventListener('click',event=>{const trigger=event.target.closest('[data-v2-folder-menu],summary[data-menu-folder]');if(!trigger)return;const f=resolveFolder(trigger);if(!f)return;event.preventDefault();event.stopImmediatePropagation();folderMenu.open(f);},true);

  globalThis.__ondaComposeFolderMenu=target=>{const f=resolveFolder(target);if(f)folderMenu.open(f);};
  const labs=setupLabs({escape,icon,notify:toast});
  setupNativePlayerChrome({getConfig:()=>({hasTrack:!!current(),initialCollapsed:state.barCollapsed,video:current()?.kind==='video',theme:state.theme,origin:playerBeta?.origin()||'Onda Player',options:{motion:motionAllowed(),background:state.dynamicBackground,coverStyle:playerView.coverStyle}})});
  setupComposePastas();
  // Configurações 2.0: hotbar, estilo do Início e a tela nativa de configurações.
  setupSettingsV2({actions:{pastas:()=>{if(!openPastasEntry({root:true}))navigation.show('folders',{resetScroll:true});},player:()=>globalThis.__ondaShowPlayer(),toggle:()=>togglePlay(),labs:()=>globalThis.OndaLabs?.open()}});
  setupComposeHome();
  setupComposeSettings();
  setupComposeHotbar();
  setupWidgetShelf();
  setupComposeLibrary({getTracks:()=>viewTracks().map(t=>({...t,favorite:state.favorites.has(t.id),playing:t.id===state.currentId})),trackAction:(action,id)=>{
    if(action==='track'){chooseTrack(id,viewTracks().map(t=>t.id));rememberLibrarySelection();}
    else if(action==='favorite')toggleFavorite(id);
    else playlists.openTrackMenu(id);
  },getVideos:()=>[
    ...sortVideos(filterVideos(deviceVideos.items(),{folder:document.querySelector('[data-device-video-folder]')?.value||'',query:state.query}),document.querySelector('[data-device-video-sort]')?.value||'recent').map(v=>({...v,subtitle:deviceVideoMeta(v)})),
    ...libraryVideos.filter(v=>!state.query||`${v.title} ${v.fileName}`.toLocaleLowerCase('pt-BR').includes(state.query.toLocaleLowerCase('pt-BR'))).sort((a,b)=>(b.addedAt||0)-(a.addedAt||0)).map(v=>({...v,subtitle:videoMeta(v)}))
  ],removeVideo,openVideo:id=>{
    const v=deviceVideos.items().find(v=>v.id===id);
    if(v)videoPlayer.open(deviceVideoEntry(v),{related:deviceVideos.items().filter(x=>x.folder===v.folder).map(deviceVideoEntry)});
    else openVideo(libraryVideos.find(v=>v.id===id));
  }});
  registerAudioLabPro({labs,media:audio,notify:toast});
  registerAudioLab({labs,media:audio,notify:toast});
  eqLabs=labs;
  labs.register({id:'onda-explorer',title:'Onda Explorer',description:'Explore pastas reais e adicione suas músicas à biblioteca.',icon:'library',status:'beta',order:4,open:(stage,{close})=>{close();globalThis.__ondaOpenExplorer?.();}});
  registerFade({labs,media:audio,notify:toast}); // Onda Labs: primeiro experimento
  if(!composePlayerEnabled())playerModes=setupPlayerModes({panel:$('expanded-player'),media:audio,getTrack:current,initial:playerView,onChange:value=>{playerView=value;saveSettings();},seek:seekTo,motionEnabled:motionAllowed,notify:toast,layout:playerLayout,background:state.dynamicBackground});
  logoGreeting.greet();
  let lastGreeting=Date.now();
  document.addEventListener('visibilitychange',()=>{if(!document.hidden && Date.now()-lastGreeting>5000){lastGreeting=Date.now();logoGreeting.greet();}});
  window.addEventListener('pageshow',event=>{if(event.persisted)logoGreeting.greet();});
}

// 0.14.2.4: capa que não carrega (arquivo de capa apagado, cartão SD fora) vira uma capa neutra em vez do ícone quebrado.
document.addEventListener('error',event=>{const img=event.target;if(img instanceof HTMLImageElement&&!img.src.endsWith('/assets/local-orbita.svg')&&!img.closest('#story-dialog')){img.dataset.ondaFallback='1';img.src='assets/local-orbita.svg';}},true);
// Player aberto: o foco do teclado fica nele (o fundo não usa mais "inert", que custava caro).
document.addEventListener('focusin',event=>{
  if(!state.expanded||event.target.closest?.('#expanded-player,dialog,.toast'))return;
  if(event.target.closest?.('.sidebar,.topbar,.page-heading,.bottom-dock,#navigation-swipe'))$('back-to-library')?.focus({preventScroll:true});
});
// 2026: o miniplayer ganha um toque da cor da capa: média de 8×8 pixels, uma vez por capa carregada.
if(!composePlayerEnabled()){const art=document.getElementById('player-art'),bar=document.getElementById('player-bar');
 if(art&&bar)art.addEventListener('load',()=>{try{const c=document.createElement('canvas');c.width=c.height=8;const g=c.getContext('2d',{willReadFrequently:true});g.drawImage(art,0,0,8,8);
   const rgb=averageColor(g.getImageData(0,0,8,8).data);if(rgb)bar.style.setProperty('--mini-art',rgb.join(' '));else bar.style.removeProperty('--mini-art');}catch{bar.style.removeProperty('--mini-art');}});
 if(art?.complete&&art.naturalWidth)art.dispatchEvent(new Event('load'));}
// Bind the UI once. Track lists use event delegation when their content changes.
document.querySelectorAll('[data-import]').forEach(button=>button.addEventListener('click',()=>{ if(!state.importing) importFiles([]); }));
$('file-input').addEventListener('change',event=>importFiles(event.target.files));
$('play').addEventListener('click',togglePlay);
$('expanded-play').addEventListener('click',togglePlay);
document.querySelectorAll('[data-toggle-view]').forEach(button=>button.addEventListener('click',()=>setExpanded(!requestedExpanded)));
$('player-peek').addEventListener('click',()=>setExpanded(!requestedExpanded));
$('expanded-grabber').addEventListener('click',()=>setExpanded(false));
$('back-to-library').addEventListener('click',()=>setExpanded(false));
$('expanded-like').addEventListener('click',()=>toggleFavorite(state.currentId));
$('retry-media').addEventListener('click',()=>{ $('media-problem').hidden=true; audio.load(); playAudio(); });
$('next').addEventListener('click',()=>next());
$('previous').addEventListener('click',previous);
$('player-like').addEventListener('click',()=>toggleFavorite(state.currentId));
$('search').addEventListener('input',event=>{ state.query=event.target.value; renderLibrary(); });
$('sort').addEventListener('change',event=>{ state.sort=event.target.value; renderLibrary(); });
document.querySelectorAll('[data-filter]').forEach(button=>button.addEventListener('click',()=>setFilter(button.dataset.filter)));
document.querySelectorAll('[data-view]').forEach(button=>button.addEventListener('click',()=>{ state.query=''; $('search').value=''; if(button.dataset.view==='playlists')playlists.select(null);setFilter(button.dataset.view,true); }));
$('demo-collection').addEventListener('click',()=>{ state.query=''; $('search').value=''; setFilter('demos',true); });
document.querySelectorAll('a.brand, a.mobile-brand').forEach(link=>link.addEventListener('click',event=>{ event.preventDefault(); navigation?.show('home'); window.scrollTo({top:0,behavior:motionAllowed() ? 'smooth' : 'instant'}); }));
$('track-list').addEventListener('click',event=>{
  const button = event.target.closest('[data-track-action]');
  if (!button) return;
  const id=button.dataset.id;
  if (button.dataset.trackAction==='play'){chooseTrack(id,viewTracks().map(t=>t.id));rememberLibrarySelection();if(state.filter==='folders'){const folder=folderSelection||treeNodeNow?.group?.id;if(folder)rememberFolder(folder);}}
  if (button.dataset.trackAction==='favorite') toggleFavorite(id);
  if (button.dataset.trackAction==='menu')playlists.openTrackMenu(id);
  if (button.dataset.trackAction==='album'){albumSelection=albumKey(state.tracks.find(track=>track.id===id));state.query='';$('search').value='';setFilter('albums');}
  if (button.dataset.trackAction==='remove')requestRemoveTrack(id);
});

$('seek').addEventListener('input',event=>seekTo(Number(event.target.value)/100*audio.duration));
document.querySelectorAll('[data-volume-control]').forEach(slider=>slider.addEventListener('input',event=>userVolume(()=>audioEngine.setVolume(Number(event.target.value)))));
document.querySelectorAll('[data-volume-step]').forEach(button=>button.addEventListener('click',()=>userVolume(()=>audioEngine.changeVolume(Number(button.dataset.volumeStep)))));
document.querySelectorAll('[data-mute]').forEach(button=>button.addEventListener('click',()=>userVolume(()=>audioEngine.toggleMute())));
$('volume-toggle').addEventListener('click',()=>setVolumePopover($('volume-popover').hidden));
$('close-volume').addEventListener('click',()=>setVolumePopover(false));
document.addEventListener('pointerdown',event=>{if(!$('volume-popover').hidden && !event.target.closest('#volume-popover,#volume-toggle,[data-volume-popup]'))setVolumePopover(false,{focus:false});});
$('shuffle').addEventListener('click',()=>{
  explorerControls?.cancelQueue?.();
  if(!state.queue.length){toast('Adicione músicas à fila para embaralhar.');return;}
  state.shuffle=!state.shuffle;
  // Ligar mantém antes da atual o que já tocou (o Anterior continua valendo); desligar volta à sua ordem.
  state.queue=state.shuffle?shuffledQueue(state.queue,state.currentId,playedHistory):[...state.baseQueue];
  updateModes();renderQueue();saveSettings();toast(state.shuffle?'Fila embaralhada.':'Sua ordem foi restaurada.');
});
$('repeat').addEventListener('click',()=>{ state.repeat={off:'all',all:'one',one:'off'}[state.repeat]; updateModes(); renderQueue(); saveSettings(); toast({off:'Repetição desativada.',all:'Repetindo a fila inteira.',one:'Essa merece bis. Repetindo a música.'}[state.repeat]); });
$('toggle-queue').addEventListener('click',()=>setQueueOpen(!queueIsOpen()));
$('nav-queue').addEventListener('click',()=>setQueueOpen(true));
$('about-button').addEventListener('click',()=>$('about-dialog').showModal());
$('close-about').addEventListener('click',()=>$('about-dialog').close());
$('cancel-remove').addEventListener('click',()=>$('remove-dialog').close());
$('confirm-remove').addEventListener('click',removeTrack);
document.querySelectorAll('dialog').forEach(dialog=>dialog.addEventListener('click',event=>{ if(event.target===dialog && !dialog.hasAttribute('data-busy')) { const r=dialog.getBoundingClientRect(); if(event.clientX<r.left || event.clientX>r.right || event.clientY<r.top || event.clientY>r.bottom) dialog.close(); } }));
document.querySelector('.library-tabs').addEventListener('keydown',event=>{ if(!['ArrowLeft','ArrowRight','Home','End'].includes(event.key)) return; event.preventDefault(); const tabs=[...document.querySelectorAll('[data-filter]')]; let index=tabs.indexOf(document.activeElement); index=event.key==='Home' ? 0 : event.key==='End' ? tabs.length-1 : (index+(event.key==='ArrowRight' ? 1 : -1)+tabs.length)%tabs.length; tabs[index].focus(); setFilter(tabs[index].dataset.filter); });
document.addEventListener('keydown',event=>{
  if(event.key==='Escape' && !$('volume-popover').hidden) {event.preventDefault();setVolumePopover(false);return;}
  if (event.key==='Escape' && queueIsOpen()) { setQueueOpen(false); return; }
  if(state.expanded&&event.key==='Tab'&&!document.querySelector('dialog[open]')){
    const container=queueIsOpen()?$('expanded-queue-page'):$('expanded-player');
    const targets=[...container.querySelectorAll('button:not([disabled]),input:not([disabled]),[tabindex="0"]')].filter(e=>e.offsetParent!==null&&!e.closest('[inert]'));
    if(event.shiftKey&&document.activeElement===targets[0]){event.preventDefault();targets.at(-1)?.focus();}
    else if(!event.shiftKey&&document.activeElement===targets.at(-1)){event.preventDefault();targets[0]?.focus();}
  }
  if(document.querySelector('dialog[open]') || event.ctrlKey || event.metaKey || event.altKey) return;
  if(event.key==='Escape' && state.expanded && !document.fullscreenElement && !audio.webkitDisplayingFullscreen) { setExpanded(false); return; }
  if(event.target.closest('input,textarea,select,button,a,[contenteditable="true"]')) return;
  if(event.code==='Space') { event.preventDefault(); togglePlay(); }
  if(event.key==='/') { event.preventDefault(); focusSearch(); }
  if(event.key==='ArrowRight' || event.key==='ArrowLeft') { event.preventDefault(); if(event.shiftKey) { event.key==='ArrowRight' ? next() : previous(); } else if(Number.isFinite(audio.duration)) { audio.currentTime=Math.max(0,Math.min(audio.duration,audio.currentTime+(event.key==='ArrowRight' ? 5 : -5))); updateProgress(); } }
});
document.addEventListener('dragenter',event=>{ if([...event.dataTransfer.types].includes('Files')) { event.preventDefault(); dragDepth++; $('drop-overlay').hidden=false; } });
document.addEventListener('dragover',event=>{ if([...event.dataTransfer.types].includes('Files')) { event.preventDefault(); event.dataTransfer.dropEffect='copy'; } });
document.addEventListener('dragleave',event=>{ event.preventDefault(); if(--dragDepth<=0) { dragDepth=0; $('drop-overlay').hidden=true; } });
document.addEventListener('drop',event=>{ event.preventDefault(); dragDepth=0; $('drop-overlay').hidden=true; if(event.dataTransfer.files.length) importFiles(event.dataTransfer.files); });
window.addEventListener('blur',()=>{ dragDepth=0; $('drop-overlay').hidden=true; });
window.addEventListener('resize',()=>{playerPages?.refresh(); if(modeAnimation){const next=requestedExpanded;modeAnimation.cancel();modeAnimation=null;modeSerial++;applyExpanded(next,{focus:false});} });
audio.addEventListener('play',()=>{updatePlaying();audioEngine.activate().then(()=>waveVisualizer?.refresh());});
audio.addEventListener('pause',updatePlaying);
audio.addEventListener('ended',()=>next(true));
audio.addEventListener('timeupdate',updateProgress);
audio.addEventListener('durationchange',updateProgress);
audio.addEventListener('loadedmetadata',()=>{ const track=current(); if(track && Number.isFinite(audio.duration)) { track.duration=audio.duration; if(audio.videoWidth>0) {track.kind='video';track.width=audio.videoWidth;track.height=audio.videoHeight;} updatePresentation(); renderLibrary(); renderQueue(); updateProgress(); } });
audio.addEventListener('volumechange',()=>{updateVolume();saveSettings();});
audio.addEventListener('error',()=>{ if(audio.error && audio.error.code!==1 && audio.getAttribute('src')) { showMediaProblem(); updatePlaying(); } });
if (!audio.nativeBacked && 'mediaSession' in navigator) {
  const handlers={ play:playAudio, pause:()=>audio.pause(), previoustrack:previous, nexttrack:()=>next(), seekbackward:({seekOffset=5})=>{audio.currentTime=Math.max(0,audio.currentTime-seekOffset);}, seekforward:({seekOffset=5})=>{if(Number.isFinite(audio.duration))audio.currentTime=Math.min(audio.duration,audio.currentTime+seekOffset);}, seekto:({seekTime})=>{if(Number.isFinite(seekTime)&&Number.isFinite(audio.duration))audio.currentTime=Math.max(0,Math.min(seekTime,audio.duration));} };
  for(const [action,handler] of Object.entries(handlers)) try { navigator.mediaSession.setActionHandler(action,handler); } catch {}
}
// 0.14.2.1: Favoritar e Aleatório tocados na notificação (inclusive com o app fechado).
audio.favoriteOf=id=>state.favorites.has(id);
audio.onNativeTransportState=snapshot=>{if(['off','all','one'].includes(snapshot.repeat))state.repeat=snapshot.repeat;};
audio.onNativeModes=changes=>{
  let changed=false;
  for(const [id,favorite] of Object.entries(changes.favorites||{})){
    if(typeof favorite!=='boolean'||state.favorites.has(id)===favorite)continue;
    if(favorite)state.favorites.add(id);else state.favorites.delete(id);changed=true;
  }
  if(typeof changes.shuffle==='boolean'&&Array.isArray(changes.queue)){
    explorerControls?.cancelQueue?.();
    const queue=changes.queue.filter(id=>state.tracks.some(track=>track.id===id));
    if(queue.length){
      const order=(changes.order||[]).filter(id=>queue.includes(id));
      state.shuffle=changes.shuffle;state.queue=queue;state.manualQueueIds=manualQueueSnapshot(queue,state.manualQueueIds).manual;
      state.baseQueue=changes.shuffle?[...order,...queue.filter(id=>!order.includes(id))]:[...queue];
      changed=true;
    }
  }
  if(changed){updateFavorites();updateModes();renderQueue();renderLibrary();saveSettings();}
};
audio.onNativeTrack=(id,nativeState,restored)=>{
  if(restored&&Array.isArray(nativeState.queue)&&(nativeState.temporary||id.startsWith('ext-'))){
    deviceQueueSession='restored-folder-session';
    for(const record of nativeState.queue)if(record.id?.startsWith('ext-')&&!state.tracks.some(t=>t.id===record.id))state.tracks.push({...record,kind:'audio',external:true,url:`native:${record.id}`,artwork:'assets/local-orbita.svg'});
  }
  const selected=state.tracks.find(t=>t.id===id);
  if(!selected)return false;
  if(restored && Array.isArray(nativeState.queue)) {
    const ids=nativeState.queue.map(track=>track.id).filter(id=>state.tracks.some(track=>track.id===id));
    if(ids.length){state.queue=ids;state.baseQueue=[...ids];state.manualQueueIds=restoreManualQueue(saved.queueProvenance,ids);}
    if(['off','all','one'].includes(nativeState.repeat))state.repeat=nativeState.repeat;
    updateModes();
  }
  if(!restored&&state.shuffle&&state.currentId&&state.currentId!==id&&state.queue.includes(id))state.queue=followInShuffle(state.queue,state.currentId,id);
  state.currentId=id;notePlayed(id);audio.adoptTrack?.(selected);loadCurrent();return true;
};
if(!composePlayerEnabled())waveVisualizer=setupWaveform({media:audio,engine:audioEngine,paths:[...document.querySelectorAll('[data-wave-path]')],isExpanded:()=>state.expanded,motionEnabled:()=>state.animations});
if(!composePlayerEnabled())setupPlayerGestures();
setupWorkspace();
setQueueOpen(false);
updateVolume(); updateModes(); loadCurrent(); renderLibrary(); renderQueue();
setExpanded(state.expanded,{focus:false,persist:false,animate:false});
// loadCurrent increments the interaction version; reset before the async restore.
loadingVersion=0;
offlineControls=setupOffline({notify:toast,getLibrarySummary:()=>({loaded:libraryLoaded,saved:savedTrackIds.size,linked:state.tracks.filter(track=>track.nativeSource).length,temporary:state.tracks.filter(track=>!track.demo && !savedTrackIds.has(track.id)).length})});
// 0.14.15.2: nome da música numa linha; se for longo, rola e espera 6,5 s no começo.
bindMarquee($('expanded-title'),{active:()=>state.expanded,motion:motionAllowed,watch:$('expanded-player')});
dbReady=restoreLibrary();
// Readiness is data + final web frame + (when active) the first native Home draw.
// No timer releases an unprepared Home; WebView confirms its own visual frame on Android.
if(typeof globalThis.OndaAndroid?.startupReady==='function'){
  Promise.resolve(dbReady).then(()=>document.fonts?.ready).then(()=>{
    requestAnimationFrame(()=>requestAnimationFrame(()=>{
      const needsHome=document.body.classList.contains('native-home-owned')&&document.body.dataset.section==='home'&&!document.querySelector('dialog[open],#expanded-player.is-expanded');
      globalThis.OndaAndroid.startupReady(needsHome);
    }));
  }).catch(error=>console.error('Onda startup readiness',error));
}
// 0.14.15.2: "Abrir com Onda" — o Android entrega o arquivo; áudio toca no player, vídeo no player de vídeo.
async function handleExternalOpen(){
  let raw='';try{raw=globalThis.OndaAndroid?.consumeExternalOpen?.()||'';}catch{}
  if(!raw)return;let record;try{record=JSON.parse(raw);}catch{return;}
  if(record.error){toast(record.error);return;}
  await dbReady;
  if(record.kind==='video'){openVideo({id:record.id,title:record.title||record.fileName,url:`native-media/${record.id}`,artwork:`native-thumb/${record.id}.jpg`,duration:record.duration,format:record.format,fileSize:record.fileSize,storageLabel:'Aberto de outro app'});return;}
  const track={...record,title:record.title||record.fileName||'Arquivo',artist:record.artist||'Aberto de outro app',album:record.album||'',url:`native:${record.id}`,artwork:record.hasArt?`native-art/${record.id}.jpg`:'assets/local-orbita.svg',external:true};
  const index=state.tracks.findIndex(t=>t.id===track.id);if(index>=0)state.tracks[index]=track;else state.tracks.push(track);
  chooseTrack(track.id,[track.id],false,{allowDemos:true});setExpanded(true);
  toast('Tocando o arquivo aberto de outro app. Ele não entra na sua biblioteca.');
}
globalThis.__ondaExternalOpen=()=>{handleExternalOpen();};
/** Onda Resumido: what its Home and the hotbar player need, read from the same state as the rest of the app. */
globalThis.__ondaResumidoData=()=>{
  const now=current(),count=id=>Number.parseInt(document.getElementById(id)?.textContent||'0',10)||0;
  const recent=(globalThis.__ondaRecentTracks?.(6)||[]).filter(t=>t.kind!=='video'&&t.id!==now?.id).slice(0,4);
  return {current:now?{id:now.id,title:now.title||'',artist:now.artist||'',artwork:now.artwork||'',playing:!audio.paused&&!audio.ended}:null,
    counts:{favorites:state.favorites.size,playlists:count('playlist-count'),albums:count('album-count')},
    recent:recent.map(t=>({id:t.id,title:t.title||'',artist:t.artist||''})),progress:audio.duration>0?audio.currentTime/audio.duration:0};
};
globalThis.__ondaResumidoAction=(action,key)=>{
  if(action==='resume'){if(current())togglePlay();else{const first=globalThis.__ondaRecentTracks?.(1)?.[0];if(first)chooseTrack(first.id,null,false);}}
  else if(action==='player')globalThis.__ondaShowPlayer();
  else if(action==='favorites'){navigation.show('files');setFilter('favorites',true);}
  else if(action==='playlists'){navigation.show('files');setFilter('playlists',true);}
  else if(action==='albums'){navigation.show('files');setFilter('albums',true);}
  else if(action==='pastas'){if(!openPastasEntry({root:true}))navigation.show('folders',{resetScroll:true});}
  else if(action==='recent'&&key){const ids=(globalThis.__ondaRecentTracks?.(12)||[]).map(t=>t.id);if(ids.includes(key))chooseTrack(key,ids,false);}
};
/** Onda Agora: the native Home's moments and cards. The queues come from android-agora.js. */
let agoraCache=null,agoraPlaylistReturn=false;
const agoraLibrary=()=>({tracks:state.tracks,favorites:state.favorites,folders:libraryFolders(),playlists:playlists?.records||[],recent:globalThis.__ondaRecentTracks?.(40)||[],most:globalThis.__ondaMostPlayed?.(40)||[]});
globalThis.__ondaAgoraData=()=>{
  const now=current(),lists=playlists?.records||[];
  // The summary only changes with the library: playback ticks reuse it.
  const key=[state.tracks,state.tracks.length,state.favorites.size,lists,lists.length,libraryFolders(),globalThis.__ondaRecentTracks?.(1)?.[0]?.id];
  if(!agoraCache||agoraCache.key.some((v,i)=>v!==key[i])){const lib=agoraLibrary();agoraCache={key,value:{...agoraSummary(lib),...agoraCollections(lib)}};}
  return {...agoraCache.value,name:globalThis.__ondaWelcomeState?.()?.name||'',
    // Quality of what plays (format, bits, kHz): the Audio Lab card on the Início shows it.
    current:now&&now.kind!=='video'?{id:now.id,title:now.title||'',artist:now.artist||'',playing:isPlaying(),format:trackFormatLabel(now),quality:[now.bitDepth>0?`${now.bitDepth} bits`:'',now.sampleRate>0?`${new Intl.NumberFormat('pt-BR',{maximumFractionDigits:1}).format(now.sampleRate/1000)} kHz`:''].filter(Boolean).join(' · ')}:null};
};
function playAgora(ids,{resume=false}={}){
  if(!ids.length){toast('Ainda não há músicas para tocar aqui.');return;}
  chooseTrack(ids[0],ids,resume,{resume});
}
/** One page of a list opened inside the Início (the native Home asks for it; nothing is navigated). */
globalThis.__ondaAgoraList=(kind,key,offset)=>{try{return agoraList(String(kind||''),String(key||''),agoraLibrary(),{offset:Math.max(0,Number(offset)||0)});}catch{return null;}};
globalThis.__ondaAgoraAction=(action,key)=>{
  if(action==='toggle'){togglePlay();return;}
  // Playlists live inside the Início now: create and edit open the native playlist editor.
  if(action==='new-playlist'){agoraPlaylistReturn=true;playlists?.openEditor();return;}
  if(action==='edit-playlist'){agoraPlaylistReturn=true;if(playlists?.records?.some(p=>String(p.id)===key))playlists.openEditor(playlists.records.find(p=>String(p.id)===key).id);return;}
  // {kind,key,id,shuffle}: play a list shown in the Início, starting at the song touched.
  if(action==='play'){let v=null;try{v=JSON.parse(key);}catch{}if(!v)return;let ids=agoraListIds(String(v.kind||''),String(v.key||''),agoraLibrary());if(v.shuffle)ids=shuffled(ids);const start=v.id&&ids.includes(v.id)?v.id:ids[0];if(start)chooseTrack(start,ids,false);else toast('Ainda não há músicas aqui.');return;}
  if(action==='auto'){const now=current();playAgora(agoraAutoQueue(agoraLibrary(),{currentId:now?.kind!=='video'?now?.id:null}),{resume:true});return;}
  if(action==='moment'){let value=null;try{value=JSON.parse(key);}catch{}playAgora(agoraQueue(value?.sources,agoraLibrary()));return;}
  if(action!=='card')return;
  if(key==='pastas'||key==='playlists')globalThis.__ondaResumidoAction(key,'');
  else if(key==='favoritas')globalThis.__ondaResumidoAction('favorites','');
  else if(key==='pro')globalThis.OndaLabs?.open('audio-lab-pro');
  else if(key==='labs')globalThis.OndaLabs?.open();
  else if(key==='recentes')playAgora(agoraQueue(['recent'],agoraLibrary()));
  else if(key==='flac')playAgora(agoraQueue(['flac'],agoraLibrary()));
  else if(key==='novas')playAgora(agoraQueue(['new'],agoraLibrary()));
};
globalThis.__ondaShowPlayer=()=>{if(current())setExpanded(true);else toast('Escolha uma música para abrir o player.');};
/** Configurações 2.0 › Widgets: o widget "Playlists e pastas" mostra até 4 coleções e abre o app nelas. */
function widgetShelfItems(){
  const lists=(playlists?.records||[]).slice(0,4).map(p=>({kind:'playlist',id:p.id,name:p.name||'Playlist'}));
  const folders=starredGroups(libraryVisible(),savedExplorerFolders,knownFolders).slice(0,4).map(g=>({kind:'folder',id:g.id,name:g.name||'Pasta'}));
  const out=[];for(let i=0;out.length<4&&(i<lists.length||i<folders.length);i++){if(lists[i])out.push(lists[i]);if(folders[i]&&out.length<4)out.push(folders[i]);}
  return out;
}
function setupWidgetShelf(){
  if(typeof globalThis.OndaAndroid?.widgetShelf!=='function')return;
  let timer=0;const publish=()=>{clearTimeout(timer);timer=setTimeout(()=>{try{globalThis.OndaAndroid.widgetShelf(JSON.stringify(widgetShelfItems()));}catch{}},1500);};
  document.addEventListener('visibilitychange',()=>{if(document.hidden)publish();});
  globalThis.__ondaWidgetShelfOpen=async()=>{
    await dbReady;let item=null;try{item=JSON.parse(globalThis.OndaAndroid.consumeWidgetShelf?.()||'null');}catch{}
    if(!item)return;
    if(item.kind==='playlist'&&playlists?.records?.some(p=>p.id===item.id)){navigation.show('files');playlists.select(item.id);setFilter('playlists',true);return;}
    const group=starredGroups(libraryVisible(),savedExplorerFolders,knownFolders).find(g=>g.id===item.id);
    if(group&&openStarredFolder(group))return;
    if(group){navigation.show('files');setFilter('starred',true);groupSelection=group.id;renderLibrary();return;}
    toast('Essa coleção não está mais na biblioteca.');
  };
  // setupWorkspace runs before dbReady exists: wait for the module to finish first.
  setTimeout(()=>Promise.resolve(dbReady).then(()=>{publish();globalThis.__ondaWidgetShelfOpen();}),0);
}
globalThis.__ondaOpenPlayer=async()=>{await dbReady;if(globalThis.OndaAndroid?.consumeOpenPlayer?.()&&current())setExpanded(true);};
dbReady.then(()=>{audio.restoreNativeSession?.();globalThis.__ondaOpenPlayer();handleExternalOpen();});
for(const kind of ['compact','large'])document.getElementById('pin-widget-'+kind)?.addEventListener('click',()=>{
  if(!globalThis.OndaAndroid?.requestWidget?.(kind))toast('Na tela inicial do Android, abra Widgets e procure ONDA Player.',6500);
});
musicDiscoveryControls=setupMusicDiscovery({ready:()=>dbReady,getTracks:()=>state.tracks,fingerprint:trackFingerprint,onConfirm:addIdentifiedTracks,notify:toast});
welcomeControls=setupWelcome({getTracks:()=>state.tracks,discovery:musicDiscoveryControls,autoAdd:()=>state.autoAddDevice,explorer:{device:()=>globalThis.__ondaExplorerDevice?.(),folders:()=>globalThis.__ondaExplorerAuthorize?.()},notify:toast});

globalThis.__ondaChooseNativeFiles=()=>musicDiscoveryControls?.chooseNativeFiles({allFormats:true});
document.getElementById('android-link-originals')?.addEventListener('click',()=>{
  musicDiscoveryControls.dialog.showModal();
});

async function refreshOriginalFormats(){
  if(!globalThis.OndaAndroid?.inspectMusicFormats)return;
  const ids=state.tracks.filter(t=>!t.demo&&t.kind!=='video'&&t.nativeFormatVersion!==1).map(t=>t.id);
  if(!ids.length)return;
  try{
    const result=await musicDiscoveryControls.inspectFormats(ids);
    for(const metadata of result.items||[]){
      const old=state.tracks.find(t=>t.id===metadata.id);if(!old)continue;
      const next=mergeNativeFormat(old,metadata);if(next===old)continue;
      if(isDirectTrack(next))try{await dbRequest('readwrite',store=>store.put(toRecord(next)));}catch{}
      state.tracks[state.tracks.indexOf(old)]=next;
    }
    updateCurrentMetadata();renderLibrary();
  }catch{ /* An unavailable SD can be inspected after the next authorized scan. */ }
}
dbReady.then(refreshOriginalFormats);
dbReady.then(()=>setTimeout(learnFolders,1500)); // Pastas: completa as músicas antigas sem pasta

async function applyLibraryBatch(entries){
  entries=withoutRemoved(entries,loadRemoved()); // removidas não voltam pela atualização das pastas
  return serializeLibraryMutation(()=>commitLibraryBatch(entries));
}
async function commitLibraryBatch(entries){
  entries=withoutRemoved(entries,loadRemoved());
  await dbReady;if(!db)throw Error('O armazenamento da biblioteca está indisponível.');
  const updates=planLibraryBatch(entries,state.tracks,toRecord);
  if(!updates.length)return;
  await new Promise((resolve,reject)=>{
    const tx=db.transaction('tracks','readwrite'),store=tx.objectStore('tracks');
    for(const {record} of updates)store.put(record);
    tx.oncomplete=resolve;tx.onerror=tx.onabort=()=>reject(tx.error||Error('Falha ao salvar a biblioteca.'));
  });
  // Refresh positions after the async transaction: never reuse an index across an await.
  const positions=new Map(updates.filter(({old})=>old).map(({old})=>[old,undefined]));
  state.tracks.forEach((track,index)=>{if(positions.has(track))positions.set(track,index);});
  for(const {record,old} of updates){
    const index=old?positions.get(old):undefined;
    if(old&&index===undefined)continue;
    const next=materialize(record);savedTrackIds.add(record.id);
    if(old){state.tracks[index]=next;if(old.id===state.currentId){audio.relinkTrack?.(next);updateCurrentMetadata(next);}}
    else{state.tracks.push(next);if(!deviceQueueSession){state.queue.push(next.id);state.baseQueue.push(next.id);}}
  }
}
function finishLibrarySync(){
  setTimeout(learnFolders,500);
  if(!state.currentId&&state.queue.length){state.currentId=state.queue[0];loadCurrent();}
  saveSettings();renderLibrary();renderQueue();updateSettingsPanel();offlineControls?.refreshLibrary();
}
globalThis.__ondaOpenLibraryFolders=()=>{navigation.show('settings');$('library-engine-title').scrollIntoView({block:'start',behavior:'instant'});$('library-engine-add').click();};
$('settings-removed')?.addEventListener('click',restoreRemoved);updateRemovedSetting();
libraryEngine=setupLibraryEngine({ready:()=>dbReady,onBatch:applyLibraryBatch,onComplete:finishLibrarySync,onFilter:value=>{libraryFlacOnly=value;renderLibrary();},notify:toast});
// The native catalog replaces silent legacy scans; retain explicit opt-outs from older builds.
globalThis.OndaAndroid?.configureCatalogDiscovery?.(state.autoAddDevice);
if(globalThis.OndaAndroid?.configureCatalogDiscovery&&saved.autoAddDevice===false&&!localStorage.getItem('onda:catalog-preference-notice')){
  localStorage.setItem('onda:catalog-preference-notice','1');
  dbReady.then(()=>toast('Atualização automática mantida desativada. Você pode ativar “Adicionar músicas novas sozinho” nas Configurações.',7000));
}

// Explorer updates canonical records without replacing playlists or the player engine.
// Pastas › Adicionar músicas: o Explorer abre dentro da aba Pastas, no lugar da lista.
function setExplorerOpen(open){
  explorerOpen=!!open;explorerPanel.hidden=!explorerOpen;$('library').hidden=false;document.body.classList.toggle('explorer-active',explorerOpen); // 1.0.3: "explorer-open" também é a classe das linhas e deixava o body flex com padding
  updateExplorerHint();renderSavedExplorerFolders();if(explorerOpen&&!globalThis.OndaAndroid?.composePastasAvailable?.())explorerControls?.activate();
  window.scrollTo({top:0,behavior:'instant'});
}
globalThis.__ondaOpenExplorer=()=>{navigation.show('folders',{resetScroll:true});setExplorerOpen(!globalThis.OndaAndroid?.composePastasAvailable?.());explorerPanel.focus({preventScroll:true});};
// 1.0.3: sem as abas "Na biblioteca / No aparelho": Pastas abre sempre no aparelho.
// Operação FLAC nativo / Objetivo 3: diagnóstico da reprodução, logo abaixo de Normalização de volume.
setupAudioFidelity({root:$('settings-normalize')?.closest('.settings-row')});
setupSettingsBeta({root:document.querySelector('#settings-screen .settings-content'),trackCount:()=>state.tracks.filter(t=>!t.external&&t.kind!=='video').length,toast});
// Ouvir do aparelho sem adicionar: as faixas ficam só na fila desta sessão (como "Abrir com Onda").
function playFromDevice(list,startId,options={}){
  if(!options.initial&&deviceQueueSession!==options.sessionId)return false;
  const colors=['orbita','horizonte','mare'];
  const ids=list.map((record,i)=>{
    if(!record.preview)return record.id;
    const track={...record,url:`native:${record.id}`,artwork:record.artwork||`assets/local-${colors[i%3]}.svg`,external:true,color:i%3};
    const index=state.tracks.findIndex(t=>t.id===track.id);if(index>=0)state.tracks[index]=track;else state.tracks.push(track);
    return track.id;
  });
  if(options.initial){
    deviceQueueSession=options.sessionId;state.shuffle=!!options.shuffle;
    audio.beginExplorerTrace?.(startId,options.trace);
    chooseTrack(startId,ids,false,{allowDemos:true,device:true});
    const retained=new Set(ids);state.tracks=state.tracks.filter(t=>!t.external||retained.has(t.id));
    if(list.some(t=>t.preview)&&!sessionStorageFlag('onda:device-preview-tip'))toast('Tocando do aparelho. Só entra na biblioteca o que você adicionar.',5000);
  }else{
    state.queue=cleanQueue(ids,state.tracks);state.manualQueueIds=manualQueueSnapshot(state.queue,state.manualQueueIds).manual;state.baseQueue=cleanQueue(options.baseOrder||ids,state.tracks);
    updateModes();renderQueue();saveSettings();
  }
  playerBeta?.setOrigin(options.origin||'No aparelho');
  if(options.initial)libraryOverview?.setFolderFromQueue(options.origin,ids);
  return true;
}
// Screen that opened Pastas: its first page offers Voltar back to it (Início or Biblioteca).
function pastasOrigin(){return ['home','files'].includes(state.section)?state.section:'';}
// Returning from Pastas to the Library reopens the same section (e.g. Pastas favoritadas), not the hub.
var pastasReturnFilter=null; // var: read by the navigation handler, which can run before this line is evaluated.
function rememberPastasReturn(origin){pastasReturnFilter=origin==='files'&&state.filter!=='folders'?state.filter:null;}
/** Native Pastas entry ({all:true} / {root:true}). Returns false on the web fallback. */
function openPastasEntry(entry){
  if(!globalThis.OndaAndroid?.composePastasAvailable?.())return false;
  const origin=pastasOrigin();rememberPastasReturn(origin);globalThis.__ondaOpenExplorer();globalThis.OndaAndroid.composePastasOpen(JSON.stringify({...entry,origin}));return true;
}
/** Pastas favoritadas abre a mesma página de Pastas (Tocar · Aleatório · Estrela); Voltar volta para cá. */
function openStarredFolder(group){if(!group?.item||!globalThis.OndaAndroid?.composePastasAvailable?.())return false;openSavedExplorerFolder(group.item);return true;}
function openSavedExplorerFolder(item){const origin=pastasOrigin();rememberPastasReturn(origin);globalThis.__ondaOpenExplorer();if(globalThis.OndaAndroid?.composePastasAvailable?.())globalThis.OndaAndroid.composePastasOpen(JSON.stringify({...item,origin}));else explorerControls?.open(item);}
function renderSavedExplorerFolders(){
  const grid=$('folder-grid');if(!grid)return;
  let section=$('saved-explorer-folders');
  if(!section){section=document.createElement('section');section.id='saved-explorer-folders';section.className='explorer-list';grid.before(section);}
  section.hidden=state.filter!=='folders'||explorerOpen||!savedExplorerFolders.length;
  section.replaceChildren();
  const title=document.createElement('h3');title.className='explorer-label';title.textContent='Pastas salvas';section.append(title);
  for(const item of savedExplorerFolders){
    const row=document.createElement('div');row.className='folder-row-wrap';
    const open=document.createElement('button');open.type='button';open.className='folder-row';
    open.innerHTML='<span class="folder-row-icon">'+icon('folder')+'</span>';const label=document.createElement('span');label.textContent=item.name;open.append(label);open.addEventListener('click',()=>openSavedExplorerFolder(item));
    const pin=document.createElement('button');pin.type='button';pin.className='subtle-button';pin.textContent=item.pinned?'Tirar do Início':'Fixar no Início';pin.setAttribute('aria-pressed',String(!!item.pinned));pin.addEventListener('click',()=>explorerControls.changeSaved('pin',{...item,pinned:!item.pinned}).catch(()=>toast('Não foi possível fixar a pasta.')));
    const remove=document.createElement('button');remove.type='button';remove.className='subtle-button';remove.textContent='Remover';remove.setAttribute('aria-label','Remover pasta salva '+item.name);remove.addEventListener('click',()=>explorerControls.changeSaved('remove',item).catch(()=>toast('Não foi possível remover o atalho.')));
    const menu=document.createElement('details');menu.className='onda-menu';const summary=document.createElement('summary');summary.className='icon-button';summary.setAttribute('aria-label','Opções de '+item.name);summary.innerHTML='<svg aria-hidden="true"><use href="#i-more"/></svg>';const actions=document.createElement('div');actions.className='onda-menu-list';actions.setAttribute('role','menu');for(const action of [pin,remove]){action.setAttribute('role','menuitem');action.addEventListener('click',()=>{menu.open=false;});}actions.append(pin,remove);menu.append(summary,actions);row.append(open,menu);section.append(row);
  }
}
function sessionStorageFlag(key){try{if(sessionStorage.getItem(key))return true;sessionStorage.setItem(key,'1');}catch{}return false;}
// Boas-vindas: "Todo o aparelho" abre Pastas › No aparelho e pede o acesso aos áudios (nada entra na biblioteca sozinho);
// "Pastas que eu escolher" abre o seletor de pasta do Android.
globalThis.__ondaExplorerDevice=async()=>{globalThis.__ondaOpenExplorer();if(globalThis.OndaAndroid?.composePastasAvailable?.()){globalThis.OndaAndroid.composePastasPermission();return;}if(await explorerControls?.permission?.()&&state.autoAddDevice&&!globalThis.OndaAndroid?.configureCatalogDiscovery)musicDiscoveryControls?.autoScan?.();};
globalThis.__ondaExplorerAuthorize=()=>{globalThis.__ondaOpenExplorer();if(globalThis.OndaAndroid?.composePastasAvailable?.())return globalThis.OndaAndroid.composePastasAuthorize();return explorerControls?.authorize?.();};
explorerControls=setupExplorer({panel:explorerPanel,ready:()=>dbReady,getTracks:()=>state.tracks,
  chooseFiles:()=>musicDiscoveryControls?.chooseNativeFiles({allFormats:true}),notify:toast,onClose:()=>navigation.show('home'),onPlay:playFromDevice,
  onSavedFolders:folders=>{globalThis.OndaAndroid?.composePastasMembership?.(JSON.stringify(folders));savedExplorerFolders=folders;renderSavedExplorerFolders();renderHomeFolders();if(state.section==='files')renderLibrary();else{$('starred-count').textContent=savedExplorerFolders.length;}},
  // 1.0.3: detalhes da leitura rápida (formato real, tags, capa). Mantém id, playlists e edições.
  onDetails:entries=>serializeLibraryMutation(async()=>{
    const changes=[];
    for(const entry of entries){const old=state.tracks.find(t=>t.id===entry.id&&!t.demo);if(!old)continue;const record=mergeLibraryRecord(entry,old);if(record)changes.push({record,old});}
    if(!changes.length)return;await dbReady;if(!db)return;
    await new Promise((resolve,reject)=>{const tx=db.transaction('tracks','readwrite'),store=tx.objectStore('tracks');for(const {record} of changes)store.put(record);tx.oncomplete=resolve;tx.onerror=tx.onabort=()=>reject(tx.error);});
    for(const {record,old} of changes){const next=materialize(record);const at=state.tracks.indexOf(old);if(at>=0)state.tracks[at]=next;if(old.id===state.currentId){audio.relinkTrack?.(next);updateCurrentMetadata(next);}}
    renderLibrary();
  }),
  onBatch:entries=>serializeLibraryMutation(()=>commitExplorerRecords(entries,{getTracks:()=>state.tracks,link:(target,candidate,hash)=>globalThis.OndaAndroid?.explorerLink?.(target,candidate,hash)===true,
    persist:record=>dbRequest('readwrite',store=>store.put(record)),
    apply:(record,old)=>{
      const next=materialize(record);savedTrackIds.add(next.id);
      if(old){state.tracks[state.tracks.indexOf(old)]=next;if(old.id===state.currentId){audio.relinkTrack?.(next);updateCurrentMetadata(next);}}
      else{state.tracks.push(next);if(!deviceQueueSession){state.queue.push(next.id);state.baseQueue.push(next.id);}}
    }})),onComplete:()=>{finishLibrarySync();updateRemovedSetting();},
  onAvailability:results=>serializeLibraryMutation(async()=>{
    const changes=results.map(r=>({old:state.tracks.find(t=>t.id===r.id),availability:r.availability,uri:r.uri,hash:r.contentHash})).filter(x=>x.old&&x.old.availability!==x.availability&&(!x.uri||x.uri===x.old.nativeSource?.uri)&&(!x.hash||x.hash===x.old.contentHash));
    if(!changes.length)return;
    await dbReady;if(!db)return;
    await new Promise((resolve,reject)=>{const tx=db.transaction('tracks','readwrite'),store=tx.objectStore('tracks');for(const x of changes)store.put({...toRecord(x.old),availability:x.availability});tx.oncomplete=resolve;tx.onerror=tx.onabort=()=>reject(tx.error);});
    for(const x of changes)x.old.availability=x.availability;
    renderLibrary();
  })
});
const pastasCommands=new Map();
globalThis.__ondaPastasCancel=token=>pastasCommands.delete(token);
globalThis.__ondaPastasCommand=async raw=>{
 let value;try{value=JSON.parse(raw);const key=value.token;if(!key||!Array.isArray(value.items))return;
 let pending=pastasCommands.get(key);if(value.offset===0){pending={items:[]};pastasCommands.set(key,pending);}
 if(!pending||pending.items.length!==value.offset)throw Error('A seleção mudou. Tente novamente.');pending.items.push(...value.items);if(!value.final)return;pastasCommands.delete(key);
 const node=value.node,entries=pending.items,type=value.type;
 await dbReady;
 if(type==='track'||type==='play'||type==='shuffle')await explorerControls.playNative(entries,type==='track'?node:null,type==='shuffle',value.origin);
 else if(type==='star'){const r=await explorerControls.toggleMenuFavorite(node);if(r?.ok===false)throw Error(r.error);}
 else if(type==='import'){const r=await explorerControls.importNative(entries,false,!!value.flac);if(r?.ok===false)throw Error(r.error);}
 else if(type==='pin'){const old=explorerControls.saved().find(f=>starredKey(f)===starredKey(node));await explorerControls.changeSaved('pin',{...old,...node,pinned:!old?.pinned});}
 else if(type==='shortcut')await explorerControls.pinNative(node);
 else if(type==='choose')await musicDiscoveryControls?.chooseNativeFiles({allFormats:true});
 else if(type==='track-menu'){const tracks=await explorerControls.prepareMenuEntries(entries);for(const t of tracks)if(!state.tracks.some(x=>x.id===t.id))state.tracks.push(t);if(tracks[0])playlists.openTrackMenu(tracks[0].id);}
 else if(type==='queue'||type==='next'){const tracks=await explorerControls.prepareMenuEntries(entries);for(const t of tracks)if(!state.tracks.some(x=>x.id===t.id))state.tracks.push(t);const ids=tracks.map(t=>t.id);if(!ids.length)throw Error('Não há músicas acessíveis nesta seleção.');explorerControls.cancelQueue();let queue=state.queue;for(const id of type==='next'?[...ids].reverse():ids)queue=addToQueue(queue,id,{currentId:state.currentId,next:type==='next'});commitQueue(queue,{manual:true,addedIds:ids,message:'Músicas adicionadas à fila.'});}
 globalThis.OndaAndroid?.composePastasResult?.(JSON.stringify({token:key}));
 }catch(e){if(value?.token)globalThis.OndaAndroid?.composePastasResult?.(JSON.stringify({token:value.token,error:e.message||'Não foi possível concluir a ação.'}));}
};
updateExplorerHint();

// Consume only after the Explorer module is ready; also called for singleTask onNewIntent.
globalThis.__ondaFolderShortcut=()=>{
  let data;try{const raw=globalThis.OndaAndroid?.consumeExplorerFolder?.();if(!raw)return;data=JSON.parse(raw);}catch{return;}
  globalThis.__ondaOpenExplorer();if(globalThis.OndaAndroid?.composePastasAvailable?.())globalThis.OndaAndroid.composePastasOpen(JSON.stringify(data.folder));else explorerControls.openShortcut(data.folder,data.error||'');
};
dbReady.then(()=>globalThis.__ondaFolderShortcut());


// Experimental native presentation; actions keep the existing collection/navigation owners.
globalThis.__ondaComposePlayerFailed=()=>toast('Não foi possível abrir o player. Tente novamente.');
// Only hands a resolved Kotlin destination to the unchanged Home/Pastas/Labs navigator.
globalThis.__ondaPlayerNavigation=value=>{if(value?.type==='folder'&&value.folder){openSavedExplorerFolder(value.folder);}else if(value?.type==='labs')globalThis.OndaLabs?.open(value.experiment);};
globalThis.__ondaNativePlayerResume=()=>{
  try{
    const snapshot=JSON.parse(globalThis.OndaAndroid.snapshot());
    audio.onNativeModes?.(JSON.parse(globalThis.OndaAndroid.consumeNativeModes?.()||'{}'));
    globalThis.__ondaNativeState?.(snapshot);
    if(['off','all','one'].includes(snapshot.repeat)){state.repeat=snapshot.repeat;updateModes();saveSettings();}
  }catch{}
};


// Recover native playlist imports after a cold start, including a failed compatibility mirror.
dbReady.then(()=>globalThis.__ondaNativeLibraryChanged?.());

