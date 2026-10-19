"""Alpha 11.1: clean header and a short, optional launch animation."""
from pathlib import Path
import re


def once(s,a,b):
    if s.count(a)!=1:raise ValueError('Launch anchor missing: '+a[:100])
    return s.replace(a,b,1)


def patch(web:Path):
    p=web/'index.html';s=p.read_text()
    s=once(s,'<button class="import-button" data-import aria-label="Importar músicas e vídeos"><svg><use href="#i-plus"/></svg><span>Adicionar músicas</span></button>','')
    s=once(s,'<button class="settings-button" id="settings-button" aria-label="Abrir configurações do ONDA" aria-controls="settings-screen"><svg><use href="#i-settings"/></svg></button>','')
    s=once(s,'<button id="home-search" class="icon-button" aria-label="Buscar na biblioteca"><svg><use href="#i-search"/></svg></button>','')
    s=once(s,'<button class="icon-button" data-section="home" aria-label="Voltar ao início"><svg><use href="#i-close"/></svg></button>','')
    s=once(s,'<link rel="stylesheet" href="android-queixo.css">','<link rel="stylesheet" href="android-queixo.css">\n  <link rel="stylesheet" href="android-launch.css">')
    # No new playback controls: the full surface just dismisses the visual welcome.
    intro='''<dialog id="launch-intro" aria-label="Boas-vindas ao Onda" aria-describedby="launch-message" hidden><button type="button" id="launch-enter" aria-label="Entrar no Onda"><span class="launch-brand"><svg viewBox="0 0 32 32" aria-hidden="true"><path d="M3 17c3-13 7-13 10 0s7 13 10 0 5-13 6-4"/></svg><span>onda.</span></span><svg class="launch-waves" viewBox="0 0 300 48" aria-hidden="true"><g><path d="M0 24Q25 0 50 24T100 24T150 24T200 24T250 24T300 24T350 24T400 24"/></g><g><path d="M-100 24Q-75 6 -50 24T0 24T50 24T100 24T150 24T200 24T250 24T300 24T350 24T400 24"/></g><g><path d="M0 24Q25 10 50 24T100 24T150 24T200 24T250 24T300 24T350 24T400 24"/></g></svg><span id="launch-message">Aperte o play. Desligue o resto.</span></button></dialog>'''
    s=once(s,'  <script type="module" src="app.js"></script>', '  '+intro+'\n  <script type="module" src="app.js"></script>')
    p.write_text(s)
    p=web/'app.js';s=p.read_text();s="import {setupLaunchIntro} from './android-launch.js';\n"+s
    s=once(s,"  $('settings-button').addEventListener('click',()=>navigation.show('settings',{focus:true}));\n",'')
    s=once(s,"  $('home-search').addEventListener('click',focusSearch);\n",'')
    s=once(s,'dbReady=restoreLibrary();',"setupLaunchIntro({dialog:$('launch-intro'),button:$('launch-enter'),motionEnabled:motionAllowed,systemMotion});\ndbReady=restoreLibrary();")
    p.write_text(s)
