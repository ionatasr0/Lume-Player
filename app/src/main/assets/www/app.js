import {bindMiniplayerDrag} from './miniplayer.js';
import {setupPlayerBeta,playbackOrigin} from './player-beta.js';
import {setupSettingsBeta} from './settings-beta.js';
import {setupAudioFidelity} from './audio-fidelity.js';
import {createExplorerPanel,setupExplorer,commitExplorerRecords,createLibraryMutationQueue} from './android-explorer.js';
import {cleanBackground,averageColor} from './android-ambient.js';
import {setupLaunchIntro} from './android-launch.js';
import {cascadeIn} from './android-cascade.js';
import {setupPlayerModes,migratePlayerSettings,cleanCoverStyle} from './android-player-modes.js';
import {setupHoldSeek,setupSleepTimer} from './android-player-extras.js';
import {setupStory} from './android-story.js';
import {setupTrim} from './android-trim.js';
import {setupPlayerTools,queueSummary} from './android-player-tools.js';
import {bindLongPress} from './android-long-press.js';
import {setupLabs} from './android-labs.js';
import {registerFade} from './android-labs-fade.js';
import {registerAudioLab} from './android-labs-audio.js';
import {registerAudioLabPro} from './android-labs-audio-pro.js';
import {loadRemoved,rememberRemoved,withoutRemoved,clearRemoved} from './android-removed.js';
import {bindTrackSwipe} from './android-track-gestures.js';
import {markDirection} from './android-motion.js';
import {mergePreservedRecord,availableMedia} from './preserved-media.js';
import {setupBuild44Home} from './home44.js';
import {setupPlayerLayout} from './android-player-layout.js';
import {setupVault} from './android-vault.js';
import {setupSuaOnda} from './android-sua-onda.js';
import {mergeNativeFormat} from './android-format.js';
import { formatTime, shuffleArray, upcomingIds, nextId, readTags, mediaInfo, formatTechnical } from './core.js';
import {setupOffline} from './android-offline.js';
import {createNativeMedia} from './android-media.js';
import {createAudioEngine,setupWaveform} from './audio-engine.js';
import {bindVerticalSwipe,animateSheet,sheetPull} from './player-motion.js';
import {setupLogoGreeting,latestFrame} from './interface-motion.js';
import {setupPlaylists} from './playlist-ui.js';
import {cleanQueue,restoreQueue,removeFromQueue,moveInQueue,addToQueue,playbackContext} from './queue.js';
import {setupQueueView} from './queue-ui.js';
import {supplementTags,cleanTrackEdit} from './track-metadata.js';
import {setupTrackEditor} from './track-editor.js';
import {setupMusicFile,applyFileResult} from './music-file.js';
import {setupQueuePages,nextQueueTrack,renderQueixo} from './android-queue-pages.js';
import {commitDirectTracks,isDirectTrack} from './android-library.js';
import {setupMusicDiscovery} from './music-discovery-ui.js';

import {hashBlob} from './content-hash.js';
import {applyAppearance,cleanAppearance} from './appearance.js';
import {cleanEqualizer} from './equalizer.js';
import {setupEqualizer} from './android-equalizer.js';
import {setupSectionNavigation,setupResponsiveNavigation,bindSectionSwipe,miniPlayerVisible} from './navigation.js';
import {bindMarquee} from './android-marquee.js';
import {setupVideoPlayer} from './android-video.js';

const $ = id => document.getElementById(id);
const audio = createNativeMedia($('audio'));
const playerBeta = setupPlayerBeta({player:$('expanded-player')});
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
const state = { normalize:saved.normalize!==false, dynamicBackground:cleanBackground(saved.dynamicBackground), section:'home', homePlaylistId:typeof saved.homePlaylistId==='string' ? saved.homePlaylistId : null, tracks:[], favorites:new Set(storedFavorites), filter:'collection', query:'', sort:'recent', currentId:null, queue:[], baseQueue:[], shuffle:false, ...cleanAppearance(saved), equalizer:cleanEqualizer(saved.equalizer), repeat:['off','all','one'].includes(saved.repeat) ? saved.repeat : 'off', importing:false, expanded:false, layoutMode:'expanded', animations:saved.animations!==false,launchAnimation:saved.launchAnimation!==false,iconCascade:saved.iconCascade!==false,autoAddDevice:saved.autoAddDevice!==false, swipeTabs:saved.swipeTabs!==false, barCollapsed:saved.barCollapsed===true };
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
let progressNodes=null,homeShell=null,videoPlayer=null,libraryVideos=[],playerLayout=null,playerModes=null;
let playerView=migratePlayerSettings(saved);
const explorerPanel=createExplorerPanel();
let explorerControls=null,explorerOpen=false;
// A sugestão "Não encontrou suas músicas?" só aparece na Biblioteca, com poucas músicas.
const updateExplorerHint=()=>explorerControls?.showHint(false);
const serializeLibraryMutation=createLibraryMutationQueue();
let playlists=null,logoGreeting=null,navigation=null,queueViews=[],trackEditor=null,musicFile=null,playerPages=null;
const systemMotion=matchMedia('(prefers-reduced-motion: reduce)');
const motionAllowed=()=>state.animations && !systemMotion.matches;
let savedExplorerFolders=[],deviceQueueSession=null;
let referencesLoaded = false;
const savedTrackIds = new Set();
const current = () => state.tracks.find(t => t.id === state.currentId);
const isPlaying = () => !audio.paused && !audio.ended;

