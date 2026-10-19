"""Android Library Engine UI and reference-only IndexedDB integration."""
from pathlib import Path


def once(s,a,b):
    if s.count(a)!=1:raise ValueError('Library anchor missing: '+a[:90])
    return s.replace(a,b,1)


def patch(web:Path):
    p=web/'index.html';s=p.read_text()
    section='''<div class="settings-section library-engine" aria-labelledby="library-engine-title"><h3 id="library-engine-title">Biblioteca de músicas</h3><p>O Onda procura somente nas pastas que você autorizar. Os arquivos continuam nos seus locais originais.</p><div class="library-engine-actions"><button class="primary-button" id="library-engine-add" type="button"><svg><use href="#i-plus"/></svg>Adicionar pasta</button><button class="subtle-button" id="library-engine-sync" type="button">Atualizar biblioteca</button><button class="subtle-button" id="library-engine-cancel" type="button" hidden>Interromper</button></div><label class="settings-row"><span><strong>Atualização automática</strong><small>Ao abrir e ao retornar ao app, com intervalo mínimo de cinco minutos.</small></span><input type="checkbox" id="library-engine-automatic" role="switch" checked></label><label class="settings-row"><span><strong>Incluir subpastas</strong><small>Procura também nas subpastas acessíveis dos locais escolhidos.</small></span><input type="checkbox" id="library-engine-recursive" role="switch" checked></label><h4>Pastas selecionadas</h4><div id="library-engine-folders"></div><strong id="library-engine-summary">Conferindo biblioteca…</strong><p id="library-engine-last"></p><progress id="library-engine-progress" aria-label="Sincronização da biblioteca" hidden></progress><p id="library-engine-message" role="status" aria-live="polite"></p><small>Remover uma pasta interrompe a busca naquele local. As músicas já cadastradas, playlists e favoritos são preservados. Se o Android bloquear a raiz de Download, selecione uma subpasta. O acesso depende da permissão e da disponibilidade do armazenamento.</small></div>'''
    s=once(s,'<div class="settings-section"><h3>Arquivos no aparelho</h3>',section+'<div class="settings-section"><h3>Arquivos no aparelho</h3>')
    # The library filter is intentionally independent of the older manual discovery filter.
    s=once(s,'<div class="library-content"', '<label class="library-flac-filter"><input type="checkbox" id="library-engine-flac"><span>Somente FLAC</span><small>Filtra a visualização; mantém todos os arquivos cadastrados.</small></label><div class="library-content"') if '<div class="library-content"' in s else once(s,'id="library-content"','id="library-content"')
    if 'id="library-engine-flac"' not in s:
        anchor=s.index('<div',s.index('id="library-tabs"')) if False else s.rfind('<',0,s.index('id="library-content"'))
        s=s[:anchor]+'''<label class="library-flac-filter"><input type="checkbox" id="library-engine-flac"><span>Somente FLAC</span><small>Filtra a visualização; mantém todos os arquivos cadastrados.</small></label>'''+s[anchor:]
    s=once(s,'<link rel="stylesheet" href="android-player-layout.css">','<link rel="stylesheet" href="android-player-layout.css">\n  <link rel="stylesheet" href="android-library-engine.css">')
    p.write_text(s)
    p=web/'app.js';s=p.read_text();s="import {setupLibraryEngine,mergeLibraryRecord,visibleLibraryTracks} from './android-library-engine.js';\n"+s
    s=once(s,'let homeShell=null,playerLayout=null;','let homeShell=null,playerLayout=null,libraryEngine=null;\nlet libraryFlacOnly=false;')
    s=once(s,'const viewTracks = () =>','const viewTracksUnfiltered = () =>')
    s=once(s,'const isPlaying = () =>','const libraryVisible=()=>visibleLibraryTracks(state.tracks,libraryFlacOnly);\nconst viewTracks=()=>visibleLibraryTracks(viewTracksUnfiltered(),libraryFlacOnly);\nconst isPlaying = () =>')
    s=s.replace('groupAlbums(state.tracks)', 'groupAlbums(libraryVisible())').replace('groupAlbums(state.tracks,state.query)','groupAlbums(libraryVisible(),state.query)')
    s=s.replace('const playlistView=playlists?.render(state.query);',"const playlistView=playlists?.render(state.query);")
    # Avoid playback changes while synchronized records are persisted in small transactions.
    s+='''
async function applyLibraryBatch(entries){
  await dbReady;if(!db)throw Error('O armazenamento da biblioteca está indisponível.');
  const updates=[],seen=new Set();
  for(const entry of entries){
    if(seen.has(entry.id))continue;seen.add(entry.id);
    const old=state.tracks.find(t=>t.id===entry.id)||state.tracks.find(t=>!t.demo&&t.contentHash&&t.contentHash===entry.contentHash);
    const record=mergeLibraryRecord(entry,old);if(!record)continue;
    if(old&&JSON.stringify(toRecord(old))===JSON.stringify(record))continue;
    updates.push({record,old});
  }
  if(!updates.length)return;
  await new Promise((resolve,reject)=>{
    const tx=db.transaction('tracks','readwrite'),store=tx.objectStore('tracks');
    for(const {record} of updates)store.put(record);
    tx.oncomplete=resolve;tx.onerror=tx.onabort=()=>reject(tx.error||Error('Falha ao salvar a biblioteca.'));
  });
  for(const {record,old} of updates){
    const next=materialize(record);savedTrackIds.add(record.id);
    if(old){state.tracks[state.tracks.indexOf(old)]=next;if(old.id===state.currentId){audio.relinkTrack?.(next);updateCurrentMetadata(next);}}
    else{state.tracks.push(next);state.queue.push(next.id);state.baseQueue.push(next.id);}
  }
}
function finishLibrarySync(){
  if(!state.currentId&&state.queue.length){state.currentId=state.queue[0];loadCurrent();}
  saveSettings();renderLibrary();renderQueue();updateSettingsPanel();offlineControls?.refreshLibrary();
}
globalThis.__ondaOpenLibraryFolders=()=>{navigation.show('settings');$('library-engine-title').scrollIntoView({block:'start',behavior:'instant'});$('library-engine-add').click();};
libraryEngine=setupLibraryEngine({ready:()=>dbReady,onBatch:applyLibraryBatch,onComplete:finishLibrarySync,onFilter:value=>{libraryFlacOnly=value;renderLibrary();},notify:toast});
'''
    # Show unavailable links without losing the underlying row or playlist membership.
    s=s.replace('${escape(track.artist)}</small></span></button></div>', "${escape(track.artist)}${track.availability&&track.availability!=='available'?'<em class=\"track-unavailable\"> · Indisponível — confira a pasta e a permissão</em>':''}</small></span></button></div>")
    p.write_text(s)

    p=web/'music-discovery-ui.js';s=p.read_text()
    s=once(s,"  $('sd').addEventListener('click',()=>scan(null,{nativeScan:true,sdFolder:true}));", "  $('sd').addEventListener('click',()=>{if(globalThis.OndaAndroid?.libraryStatus){dialog.close();globalThis.__ondaOpenLibraryFolders?.();return;}scan(null,{nativeScan:true,sdFolder:true});});")
    s=once(s,"  $('sd').hidden=!nativeFolders;", "  $('sd').hidden=!nativeFolders;\n  if(globalThis.OndaAndroid?.libraryStatus){$('sd').textContent='Adicionar pasta à biblioteca';$('hint').textContent='Para manter suas pastas sincronizadas no aparelho ou no SD, use Adicionar pasta à biblioteca. A busca manual em Music e Download e a seleção de arquivos continuam disponíveis.';}")
    p.write_text(s)
