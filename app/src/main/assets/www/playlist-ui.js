import {normalize} from './core.js';
import {cleanPlaylist,selectPlaylistTracks,editPlaylistTracks,preparePlaylistCover} from './playlists.js';
import {coverSvg,COVER_TEMPLATES,validCoverTemplate,coverTemplate} from './android-covers.js';

/** Cores do tema como o Início nativo lê (mesma ordem), para a tela de playlist em Kotlin. */
const THEME_COLORS=['--color-bg','--color-text','--color-surface','--color-surface-2','--color-border','--color-brand','--color-on-brand','--color-home-chip','--color-card-potion','--color-text-2','--color-folder-dashed'];
function themeColors(doc=document){
  try{const css=getComputedStyle(doc.documentElement);return THEME_COLORS.map(name=>{const probe=doc.createElement('span');probe.style.color=css.getPropertyValue(name);doc.body.append(probe);const value=getComputedStyle(probe).color;probe.remove();return value;});}catch{return [];}
}
export function setupPlaylists({getTracks,getFilter,persist,erase,notify,onChange,onSelect,onPlay,onRemoveTrack,escape,icon,importEntries=null,bridge=()=>globalThis.OndaAndroid}) {
  const $=id=>document.getElementById(id);
  let records=[],activeId=null,draft=null,coverPreview=null,session=0,menuTrackId=null,menuPlaylistId=null,busy=false;
  const covers=new Map(),temporary=new Set();
  const active=()=>records.find(record=>record.id===activeId) || null;
  const find=id=>records.find(record=>record.id===id);
  const count=record=>selectPlaylistTracks(record,getTracks()).length;
  const plural=value=>`${value} ${value===1 ? 'faixa' : 'faixas'}`;
  function artwork(record) {
    const previous=covers.get(record.id);
    if(previous?.blob===record.cover)return previous.url;
    if(previous)URL.revokeObjectURL(previous.url);
    covers.delete(record.id);
    if(!record.cover)return null;
    const url=URL.createObjectURL(record.cover);covers.set(record.id,{blob:record.cover,url});return url;
  }
  function coverMarkup(record) {
    const url=artwork(record);
    if(url)return `<img src="${escape(url)}" alt="">`;
    // Capa do Onda: a arte escolhida com o nome atual da playlist.
    if(validCoverTemplate(record.coverTemplate))return coverSvg(record.coverTemplate,record.name);
    const art=record.trackIds.map(id=>getTracks().find(t=>t.id===id)?.artwork).filter(Boolean).filter((value,index,all)=>all.indexOf(value)===index).slice(0,4);
    return art.length>1?`<span class="playlist-mosaic">${Array.from({length:4},(_,i)=>`<img src="${escape(art[i%art.length])}" alt="" loading="lazy">`).join('')}</span>`:art.length?`<img src="${escape(art[0])}" alt="">`:icon('logo');
  }
  function render(query='') {
    $('playlist-count').textContent=records.length;
    const selected=active();
    $('playlist-detail').hidden=!selected;
    $('playlist-grid').hidden=!!selected;
    const filtered=records.filter(record=>normalize(record.name).includes(normalize(query).trim()));
    $('playlist-grid').innerHTML=filtered.map(record=>`<article class="playlist-card"><button class="playlist-open" data-open-playlist="${escape(record.id)}" aria-label="Abrir playlist ${escape(record.name)}"><span class="playlist-cover">${coverMarkup(record)}</span><span class="playlist-card-text"><strong class="playlist-card-name">${escape(record.name)}</strong><small class="playlist-card-by">por você</small><span class="playlist-card-count">${count(record)} ${count(record)===1?'música':'músicas'}${temporary.has(record.id) ? ' · nesta sessão' : ''}</span></span></button><button class="playlist-card-edit" data-edit-playlist="${escape(record.id)}" aria-label="Editar playlist ${escape(record.name)}">${icon('more')}</button></article>`).join('');
    if(selected) {
      $('playlist-detail-cover').innerHTML=coverMarkup(selected);
      $('playlist-detail-name').textContent=selected.name;
      $('playlist-detail-count').textContent=`${plural(count(selected))}${temporary.has(selected.id) ? ' · Salva só nesta sessão' : ''}`;
      $('playlist-play').disabled=count(selected)===0;
    }
    return {selected,overview:!selected,empty:!selected && !filtered.length};
  }
  function updateRecord(record,saved) {
    const index=records.findIndex(item=>item.id===record.id);
    if(index===-1)records.unshift(record);else records[index]=record;
    if(saved)temporary.delete(record.id);else temporary.add(record.id);
    onChange();
  }
  function setEditorMessage(message='') {$('playlist-editor-message').textContent=message;$('playlist-editor-message').hidden=!message;}
  function setBusy(value) {busy=value;$('save-playlist').disabled=value;$('pick-playlist-cover').disabled=value;$('playlist-editor').toggleAttribute('data-busy',value);}
  function renderCover() {
    if(coverPreview)URL.revokeObjectURL(coverPreview);coverPreview=null;
    const name=$('playlist-name').value.trim()||'Sua playlist';
    if(draft?.cover) {coverPreview=URL.createObjectURL(draft.cover);$('playlist-cover-preview').innerHTML=`<img src="${escape(coverPreview)}" alt="Prévia da capa">`;}
    else if(validCoverTemplate(draft?.coverTemplate))$('playlist-cover-preview').innerHTML=coverSvg(draft.coverTemplate,'',{label:'Prévia da capa'}); // o nome aparece nas miniaturas e na capa salva
    else $('playlist-cover-preview').innerHTML=icon('image');
    $('clear-playlist-cover').hidden=!draft?.cover&&!draft?.coverTemplate;
    // Capas do Onda: cada miniatura já mostra o nome que você está digitando.
    const list=$('cover-templates');
    if(list)list.innerHTML=COVER_TEMPLATES.map(t=>`<button type="button" class="cover-template" role="radio" data-cover-template="${t.id}" aria-checked="${!draft?.cover&&draft?.coverTemplate===t.id}" aria-label="Capa ${escape(t.name)}">${coverSvg(t.id,name)}</button>`).join('');
  }
  function renderEditorTracks() {
    if(!draft)return;
    const query=normalize($('playlist-track-search').value).trim();
    const all=getTracks();const byId=new Map(all.map(track=>[track.id,track]));
    const selected=draft.trackIds.map(id=>byId.get(id)).filter(Boolean);
    const options=[...selected,...all.filter(track=>!draft.trackIds.includes(track.id))].filter(track=>!query || normalize(`${track.title} ${track.artist} ${track.album}`).includes(query));
    $('playlist-editor-count').textContent=`${plural(selected.length)} ${selected.length===1 ? 'selecionada' : 'selecionadas'}`;
    $('playlist-editor-tracks').innerHTML=options.map(track=>{
      const index=draft.trackIds.indexOf(track.id);
      return `<div class="editor-track"><label><input type="checkbox" data-pick-track="${escape(track.id)}"${index!==-1 ? ' checked' : ''}><span class="editor-track-label"><strong>${escape(track.title)}</strong><small>${escape(track.artist)}</small></span></label>${index!==-1 ? `<div class="editor-order"><span>${index+1}</span><button type="button" data-order-track="${escape(track.id)}" data-order="up" aria-label="Mover ${escape(track.title)} para cima"${index===0 ? ' disabled' : ''}>${icon('up')}</button><button type="button" data-order-track="${escape(track.id)}" data-order="down" aria-label="Mover ${escape(track.title)} para baixo"${index===draft.trackIds.length-1 ? ' disabled' : ''}>${icon('down')}</button></div>` : ''}</div>`;
    }).join('') || '<p class="editor-no-tracks">Nenhuma faixa encontrada. Importe seus arquivos pela biblioteca.</p>';
  }
  // Android: Nova playlist em Kotlin (Pastas ou Biblioteca → revisar). O banco continua aqui.
  const nativeEditor=()=>{try{const b=bridge();return typeof b?.composePlaylistAvailable==='function'&&b.composePlaylistAvailable()===true;}catch{return false;}};
  const hex6=v=>/^#[0-9a-f]{3}$/i.test(v)?'#'+[...v.slice(1)].map(c=>c+c).join(''):v;
  function openNative(original,trackId){
    const template=original?.coverTemplate?coverTemplate(original.coverTemplate):null;
    const motion=!!document.getElementById('settings-animations')?.checked&&!globalThis.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches;
    const payload={editing:!!original,id:original?.id||'',name:original?.name||'',coverTemplate:original?.coverTemplate||'',hasPhoto:!!original?.cover,coverColors:template?{bg:hex6(template.bg),ink:hex6(template.ink)}:null,
      trackIds:original?[...original.trackIds]:trackId?[trackId]:[],motion,colors:themeColors(),
      tracks:getTracks().filter(t=>t&&typeof t.id==='string'&&!t.preview&&!t.external).map(t=>({id:t.id,title:t.title||'',artist:t.artist||'',album:t.album||'',duration:Number(t.duration)||0,uri:t.nativeSource?.uri||''}))};
    try{bridge().composePlaylistOpen(JSON.stringify(payload));return true;}catch{return false;}
  }
  async function nativeCommand(value){
    const reply=data=>{try{bridge()?.composePlaylistResult?.(JSON.stringify({token:value.token,...data}));}catch{}};
    if(value.type==='open'||value.type==='play'){
      const record=find(value.id);if(!record)return;activeId=record.id;onSelect(record.id);
      if(value.type==='play'){const ids=selectPlaylistTracks(record,getTracks()).map(track=>track.id);if(ids.length)onPlay(ids);}
      return;
    }
    if(busy){reply({ok:false,error:'Aguarde a ação atual terminar.'});return;}
    busy=true;
    try{
      if(value.type==='delete'){
        const id=value.id;if(!find(id))throw Error('Essa playlist não existe mais.');
        await erase(id);records=records.filter(record=>record.id!==id);temporary.delete(id);
        const previous=covers.get(id);if(previous)URL.revokeObjectURL(previous.url);covers.delete(id);
        if(activeId===id)activeId=null;onSelect(activeId);onChange();reply({ok:true,deleted:true});return;
      }
      if(value.type!=='save')return;
      const items=Array.isArray(value.items)?value.items:[];
      const entries=items.filter(item=>item&&item.entry&&!item.trackId).map(item=>item.entry);
      let byUri=new Map();
      // Faixas das Pastas que ainda não estão na biblioteca entram nela (uma playlist só guarda faixas da biblioteca).
      if(entries.length){if(!importEntries)throw Error('Esta versão não consegue usar faixas das pastas.');byUri=await importEntries(entries)||new Map();}
      const trackIds=items.map(item=>typeof item?.trackId==='string'?item.trackId:byUri.get(item?.entry?.uri)).filter(id=>typeof id==='string');
      const lost=items.length-trackIds.length;
      const original=value.id?find(value.id):null;
      const draft={...(original||{id:crypto.randomUUID(),createdAt:Date.now(),cover:null}),name:String(value.name||'').trim(),trackIds,updatedAt:Date.now()};
      const cover=value.cover||{};
      if(cover.kind==='template'&&validCoverTemplate(cover.id)){draft.cover=null;draft.coverTemplate=cover.id;}
      else if(cover.kind==='none'){draft.cover=null;delete draft.coverTemplate;}
      else if(cover.kind==='photo'&&typeof cover.data==='string'){
        // A WebView pode bloquear fetch(data:) mesmo quando a foto foi escolhida pelo Android.
        // Decodifique a capa localmente; a persistência continua no PlayerLibraryStore Kotlin/SQLite.
        const binary=atob(cover.data.replace(/\\s/g,''));
        const bytes=Uint8Array.from(binary,char=>char.charCodeAt(0));
        const blob=new Blob([bytes],{type:cover.mime||'image/jpeg'});
        draft.cover=await preparePlaylistCover(new File([blob],'capa.jpg',{type:blob.type||'image/jpeg'}));delete draft.coverTemplate;
      }
      const record=cleanPlaylist(draft);
      if(!record)throw Error('Dê um nome para a sua playlist.');
      if(!record.trackIds.length)throw Error('Nenhuma das faixas escolhidas pôde ser adicionada.');
      const saved=await persist(record);updateRecord(record,saved);activeId=record.id;
      reply({ok:true,id:record.id,count:record.trackIds.length,message:[!saved&&'Playlist criada só nesta sessão: o aparelho não permitiu guardá-la.',lost>0&&`${lost} ${lost===1?'faixa não pôde ser adicionada':'faixas não puderam ser adicionadas'}.`].filter(Boolean).join(' ')});
    }catch(error){reply({ok:false,error:error?.message||'Não foi possível salvar. Sua seleção continua aqui.'});}
    finally{busy=false;}
  }
  globalThis.__ondaPlaylistNative=raw=>{let value;try{value=JSON.parse(raw);}catch{return;}if(value&&typeof value==='object')nativeCommand(value);};
  function openEditor(id=null,trackId=null) {
    if(busy)return;
    if(nativeEditor()&&openNative(find(id),trackId))return;
    const original=find(id);session++;
    draft=original ? {...original,trackIds:[...original.trackIds]} : {id:crypto.randomUUID(),name:'',trackIds:trackId ? [trackId] : [],cover:null,createdAt:Date.now(),updatedAt:Date.now()};
    $('playlist-name').value=draft.name;$('playlist-track-search').value='';$('playlist-cover-input').value='';
    $('playlist-editor-title').textContent=original ? 'Sua playlist' : 'Nova playlist';
    $('delete-playlist').hidden=!original;
    setEditorMessage();renderCover();renderEditorTracks();
    $('playlist-editor').showModal();$('playlist-name').focus();
  }
  function renderTrackMenu() {
    const track=getTracks().find(track=>track.id===menuTrackId);if(!track)return;
    $('track-menu-title').textContent=track.title;$('track-menu-subtitle').textContent=track.artist;
    $('track-playlists').innerHTML=records.map(record=>`<button class="track-playlist-option" data-add-to-playlist="${escape(record.id)}"${record.trackIds.includes(track.id) ? ' disabled' : ''}><span>${escape(record.name)}</span><small>${record.trackIds.includes(track.id) ? 'Já está aqui' : '+ Adicionar'}</small></button>`).join('') || '<p class="editor-no-tracks">Sua primeira playlist pode começar por essa faixa.</p>';
    $('remove-from-playlist').hidden=!menuPlaylistId;
    $('menu-remove-track').hidden=!!track.demo;
  }
  function openTrackMenu(trackId) {
    menuTrackId=trackId;{const menu=$('track-menu');if(menu?.dataset)menu.dataset.trackId=trackId;}menuPlaylistId=getFilter()==='playlists' ? activeId : null;renderTrackMenu();$('track-menu').showModal();
  }
  async function saveEditor(event) {
    event.preventDefault();if(!draft || busy)return;
    const record=cleanPlaylist({...draft,name:$('playlist-name').value.trim(),updatedAt:Date.now()});
    if(!record){setEditorMessage('Dê um nome para a sua playlist.');$('playlist-name').focus();return;}
    const thisSession=session;setBusy(true);setEditorMessage('Salvando sua seleção…');
    try {
      const saved=await persist(record);updateRecord(record,saved);
      if(thisSession===session){$('playlist-editor').close();activeId=record.id;onSelect(activeId);}
      notify(saved ? 'Playlist salva. Dá o play!' : 'Playlist criada só nesta sessão: o navegador não permitiu guardá-la.');
    } catch {setEditorMessage('Não foi possível salvar. Sua seleção continua aqui para tentar de novo.');}
    finally {setBusy(false);}
  }
  $('playlist-form').addEventListener('submit',saveEditor);
  $('playlist-editor').addEventListener('cancel',event=>{if(busy)event.preventDefault();});
  $('playlist-editor').addEventListener('close',()=>{session++;draft=null;if(coverPreview)URL.revokeObjectURL(coverPreview);coverPreview=null;});
  $('new-playlist').addEventListener('click',()=>openEditor());
  $('empty-create').addEventListener('click',()=>openEditor(activeId));
  $('playlist-grid').addEventListener('click',event=>{
    const edit=event.target.closest('[data-edit-playlist]');if(edit){openEditor(edit.dataset.editPlaylist);return;}
    const open=event.target.closest('[data-open-playlist]');if(open){activeId=open.dataset.openPlaylist;onSelect(activeId);}
  });
  $('playlist-back').addEventListener('click',()=>{activeId=null;onSelect(null);});
  $('edit-playlist').addEventListener('click',()=>openEditor(activeId));
  $('playlist-play').addEventListener('click',()=>{const selected=active();if(selected){const ids=selectPlaylistTracks(selected,getTracks()).map(track=>track.id);if(ids.length)onPlay(ids);}});
  $('playlist-track-search').addEventListener('input',renderEditorTracks);
  $('playlist-editor-tracks').addEventListener('change',event=>{
    if(!draft || busy || !event.target.matches('[data-pick-track]'))return;
    const id=event.target.dataset.pickTrack;draft.trackIds=editPlaylistTracks(draft.trackIds,id,event.target.checked ? 'add' : 'remove');renderEditorTracks();
    [...$('playlist-editor-tracks').querySelectorAll('[data-pick-track]')].find(input=>input.dataset.pickTrack===id)?.focus({preventScroll:true});
  });
  $('playlist-editor-tracks').addEventListener('click',event=>{
    const button=event.target.closest('[data-order-track]');if(!button || !draft || busy)return;
    const id=button.dataset.orderTrack,action=button.dataset.order;draft.trackIds=editPlaylistTracks(draft.trackIds,id,action);renderEditorTracks();
    const target=[...$('playlist-editor-tracks').querySelectorAll('[data-order-track]')].find(item=>item.dataset.orderTrack===id && item.dataset.order===action && !item.disabled);
    (target || [...$('playlist-editor-tracks').querySelectorAll('[data-pick-track]')].find(input=>input.dataset.pickTrack===id))?.focus({preventScroll:true});
  });
  $('pick-playlist-cover').addEventListener('click',()=>$('playlist-cover-input').click());
  $('clear-playlist-cover').addEventListener('click',()=>{if(draft && !busy){draft.cover=null;delete draft.coverTemplate;renderCover();}});
  $('cover-templates')?.addEventListener('click',event=>{const button=event.target.closest('[data-cover-template]');if(!button||!draft||busy)return;draft.cover=null;draft.coverTemplate=button.dataset.coverTemplate;renderCover();$('cover-templates').querySelector(`[data-cover-template="${button.dataset.coverTemplate}"]`)?.focus({preventScroll:true});});
  let coverNameTimer=0;$('playlist-name').addEventListener('input',()=>{clearTimeout(coverNameTimer);coverNameTimer=setTimeout(()=>{if(draft)renderCover();},120);});
  $('playlist-cover-input').addEventListener('change',async event=>{
    const file=event.target.files[0];if(!file || !draft || busy)return;
    const thisSession=session;setBusy(true);setEditorMessage('Preparando sua capa…');
    try{const cover=await preparePlaylistCover(file);if(thisSession===session && draft){draft.cover=cover;delete draft.coverTemplate;renderCover();setEditorMessage();}}
    catch(error){if(thisSession===session)setEditorMessage(error.message);}
    finally{setBusy(false);event.target.value='';}
  });
  $('delete-playlist').addEventListener('click',()=>{if(!draft || busy)return;$('playlist-delete-description').textContent=`A playlist “${find(draft.id)?.name || draft.name}” será removida deste aparelho.`;$('playlist-delete-dialog').showModal();});
  $('confirm-delete-playlist').addEventListener('click',async()=>{
    if(!draft || busy)return;const id=draft.id;setBusy(true);$('confirm-delete-playlist').disabled=true;
    try {
      await erase(id);records=records.filter(record=>record.id!==id);temporary.delete(id);
      const previous=covers.get(id);if(previous)URL.revokeObjectURL(previous.url);covers.delete(id);
      if(activeId===id)activeId=null;
      $('playlist-delete-dialog').close();$('playlist-editor').close();onSelect(activeId);onChange();notify('Playlist excluída. As faixas continuam na biblioteca.');
    } catch {notify('Não foi possível excluir a playlist. Tente novamente.');}
    finally{setBusy(false);$('confirm-delete-playlist').disabled=false;}
  });
  $('track-playlists').addEventListener('click',async event=>{
    const button=event.target.closest('[data-add-to-playlist]');if(!button)return;
    const previous=find(button.dataset.addToPlaylist),id=menuTrackId;if(!previous || !id)return;
    button.disabled=true;
    const record={...previous,trackIds:editPlaylistTracks(previous.trackIds,id,'add'),updatedAt:Date.now()};
    try{const saved=await persist(record);updateRecord(record,saved);renderTrackMenu();notify(saved ? `Adicionada a “${record.name}”.` : 'Adicionada só nesta sessão: o navegador não permitiu salvar.');}
    catch{button.disabled=false;notify('Não foi possível salvar a alteração. Tente novamente.');}
  });
  $('track-new-playlist').addEventListener('click',()=>{const id=menuTrackId;$('track-menu').close();openEditor(null,id);});
  $('remove-from-playlist').addEventListener('click',async()=>{
    const previous=find(menuPlaylistId),id=menuTrackId;if(!previous || !id)return;
    $('remove-from-playlist').disabled=true;
    try{const record={...previous,trackIds:editPlaylistTracks(previous.trackIds,id,'remove'),updatedAt:Date.now()};const saved=await persist(record);updateRecord(record,saved);$('track-menu').close();notify('Faixa removida da playlist. Continua na biblioteca.');}
    catch{notify('Não foi possível salvar a alteração. Tente novamente.');}
    finally{$('remove-from-playlist').disabled=false;}
  });
  $('menu-remove-track').addEventListener('click',()=>{const id=menuTrackId;$('track-menu').close();onRemoveTrack(id);});
  return {
    get records(){return records;},get active(){return active();},get temporaryCount(){return temporary.size;},get menuTrack(){return menuTrackId;},
    restore(values){records=values.map(record=>cleanPlaylist(record)).filter(Boolean);onChange();},
    render,openEditor,openTrackMenu,cover:coverMarkup,tracks:query=>selectPlaylistTracks(active(),getTracks(),query),
    select(id){activeId=find(id) ? id : null;},
    withoutTrackRecords(id){return records.filter(record=>record.trackIds.includes(id)).map(record=>({...record,trackIds:record.trackIds.filter(trackId=>trackId!==id),updatedAt:Date.now()}));},
    forgetTrack(id){records=records.map(record=>({...record,trackIds:record.trackIds.filter(trackId=>trackId!==id)}));onChange();}
  };
}