function saveSettings() {
  // A session-only folder queue must not overwrite the last durable library bookmark.
  const previousSettings=(()=>{try{return JSON.parse(localStorage.getItem('onda:settings')||'{}');}catch{return {};}})();
  const ephemeral=!!deviceQueueSession||state.currentId?.startsWith('ext-');
  const durableIds=ids=>ids.filter(id=>!id.startsWith('ext-'));
  const sound=audioEngine.state();
  try { localStorage.setItem('onda:settings',JSON.stringify({...saved,
    favorites:[...state.favorites],trackOverrides,currentId:ephemeral?previousSettings.currentId:referencesLoaded?state.currentId:saved.currentId,
    queue:ephemeral?previousSettings.queue:referencesLoaded?durableIds(state.queue):saved.queue,baseQueue:ephemeral?previousSettings.baseQueue:referencesLoaded?durableIds(state.baseQueue):saved.baseQueue,shuffle:ephemeral?previousSettings.shuffle:referencesLoaded?state.shuffle:saved.shuffle,
    volume:sound.volume,muted:sound.muted,repeat:state.repeat,layoutMode:'expanded',animations:state.animations,launchAnimation:state.launchAnimation,iconCascade:state.iconCascade,autoAddDevice:state.autoAddDevice,normalize:state.normalize!==false,swipeTabs:state.swipeTabs,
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
  if(['mediastore','document-tree','document'].includes(record.nativeSource?.provider))return {...record,url:record.kind==='video'?`native-media/${record.id}`:`native:${record.id}`,artwork:record.nativeArtwork?`native-art/${record.id}.jpg`:`assets/local-${['orbita','horizonte','mare'][(record.color||0)%3]}.svg`};
  const info=mediaInfo({name:record.fileName || record.file.name || '',type:record.file.type}) || {};
  const normalized={...info,...record};
  const source=normalized.mime && record.file.type!==normalized.mime ? record.file.slice(0,record.file.size,normalized.mime) : record.file;
  return { ...normalized, url:URL.createObjectURL(source), artwork:record.cover ? URL.createObjectURL(record.cover) : normalized.kind==='video' ? 'assets/local-video.svg' : `assets/local-${['orbita','horizonte','mare'][(record.color || 0) % 3]}.svg` };
}

function toRecord(track) {
  const { url, artwork, ...record } = track;
  return record;
}

async function restorePlaybackReferences() {
  db = await openDatabase();
  if (!db) {
    toast('Armazenamento indisponível. Explorer e reprodução continuam nesta sessão.');
    referencesLoaded=true;saveSettings();offlineControls?.refreshLibrary();updateSettingsPanel();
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
    playlists.restore(playlistRecords);
    const stillInitial = loadingVersion === 0;
    if(stillInitial){Object.assign(state,restoreQueue(saved,state.tracks));loadCurrent();updateModes();}
    refreshDataViews(); renderQueue(); updatePresentation();
  } catch { toast('Não foi possível recuperar a biblioteca. Você pode importar os arquivos novamente.'); }
  finally {referencesLoaded=true;saveSettings();offlineControls?.refreshLibrary();updateSettingsPanel();}
}

function upcomingQueueIds(){return state.queue.includes(state.currentId)?upcomingIds(state.queue,state.currentId,state.repeat):[...state.queue];}

// 0.200 b2: com o player aberto, Início e Biblioteca ficam escondidos atrás dele. Redesenhar os dois a cada troca de
// música era o que travava a passada; agora só marcam "sujo" e redesenham quando o player desce (com o app ocioso).
let homeDirty=false;
const whenIdle=fn=>(globalThis.requestIdleCallback?requestIdleCallback(fn,{timeout:700}):setTimeout(fn,280));
function refreshDataViews(){updateExplorerHint();renderHome();}
function renderHome() {if(state.expanded||state.section!=='home'){homeDirty=true;return;}homeDirty=false;homeShell?.render();}
function flushHidden(){
  if(state.expanded)return;

  if(homeDirty&&state.section==='home'){homeDirty=false;homeShell?.render();}
}

function commitQueue(ids,{manual=false,message='Fila atualizada.'}={}){
  explorerControls?.cancelQueue?.();
  state.queue=cleanQueue(ids,state.tracks);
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
  commitQueue(addToQueue(state.queue,id,{currentId:state.currentId,next}),{manual:true,message:next?'Faixa colocada a seguir.':'Faixa adicionada à fila.'});
  if(!current()){state.currentId=id;loadCurrent();}
  toast(next?'Essa toca a seguir.':'Adicionada à fila.');
}

function openVideo(v){
  if(!v)return;
  const entry=x=>({id:x.id,title:x.title,subtitle:videoMeta(x)||x.storageLabel||'',url:x.url,poster:x.artwork,duration:x.duration,audioId:x.id});
  videoPlayer?.open(entry(v),{related:libraryVideos.filter(x=>x.url).map(entry)});
}
// 1.0 beta: vídeos do aparelho viram um registro da sessão só quando abertos (mesmo caminho do "Abrir com Onda").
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
function renderQueue() {
  // 0.14.2.1: aleatório e a ordem original vão junto, para o botão Aleatório da notificação.
  // 0.14.15.2: um mapa por id (antes era uma busca na biblioteca inteira para cada faixa da fila).
  const byId=new Map(state.tracks.map(t=>[t.id,t])),queued=state.queue.map(id=>byId.get(id));
  audio.setQueue?.(queued.filter(Boolean),state.repeat,{shuffle:state.shuffle,order:state.baseQueue,temporary:!!deviceQueueSession});
  $('expanded-queue-count').textContent=state.queue.length;
  {const summary=queueSummary(queued,state.currentId);
   $('expanded-queue-time').textContent=summary.count?` · ${summary.label.split(' · ')[1]}`:'';
   $('expanded-queue-remaining').textContent=summary.detail;$('expanded-queue-remaining').hidden=!summary.detail;}
  renderQueixo($('player-queixo'),nextQueueTrack(state.queue,state.currentId,state.repeat,state.tracks));
  $('expanded-queue-empty').hidden=state.queue.length>0;
  queueViews.forEach(view=>view.render());renderHome();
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

}

// 0.200 b2: tocar/pausar/trocar de música só mexe nas duas linhas que mudaram (antes refazia a biblioteca inteira).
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
  updatePresentation();
  $('player-art').src=track.artwork;$('player-art').alt=`Capa de ${track.title}`;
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
  audio.src = track.url;
  audio.load();
  updateCurrentMetadata(track);
  updateFavorites(); updateProgress(); updatePlaying(); renderQueue(); updatePlayerBar();
  saveSettings();
}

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

function markPlaybackOrigin(device=false){if(!device){deviceQueueSession=null;explorerControls?.cancelQueue?.();}playerBeta?.setOrigin(playbackOrigin({section:state.section,title:'Arquivos do aparelho'}));}

function chooseTrack(id, context = null, toggleSame = true,{allowDemos=false,device=false}={}) {
  if (!state.tracks.some(t=>t.id===id)) return;
  if (context?.length) {
    if(!device){deviceQueueSession=null;explorerControls?.cancelQueue?.();}
    markPlaybackOrigin(device);
    const selected=allowDemos?cleanQueue(context,state.tracks):playbackContext(context,state.tracks,id);
    state.baseQueue=[...selected];
    state.queue=state.shuffle?[id,...shuffleArray(selected.filter(value=>value!==id))]:[...selected];
  }
  if (id === state.currentId && toggleSame) { renderQueue(); togglePlay(); return; }
  if(!state.queue.includes(id)){state.queue.push(id);state.baseQueue.push(id);}
  state.currentId = id;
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
  const id = nextId(state.queue, state.currentId, {direction:-1});
  if (id && id!==state.currentId) chooseTrack(id, null, false); else { audio.currentTime = 0; updateProgress(); }
}

function previous() {
  if (audio.currentTime > 3) { audio.currentTime = 0; updateProgress(); return; }
  const id = nextId(state.queue, state.currentId, {direction:-1});
  if (id) chooseTrack(id, null, false);
}

function toggleFavorite(id) {
  const track = state.tracks.find(t=>t.id===id);
  if (!track) return;
  if (state.favorites.has(id)) state.favorites.delete(id); else state.favorites.add(id);
  audio.setFavorite?.(id,state.favorites.has(id));
  saveSettings(); updateFavorites(); refreshDataViews();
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
}

function updatePresentation() {
  const track=current();
  if (!track) return;
  const video=track.kind==='video';
  document.querySelectorAll('[data-current-title]').forEach(element=>element.textContent=track.title);
  document.querySelectorAll('[data-current-artist]').forEach(element=>element.textContent=track.artist);
  document.querySelectorAll('[data-current-art]').forEach(element=>{element.src=track.artwork;element.alt=`Capa de ${track.title}`;});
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
    if(homeDirty)setTimeout(()=>whenIdle(flushHidden),420); // depois da animação de descer
    if (focus) (viewReturnFocus?.isConnected && !viewReturnFocus.closest('#expanded-player') ? viewReturnFocus : $('section-'+state.section)).focus({preventScroll:true});
    updatePresentation();
  }
  if (persist) saveSettings();
  waveVisualizer?.refresh();
  playerModes?.refresh();
}

function setExpanded(expanded,{focus=true,persist=true,animate=true,fromOffset=null,fromTransform=null,fromRadius=null,velocity=0}={}) {
  const next=!!expanded;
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
  if(open&&!state.expanded)setExpanded(true,{animate:false});
  playerPages?.show(open?'queue':'player',{focus:true});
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
      saveSettings();state.query='';navigation?.show('files');renderQueue();updateSettingsPanel();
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
  state.baseQueue = state.baseQueue.filter(id=>id!==track.id);
  state.favorites.delete(track.id);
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
  saveSettings(); refreshDataViews(); renderQueue(); updateFavorites();
  $('remove-dialog').close(); $('confirm-remove').disabled = false; deletionId=null;
  toast('Arquivo removido da biblioteca.');
  $('home-screen').focus({preventScroll:true});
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

}
function updateSettingsPanel() {
  const legacy=state.tracks.filter(t=>!t.demo&&!isDirectTrack(t));
  const linked=state.tracks.filter(t=>!t.demo&&isDirectTrack(t)).length;
  let report={};try{report=JSON.parse(globalThis.OndaAndroid?.storageReport?.()||'{}');}catch{}
  const legacyBytes=legacy.reduce((n,t)=>n+(t.file?.size||0),0)+(report.legacyBytes||0);
  const legacyCount=new Set([...legacy.map(t=>t.id),...(report.legacyIds||[])]).size;
  const summary=document.getElementById('android-storage-summary');
  if(summary)summary.textContent=`${linked} arquivos vinculados · ${legacyCount} faixas ainda têm cópias antigas${legacyBytes?' · '+(legacyBytes/1048576).toFixed(1)+' MB em cópias antigas':''}. Localize os originais para liberar espaço. Se uma cópia estiver tocando, a liberação termina ao trocar de faixa.`;

  $('settings-animations').checked=state.animations;
  $('settings-launch').checked=state.launchAnimation;$('settings-cascade').checked=state.iconCascade;if($('settings-auto-add'))$('settings-auto-add').checked=state.autoAddDevice;
  $('settings-launch').disabled=$('settings-cascade').disabled=!state.animations;
  $('settings-normalize').checked=state.normalize!==false;
  $('settings-swipe').checked=state.swipeTabs;
  $('settings-bar').checked=!state.barCollapsed;
  $('settings-system-note').hidden=!systemMotion.matches;
  const files=state.tracks.filter(track=>!track.demo).length;
  const selections=playlists?.records.length || 0;
  $('settings-library-summary').textContent=referencesLoaded ? `${files} ${files===1 ? 'arquivo pessoal' : 'arquivos pessoais'} · ${selections} ${selections===1 ? 'playlist' : 'playlists'}${playlists?.temporaryCount ? ' · Há playlists só nesta sessão' : ''}.` : 'Carregando sua biblioteca…';
}


function focusSearch(){if(state.expanded)setExpanded(false,{focus:false,animate:false});navigation?.show('search');$('session-search').focus();}

function requestRemoveTrack(id) {
  const track=state.tracks.find(track=>track.id===id);if(!track || track.demo)return;
  deletionId=id;$('remove-description').textContent=`O arquivo “${track.title}” será removido do ONDA e das suas playlists.`;$('remove-dialog').showModal();
}

function setupWorkspace() {
  playlists=setupPlaylists({
    getTracks:()=>state.tracks,getFilter:()=>state.filter,escape,icon,notify:toast,
    persist:async record=>{await dbReady;if(!db)return false;await dbRequest('readwrite',store=>store.put(record),'playlists');return true;},
    erase:async id=>{await dbReady;if(db)await dbRequest('readwrite',store=>store.delete(id),'playlists');},
    onChange:()=>{refreshDataViews();updateSettingsPanel();},
    onSelect:id=>{playlists.select(id);state.query='';navigation?.show('files');},
    onPlay:ids=>chooseTrack(ids[0],ids,false,{allowDemos:true}),onRemoveTrack:requestRemoveTrack
  });
  trackEditor=setupTrackEditor({getTrack:id=>state.tracks.find(track=>track.id===id),
    persist:async track=>{
      if(track.demo){trackOverrides[track.id]=cleanTrackEdit(track,track);try{localStorage.setItem('onda:settings',JSON.stringify({...JSON.parse(localStorage.getItem('onda:settings')||'{}'),trackOverrides}));return true;}catch{return false;}}
      await dbReady;if(!db)return false;
      await dbRequest('readwrite',store=>store.put(toRecord(track)));savedTrackIds.add(track.id);return true;
    },
    onChange:track=>{if(track.id===state.currentId){updateCurrentMetadata(track);audio.updateMetadata?.(track);updateFavorites();document.title=`${track.title} · ONDA`;}refreshDataViews();renderQueue();saveSettings();},notify:toast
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
    refreshDataViews();renderQueue();saveSettings();
  };
  playerPages=setupQueuePages({viewport:$('expanded-pages'),pages:{player:$('expanded-main-page'),queue:$('expanded-queue-page')},buttons:[...document.querySelectorAll('[data-player-page]')],motionEnabled:motionAllowed,onChange:page=>{const opening=page==='queue'&&$('expanded-player').dataset.page!=='queue';$('expanded-player').dataset.page=page;if(opening){queueViews.forEach(view=>view.flush?.());requestAnimationFrame(()=>queueViews.forEach(view=>view.revealCurrent?.()));}$('player-queixo').setAttribute('aria-expanded',String(page==='queue'));playerModes?.refresh();}});
  const queueOptions={getTracks:()=>state.tracks,getCurrentId:()=>state.currentId,isPlaying,onPlay:id=>chooseTrack(id,null,false),onRemove:removeQueuedTrack,onMove:moveQueuedTrack,motion:motionAllowed,announce:message=>{$('queue-announcement').textContent=message;},escape,icon};
  queueViews=[setupQueueView($('expanded-queue-list'),{...queueOptions,getIds:()=>state.queue,visible:()=>state.expanded&&$('expanded-player').dataset.page==='queue'})];
  updateAppearance();
  $('settings-theme').addEventListener('change',event=>{state.theme=event.target.value;updateAppearance();saveSettings();});
  $('settings-cover-style').addEventListener('change',event=>{playerView={...playerView,coverStyle:cleanCoverStyle(event.target.value)};playerModes?playerModes.setCoverStyle(playerView.coverStyle):saveSettings();});
  $('settings-background').addEventListener('change',event=>{state.dynamicBackground=cleanBackground(event.target.value);playerModes?.setBackground(state.dynamicBackground);saveSettings();});
  setupEqualizer({media:audio,initial:state.equalizer,onChange:value=>{state.equalizer=value;saveSettings();}});
  $('settings-equalizer').addEventListener('click',()=>{$('equalizer-dialog').showModal();});
  for(const [id,next] of [['track-queue-add',false],['track-queue-next',true]])$(id).addEventListener('click',()=>{queueTrack(playlists.menuTrack,{next});$('track-menu').close();});
  logoGreeting=setupLogoGreeting({paths:[...document.querySelectorAll('[data-logo-wave]')],enabled:motionAllowed});
  document.body.classList.toggle('reduce-motion',!state.animations);
  navigation=setupSectionNavigation({
    panels:{home:$('home-screen'),folders:$('explorer-host'),files:$('files-screen'),settings:$('settings-screen'),search:$('search-screen')},buttons:[...document.querySelectorAll('button[data-section]')],motionEnabled:motionAllowed,
    onChange:section=>{
      state.section=section;document.body.dataset.section=section;
      if(section==='settings')updateSettingsPanel();
      $('section-breadcrumb').textContent=({settings:'Configurações',home:'Início',files:'Minha Biblioteca',folders:'Pastas',search:'Pesquisar'})[section];
      setExplorerOpen(section==='folders');
      if(section==='home')renderHome();
      if(section==='search'){renderSessionSearch();requestAnimationFrame(()=>$('session-search').focus({preventScroll:true}));}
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
  bindMiniplayerDrag($('player-bar'),{canStart:()=>!state.expanded&&!state.barCollapsed,onCommit:()=>{state.barCollapsed=true;setVolumePopover(false,{focus:false});updatePlayerBar();saveSettings();}});
  bindMiniplayerDrag($('collapsed-player'),{restore:true,onCommit:()=>{state.barCollapsed=false;updatePlayerBar();saveSettings();$('play').focus({preventScroll:true});}});
  $('hide-player').addEventListener('click',()=>{state.barCollapsed=true;setVolumePopover(false,{focus:false});updatePlayerBar();saveSettings();});
  $('restore-player').addEventListener('click',()=>{state.barCollapsed=false;updatePlayerBar();saveSettings();$('play').focus({preventScroll:true});});
  document.querySelectorAll('[data-close-dialog]').forEach(button=>button.addEventListener('click',()=>{const dialog=$(button.dataset.closeDialog);if(!dialog.hasAttribute('data-busy'))dialog.close();}));
  // 0.14.2.3: Normalização de volume (o volume do app foi aposentado; vale o do Android).
  $('settings-normalize').addEventListener('change',event=>{state.normalize=event.target.checked;saveSettings();globalThis.OndaAndroid?.command?.(JSON.stringify({action:'normalize',enabled:state.normalize}));toast(state.normalize?'Normalização de volume ligada.':'Normalização de volume desligada.');});
  $('settings-animations').addEventListener('change',event=>{
    state.animations=event.target.checked;document.body.classList.toggle('reduce-motion',!state.animations);
    if(modeAnimation){modeAnimation.cancel();modeAnimation=null;modeSerial++;applyExpanded(requestedExpanded,{focus:false});}
    playerLayout?.refreshMotion();waveVisualizer?.refresh();playerModes?.refresh();if(state.animations)logoGreeting.greet();else logoGreeting.reset();
    $('settings-launch').disabled=$('settings-cascade').disabled=!state.animations;saveSettings();
  });
  // 2026: abertura e entrada dos ícones, cada uma desligável (dependem de Animações e gracejos).
  $('settings-launch').addEventListener('change',event=>{state.launchAnimation=event.target.checked;saveSettings();});
  $('settings-cascade').addEventListener('change',event=>{state.iconCascade=event.target.checked;saveSettings();});
  // 2026: nada entra na biblioteca sozinho, a não ser que a pessoa ligue isto.
  $('settings-swipe').addEventListener('change',event=>{state.swipeTabs=event.target.checked;saveSettings();});
  $('settings-bar').addEventListener('change',event=>{state.barCollapsed=!event.target.checked;updatePlayerBar();saveSettings();});
  $('settings-offline').addEventListener('click',()=>{$('offline-button').click();});
  $('settings-about').addEventListener('click',()=>{$('about-dialog').showModal();});
  systemMotion.addEventListener?.('change',()=>{
    if(modeAnimation && !motionAllowed()){modeAnimation.cancel();modeAnimation=null;modeSerial++;applyExpanded(requestedExpanded,{focus:false});}
    updateSettingsPanel();logoGreeting.reset();playerLayout?.refreshMotion();waveVisualizer?.refresh();playerModes?.refresh();
  });
  homeShell=setupBuild44Home({getTracks:()=>state.tracks,getFolders:()=>savedExplorerFolders,current,media:audio,play:ids=>chooseTrack(ids[0],ids,false),openFolder:openSavedExplorerFolder,openExplorer:()=>globalThis.__ondaOpenExplorer(),notify:toast,escape,icon});
  // 0.14.15.2: player de vídeo (abre por cima; pausa a música) e a seção Vídeos.
  videoPlayer=setupVideoPlayer({notify:toast,pauseMusic:()=>{if(isPlaying())audio.pause();},resolve:resolveVideo,listenAudio:listenVideoAudio});
  setupVault({getTracks:()=>state.tracks,notify:toast,escape,icon});
  setupSuaOnda({getTracks:()=>state.tracks,play:ids=>{if(ids.length)chooseTrack(ids[0],ids,false);},escape,icon,notify:toast});
  document.addEventListener('onda:vault-changed',()=>{if(referencesLoaded)refreshDataViews();});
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
  globalThis.__ondaNavigateBack=()=>{if(state.section==='folders'&&explorerControls?.back())return true;if(state.section!=='home'){navigation.show('home');return true;}return false;};
  playerLayout=setupPlayerLayout({panel:$('expanded-player'),space:$('player-art-space'),stage:$('media-stage'),greeting:$('player-greeting-text'),motionEnabled:motionAllowed});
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
  bindLongPress(document.body,{onHold:id=>{if(state.tracks.some(t=>t.id===id))playlists.openTrackMenu(id);}});
  const labs=setupLabs({escape,icon,notify:toast});
  registerAudioLabPro({labs,media:audio,notify:toast});
  registerAudioLab({labs,media:audio,notify:toast});
  eqLabs=labs;
  labs.register({id:'onda-explorer',title:'Onda Explorer',description:'Explore pastas reais e adicione suas músicas à biblioteca.',icon:'library',status:'beta',order:4,open:(stage,{close})=>{close();globalThis.__ondaOpenExplorer?.();}});
  registerFade({labs,media:audio,notify:toast}); // Onda Labs: primeiro experimento
  playerModes=setupPlayerModes({panel:$('expanded-player'),media:audio,getTrack:current,initial:playerView,onChange:value=>{playerView=value;saveSettings();},seek:seekTo,motionEnabled:motionAllowed,notify:toast,layout:playerLayout,background:state.dynamicBackground});
  logoGreeting.greet();
  let lastGreeting=Date.now();
  document.addEventListener('visibilitychange',()=>{if(!document.hidden && Date.now()-lastGreeting>5000){lastGreeting=Date.now();logoGreeting.greet();}});
  window.addEventListener('pageshow',event=>{if(event.persisted)logoGreeting.greet();});
}

// 0.14.2.4: capa que não carrega (arquivo de capa apagado, cartão SD fora) vira uma capa neutra em vez do ícone quebrado.
document.addEventListener('error',event=>{const img=event.target;if(img instanceof HTMLImageElement&&!img.dataset.ondaFallback&&!img.closest('#story-dialog')){img.dataset.ondaFallback='1';img.src='assets/local-orbita.svg';}},true);
// Player aberto: o foco do teclado fica nele (o fundo não usa mais "inert", que custava caro).
document.addEventListener('focusin',event=>{
  if(!state.expanded||event.target.closest?.('#expanded-player,dialog,.toast'))return;
  if(event.target.closest?.('.sidebar,.topbar,.page-heading,.bottom-dock,#navigation-swipe'))$('back-to-library')?.focus({preventScroll:true});
});
// 2026: o miniplayer ganha um toque da cor da capa: média de 8×8 pixels, uma vez por capa carregada.
{const art=document.getElementById('player-art'),bar=document.getElementById('player-bar');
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
document.querySelectorAll('a.brand, a.mobile-brand').forEach(link=>link.addEventListener('click',event=>{ event.preventDefault(); navigation?.show('home'); window.scrollTo({top:0,behavior:motionAllowed() ? 'smooth' : 'instant'}); }));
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
  state.queue=state.shuffle?(state.queue.includes(state.currentId)?[state.currentId,...shuffleArray(state.queue.filter(id=>id!==state.currentId))]:shuffleArray(state.queue)):[...state.baseQueue];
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
audio.addEventListener('loadedmetadata',()=>{ const track=current(); if(track && Number.isFinite(audio.duration)) { track.duration=audio.duration; if(audio.videoWidth>0) {track.kind='video';track.width=audio.videoWidth;track.height=audio.videoHeight;} updatePresentation(); refreshDataViews(); renderQueue(); updateProgress(); } });
audio.addEventListener('volumechange',()=>{updateVolume();saveSettings();});
audio.addEventListener('error',()=>{ if(audio.error && audio.error.code!==1 && audio.getAttribute('src')) { showMediaProblem(); updatePlaying(); } });
if (!audio.nativeBacked && 'mediaSession' in navigator) {
  const handlers={ play:playAudio, pause:()=>audio.pause(), previoustrack:previous, nexttrack:()=>next(), seekbackward:({seekOffset=5})=>{audio.currentTime=Math.max(0,audio.currentTime-seekOffset);}, seekforward:({seekOffset=5})=>{if(Number.isFinite(audio.duration))audio.currentTime=Math.min(audio.duration,audio.currentTime+seekOffset);}, seekto:({seekTime})=>{if(Number.isFinite(seekTime)&&Number.isFinite(audio.duration))audio.currentTime=Math.max(0,Math.min(seekTime,audio.duration));} };
  for(const [action,handler] of Object.entries(handlers)) try { navigator.mediaSession.setActionHandler(action,handler); } catch {}
}
// 0.14.2.1: Favoritar e Aleatório tocados na notificação (inclusive com o app fechado).
audio.favoriteOf=id=>state.favorites.has(id);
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
      state.shuffle=changes.shuffle;state.queue=queue;
      state.baseQueue=changes.shuffle?[...order,...queue.filter(id=>!order.includes(id))]:[...queue];
      changed=true;
    }
  }
  if(changed){updateFavorites();updateModes();renderQueue();refreshDataViews();saveSettings();}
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
    if(ids.length){state.queue=ids;state.baseQueue=[...ids];}
    if(['off','all','one'].includes(nativeState.repeat))state.repeat=nativeState.repeat;
    updateModes();
  }
  state.currentId=id;audio.adoptTrack?.(selected);loadCurrent();return true;
};
waveVisualizer=setupWaveform({media:audio,engine:audioEngine,paths:[...document.querySelectorAll('[data-wave-path]')],isExpanded:()=>state.expanded,motionEnabled:()=>state.animations});
setupPlayerGestures();
setupWorkspace();
setQueueOpen(false);
updateVolume(); updateModes(); loadCurrent(); refreshDataViews(); renderQueue();
setExpanded(state.expanded,{focus:false,persist:false,animate:false});
// loadCurrent increments the interaction version; reset before the async restore.
loadingVersion=0;
offlineControls=setupOffline({notify:toast,getLibrarySummary:()=>({loaded:referencesLoaded,saved:savedTrackIds.size,linked:state.tracks.filter(track=>track.nativeSource).length,temporary:state.tracks.filter(track=>!track.demo && !savedTrackIds.has(track.id)).length})});
// 0.14.15.2: nome da música numa linha; se for longo, rola e espera 6,5 s no começo.
bindMarquee($('expanded-title'),{active:()=>state.expanded,motion:motionAllowed,watch:$('expanded-player')});
const cascadeAllowed=()=>motionAllowed()&&state.iconCascade;
const launchIntro=setupLaunchIntro({dialog:$('launch-intro'),button:$('launch-enter'),motionEnabled:()=>motionAllowed()&&state.launchAnimation,systemMotion,
  // O app aparece por baixo enquanto a abertura sai (só transform/opacity): em cascata, ou num único movimento.
  reveal:()=>{if(!cascadeAllowed()||!cascadeIn())$('navigation-swipe').animate?.([{opacity:0,transform:'translateY(18px) scale(.985)'},{opacity:1,transform:'none'}],{duration:520,easing:'cubic-bezier(.16,1,.3,1)'});}});
// Sem abertura, a entrada dos ícones acontece sozinha no primeiro quadro.
if(!launchIntro.active&&cascadeAllowed()&&!document.hidden)(globalThis.requestAnimationFrame||setTimeout)(()=>cascadeIn());
dbReady=restorePlaybackReferences();
// 0.14.15.2: "Abrir com Onda" — o Android entrega o arquivo; áudio toca no player, vídeo no player de vídeo.
async function handleExternalOpen(){
  let raw='';try{raw=globalThis.OndaAndroid?.consumeExternalOpen?.()||'';}catch{}
  if(!raw)return;let record;try{record=JSON.parse(raw);}catch{return;}
  if(record.error){toast(record.error);return;}
  await dbReady;
  launchIntro?.finish?.();
  if(record.kind==='video'){openVideo({id:record.id,title:record.title||record.fileName,url:`native-media/${record.id}`,artwork:`native-thumb/${record.id}.jpg`,duration:record.duration,format:record.format,fileSize:record.fileSize,storageLabel:'Aberto de outro app'});return;}
  const track={...record,title:record.title||record.fileName||'Arquivo',artist:record.artist||'Aberto de outro app',album:record.album||'',url:`native:${record.id}`,artwork:record.hasArt?`native-art/${record.id}.jpg`:'assets/local-orbita.svg',external:true};
  const index=state.tracks.findIndex(t=>t.id===track.id);if(index>=0)state.tracks[index]=track;else state.tracks.push(track);
  chooseTrack(track.id,[track.id],false,{allowDemos:true});setExpanded(true);
  toast('Tocando o arquivo aberto de outro app. Ele não entra na sua biblioteca.');
}
globalThis.__ondaExternalOpen=()=>{handleExternalOpen();};
globalThis.__ondaOpenPlayer=async()=>{await dbReady;if(globalThis.OndaAndroid?.consumeOpenPlayer?.()&&current())setExpanded(true);};
dbReady.then(()=>{audio.restoreNativeSession?.();globalThis.__ondaOpenPlayer();handleExternalOpen();});
for(const kind of ['compact','large'])document.getElementById('pin-widget-'+kind)?.addEventListener('click',()=>{
  if(!globalThis.OndaAndroid?.requestWidget?.(kind))toast('Na tela inicial do Android, abra Widgets e procure ONDA Player.',6500);
});
musicDiscoveryControls=setupMusicDiscovery({ready:()=>dbReady,getTracks:()=>state.tracks,fingerprint:trackFingerprint,onConfirm:addIdentifiedTracks,notify:toast});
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
    updateCurrentMetadata();refreshDataViews();
  }catch{ /* An unavailable SD can be inspected after the next authorized scan. */ }
}
dbReady.then(refreshOriginalFormats);
function refreshPreservedMedia(){
  if(!state.currentId&&state.queue.length){state.currentId=state.queue[0];loadCurrent();}
  saveSettings();refreshDataViews();renderQueue();updateSettingsPanel();offlineControls?.refreshLibrary();
}
globalThis.__ondaOpenLibraryFolders=()=>globalThis.__ondaOpenExplorer?.();
$('settings-removed')?.addEventListener('click',restoreRemoved);updateRemovedSetting();
// Explorer updates canonical records without replacing playlists or the player engine.
// Pastas › Adicionar músicas: o Explorer abre dentro da aba Pastas, no lugar da lista.
function setExplorerOpen(open){
  explorerOpen=!!open;explorerPanel.hidden=!explorerOpen;document.body.classList.toggle('explorer-active',explorerOpen); // 1.0.3: "explorer-open" também é a classe das linhas e deixava o body flex com padding
  updateExplorerHint();if(explorerOpen)explorerControls?.activate();
  window.scrollTo({top:0,behavior:'instant'});
}
globalThis.__ondaOpenExplorer=()=>{navigation.show('folders',{resetScroll:true});setExplorerOpen(true);explorerPanel.focus({preventScroll:true});};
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
    state.queue=cleanQueue(ids,state.tracks);state.baseQueue=cleanQueue(options.baseOrder||ids,state.tracks);
    updateModes();renderQueue();saveSettings();
  }
  playerBeta?.setOrigin(options.origin||'No aparelho');
  return true;
}
function openSavedExplorerFolder(item){globalThis.__ondaOpenExplorer();explorerControls?.open(item);}
function sessionStorageFlag(key){try{if(sessionStorage.getItem(key))return true;sessionStorage.setItem(key,'1');}catch{}return false;}
// Boas-vindas: "Todo o aparelho" abre Pastas › No aparelho e pede o acesso aos áudios (nada entra na biblioteca sozinho);
// "Pastas que eu escolher" abre o seletor de pasta do Android.
globalThis.__ondaExplorerDevice=async()=>{globalThis.__ondaOpenExplorer();await explorerControls?.permission?.();};
globalThis.__ondaExplorerAuthorize=()=>{globalThis.__ondaOpenExplorer();return explorerControls?.authorize?.();};
explorerControls=setupExplorer({panel:explorerPanel,ready:()=>dbReady,getTracks:()=>state.tracks,
  chooseFiles:()=>musicDiscoveryControls?.chooseNativeFiles({allFormats:true}),notify:toast,onClose:()=>navigation.show('home'),onPlay:playFromDevice,
  onSavedFolders:folders=>{savedExplorerFolders=folders;renderHome();},
  // 1.0.3: detalhes da leitura rápida (formato real, tags, capa). Mantém id, playlists e edições.
  onDetails:entries=>serializeLibraryMutation(async()=>{
    const changes=[];
    for(const entry of entries){const old=state.tracks.find(t=>t.id===entry.id&&!t.demo);if(!old)continue;const record=mergePreservedRecord(entry,old);if(record)changes.push({record,old});}
    if(!changes.length)return;await dbReady;if(!db)return;
    await new Promise((resolve,reject)=>{const tx=db.transaction('tracks','readwrite'),store=tx.objectStore('tracks');for(const {record} of changes)store.put(record);tx.oncomplete=resolve;tx.onerror=tx.onabort=()=>reject(tx.error);});
    for(const {record,old} of changes){const next=materialize(record);const at=state.tracks.indexOf(old);if(at>=0)state.tracks[at]=next;if(old.id===state.currentId){audio.relinkTrack?.(next);updateCurrentMetadata(next);}}
    refreshDataViews();
  }),
  onBatch:entries=>serializeLibraryMutation(()=>commitExplorerRecords(entries,{getTracks:()=>state.tracks,link:(target,candidate,hash)=>globalThis.OndaAndroid?.explorerLink?.(target,candidate,hash)===true,
    persist:record=>dbRequest('readwrite',store=>store.put(record)),
    apply:(record,old)=>{
      const next=materialize(record);savedTrackIds.add(next.id);
      if(old){state.tracks[state.tracks.indexOf(old)]=next;if(old.id===state.currentId){audio.relinkTrack?.(next);updateCurrentMetadata(next);}}
      else{state.tracks.push(next);if(!deviceQueueSession){state.queue.push(next.id);state.baseQueue.push(next.id);}}
    }})),onComplete:()=>{refreshPreservedMedia();updateRemovedSetting();},
  onAvailability:results=>serializeLibraryMutation(async()=>{
    const changes=results.map(r=>({old:state.tracks.find(t=>t.id===r.id),availability:r.availability,uri:r.uri,hash:r.contentHash})).filter(x=>x.old&&x.old.availability!==x.availability&&(!x.uri||x.uri===x.old.nativeSource?.uri)&&(!x.hash||x.hash===x.old.contentHash));
    if(!changes.length)return;
    await dbReady;if(!db)return;
    await new Promise((resolve,reject)=>{const tx=db.transaction('tracks','readwrite'),store=tx.objectStore('tracks');for(const x of changes)store.put({...toRecord(x.old),availability:x.availability});tx.oncomplete=resolve;tx.onerror=tx.onabort=()=>reject(tx.error);});
    for(const x of changes)x.old.availability=x.availability;
    refreshDataViews();
  })
});
updateExplorerHint();

