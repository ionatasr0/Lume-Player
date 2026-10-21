import {onlineTracks,CATALOG_PLACEHOLDER,requestCatalog} from './online-catalog.js';

export function setupOnlineCatalog({root,play,enqueue,escape,icon,notify,request=requestCatalog}){
  const find=selector=>root.querySelector(selector),results=find('[data-online-results]'),status=find('[data-online-status]');
  const form=find('form'),input=find('input'),kind=find('select'),back=find('[data-online-back]');
  const previous=find('[data-online-previous]'),next=find('[data-online-next]'),retry=find('[data-online-retry]');
  const history=[];let current=null,controller=null,version=0,last=null;
  const streams=onlineTracks();
  find('[data-online-streams]').innerHTML=streams.map(t=>`<article class="online-stream"><img src="${t.artwork}" alt="Capa ilustrativa Onda"/><div><strong>${escape(t.title)}</strong><p>${escape(t.artist)}</p><small>Paul Pitman / Musopen · Domínio público</small><div class="online-actions"><button class="primary-button" type="button" data-online-play="${t.id}">${icon('play')} Ouvir</button><button class="subtle-button" type="button" data-online-enqueue="${t.id}">${icon('queue')} Fila</button><button class="subtle-button" type="button" data-online-source="${t.id}">Fonte</button></div></div></article>`).join('');
  function openSource(url){
    if(globalThis.OndaAndroid?.openCatalogSource)globalThis.OndaAndroid.openCatalogSource(url);
    else notify(url,10000);
  }
  async function load(value,{push=true}={}){
    if(push&&current)history.push(current);
    current={...value};last=null;controller?.abort();controller=new AbortController();const token=++version;
    results.replaceChildren();status.textContent='Buscando no MusicBrainz…';results.setAttribute('aria-busy','true');
    back.hidden=!history.length;previous.hidden=true;next.hidden=true;retry.hidden=true;
    try{
      const data=await request(value,{signal:controller.signal});if(token!==version)return;
      last=data;
      status.textContent=data.rows.length?`${data.rows.length} resultados nesta página · ${data.count} no catálogo. Áudio não incluído.`:'Nenhum resultado encontrado.';
      results.innerHTML=data.rows.map((row,i)=>`<article class="online-result"><img src="${CATALOG_PLACEHOLDER}" alt=""/><div><button type="button" class="online-title" data-online-detail="${i}">${escape(row.title)}</button><p>${escape(row.artist)}${row.date?' · '+escape(row.date):''}</p><small>${({'artist':'Artista','release-group':'Álbum','release':'Edição','recording':'Música'})[row.kind]} · somente metadados · capa ilustrativa</small></div><button type="button" class="icon-button" data-online-detail="${i}" aria-label="Abrir ${escape(row.title)}">${icon('arrow')}</button></article>`).join('');
      const paged=['search','artist','album'].includes(value.op),offset=Number(value.offset)||0;
      previous.hidden=!paged||offset===0;next.hidden=!paged||offset+20>=data.count||offset>=1000;
    }catch(error){if(token===version&&error.name!=='AbortError'){status.textContent=error.message||'Sem conexão com o catálogo. Confira a internet.';retry.hidden=false;}}
    finally{if(token===version)results.setAttribute('aria-busy','false');}
  }
  form.addEventListener('submit',event=>{event.preventDefault();const q=input.value.trim();if(q.length<2){status.textContent='Digite pelo menos 2 caracteres.';input.focus();return;}history.length=0;load({op:'search',kind:kind.value,q,offset:0},{push:false});});
  kind.addEventListener('change',()=>{if(input.value.trim().length>=2)form.requestSubmit();});
  back.addEventListener('click',()=>{const value=history.pop();if(value)load(value,{push:false});});
  previous.addEventListener('click',()=>load({...current,offset:Math.max(0,Number(current.offset)-20)},{push:false}));
  next.addEventListener('click',()=>load({...current,offset:(Number(current.offset)||0)+20},{push:false}));
  retry.addEventListener('click',()=>{if(current)load(current,{push:false});});
  root.addEventListener('click',event=>{
    const p=event.target.closest('[data-online-play]'),q=event.target.closest('[data-online-enqueue]'),s=event.target.closest('[data-online-source]'),d=event.target.closest('[data-online-detail]');
    if(p)play(p.dataset.onlinePlay);else if(q)enqueue(q.dataset.onlineEnqueue);else if(s)openSource(streams.find(t=>t.id===s.dataset.onlineSource)?.sourcePage);
    else if(d&&last){const row=last.rows[Number(d.dataset.onlineDetail)];if(!row)return;load({op:({'artist':'artist','release-group':'album','release':'release','recording':'recording'})[row.kind],id:row.id,offset:0});}
  });
  const offline=()=>{if(current){controller?.abort();++version;results.setAttribute('aria-busy','false');status.textContent='Sem internet. Sua biblioteca local continua disponível.';retry.hidden=false;}};
  root.ownerDocument.defaultView.addEventListener('offline',offline);
  return {back(){const value=history.pop();if(!value)return false;load(value,{push:false});return true;}};
}
