import {proConfig} from './audio-lab-pro-config.js';
export function decodePreset(raw){
  if(typeof raw!=='string'||raw.length>20000)throw new Error('JSON muito grande.');
  const value=JSON.parse(raw);
  if(value.format!=='onda-audio-lab-preset'||value.version!==1||!value.settings||value.settings.pro!==true)throw new Error('Formato de preset incompatível.');
  if((value.settings.version??1)>3)throw new Error('Preset de versão futura.');
  return value;
}
export function mountPresets({host,media,getConfig,apply,flush,notify}){
  if(typeof media.audioLabPresets!=='function'){host.textContent='Presets pessoais disponíveis no Android atualizado.';return;}
  host.innerHTML=`<strong>Meus presets</strong><label class="pro-field"><span>Nome</span><input data-preset-name maxlength="40" placeholder="Meu som"></label>
    <button type="button" data-preset-save>Guardar ajustes atuais</button><label class="pro-field"><span>Presets no aparelho</span><select data-preset-list aria-label="Preset salvo"></select></label>
    <div class="pro-ab-save"><button type="button" data-preset-load>Aplicar</button><button type="button" data-preset-delete>Excluir selecionado</button></div>
    <details><summary>Importar ou exportar JSON</summary><label class="pro-field"><span>JSON do preset</span><textarea data-preset-json rows="5" maxlength="20000" spellcheck="false"></textarea></label>
    <div class="pro-ab-save"><button type="button" data-preset-export>Gerar JSON</button><button type="button" data-preset-import>Importar e guardar</button></div><small>Importar guarda o preset; aplicar preserva o estado ligado/desligado do Pro.</small></details>`;
  const $=s=>host.querySelector(s);let presets=[];
  function call(op,payload={}){const result=media.audioLabPresets(op,payload);if(result.error)throw new Error(result.error);presets=result.presets||[];refresh();}
  function refresh(){const select=$('[data-preset-list]'),selected=select.value;select.replaceChildren();
    for(const preset of presets){const option=document.createElement('option');option.value=preset.id;option.textContent=preset.name;select.append(option);}if(presets.some(p=>p.id===selected))select.value=selected;
    for(const key of ['load','delete'])$(`[data-preset-${key}]`).disabled=!presets.length;
  }
  function selected(){return presets.find(p=>p.id===$('[data-preset-list]').value);}
  const safe=fn=>()=>{try{fn();}catch(e){notify(e.message||'Falha no preset.');}};
  $('[data-preset-save]').onclick=safe(()=>{flush();call('save',{name:$('[data-preset-name]').value,settings:getConfig()});notify('Preset guardado.');});
  $('[data-preset-load]').onclick=safe(()=>{const value=selected();if(value)apply({...proConfig(value.settings),enabled:getConfig().enabled});});
  $('[data-preset-delete]').onclick=safe(()=>{if(selected())call('delete',{id:selected().id});});
  $('[data-preset-export]').onclick=safe(()=>{$('[data-preset-json]').value=JSON.stringify({format:'onda-audio-lab-preset',version:1,name:$('[data-preset-name]').value.trim()||'Meu som',settings:{...getConfig(),enabled:false}},null,2);});
  $('[data-preset-import]').onclick=safe(()=>{const value=decodePreset($('[data-preset-json]').value);call('save',{name:value.name,settings:value.settings});notify('Preset importado e guardado.');});
  safe(()=>call('list'))();
}
