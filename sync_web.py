#!/usr/bin/env python3
"""Reuse the current web interface with the existing native playback bridge."""
import argparse
from pathlib import Path
import shutil

parser=argparse.ArgumentParser()
parser.add_argument('--source',required=True,help='Diretório dist da versão web')
args=parser.parse_args()
source=Path(args.source).resolve()
root=Path(__file__).resolve().parent
web=root/'app/src/main/assets/www'
if not (source/'app.js').is_file():parser.error('app.js não encontrado na origem')
shutil.copytree(source,web,dirs_exist_ok=True)
legacy_glass=web/'liquid-glass.js'
if legacy_glass.exists() and not (source/'liquid-glass.js').exists():legacy_glass.unlink()
p=web/'app.js';s=p.read_text()
# Stage 2 additions must survive regeneration from the web source.
if "from './android-labs-audio.js'" not in s:
    s=s.replace("import {registerFade} from './android-labs-fade.js';", "import {registerFade} from './android-labs-fade.js';\nimport {registerAudioLab} from './android-labs-audio.js';")
    s=s.replace('  registerFade({labs,media:audio,notify:toast});','  registerAudioLab({labs,media:audio,notify:toast});\n  registerFade({labs,media:audio,notify:toast});')

s=s.replace("import {setupOffline} from './offline.js';","import {setupOffline} from './android-offline.js';\nimport {createNativeMedia} from './android-media.js';")
s=s.replace("const audio = $('audio');","const audio = createNativeMedia($('audio'));")
s=s.replace('function renderQueue() {','function renderQueue() {\n  audio.setQueue?.(state.queue.map(id=>state.tracks.find(t=>t.id===id)).filter(Boolean),state.repeat);')
s=s.replace('  audio.src = track.url;','  audio.setTrack?.(track);\n  audio.src = track.url;')
s=s.replace('        state.tracks.push(materialize(record));','        const recovered=materialize(record);\n        try { await audio.cacheTrack?.(recovered); } catch {}\n        state.tracks.push(recovered);')
s=s.replace('      const track = materialize(record);','      const track = materialize(record);\n      await audio.cacheTrack?.(track);')
s=s.replace('  URL.revokeObjectURL(track.url);','  audio.removeCachedTrack?.(track.id);\n  URL.revokeObjectURL(track.url);')
s=s.replace("'mediaSession' in navigator","!audio.nativeBacked && 'mediaSession' in navigator")
s=s.replace('waveVisualizer=setupWaveform', '''audio.onNativeTrack=(id,nativeState,restored)=>{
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
waveVisualizer=setupWaveform''')
s=s.replace('dbReady=restoreLibrary();',"""dbReady=restoreLibrary();
globalThis.__ondaOpenPlayer=async()=>{await dbReady;if(globalThis.OndaAndroid?.consumeOpenPlayer?.()&&current())setExpanded(true);};
dbReady.then(()=>{audio.restoreNativeSession?.();globalThis.__ondaOpenPlayer();});
for(const kind of ['compact','large'])document.getElementById('pin-widget-'+kind)?.addEventListener('click',()=>{
  if(!globalThis.OndaAndroid?.requestWidget?.(kind))toast('Na tela inicial do Android, abra Widgets e procure ONDA Player.',6500);
});""")
s=s.replace("import {EQ_FREQUENCIES,cleanEqualizer,frequencyLabel} from './equalizer.js';", "import {EQ_FREQUENCIES,cleanEqualizer,frequencyLabel} from './equalizer.js';\nimport {setupEqualizer} from './android-equalizer.js';")
start=s.index("  $('equalizer-bands').innerHTML=")
end=s.index("  $('settings-equalizer').addEventListener",start)
s=s[:start]+"  setupEqualizer({media:audio,initial:state.equalizer,onChange:value=>{state.equalizer=value;saveSettings();}});\n"+s[end:]
# Preserve Pro registration when syncing a source that already contains the Lab integration.
if "from './android-labs-audio-pro.js'" not in s:
    s=s.replace("import {registerAudioLab} from './android-labs-audio.js';", "import {registerAudioLab} from './android-labs-audio.js';\nimport {registerAudioLabPro} from './android-labs-audio-pro.js';")
    s=s.replace('  registerAudioLab({labs,media:audio,notify:toast});','  registerAudioLabPro({labs,media:audio,notify:toast});\n  registerAudioLab({labs,media:audio,notify:toast});')
