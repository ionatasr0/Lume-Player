import {greeting,cleanProfile} from './android-welcome.js';
import {cleanHistory,mergeListeningHistory,recordListen,createListeningObserver} from './listening-history.js';

/** Home consumes playback references and Explorer shortcuts; it never enumerates audio storage. */
export const homeMedia=tracks=>tracks.filter(t=>!t.demo&&t.kind!=='video'&&(!t.availability||t.availability==='available'));
export function recentMedia(tracks,history,limit=6){
 const byId=new Map(homeMedia(tracks).map(t=>[t.id,t]));
 return Object.entries(history.entries).sort((a,b)=>b[1].lastPlayed-a[1].lastPlayed).map(([id])=>byId.get(id)).filter(Boolean).slice(0,limit);
}
export function setupBuild44Home({getTracks,getFolders,current,media,play,openFolder,openExplorer,notify,escape,icon}){
 const $=id=>document.getElementById(id),read=(key,fallback)=>{try{return JSON.parse(localStorage.getItem(key)||'null')||fallback;}catch{return fallback;}};
 let editing=false,history=cleanHistory(read('onda:listening',{}));
 // Separate Home pins: old library pins remain byte-for-byte available for 1.0.4 migration.
 let pins=read('onda:home44-pins',[]);if(!Array.isArray(pins))pins=[];pins=pins.filter(p=>p&&p.type==='track'&&typeof p.id==='string').slice(0,200);
 const save=()=>{try{localStorage.setItem('onda:home44-pins',JSON.stringify(pins));}catch{notify('Não foi possível salvar os fixados.');}};
 const art=t=>t.artwork?`<img src="${escape(t.artwork)}" alt="" loading="lazy">`:icon('music');
 const resolve=()=>{
  const tracks=new Map(homeMedia(getTracks()).map(t=>[t.id,t]));
  return [...pins.flatMap(p=>p.type==='track'&&tracks.has(p.id)?[{...p,title:tracks.get(p.id).title,subtitle:'Música',track:tracks.get(p.id)}]:[]),...getFolders().filter(f=>f.pinned).map(f=>({type:'folder',id:f.id||f.uri||JSON.stringify(f.location),title:f.name,subtitle:'Pasta salva',folder:f}))];
 };
 function render(){
  const profile=cleanProfile(read('onda:profile',{}));$('home44-greeting').textContent=greeting(profile.name);
  const tracks=homeMedia(getTracks()),durable=tracks.filter(t=>!t.external),count=durable.length;
  $('home44-count').textContent=count?`${count} ${count===1?'música disponível':'músicas disponíveis'}`:'Explore suas pastas para começar.';
  const recent=recentMedia(tracks,history);$('home44-empty').hidden=recent.length>0;
  $('home44-recent').innerHTML=recent.map(t=>`<button type="button" class="home44-recent-card" data-home44-play="${escape(t.id)}"><span>${art(t)}</span><strong>${escape(t.title)}</strong></button>`).join('');
  $('home44-pins').innerHTML=resolve().map((p,i)=>`<button type="button" class="home44-pin" data-home44-pin="${i}" aria-label="${editing?'Desafixar':'Abrir'} ${escape(p.title)}"><span class="home44-pin-art">${p.track?art(p.track):icon('folder')}${editing?'<em>−</em>':''}</span><strong>${escape(p.title)}</strong><small>${escape(p.subtitle)}</small></button>`).join('')+`<button type="button" class="home44-pin home44-add" id="home44-add"><span class="home44-pin-art">${icon('plus')}<small>Fixar</small></span><span class="sr-only">Adicionar item fixado</span></button>`;
  $('home44-edit').textContent=editing?'Concluir':'Editar';$('home44-edit').setAttribute('aria-pressed',String(editing));
 }
 const dialog=document.createElement('dialog');dialog.id='home44-picker';dialog.setAttribute('aria-labelledby','home44-picker-title');dialog.innerHTML='<div class="dialog-heading"><h2 id="home44-picker-title">Fixar no Início</h2><button class="icon-button" type="button" aria-label="Fechar">'+icon('close')+'</button></div><p>Escolha uma música disponível ou fixe uma pasta pelo Explorer.</p><div id="home44-choices"></div><button type="button" class="subtle-button" data-open-folders>Escolher pasta</button>';document.body.append(dialog);
 dialog.querySelector('.icon-button').onclick=()=>dialog.close();
 dialog.querySelector('[data-open-folders]').onclick=()=>{dialog.close();openExplorer();};
 dialog.addEventListener('click',e=>{const b=e.target.closest('[data-pin-track]');if(!b)return;if(!pins.some(p=>p.type==='track'&&p.id===b.dataset.pinTrack)){pins.push({type:'track',id:b.dataset.pinTrack});save();}dialog.close();render();});
 $('home44-edit').onclick=()=>{editing=!editing;render();};
 $('home44-pins').addEventListener('click',e=>{
  if(e.target.closest('#home44-add')){const choices=homeMedia(getTracks()).filter(t=>!t.external);$('home44-choices').innerHTML=choices.slice(0,100).map(t=>`<button type="button" data-pin-track="${escape(t.id)}">${escape(t.title)}</button>`).join('')||'<p>Nenhuma música salva disponível. Abra Pastas para escolher uma pasta.</p>';dialog.showModal();return;}
  const b=e.target.closest('[data-home44-pin]');if(!b)return;const p=resolve()[Number(b.dataset.home44Pin)];if(!p)return;
  if(editing){if(p.type==='track'){pins=pins.filter(x=>x.id!==p.id);save();render();}else{openFolder(p.folder);notify('Use “Tirar do Início” nas opções da pasta.');}return;}
  if(p.track)play([p.id]);else openFolder(p.folder);
 });
 $('home44-recent').addEventListener('click',e=>{const b=e.target.closest('[data-home44-play]');if(b)play([b.dataset.home44Play]);});
 function refreshHistory(){try{if(globalThis.OndaAndroid?.listeningHistory)history=mergeListeningHistory(history,JSON.parse(globalThis.OndaAndroid.listeningHistory()));}catch{}render();}
 const observer=createListeningObserver(id=>{history=recordListen(history,id);try{localStorage.setItem('onda:listening',JSON.stringify(history));}catch{}render();});
 media.addEventListener('timeupdate',()=>observer({trackId:current()?.id,time:media.currentTime,playing:!media.paused&&!media.ended}));
 document.addEventListener('visibilitychange',()=>{if(!document.hidden)refreshHistory();});
 // Updates at hour boundaries and while editing the profile, without rewriting storage.
 setInterval(()=>{if(!document.hidden)render();},60000);
 const name=$('settings-name');if(name){name.value=cleanProfile(read('onda:profile',{})).name;name.addEventListener('input',()=>{const profile=cleanProfile({...read('onda:profile',{}),name:name.value});try{localStorage.setItem('onda:profile',JSON.stringify(profile));}catch{}render();});}
 refreshHistory();return {render:refreshHistory};
}
