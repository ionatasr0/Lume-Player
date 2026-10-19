"""One existing queue, a navigation-only queixo, and lightweight progress animation."""
from pathlib import Path
import re


def once(s,a,b):
    if s.count(a)!=1:raise ValueError('Queixo anchor missing: '+a[:100])
    return s.replace(a,b,1)


def patch(web:Path):
    p=web/'index.html';s=p.read_text()
    s=re.sub(r'    <nav class="expanded-page-tabs".*?</nav>\n','',s,flags=re.S)
    s=s.replace('role="tabpanel" aria-labelledby="expanded-tab-player"','role="region" aria-label="Música atual"')
    s=s.replace('role="tabpanel" tabindex="0" aria-labelledby="expanded-tab-queue"','role="region" tabindex="0" aria-labelledby="expanded-queue-title"')
    s=once(s,'<button data-player-page="queue"><svg><use href="#i-queue"/></svg><span>A seguir</span></button>','')
    s=re.sub(r'        <button class="player-page-hint".*?</button>', '''        <button type="button" class="player-queixo" id="player-queixo" data-player-page="queue" aria-controls="expanded-queue-page"><img alt="" hidden><span class="queixo-copy"><span class="queixo-label" data-queixo-label>FIM DA FILA</span><strong data-queixo-title hidden></strong><small data-queixo-artist hidden></small></span><svg aria-hidden="true"><use href="#i-queue"/></svg></button>''',s)
    a=s.index('<section class="expanded-queue-section"');b=s.index('<p class="queue-help">',a)
    s=s[:a]+'''<section class="expanded-queue-section" aria-labelledby="expanded-queue-title"><header class="next-music-header"><button type="button" id="queue-return-player" class="icon-button" data-player-page="player" aria-label="Voltar ao player"><svg><use href="#i-arrow"/></svg></button><div><h2 id="expanded-queue-title">Próximas músicas</h2><p><span id="expanded-queue-count">0</span> faixas na fila</p></div></header><div class="next-music-scroll" id="next-music-scroll" tabindex="0" aria-label="Faixas da fila">'''+s[b:]
    s=once(s,'Adicione suas músicas à fila para continuar ouvindo.</p></section>','Adicione suas músicas à fila para continuar ouvindo.</p></div></section>')
    # All existing queue entry points now navigate to this one page.
    s=re.sub(r'\s*<aside[^>]*id="queue-panel".*?</aside>','',s,flags=re.S)
    s=re.sub(r'\s*<div class="queue-backdrop" id="queue-backdrop" hidden></div>','',s)
    s=s.replace('No player completo, deslize para o lado ou toque em A seguir para ver a fila.','No player completo, toque no queixo PRÓXIMA FAIXA para abrir Próximas músicas.')
    s=once(s,'<link rel="stylesheet" href="android-library-engine.css">','<link rel="stylesheet" href="android-library-engine.css">\n  <link rel="stylesheet" href="android-queixo.css">')
    s=once(s,'<input class="range" data-seek type="range"','<span class="onda-progress" id="onda-progress" aria-hidden="true"><span class="onda-progress-fill"></span></span><input class="range" data-seek type="range"')
    p.write_text(s)
    p=web/'app.js';s=p.read_text()
    s=once(s,"import {setupPlayerPages} from './player-pages.js';","import {setupQueuePages,nextQueueTrack,renderQueixo} from './android-queue-pages.js';")
    s=once(s,'playerPages=setupPlayerPages(','playerPages=setupQueuePages(')
    s=s.replace("$('expanded-player').dataset.page=page;", "$('expanded-player').dataset.page=page;$('player-queixo').setAttribute('aria-expanded',String(page==='queue'));")
    s=once(s,"  $('queue-count').textContent=state.queue.length;$('expanded-queue-count').textContent=state.queue.length;", "  $('expanded-queue-count').textContent=state.queue.length;\n  renderQueixo($('player-queixo'),nextQueueTrack(state.queue,state.currentId,state.repeat,state.tracks));")
    s=once(s,"  $('queue-empty').hidden=state.queue.length>0;$('expanded-queue-empty').hidden=state.queue.length>0;", "  $('expanded-queue-empty').hidden=state.queue.length>0;")
    s=once(s,"queueViews=[setupQueueView($('queue-list'),{...queueOptions,getIds:()=>state.queue}),setupQueueView($('expanded-queue-list'),{...queueOptions,getIds:()=>state.queue})];", "queueViews=[setupQueueView($('expanded-queue-list'),{...queueOptions,getIds:()=>state.queue})];")
    s=once(s,"  $('expanded-eq').addEventListener('click',()=>$('equalizer-dialog').showModal());\n",'')
    a=s.index('function setQueueOpen(open) {');b=s.index('function probeMedia(',a)
    s=s[:a]+'''function queueIsOpen(){return state.expanded&&playerPages?.active==='queue';}
function setQueueOpen(open){
  if(open&&!state.expanded)setExpanded(true,{animate:false});
  playerPages?.show(open?'queue':'player',{focus:true});
  $('toggle-queue').setAttribute('aria-expanded',String(open));
}
globalThis.__ondaQueueBack=()=>{if(!queueIsOpen())return false;setQueueOpen(false);return true;};

'''+s[b:]
    s=s.replace("  if ($('queue-panel').classList.contains('open')) setQueueOpen(false);\n",'')
    s=re.sub(r"  \$\('queue-panel'\)\.inert=.*?\n  if\(\$\('queue-panel'\)\.inert\).*?\n",'',s)
    s=s.replace("$('queue-panel').classList.contains('open')",'queueIsOpen()')
    s=s.replace("$('queue-close').addEventListener('click',()=>setQueueOpen(false));\n",'').replace("$('queue-backdrop').addEventListener('click',()=>setQueueOpen(false));\n",'')
    a=s.index("  if (queueIsOpen() && event.key==='Tab') {");b=s.index("  if(document.querySelector('dialog[open]')",a)
    s=s[:a]+s[b:]
    # Keyboard focus stays on the visible player/queue or its open dialog.
    anchor="  if(document.querySelector('dialog[open]') || event.ctrlKey"
    s=once(s,anchor,"  if(state.expanded&&event.key==='Tab'&&!document.querySelector('dialog[open]')){\n    const container=queueIsOpen()?$('expanded-queue-page'):$('expanded-player');\n    const targets=[...container.querySelectorAll('button:not([disabled]),input:not([disabled]),[tabindex=\"0\"]')].filter(e=>e.offsetParent!==null&&!e.closest('[inert]'));\n    if(event.shiftKey&&document.activeElement===targets[0]){event.preventDefault();targets.at(-1)?.focus();}\n    else if(!event.shiftKey&&document.activeElement===targets.at(-1)){event.preventDefault();targets[0]?.focus();}\n  }\n"+anchor)
    # The real range remains the input hit area. Its decorative fill never receives input.
    s=once(s,"  $('seek').value = percent;", "  $('onda-progress').style.setProperty('--progress',`${percent}%`);\n  $('seek').value = percent;")
    s=once(s,"  document.body.classList.toggle('is-playing', playing);", "  document.body.classList.toggle('is-playing', playing);\n  renderQueixo($('player-queixo'),nextQueueTrack(state.queue,state.currentId,state.repeat,state.tracks));")
    # Repeat changes can change the actual next selection while the current song stays playing.
    a=s.index('function updateModes()');b=s.index('\nfunction ',a+1)
    s=s[:b]+"\n"+s[b:] if False else s
    s=once(s,'function updateModes() {',"function updateModes() {\n  renderQueixo($('player-queixo'),nextQueueTrack(state.queue,state.currentId,state.repeat,state.tracks));")
    if 'queue-panel' in s or 'expanded-eq' in s:raise ValueError('Retired queue reference remains')
    p.write_text(s)
