import {formatTime,formatTechnical} from './core.js';
import {cleanHistory,recordListen,homeHighlights,createListeningObserver,mergeListeningHistory} from './listening-history.js';

export function setupAndroidShell({getTracks,getPlaylists,getPreferredPlaylist,setPreferredPlaylist,cover,play,openPlaylist,openArtist,current,media,escape,icon,notify}){
  const $=id=>document.getElementById(id);
  let history;try{history=cleanHistory(JSON.parse(localStorage.getItem('onda:listening')||'{}'));}catch{history=cleanHistory();}
  const save=()=>{try{localStorage.setItem('onda:listening',JSON.stringify(history));}catch{}};
  function readNativeHistory(){
    if(typeof globalThis.OndaAndroid?.listeningHistory!=='function')return false;
    try{history=mergeListeningHistory(history,JSON.parse(globalThis.OndaAndroid.listeningHistory()));save();return true;}catch{return false;}
  }
  readNativeHistory();
  // Sua Onda > Apagar histórico: esquece também as Últimas tocadas (mantém o artista preferido escolhido).
  globalThis.__ondaClearListening=()=>{history=cleanHistory({preferredArtist:history.preferredArtist});save();render();};
  const observe=createListeningObserver(id=>{if(!readNativeHistory())history=recordListen(history,id);save();render();});
  document.addEventListener('visibilitychange',()=>{if(!document.hidden){readNativeHistory();render();}});
  media.addEventListener('timeupdate',()=>observe({trackId:current()?.id,time:media.currentTime,playing:!media.paused&&!media.ended}));
  const art=(track,classes='')=>`<img class="${classes}" src="${escape(track?.artwork||'assets/icon-512.png')}" alt="" loading="lazy">`;
  const countLabel=n=>`${n} ${n===1?'faixa':'faixas'}`;
  function render(){
    const tracks=getTracks(),records=getPlaylists(),{recent,playlist,artist}=homeHighlights(tracks,records,history,getPreferredPlaylist());
    $('home-recent').innerHTML=recent.map(t=>`<button class="recent-card" data-recent-track="${escape(t.id)}">${art(t)}<span><strong>${escape(t.title)}</strong><small>${escape(t.artist)}</small></span>${icon('play')}</button>`).join('');
    $('home-history-empty').hidden=recent.length>0;
    $('home-history-more').hidden=!recent.length;
    $('home-history-summary').textContent=recent.length?'Dê play de onde a saudade bateu.':'Seus próximos favoritos começam com um play.';
    $('home-favorite-playlist').innerHTML=playlist?`<button class="highlight-card" data-home-playlist="${escape(playlist.id)}"><span class="highlight-art playlist-cover">${cover(playlist)}</span><span><small>PLAYLIST PREFERIDA</small><strong>${escape(playlist.name)}</strong><em>${countLabel(playlist.trackIds.length)} · ${playlist.id===getPreferredPlaylist()?'Sua escolha':'Toque para abrir'}</em></span>${icon('arrow')}</button>`:`<button class="highlight-card highlight-empty" data-home-library="playlists"><span class="highlight-art">${icon('playlist')}</span><span><small>PLAYLIST PREFERIDA</small><strong>Qual é a sua seleção?</strong><em>Crie uma playlist para deixar aqui.</em></span>${icon('plus')}</button>`;
    $('home-favorite-artist').innerHTML=artist?`<button class="highlight-card artist-highlight" data-home-artist="${escape(artist.name)}"><span class="highlight-art">${art(artist.tracks[0])}</span><span><small>ARTISTA PREFERIDO</small><strong>${escape(artist.name)}</strong><em>${history.preferredArtist===artist.name?'Sua escolha':'Seu artista mais ouvido'} · ${countLabel(artist.tracks.length)}</em></span>${icon('arrow')}</button>`:`<button class="highlight-card highlight-empty" id="home-pick-artist"><span class="highlight-art round">${icon('music')}</span><span><small>ARTISTA PREFERIDO</small><strong>Seu som tem companhia</strong><em>Escolha um artista da sua biblioteca.</em></span>${icon('plus')}</button>`;
    $('home-personal-summary').textContent=`${countLabel(tracks.filter(t=>!t.demo).length)} na sua biblioteca. Um mundo para ouvir.`;
    $('home-playlist-select').innerHTML='<option value="@queue">Escolher automaticamente</option>'+records.map(p=>`<option value="${escape(p.id)}">${escape(p.name)}</option>`).join('');
    $('home-playlist-select').value=records.some(p=>p.id===getPreferredPlaylist())?getPreferredPlaylist():'@queue';
    $('home-artist-select').innerHTML='<option value="">Mais ouvido</option>'+homeHighlights(tracks,records,history,getPreferredPlaylist()).artists.map(a=>`<option value="${escape(a.name)}">${escape(a.name)}</option>`).join('');
    $('home-artist-select').value=history.preferredArtist;
  }
  function preferences(){$('home-preferences-dialog').showModal();}
  $('home-preferences').addEventListener('click',preferences);
  $('home-preferences-save').addEventListener('click',()=>{setPreferredPlaylist($('home-playlist-select').value);history.preferredArtist=$('home-artist-select').value;save();$('home-preferences-dialog').close();render();});
  $('home-screen').addEventListener('click',event=>{
    const button=event.target.closest('button');if(!button)return;
    if(button.dataset.recentTrack)play([button.dataset.recentTrack]);
    if(button.dataset.homePlaylist)openPlaylist(button.dataset.homePlaylist);
    if(button.dataset.homeArtist)openArtist(button.dataset.homeArtist);
    if(button.id==='home-pick-artist')preferences();
    if(button.dataset.homeLibrary)openPlaylist(null);
  });
  $('home-history-more').addEventListener('click',()=>{
    const {recent}=homeHighlights(getTracks(),getPlaylists(),history,getPreferredPlaylist());
    $('history-list').innerHTML=recent.map(t=>`<button data-history-track="${escape(t.id)}">${art(t)}<span><strong>${escape(t.title)}</strong><small>${escape(t.artist)}</small></span><span>${formatTime(t.duration)}</span></button>`).join('');
    $('history-dialog').showModal();
  });
  $('history-list').addEventListener('click',event=>{const button=event.target.closest('[data-history-track]');if(button){play([button.dataset.historyTrack]);$('history-dialog').close();}});
  /** "primary:Music/Artista/x.mp3" → "Armazenamento interno › Music/Artista" (cartão SD: "Cartão SD › …"). */
  function sourceFolder(t){
    const id=t?.nativeSource?.documentId||decodeURIComponent(String(t?.nativeSource?.uri||'').split('/document/')[1]||'');
    const match=/^([^:]+):(.*)$/.exec(id);if(!match)return '';
    const parts=match[2].split('/').filter(Boolean);parts.pop();
    return `${match[1]==='primary'?'Armazenamento interno':'Cartão SD'}${parts.length?' › '+parts.join('/'):''}`;
  }
  function showInfo(){
    const t=current();if(!t){notify('Escolha uma música primeiro.');return;}
    $('track-info-title').textContent=t.title;
    const rows=[['Artista',t.artist||'Artista desconhecido'],['Álbum',t.album||'—'],['Duração',t.duration?formatTime(t.duration):'—'],['Formato',t.format||'Não identificado'],['Qualidade',formatTechnical(t)||'Não informada pelo arquivo'],['Arquivo',t.fileName||'Instrumental ONDA'],['Origem',t.demo?'Sessão ONDA':t.storageLabel||'Arquivo no aparelho'],...(sourceFolder(t)?[['Pasta',sourceFolder(t)]]:[]),['Identificação',t.formatVerified?'Cabeçalho do arquivo verificado':t.demo?'Demonstração incluída no app':'Dados disponíveis do arquivo']];
    $('track-info-fields').innerHTML=rows.map(([key,value])=>`<div><dt>${escape(key)}</dt><dd>${escape(value)}</dd></div>`).join('');
    $('track-info-dialog').showModal();
  }
  document.querySelectorAll('[data-track-info]').forEach(button=>button.addEventListener('click',showInfo));
  render();return {render,preferences};
}
