"""Android Alpha 10 UI and truthful audio labels; applied after the storage patch.

The website is the shared baseline only. All changes here stay in the APK.
"""
from pathlib import Path
import re

def patch(web: Path):
    p=web/'index.html';s=p.read_text()
    s=s.replace('<link rel="stylesheet" href="music-discovery.css">','<link rel="stylesheet" href="music-discovery.css">\n  <link rel="stylesheet" href="android-shell.css">')
    s=s.replace('<symbol id="i-home"','<symbol id="i-wave-notes" viewBox="0 0 32 32"><path d="M2 19c3-11 6-11 9 0s6 11 9 0 5-11 8-5"/><path d="M12 10V4l6-1v6"/><ellipse cx="10" cy="10" rx="2" ry="1.5"/><ellipse cx="16" cy="9" rx="2" ry="1.5"/></symbol>\n    <symbol id="i-home"',1)
    # The existing screen was a hero plus an editable queue. Give the actual player
    # its own left-hand page and build a separate home from real listening history.
    a=s.index('        <section id="home-screen"');b=s.index('        <section id="files-screen"',a)
    s=s[:a]+'''        <section id="player-screen" class="app-screen" role="tabpanel" aria-labelledby="section-player" aria-hidden="true" tabindex="-1" hidden inert>
          <header class="player-page-heading"><span><span class="status-dot"></span> NO SEU RITMO</span><button class="icon-button" data-open-equalizer aria-label="Abrir equalizador"><svg><use href="#i-settings"/></svg></button></header>
          <section class="hero clean-player" aria-labelledby="hero-title">
            <div class="hero-art-wrap"><button class="hero-art-button" data-toggle-view aria-label="Abrir player completo" aria-expanded="false"><img class="hero-art" id="hero-art" src="assets/icon-512.png" alt="Onda Player"/><span class="cover-expand"><svg><use href="#i-expand"/></svg></span></button><span class="art-stamp" hidden></span></div>
            <div class="hero-content"><div class="hero-overline" hidden><span id="hero-eyebrow">SELECIONADA PARA VOCÊ</span></div><div class="now-title-row"><h2 id="hero-title">Seu próximo play</h2><button class="circle-button hero-like" id="hero-like" aria-label="Adicionar às favoritas" aria-pressed="false"><svg><use href="#i-heart"/></svg></button></div><p class="hero-artist" id="hero-artist">Escolha uma música em Minha Biblioteca.</p><p id="hero-description" hidden></p><button class="quality-summary" data-track-info aria-label="Ver formato e informações da faixa"><span data-current-format>Áudio local</span><svg><use href="#i-info"/></svg></button>
              <div class="home-timeline seek-row" data-no-section-swipe><span data-current-time>0:00</span><input class="range" data-seek type="range" min="0" max="100" value="0" step="0.1" aria-label="Posição da música"><span data-duration>–:––</span></div>
              <div class="hero-actions" data-no-section-swipe><button class="icon-button mode-button" data-shuffle-toggle aria-label="Ativar reprodução aleatória" aria-pressed="false"><svg><use href="#i-shuffle"/></svg></button><button class="icon-button" data-previous aria-label="Faixa anterior"><svg><use href="#i-prev"/></svg></button><button class="primary-button" id="hero-play" aria-label="Reproduzir"><svg><use href="#i-play"/></svg><span>Ouvir agora</span></button><button class="icon-button" data-next aria-label="Próxima faixa"><svg><use href="#i-next"/></svg></button><button class="icon-button mode-button" data-repeat-toggle aria-label="Ativar repetição" aria-pressed="false"><svg><use href="#i-repeat"/></svg><small data-repeat-one hidden>1</small></button></div><p id="hero-footnote" hidden></p>
            </div>
          </section>
          <footer class="focus-footer"><button id="focus-queue"><svg><use href="#i-queue"/></svg><span><small>REPRODUZINDO A PARTIR DE</small><strong id="focus-context">Minha Biblioteca</strong></span><em id="focus-queue-count">Ver fila</em></button><button class="icon-button" data-volume-popup aria-label="Ajustar volume"><svg><use href="#i-volume"/></svg></button></footer>
        </section>
        <section id="home-screen" class="app-screen" role="tabpanel" aria-labelledby="section-home" tabindex="-1">
          <header class="home-heading"><div><p class="eyebrow">SUA FREQUÊNCIA</p><h1>Início<span>.</span></h1></div><button id="home-search" class="icon-button" aria-label="Buscar na biblioteca"><svg><use href="#i-search"/></svg></button></header>
          <div class="home-personal-heading"><p id="home-personal-summary">Seu som tem um lugar aqui.</p><button id="home-preferences" class="subtle-button">Personalizar <svg><use href="#i-settings"/></svg></button></div>
          <div class="home-highlights"><div id="home-favorite-playlist"></div><div id="home-favorite-artist"></div></div>
          <section class="recent-section" aria-labelledby="home-recent-title"><div class="home-section-heading"><div><h2 id="home-recent-title">Últimas tocadas</h2><p id="home-history-summary"></p></div><button class="subtle-button" id="home-history-more" hidden>Ver todas <svg><use href="#i-arrow"/></svg></button></div><div class="recent-grid" id="home-recent"></div><div class="home-history-empty" id="home-history-empty"><span class="history-wave"><svg><use href="#i-wave-notes"/></svg></span><h3>O próximo play é seu.</h3><p>As músicas que você ouvir aparecem aqui.</p><button class="subtle-button" data-section="files">Explorar Minha Biblioteca <svg><use href="#i-arrow"/></svg></button></div></section>
        </section>
''' +s[b:]
    a=s.index('      <nav class="section-navigation"');b=s.index('</nav>',a)+len('</nav>')
    s=s[:a]+s[b:]
    navigation='''<nav class="section-navigation" role="tablist" aria-label="Telas do Onda"><button id="section-player" data-section="player" role="tab" aria-controls="player-screen" aria-selected="false" tabindex="-1"><svg viewBox="0 0 32 32"><use href="#i-wave-notes"/></svg><span>Player</span></button><button id="section-home" class="active" data-section="home" role="tab" aria-controls="home-screen" aria-selected="true"><svg><use href="#i-home"/></svg><span>Início</span></button><button id="section-files" data-section="files" role="tab" aria-controls="files-screen" aria-selected="false" tabindex="-1"><svg><use href="#i-library"/></svg><span>Minha Biblioteca</span></button></nav>'''
    s=s.replace('  <footer class="player"','  <div class="bottom-dock">\n  <footer class="player"',1)
    s=s.replace('  <div class="collapsed-player"','  '+navigation+'\n  </div>\n\n  <div class="collapsed-player"',1)
    # A playlist becomes a page, with its own heading, actions and search. All
    # existing playlist editing and track IDs continue to use the same controller.
    s=s.replace('<section class="playlist-detail"','<section class="playlist-detail"',1)
    s=s.replace('<button class="playlist-back" id="playlist-back"><svg><use href="#i-prev"/></svg> Suas playlists</button>', '<div class="playlist-page-toolbar"><button class="playlist-back" id="playlist-back" aria-label="Voltar para suas playlists"><svg><use href="#i-arrow"/></svg></button><span>PLAYLIST</span><button class="icon-button" id="playlist-search-toggle" aria-label="Buscar nesta playlist"><svg><use href="#i-search"/></svg></button></div><label class="playlist-search" id="playlist-search-field" hidden><svg><use href="#i-search"/></svg><input type="search" id="playlist-search" placeholder="Buscar nesta playlist" aria-label="Buscar músicas nesta playlist"><button id="playlist-search-close" class="icon-button" aria-label="Fechar busca na playlist"><svg><use href="#i-close"/></svg></button></label>',1)
    s=s.replace('<p class="eyebrow">SUA SELEÇÃO</p><h3 id="playlist-detail-name"></h3><p id="playlist-detail-count"></p>', '<p class="eyebrow">FEITA POR VOCÊ</p><h3 id="playlist-detail-name"></h3><p id="playlist-detail-count"></p><p id="playlist-duration" class="playlist-duration"></p>',1)
    s=s.replace('<svg><use href="#i-play"/></svg> Ouvir playlist</button><button class="subtle-button" id="edit-playlist">','<svg><use href="#i-play"/></svg> Reproduzir</button><button class="subtle-button" id="playlist-shuffle"><svg><use href="#i-shuffle"/></svg> Aleatório</button></div><div class="playlist-secondary-actions"><button class="subtle-button" id="edit-playlist">',1)
    s=s.replace('<svg><use href="#i-edit"/></svg> Editar</button></div></div></div></section>', '<svg><use href="#i-edit"/></svg> Editar</button><button class="subtle-button" id="playlist-pin" aria-pressed="false"><svg><use href="#i-heart"/></svg><span>Fixar no início</span></button></div></div></div></section>',1)
    s=s.replace('<option value="dark">Clássico escuro</option>', '<option value="dark">Clássico escuro</option>')
    # The label in the shared source may change; anchor to the stable option value.
    s=re.sub(r'(<option value="dark">[^<]*</option>)',r'\1<option value="amoled">AMOLED · Preto</option>',s,count=1)
    s=s.replace('Seus arquivos','Minha Biblioteca').replace('Sua biblioteca','Minha Biblioteca')
    s=s.replace('Importadas <span','No aparelho <span')
    s=s.replace('Importar arquivos','Adicionar músicas').replace('Arraste seus arquivos ou clique para importar','Escolha vários arquivos originais pelo Android')
    s=s.replace('Importe músicas e vídeos do seu aparelho. Os arquivos ficam salvos apenas neste aplicativo, sem envio para um servidor. Limpar os dados do site remove os arquivos importados.','O ONDA reproduz os arquivos originais do aparelho e do cartão. Guarda os vínculos, as informações e pequenas capas, sem criar um backup das músicas.')
    s=s.replace('O início reúne seu player e sua playlist principal. Deslize para acessar Minha Biblioteca ou use os botões de navegação. Fora do início, o mini-player acompanha a mesma reprodução.', 'A onda abre o player; a casinha abre o início com suas últimas tocadas. Minha Biblioteca reúne suas músicas, álbuns e playlists. O mini-player acompanha a reprodução nas outras páginas.')
    extra='''
  <dialog id="home-preferences-dialog" aria-labelledby="home-preferences-title"><div class="dialog-heading"><h2 id="home-preferences-title">Seu início.</h2><button class="icon-button" data-close-dialog="home-preferences-dialog" aria-label="Fechar personalização"><svg><use href="#i-close"/></svg></button></div><p>Deixe por perto a playlist e o artista que você mais curte.</p><label class="preference-field">Playlist preferida<select id="home-playlist-select"></select></label><label class="preference-field">Artista preferido<select id="home-artist-select"></select></label><div class="dialog-actions"><button class="primary-button" id="home-preferences-save">Salvar escolhas</button></div></dialog>
  <dialog id="history-dialog" aria-labelledby="history-title"><div class="dialog-heading"><h2 id="history-title">Últimas tocadas</h2><button class="icon-button" data-close-dialog="history-dialog" aria-label="Fechar histórico"><svg><use href="#i-close"/></svg></button></div><div id="history-list" class="history-list"></div></dialog>
  <dialog id="track-info-dialog" aria-labelledby="track-info-title"><div class="dialog-heading"><h2 id="track-info-title">Informações da faixa</h2><button class="icon-button" data-close-dialog="track-info-dialog" aria-label="Fechar informações"><svg><use href="#i-close"/></svg></button></div><dl id="track-info-fields"></dl><p class="dialog-footnote">A leitura do formato não converte nem modifica seu arquivo.</p></dialog>
'''
    s=s.replace('  <script type="module" src="app.js"></script>',extra+'  <script type="module" src="app.js"></script>')
    # Clean up the full-screen player without replacing its media element.
    s=s.replace('<span>onda.</span><small>AGORA É O SEU MOMENTO</small>', '<span>Tocando agora</span><small>AGORA É O SEU MOMENTO</small>',1)
    s=s.replace('<button class="back-to-library" id="back-to-library"><svg><use href="#i-collapse"/></svg>', '<button class="back-to-library" id="back-to-library"><svg><use href="#i-down"/></svg>',1)
    s=s.replace('<span class="format-badge" id="expanded-format">MP3</span>', '<button type="button" class="quality-summary" data-track-info><span class="format-badge" id="expanded-format">Áudio</span><svg><use href="#i-info"/></svg></button>',1)
    like='<button class="expanded-like circle-button" id="expanded-like" aria-label="Adicionar às favoritas" aria-pressed="false"><svg><use href="#i-heart"/></svg></button>'
    s=s.replace(like,'',1).replace('<h2 id="expanded-title" data-player-drag>Órbita</h2>', '<div class="now-title-row"><h2 id="expanded-title" data-player-drag>Órbita</h2>'+like+'</div>',1)
    footer='<div class="expanded-bottom-tools"><button data-player-page="queue"><svg><use href="#i-queue"/></svg><span>A seguir</span></button><button data-volume-popup aria-label="Ajustar volume"><svg><use href="#i-volume"/></svg><span>Volume</span></button><button data-open-equalizer aria-label="Abrir equalizador"><svg><use href="#i-settings"/></svg><span>Equalizador</span></button></div>'
    s=s.replace('<p class="expanded-hint"',footer+'<p class="expanded-hint"',1)
    p.write_text(s)

    p=web/'app.js';s=p.read_text()
    s="import {setupAndroidShell} from './android-shell.js';\nimport {mergeNativeFormat} from './android-format.js';\n"+s
    s=s.replace('let playlists=null,','let homeShell=null;\nlet playlists=null,',1)
    s=s.replace('const trackOverrides={};',"for(const track of demos)Object.assign(track,{format:'MP3',mime:'audio/mpeg',kind:'audio'});\nconst trackOverrides={};",1)
    a=s.index('function renderHome() {');b=s.index('function commitQueue(',a)
    s=s[:a]+"function renderHome() {homeShell?.render();}\n\n"+s[b:]
    s=s.replace("setupQueueView($('home-track-list'),{...queueOptions,getIds:upcomingQueueIds}),",'')
    a=s.index("  $('home-manage-playlists').addEventListener");b=s.index("  document.body.classList.remove('compact-view')",a)
    s=s[:a]+s[b:]
    s=s.replace("panels:{home:$('home-screen'),files:$('files-screen')},buttons:[...document.querySelectorAll('[data-section]')]", "panels:{player:$('player-screen'),home:$('home-screen'),files:$('files-screen')},buttons:[...document.querySelectorAll('button[data-section]')]")
    s=s.replace("section==='home' ? 'Início' : 'Seus arquivos'", "({player:'Player',home:'Início',files:'Minha Biblioteca'})[section]")
    s=s.replace("state.theme==='light'?'#f5f7f1':'#101210'", "state.theme==='light'?'#f5f7f1':state.theme==='amoled'?'#000000':'#101210'")
    s=s.replace("'Áudio' : track.format || 'MP3'", "'Áudio' : track.format || 'Áudio'")
    s=s.replace("track.format || 'MP3';", "track.format || 'Áudio';")
    s=s.replace("const background=[...document.querySelectorAll('.sidebar,.topbar,.page-heading,.section-navigation,#navigation-swipe')];", "const background=[...document.querySelectorAll('.sidebar,.topbar,.page-heading,.bottom-dock,#navigation-swipe')];")
    s=s.replace("state.section==='home' ? $('hero-play') : $('section-files')", "state.section==='player' ? $('hero-play') : $('section-'+state.section)")
    # Native inspection is asynchronous and never resets the service or changes a
    # track's title, artist, artwork, favorite, queue, or playlist membership.
    s+='''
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
'''
    # Preserve verified technical metadata when reading legacy FLAC tags.
    s=s.replace("Object.assign(record,supplementTags(record,await readTags(record.file)));", "const tags=await readTags(record.file);Object.assign(record,supplementTags(record,tags));if(tags.format==='FLAC')Object.assign(record,mergeNativeFormat(record,{...tags,formatVerified:true,nativeFormatVersion:1}));")
    # Dedicated playlist page state lives in the existing library controller.
    s=s.replace("  $('playlist-grid').hidden=!playlistOverview;", """  $('playlist-grid').hidden=!playlistOverview;
  $('files-screen').classList.toggle('is-playlist-page',!!playlistMode&&!!playlistView?.selected);
  if(playlistMode&&playlistView?.selected){
    const record=playlistView.selected,ids=new Set(record.trackIds),seconds=state.tracks.filter(t=>ids.has(t.id)).reduce((n,t)=>n+(Number(t.duration)||0),0);
    const minutes=Math.round(seconds/60);$('playlist-duration').textContent=minutes>=60?`${Math.floor(minutes/60)} h ${minutes%60} min`:`${minutes} min`;
    $('playlist-shuffle').disabled=!record.trackIds.length;
    const pinned=state.homePlaylistId===record.id;$('playlist-pin').setAttribute('aria-pressed',String(pinned));$('playlist-pin').classList.toggle('liked',pinned);$('playlist-pin').querySelector('span').textContent=pinned?'Fixada no início':'Fixar no início';
  }""")
    s=s.replace("  $('repeat-one').hidden = state.repeat !== 'one';", """  $('repeat-one').hidden = state.repeat !== 'one';
  for(const button of document.querySelectorAll('[data-shuffle-toggle]')){button.classList.toggle('active',state.shuffle);button.setAttribute('aria-pressed',String(state.shuffle));button.setAttribute('aria-label',`${state.shuffle?'Desativar':'Ativar'} reprodução aleatória`);}
  for(const button of document.querySelectorAll('[data-repeat-toggle]')){button.classList.toggle('active',state.repeat!=='off');button.setAttribute('aria-pressed',String(state.repeat!=='off'));button.setAttribute('aria-label',{off:'Repetição desativada. Ativar repetir fila',all:'Repetindo fila. Ativar repetir música',one:'Repetindo esta música. Desativar repetição'}[state.repeat]);}
  for(const label of document.querySelectorAll('[data-repeat-one]'))label.hidden=state.repeat!=='one';""")
    s=s.replace('updateFavorites(); updateProgress(); updatePlaying(); renderQueue();', 'updateFavorites(); updateProgress(); updatePlaying(); renderQueue(); updatePlayerBar();')
    s=s.replace("buttons:[...document.querySelectorAll('[data-player-page]')],motionEnabled:motionAllowed}","buttons:[...document.querySelectorAll('[data-player-page]')],motionEnabled:motionAllowed,onChange:page=>{$('expanded-player').dataset.page=page;}}")
    s=s.replace("  logoGreeting.greet();\n  let lastGreeting", """  homeShell=setupAndroidShell({getTracks:()=>state.tracks,getPlaylists:()=>playlists.records,getPreferredPlaylist:()=>state.homePlaylistId,setPreferredPlaylist:id=>{state.homePlaylistId=id;saveSettings();},cover:record=>playlists.cover(record),current,media:audio,escape,icon,notify:toast,
    play:ids=>chooseTrack(ids[0],ids,false,{allowDemos:true}),
    openPlaylist:id=>{playlists.select(id);state.query='';$('search').value='';$('playlist-search').value='';setFilter('playlists',true);},
    openArtist:name=>{state.query=name;$('search').value=name;setFilter('all',true);}
  });
  $('home-search').addEventListener('click',focusSearch);
  $('playlist-shuffle').addEventListener('click',()=>{const record=playlists.active;if(!record?.trackIds.length)return;const ids=shuffleArray(record.trackIds);state.shuffle=true;state.baseQueue=[...record.trackIds];state.queue=ids;updateModes();chooseTrack(ids[0],null,false);});
  $('playlist-pin').addEventListener('click',()=>{if(!playlists.active)return;state.homePlaylistId=state.homePlaylistId===playlists.active.id?'@queue':playlists.active.id;saveSettings();renderLibrary();});
  $('playlist-search-toggle').addEventListener('click',()=>{$('playlist-search-field').hidden=false;$('playlist-search').focus();});
  $('playlist-search').addEventListener('input',event=>{state.query=event.target.value;$('search').value=state.query;renderLibrary();});
  $('playlist-search-close').addEventListener('click',()=>{$('playlist-search-field').hidden=true;$('playlist-search').value='';state.query='';$('search').value='';renderLibrary();$('playlist-search-toggle').focus();});
  for(const button of document.querySelectorAll('[data-open-equalizer]'))button.addEventListener('click',()=>$('equalizer-dialog').showModal());
  for(const button of document.querySelectorAll('[data-shuffle-toggle]'))button.addEventListener('click',()=>$('shuffle').click());
  for(const button of document.querySelectorAll('[data-repeat-toggle]'))button.addEventListener('click',()=>$('repeat').click());
  for(const button of document.querySelectorAll('[data-volume-popup]'))button.addEventListener('click',()=>setVolumePopover($('volume-popover').hidden));
  $('focus-queue').addEventListener('click',()=>setQueueOpen(true));
  globalThis.__ondaNavigateBack=()=>{if(state.section==='files'&&state.filter==='playlists'&&playlists.active){playlists.select(null);state.query='';$('search').value='';renderLibrary();window.scrollTo({top:0,behavior:'instant'});return true;}if(state.section!=='home'){navigation.show('home');return true;}return false;};
  logoGreeting.greet();
  let lastGreeting""",1)
    s=s.replace("!event.target.closest('#volume-popover,#volume-toggle')", "!event.target.closest('#volume-popover,#volume-toggle,[data-volume-popup]')")
    a=s.index('function focusSearch() {');b=s.index('function requestRemoveTrack(',a)
    s=s[:a]+'''function focusSearch() {
  if(state.expanded)setExpanded(false,{focus:false,animate:false});
  state.query='';$('search').value='';setFilter('all');
  $('library').scrollIntoView({behavior:motionAllowed()?'smooth':'instant',block:'start'});
  $('search').focus({preventScroll:true});
}

'''+s[b:]
    s=s.replace("$('media-problem-text').textContent=message;", "$('media-problem-text').textContent=message;\n  if(!state.expanded)toast(message,7000);")
    s=s.replace('Seus arquivos','Minha Biblioteca').replace('Sua biblioteca','Minha Biblioteca').replace('deste navegador','do ONDA')
    p.write_text(s)

    p=web/'navigation.js';s=p.read_text().replace("sectionOrder=['home','files']", "sectionOrder=['player','home','files']").replace("section!=='home'", "section!=='player'");p.write_text(s)
    p=web/'appearance.js';s=p.read_text().replace("theme:value.theme==='light'?'light':'dark'", "theme:['light','amoled'].includes(value.theme)?value.theme:'dark'");p.write_text(s)
    p=web/'appearance-init.js';s=p.read_text().replace("settings.theme==='light'?'light':'dark'", "['light','amoled'].includes(settings.theme)?settings.theme:'dark'");p.write_text(s)
    p=web/'playlist-ui.js';s=p.read_text()
    s=s.replace(" : ' · Feita por você'", " : ''")
    s=s.replace("return url ? `<img src=\"${escape(url)}\" alt=\"\">` : icon('logo');", """if(url)return `<img src="${escape(url)}" alt="">`;
    const art=record.trackIds.map(id=>getTracks().find(t=>t.id===id)?.artwork).filter(Boolean).filter((value,index,all)=>all.indexOf(value)===index).slice(0,4);
    return art.length>1?`<span class="playlist-mosaic">${Array.from({length:4},(_,i)=>`<img src="${escape(art[i%art.length])}" alt="" loading="lazy">`).join('')}</span>`:art.length?`<img src="${escape(art[0])}" alt="">`:icon('logo');""")
    p.write_text(s)
    p=web/'music-discovery.js';s=p.read_text()
    s=s.replace('allowVideos=false}={}){','allowVideos=false,detectedFormat=null}={}){',1)
    s=s.replace("  const info=mediaInfo(file);\n  return", "  if(detectedFormat)return !flacOnly||detectedFormat==='FLAC';\n  const info=mediaInfo(file);\n  return",1)
    s=s.replace("provider!=='document',allowVideos}","provider!=='document',allowVideos,detectedFormat:item.formatVerified?item.format:null}")
    s=s.replace("return {scan:(flacOnly,options)","return {inspect:(ids,options)=>request('inspectMusicFormats',[JSON.stringify(ids)],options),scan:(flacOnly,options)")
    p.write_text(s)
    p=web/'music-discovery-ui.js';s=p.read_text().replace('selection();return {dialog,','selection();return {dialog,inspectFormats:ids=>native.inspect(ids),');p.write_text(s)

if __name__=='__main__':
    patch(Path(__file__).resolve().parent/'app/src/main/assets/www')
