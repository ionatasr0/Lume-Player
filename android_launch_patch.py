"""Legacy web sync: preserve header cleanup without inserting an introduction."""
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
    p.write_text(s)
    p=web/'app.js';s=p.read_text()
    s=s.replace("  $('settings-button').addEventListener('click',()=>navigation.show('settings',{focus:true}));\n",'')
    s=s.replace("  $('home-search').addEventListener('click',focusSearch);\n",'')
    p.write_text(s)
