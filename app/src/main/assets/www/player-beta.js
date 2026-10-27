// Onda 1.0 Beta — Etapa 5: player de música. Só apresentação; transporte e motor de áudio continuam no app.js.
const SECTION_NAMES={home:'Início',folders:'Pastas',files:'Minha Biblioteca',search:'Pesquisar',settings:'Configurações'};
export const ORIGIN_KEY='onda:playback-origin';

// "TOCANDO DE": de onde a fila atual saiu. Início e Pesquisar usam o nome da tela; nas outras, o título visível
// (pasta, álbum, artista, playlist) quando existe e é curto.
export function playbackOrigin({section='files',title=''}={}){
  if(section==='home')return SECTION_NAMES.home;
  if(section==='search')return SECTION_NAMES.search;
  const clean=String(title||'').replace(/\s+/g,' ').trim();
  if(clean&&clean.length<=60&&clean!=='Pesquisar')return clean;
  return SECTION_NAMES[section]||SECTION_NAMES.files;
}

function readOrigin(storage){try{const value=storage?.getItem(ORIGIN_KEY);return value&&value.length<=60?value:'';}catch{return '';}}
function writeOrigin(storage,value){try{storage?.setItem(ORIGIN_KEY,value);}catch{}}

export function setupPlayerBeta({player,storage=globalThis.localStorage,landscape=globalThis.matchMedia?.('(orientation: landscape)')}={}){
  if(!player)return {setOrigin(){},origin:()=>''};
  const doc=player.ownerDocument,header=player.querySelector('.expanded-header'),actions=header?.querySelector('.player-header-actions');
  const origin=doc.createElement('div');origin.className='player-origin';
  const label=doc.createElement('span');label.textContent='TOCANDO DE';
  const name=doc.createElement('strong');name.dataset.playerOrigin='';
  origin.append(label,name);
  if(header&&actions)header.insertBefore(origin,actions);

  // Na horizontal, "Mais" sai da fileira de ações e vai para os três pontos do cabeçalho; abre o mesmo menu.
  const more=doc.createElement('button');more.type='button';more.className='player-header-more';
  more.setAttribute('aria-label','Mais opções');more.setAttribute('data-no-player-swipe','');
  more.innerHTML='<svg aria-hidden="true"><use href="#i-more"/></svg>';
  more.addEventListener('click',()=>player.querySelector('[data-player-more]')?.click());
  actions?.append(more);
  // Reuse the original button and its listeners; only its presentation changes.
  const trackMore=player.querySelector('[data-player-more]');
  player.querySelector('.now-title-row')?.append(trackMore);


  // Na horizontal, a próxima faixa vira o quarto botão da fileira; o nó é o mesmo, então os listeners continuam.
  const tools=player.querySelector('.expanded-bottom-tools'),queixo=player.querySelector('#player-queixo');
  const home=queixo?.parentNode,anchor=queixo?.nextSibling||null;
  const place=()=>{
    if(!tools||!queixo||!home)return;
    const wide=!!landscape?.matches;
    if(wide&&queixo.parentNode!==player.querySelector('.expanded-details'))player.querySelector('.expanded-details').append(queixo);
    else if(!wide&&queixo.parentNode!==home)home.insertBefore(queixo,anchor&&anchor.parentNode===home?anchor:null);
    player.dataset.betaLayout=wide?'landscape':'portrait';
  };
  place();
  landscape?.addEventListener?.('change',place);

  const setOrigin=value=>{
    const text=String(value||'').trim()||SECTION_NAMES.files;
    name.textContent=text;origin.setAttribute('aria-label','Tocando de '+text);writeOrigin(storage,text);
  };
  setOrigin(readOrigin(storage)||SECTION_NAMES.files);
  return {setOrigin,origin:()=>name.textContent,place};
}
