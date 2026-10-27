// Onda 1.0 Beta — Etapa 7: Biblioteca › Vídeos lista os vídeos da memória do aparelho (MediaStore).
// Só leitura: nada é copiado, movido, apagado ou cadastrado na biblioteca.
import {formatClock} from './android-video.js';

export const VIDEO_SORTS=[{value:'recent',label:'Mais recentes'},{value:'name',label:'Nome'},{value:'duration',label:'Duração'}];

export function resolutionLabel(width,height){
  const short=Math.min(Number(width)||0,Number(height)||0);if(!short)return '';
  return short>=2160?'4K':short>=1440?'1440p':short>=1080?'1080p':short>=720?'720p':short>=480?'480p':`${short}p`;
}
export function videoFormat(item={}){
  const ext=String(item.fileName||'').match(/\.([a-z0-9]{2,5})$/i)?.[1];if(ext)return ext.toUpperCase();
  const mime=String(item.mime||'').split('/')[1];return mime?mime.toUpperCase():'';
}
export function sizeLabel(bytes){const b=Number(bytes)||0;if(b<=0)return '';const mb=b/1048576;return mb>=1024?`${(mb/1024).toFixed(1).replace('.',',')} GB`:`${mb.toFixed(mb>=100?0:1).replace('.',',')} MB`;}

export function cleanDeviceVideos(raw){
  let parsed;try{parsed=typeof raw==='string'?JSON.parse(raw||'{}'):raw||{};}catch{parsed={};}
  const items=(Array.isArray(parsed.items)?parsed.items:[]).filter(v=>/^\d{1,18}$/.test(String(v?.mediaId||''))).map(v=>({
    id:'dv-'+v.mediaId,mediaId:String(v.mediaId),title:String(v.title||v.fileName||'Vídeo'),fileName:String(v.fileName||''),
    folder:String(v.folder||''),duration:Math.max(0,Number(v.duration)||0),fileSize:Math.max(0,Number(v.fileSize)||0),
    width:Math.max(0,Number(v.width)||0),height:Math.max(0,Number(v.height)||0),mime:String(v.mime||''),addedAt:Number(v.addedAt)||0,
    poster:`native-video-thumb/${v.mediaId}.jpg`
  }));
  return {permission:parsed.permission===true,error:parsed.error===true,items};
}
export function deviceVideoMeta(item){return [item.folder,resolutionLabel(item.width,item.height),videoFormat(item),sizeLabel(item.fileSize)].filter(Boolean).join(' · ');}
export function sortVideos(list,sort='recent'){
  const copy=[...list];const name=(a,b)=>a.title.localeCompare(b.title,'pt-BR',{sensitivity:'base',numeric:true});
  if(sort==='name')return copy.sort(name);
  if(sort==='duration')return copy.sort((a,b)=>b.duration-a.duration||name(a,b));
  return copy.sort((a,b)=>b.addedAt-a.addedAt||name(a,b));
}
export function videoFolders(list){
  const counts=new Map();for(const v of list)if(v.folder)counts.set(v.folder,(counts.get(v.folder)||0)+1);
  return [...counts].sort((a,b)=>b[1]-a[1]||a[0].localeCompare(b[0],'pt-BR')).map(([name,count])=>({name,count}));
}
export function filterVideos(list,{folder='',query=''}={}){
  const q=String(query||'').trim().toLocaleLowerCase('pt-BR');
  return list.filter(v=>(!folder||v.folder===folder)&&(!q||`${v.title} ${v.fileName} ${v.folder}`.toLocaleLowerCase('pt-BR').includes(q)));
}