// Consume only after the Explorer module is ready; also called for singleTask onNewIntent.
globalThis.__ondaFolderShortcut=()=>{
  let data;try{const raw=globalThis.OndaAndroid?.consumeExplorerFolder?.();if(!raw)return;data=JSON.parse(raw);}catch{return;}
  globalThis.__ondaOpenExplorer();explorerControls.openShortcut(data.folder,data.error||'');
};
dbReady.then(()=>globalThis.__ondaFolderShortcut());


function renderSessionSearch(){
 const q=$('session-search').value.trim().toLocaleLowerCase('pt-BR');
 const tracks=availableMedia(state.tracks.filter(t=>!t.demo&&t.kind!=='video')).filter(t=>!q||`${t.title} ${t.artist||''}`.toLocaleLowerCase('pt-BR').includes(q)).slice(0,100);
 $('session-results').innerHTML=tracks.map(t=>`<button type="button" data-session-play="${escape(t.id)}"><strong>${escape(t.title)}</strong><small>${escape(t.artist)}</small></button>`).join('');
 $('session-search-empty').hidden=tracks.length>0;
}
$('session-search').addEventListener('input',renderSessionSearch);
$('session-results').addEventListener('click',e=>{const b=e.target.closest('[data-session-play]');if(b)chooseTrack(b.dataset.sessionPlay,null,false);});