p.write_text(s)
p=web/'equalizer.js';s=p.read_text().replace('future web/native ten-band processors','web/native ten-band processors').replace('enabled:false','enabled:value.enabled===true');p.write_text(s)
p=web/'audio-engine.js';s=p.read_text().replace('  function activate() {','  function activate() {\n    if(media.nativeBacked) return Promise.resolve(false);')
s=s.replace('context.createMediaElementSource(media)','context.createMediaElementSource(media.element || media)');p.write_text(s)
p=web/'index.html';s=p.read_text().replace('neste navegador','neste aplicativo').replace('deste navegador','deste aplicativo')
s=s.replace('Versão 1.9.1 · Como funciona e atalhos.','Android 0.14.15.2 · Base web 1.9.1.')
s=s.replace('  <link rel="stylesheet" href="player-pages.css">','  <link rel="stylesheet" href="player-pages.css">\n  <link rel="stylesheet" href="android-enhancements.css">')
s=s.replace('Transparência estática e leve, sem desfoque ou reflexos em movimento.','Transparência, bordas e reflexos estáticos. Sem movimento ou desfoque contínuo.')
s=s.replace('Em preparação · ainda não altera o áudio.','<span id="equalizer-summary">Desligado · toque para ajustar</span>')
s=s.replace('<p class="equalizer-note">Em preparação. Esta prévia ainda não altera o áudio.</p><div id="equalizer-bands" class="equalizer-bands" aria-label="Prévia das dez bandas do equalizador"></div><p class="equalizer-footnote">31 Hz a 16 kHz · ajustes independentes de graves, médios e agudos.</p>', '<div class="equalizer-toolbar"><label class="equalizer-toggle" for="equalizer-enabled"><strong>Ativar equalizador</strong><input id="equalizer-enabled" type="checkbox" role="switch"></label><label class="equalizer-presets" for="equalizer-preset">Perfil<select id="equalizer-preset"></select></label></div><p id="equalizer-status" role="status" aria-live="polite"></p><div id="equalizer-bands" class="equalizer-bands" aria-label="Dez bandas do equalizador, de 31 hertz a 16 quilohertz"></div><div class="equalizer-footer"><span id="equalizer-headroom">Margem automática: 0 dB</span><button id="equalizer-reset" type="button">Zerar bandas</button></div><p class="equalizer-footnote">31 Hz a 16 kHz · −12 a +12 dB. Ao reforçar frequências, o ONDA reduz o ganho de entrada para dar margem ao som. Seus ajustes ficam salvos e continuam em segundo plano.</p>')
s=s.replace('Depois da primeira preparação com conexão, o indicador “Pronto para offline” confirma que o ONDA pode abrir sem internet. Use o mesmo navegador onde importou seus arquivos. Você também pode adicioná-lo à tela inicial.','O player e as demonstrações vêm no APK. A biblioteca do aplicativo é independente da biblioteca do navegador. Desinstalar ou limpar os dados do aplicativo remove as importações.')
s=s.replace('A reprodução de áudio e vídeo depende dos codecs aceitos pelo navegador e pelo aparelho.','O áudio usa o reprodutor do Android. Os vídeos usam a interface do aplicativo. Os formatos dependem dos codecs do aparelho.')
s=s.replace('<div class="settings-section"><h3>Neste aparelho</h3>', '<div class="settings-section"><h3>Widgets na tela inicial</h3><p class="settings-intro">Controle a mesma reprodução sem abrir o app. Toque na capa do widget para voltar ao player.</p><button class="settings-link" id="pin-widget-compact"><span><strong>Adicionar compacto</strong><small>Uma faixa com nome, capa e controles · 4 × 1</small></span><svg><use href="#i-plus"/></svg></button><button class="settings-link" id="pin-widget-large"><span><strong>Adicionar capa e controles</strong><small>Mais espaço para a música · 4 × 2</small></span><svg><use href="#i-plus"/></svg></button></div><div class="settings-section"><h3>Neste aparelho</h3>')
p.write_text(s)
print('Interface web sincronizada com a reprodução nativa existente.')
from android_storage_patch import patch
patch(web)
from android_redesign_patch import patch as redesign
redesign(web)
from android_player_fix_patch import patch as fix_player
fix_player(web)

from android_library_engine_patch import patch as library_engine
library_engine(web)

from android_queixo_patch import patch as queixo
queixo(web)

from android_launch_patch import patch as launch
launch(web)