export function setupDeviceVideos({browser,bridge=()=>globalThis.OndaAndroid,open=()=>{},notify=()=>{},onChange=()=>{}}={}){
  if(!browser)return {render(){},count:()=>0,items:()=>[],reload(){}};
  const doc=browser.ownerDocument;
  const root=doc.createElement('div');root.className='device-videos';
  root.innerHTML=`<div class="device-videos-head"><p class="device-videos-count" aria-live="polite"></p>
      <label class="device-videos-select"><span class="sr-only">Ordenar vídeos</span><select data-device-video-sort>${VIDEO_SORTS.map(s=>`<option value="${s.value}">${s.label}</option>`).join('')}</select></label>
      <label class="device-videos-select"><span class="sr-only">Filtrar por pasta</span><select data-device-video-folder><option value="">Todas as pastas</option></select></label></div>
    <div class="device-videos-state" hidden><p></p><button type="button" class="primary-button" data-video-permission hidden>Permitir acesso</button></div>
    <div class="device-videos-grid"></div>`;
  const added=doc.createElement('h3');added.className='device-videos-added';added.textContent='Adicionados ao Onda';added.hidden=true;
  browser.prepend(root);root.after(added);
  const $=s=>root.querySelector(s),sortSelect=$('[data-device-video-sort]'),folderSelect=$('[data-device-video-folder]'),grid=$('.device-videos-grid');
  let data={permission:false,error:false,items:[]},loaded=false,query='',libraryCount=0,gridObserver=null;
  const FIRST_CARDS=40,CARD_BATCH=40;
  const native=()=>bridge?.()||null;

  function reload(){
    const n=native();
    if(typeof n?.deviceVideos!=='function'){data={permission:false,error:false,items:[],unsupported:true};loaded=true;return;}
    try{data=cleanDeviceVideos(n.deviceVideos());}catch{data={permission:false,error:true,items:[]};}
    loaded=true;
  }
  function paintFolders(){
    const current=folderSelect.value,folders=videoFolders(data.items);
    folderSelect.replaceChildren(new Option('Todas as pastas',''),...folders.map(f=>new Option(`${f.name} (${f.count})`,f.name)));
    folderSelect.value=folders.some(f=>f.name===current)?current:'';
  }
  function card(item,list){
    const button=doc.createElement('button');button.type='button';button.className='video-open device-video';button.dataset.deviceVideo=item.mediaId;
    button.setAttribute('aria-label','Assistir '+item.title);
    const thumb=doc.createElement('span');thumb.className='video-thumb';
    const img=doc.createElement('img');img.src=item.poster;img.alt='';img.loading='lazy';img.decoding='async';img.addEventListener('error',()=>img.remove(),{once:true});thumb.append(img);
    if(item.duration){const time=doc.createElement('span');time.className='video-duration';time.textContent=formatClock(item.duration);thumb.append(time);}
    const text=doc.createElement('span');text.className='video-text';const strong=doc.createElement('strong');strong.textContent=item.title;const small=doc.createElement('small');small.textContent=[item.duration?formatClock(item.duration):'',deviceVideoMeta(item)].filter(Boolean).join(' · ');
    text.append(strong,small);button.append(thumb,text);
    button.addEventListener('click',()=>open(item,list.filter(v=>v.folder===item.folder)));
    return button;
  }
  function render({query:nextQuery='',libraryVideos=0,refresh=false}={}){
    if(!loaded||refresh)reload();query=nextQuery;libraryCount=libraryVideos;
    const state=$('.device-videos-state'),permissionButton=$('[data-video-permission]');
    const visible=sortVideos(filterVideos(data.items,{folder:folderSelect.value,query}),sortSelect.value);
    paintFolders();
    const total=data.items.length;
    $('.device-videos-count').textContent=total?`${total} ${total===1?'vídeo':'vídeos'} no aparelho`:'';
    $('.device-videos-head').hidden=!total;
    let message='';
    if(data.unsupported)message='Os vídeos do aparelho aparecem aqui no app Android.';
    else if(!data.permission){message='Permita o acesso aos vídeos para ver os vídeos guardados no aparelho. O Onda só lê os arquivos.';}
    else if(data.error)message='Não foi possível ler os vídeos do aparelho agora.';
    else if(!total)message='Nenhum vídeo encontrado no aparelho';
    else if(!visible.length)message=query?'Nenhum vídeo com esse nome.':'Nenhum vídeo nesta pasta.';
    state.hidden=!message;state.querySelector('p').textContent=message;permissionButton.hidden=data.unsupported||data.permission;
    // Muitos vídeos: entram os primeiros e o resto quando a rolagem chega perto do fim.
    gridObserver?.disconnect();gridObserver=null;
    let at=Math.min(visible.length,FIRST_CARDS);grid.replaceChildren(...visible.slice(0,at).map(item=>card(item,visible)));
    const watch=()=>{
      gridObserver?.disconnect();if(at>=visible.length||typeof IntersectionObserver!=='function')return;
      gridObserver=new IntersectionObserver(entries=>{if(!entries.some(e=>e.isIntersecting))return;const end=Math.min(visible.length,at+CARD_BATCH);grid.append(...visible.slice(at,end).map(item=>card(item,visible)));at=end;watch();},{rootMargin:'0px 0px 1200px 0px'});
      if(grid.lastElementChild)gridObserver.observe(grid.lastElementChild);
    };
    watch();
    added.hidden=!libraryCount;
  }
  sortSelect.addEventListener('change',()=>render({query,libraryVideos:libraryCount}));
  folderSelect.addEventListener('change',()=>render({query,libraryVideos:libraryCount}));
  $('[data-video-permission]').addEventListener('click',()=>{
    const n=native();if(typeof n?.requestVideoPermission!=='function'){notify('Permitir acesso funciona no app Android.');return;}
    try{n.requestVideoPermission();}catch{notify('Não foi possível pedir a permissão agora.');}
  });
  globalThis.__ondaVideoPermission=granted=>{reload();onChange();if(!granted)notify('Sem permissão, os vídeos do aparelho não aparecem. Você pode permitir depois.');};
  // A contagem da Biblioteca não lê o aparelho na abertura do app (a leitura é síncrona na ponte); lê depois, com o app livre.
  const idle=globalThis.requestIdleCallback||(fn=>setTimeout(fn,1500));
  idle(()=>{if(!loaded){reload();onChange();}},{timeout:4000});
  return {render,reload:()=>{reload();onChange();},count:()=>data.items.length,items:()=>data.items};
}
