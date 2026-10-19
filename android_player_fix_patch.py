"""APK-only correction: one full player, settings page and bounded queues.

Applied after the Alpha 10 redesign, so sync_web.py reproduces the delivered UI.
"""
from pathlib import Path
import re


def replace_once(source, old, new):
    if source.count(old) != 1:
        raise ValueError(f'Expected one UI anchor: {old[:90]!r}')
    return source.replace(old, new, 1)


def patch(web: Path):
    p = web / 'index.html'
    s = p.read_text()
    s = replace_once(s, '<link rel="stylesheet" href="android-shell.css">', '<link rel="stylesheet" href="android-shell.css">\n  <link rel="stylesheet" href="android-player-layout.css">')
    settings = re.search(r'  <dialog id="settings-dialog".*?</dialog>', s, re.S)
    if not settings:
        raise ValueError('Settings controls missing')
    content = settings.group(0).split('>', 1)[1].rsplit('</dialog>', 1)[0]
    content = content.replace('data-close-dialog="settings-dialog"', 'data-section="home"')
    content = content.replace('Fechar configurações', 'Voltar ao início')
    content = content.replace('Seu ONDA.</h2>', 'Configurações<span>.</span></h2>')
    content = content.replace('Aparece em Minha Biblioteca e recolhe ao voltar ao início.', 'Acompanha a mesma reprodução no Início, na biblioteca e nas configurações.')
    content = content.replace('Deslize entre Início, arquivos e abas da biblioteca.', 'Deslize entre Configurações, Início e Minha Biblioteca.')
    s = s[:settings.start()] + s[settings.end():]
    start, end = s.index('        <section id="player-screen"'), s.index('        <section id="home-screen"')
    s = s[:start] + '''        <section id="settings-screen" class="app-screen" role="tabpanel" aria-labelledby="section-settings" aria-hidden="true" tabindex="-1" hidden inert>
          <div class="settings-content">''' + content + '''</div>
        </section>
''' + s[end:]
    s = replace_once(s, '<button id="section-player" data-section="player" role="tab" aria-controls="player-screen" aria-selected="false" tabindex="-1"><svg viewBox="0 0 32 32"><use href="#i-wave-notes"/></svg><span>Player</span></button>', '<button id="section-settings" data-section="settings" role="tab" aria-controls="settings-screen" aria-selected="false" tabindex="-1"><svg><use href="#i-settings"/></svg><span>Configurações</span></button>')
    s = s.replace('aria-haspopup="dialog" aria-controls="settings-dialog"', 'aria-controls="settings-screen"')
    s = s.replace('A onda abre o player; a casinha abre o início com suas últimas tocadas. Minha Biblioteca reúne suas músicas, álbuns e playlists. O mini-player acompanha a reprodução nas outras páginas.', 'O início reúne suas últimas tocadas. Toque na capa ou no nome da música no mini-player para abrir o player completo. Minha Biblioteca reúne músicas, álbuns e playlists; Configurações reúne os ajustes do app.')
    s = replace_once(s, '<div id="queue-list" class="editable-queue">', '<div id="queue-scroll" class="queue-scroll" tabindex="0" aria-label="Músicas da fila"><div id="queue-list" class="editable-queue">')
    s = replace_once(s, '<small>Adicione uma faixa em Minha Biblioteca.</small></div></aside>', '<small>Adicione uma faixa em Minha Biblioteca.</small></div></div></aside>')
    s = replace_once(s, 'id="expanded-queue-page" role="tabpanel"', 'id="expanded-queue-page" role="tabpanel" tabindex="0"')
    s = replace_once(s, '<span>Tocando agora</span><small>AGORA É O SEU MOMENTO</small>', '<span>onda.</span><span class="player-greeting" aria-label="O mundo pode esperar um pouco."><span id="player-greeting-text" aria-hidden="true">O mundo pode esperar um pouco.</span></span>')
    s = replace_once(s, '      <div class="media-stage" id="media-stage"', '      <div class="player-art-space" id="player-art-space"><div class="media-stage" id="media-stage"')
    s = replace_once(s, '      <div class="expanded-details">', '      </div><div class="expanded-details">')
    # Keep title/artist/quality in the same order as the requested clean player.
    tags = re.search(r'<div class="expanded-tags">.*?</div>', s)
    s = s[:tags.start()] + s[tags.end():]
    s = replace_once(s, '<p class="expanded-album"', tags.group(0) + '<p class="expanded-album"')
    p.write_text(s)

    p = web / 'app.js'
    s = p.read_text()
    s = "import {setupPlayerLayout} from './android-player-layout.js';\n" + s
    s = replace_once(s, 'let homeShell=null;', 'let homeShell=null,playerLayout=null;')
    s = s.replace("['hero-like','player-like','expanded-like']", "['player-like','expanded-like']")
    s = '\n'.join(line for line in s.split('\n') if not ("$('hero-play').innerHTML" in line or "$('hero-play').setAttribute" in line or "$('hero-eyebrow').textContent =" in line))
    a, b = s.index('function renderEmptyPlayer(){'), s.index('function updateProgress()', s.index('function renderEmptyPlayer(){'))
    s = s[:a] + '''function renderEmptyPlayer(){
  $('expanded-title').textContent='Seu próximo play';$('expanded-artist').textContent='Escolha uma música em Minha Biblioteca.';
  $('expanded-art').src='assets/icon-512.png';$('expanded-art').alt='Onda Player';
  $('expanded-play').disabled=true;$('play').disabled=true;
  document.querySelectorAll('[data-play-toggle]').forEach(button=>button.disabled=true);
  updatePlayerBar();renderQueue();
}

''' + s[b:]
    a, b = s.index("  $('hero-art').src ="), s.index("  if (!audio.nativeBacked && 'mediaSession' in navigator", s.index("  $('hero-art').src ="))
    s = s[:a] + '''  $('player-art').src=track.artwork;$('player-art').alt=`Capa de ${track.title}`;
  $('player-title').textContent=track.title;$('player-artist').textContent=track.artist;
''' + s[b:]
    s = s.replace("$('hero-play').disabled=false;", "$('play').disabled=false;")
    s = s.replace("$('hero-play').addEventListener('click',togglePlay);\n", '')
    s = s.replace("$('hero-like').addEventListener('click',()=>toggleFavorite(state.currentId));\n", '')
    s = replace_once(s, "state.section==='player' ? $('hero-play') : $('section-'+state.section)", "$('section-'+state.section)")
    s = replace_once(s, "  $('expanded-player').classList.toggle('is-expanded',state.expanded);", "  $('expanded-player').classList.toggle('is-expanded',state.expanded);\n  playerLayout?.setOpen(state.expanded);")
    s = replace_once(s, "  $('expanded-player').dataset.kind=video ? 'video' : 'audio';", "  $('expanded-player').dataset.kind=video ? 'video' : 'audio';\n  playerLayout?.refresh();")
    s = replace_once(s, "panels:{player:$('player-screen'),home:$('home-screen'),files:$('files-screen')}", "panels:{settings:$('settings-screen'),home:$('home-screen'),files:$('files-screen')}")
    s = s.replace("({player:'Player',home:'Início',files:'Minha Biblioteca'})", "({settings:'Configurações',home:'Início',files:'Minha Biblioteca'})")
    s = replace_once(s, "      state.section=section;document.body.dataset.section=section;", "      state.section=section;document.body.dataset.section=section;\n      if(section==='settings')updateSettingsPanel();")
    s = replace_once(s, "  $('settings-button').addEventListener('click',()=>{updateSettingsPanel();$('settings-dialog').showModal();});", "  $('settings-button').addEventListener('click',()=>navigation.show('settings',{focus:true}));")
    s = s.replace("$('settings-dialog').close();", '').replace("document.getElementById('settings-dialog').close();", '')
    s = replace_once(s, "  $('focus-queue').addEventListener('click',()=>setQueueOpen(true));\n", '')
    s = replace_once(s, "  logoGreeting.greet();\n  let lastGreeting", "  playerLayout=setupPlayerLayout({panel:$('expanded-player'),space:$('player-art-space'),stage:$('media-stage'),greeting:$('player-greeting-text'),motionEnabled:motionAllowed});\n  logoGreeting.greet();\n  let lastGreeting")
    s = replace_once(s, 'waveVisualizer?.refresh();if(state.animations)', 'playerLayout?.refreshMotion();waveVisualizer?.refresh();if(state.animations)')
    s = replace_once(s, 'updateSettingsPanel();logoGreeting.reset();waveVisualizer?.refresh();', 'updateSettingsPanel();logoGreeting.reset();playerLayout?.refreshMotion();waveVisualizer?.refresh();')
    # A rotation keeps an open queue and its scroll position; it is not dismissal.
    s = replace_once(s, " if($('queue-panel').classList.contains('open')) setQueueOpen(false);if(modeAnimation)", ' if(modeAnimation)')
    if 'hero-' in s or 'settings-dialog' in s or "$('focus-queue')" in s:
        raise ValueError('A retired player/settings reference remains')
    p.write_text(s)

    p = web / 'navigation.js'
    s = p.read_text().replace("sectionOrder=['player','home','files']", "sectionOrder=['settings','home','files']")
    s = replace_once(s, "return section!=='player' && !expanded && hasTrack;", 'return !expanded && hasTrack;')
    p.write_text(s)
