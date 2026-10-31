// Sua Onda — "Cada minuto tem uma trilha sonora."
// Estatísticas pessoais calculadas e guardadas pelo app Android (SQLite local). Esta camada só mostra.

import {ondaArt} from './android-card-art.js';

export const PERIODS=[['today','Hoje'],['week','Semana'],['month','Mês'],['year','Ano'],['all','Tudo']];
const PHRASE={today:'hoje',week:'nesta semana',month:'neste mês',year:'neste ano',all:'desde o começo'};
export const periodPhrase=period=>PHRASE[period]||PHRASE.month;

/** 42 horas e 18 minutos · 1 hora · 35 minutos · menos de 1 minuto */
export function formatListening(ms){
  const minutes=Math.floor(Math.max(0,Number(ms)||0)/60000);
  if(minutes<1)return (Number(ms)||0)>0?'menos de 1 minuto':'0 minutos';
  const h=Math.floor(minutes/60),m=minutes%60;
  const hours=h?`${new Intl.NumberFormat('pt-BR').format(h)} ${h===1?'hora':'horas'}`:'',mins=m?`${m} ${m===1?'minuto':'minutos'}`:'';
  return hours&&mins?`${hours} e ${mins}`:hours||mins;
}
/** Versão curta para listas: 3 h 05 min · 12 min */
export function formatShort(ms){
  const minutes=Math.floor(Math.max(0,Number(ms)||0)/60000);if(minutes<1)return '< 1 min';
  const h=Math.floor(minutes/60),m=minutes%60;return h?`${h} h ${String(m).padStart(2,'0')} min`:`${m} min`;
}
export const playsLabel=n=>`${new Intl.NumberFormat('pt-BR').format(n)} ${n===1?'reprodução':'reproduções'}`;
export function timeAgo(at,now=Date.now()){
  const minutes=Math.round((now-at)/60000);
  if(minutes<1)return 'agora';if(minutes<60)return `há ${minutes} min`;
  const hours=Math.round(minutes/60);if(hours<24)return `há ${hours} h`;
  const days=Math.round(hours/24);if(days===1)return 'ontem';if(days<7)return `há ${days} dias`;
  return new Intl.DateTimeFormat('pt-BR',{day:'numeric',month:'short'}).format(new Date(at));
}

const empty={period:'month',totalMs:0,plays:0,distinctTracks:0,totals:{today:0,week:0,month:0,year:0,all:0},tracks:[],artists:[],albums:[],history:[],series:[],seriesUnit:'day'};
export function cleanReport(value,period='month'){
  const r={...empty,...(value&&typeof value==='object'?value:{})};
  const list=v=>Array.isArray(v)?v.filter(x=>x&&typeof x==='object'):[];
  return {...r,period:PHRASE[r.period]?r.period:period,totalMs:Math.max(0,+r.totalMs||0),plays:Math.max(0,+r.plays||0),distinctTracks:Math.max(0,+r.distinctTracks||0),
    totals:{...empty.totals,...(r.totals||{})},tracks:list(r.tracks),artists:list(r.artists),albums:list(r.albums),history:list(r.history),series:list(r.series)};
}

/** Barras discretas: semana (7 dias), mês (dias), ano (12 meses), tudo (últimos 12 meses). */
export function chartBars(report,now=new Date()){
  const byKey=new Map(report.series.map(s=>[Number(s.key),Math.max(0,+s.ms||0)]));
  const key=d=>d.getFullYear()*10000+(d.getMonth()+1)*100+d.getDate();
  const bars=[];
  if(report.period==='week'){
    const start=new Date(now);start.setHours(12,0,0,0);
    const from=Number(report.from)||0;if(from){start.setFullYear(Math.floor(from/10000),Math.floor(from/100)%100-1,from%100);}
    else start.setDate(start.getDate()-start.getDay());
    for(let i=0;i<7;i++){const d=new Date(start);d.setDate(start.getDate()+i);bars.push({label:['D','S','T','Q','Q','S','S'][d.getDay()],ms:byKey.get(key(d))||0,current:key(d)===key(now)});}
  }else if(report.period==='month'){
    for(let day=1;day<=now.getDate();day++){const d=new Date(now.getFullYear(),now.getMonth(),day);bars.push({label:day===1||day%5===0?String(day):'',ms:byKey.get(key(d))||0,current:day===now.getDate()});}
  }else if(report.period==='year'){
    const months=Array(12).fill(0);for(const [k,ms] of byKey)if(Math.floor(k/10000)===now.getFullYear())months[Math.floor(k/100)%100-1]+=ms;
    months.slice(0,now.getMonth()+1).forEach((ms,i)=>bars.push({label:'JFMAMJJASOND'[i],ms,current:i===now.getMonth()}));
  }else if(report.period==='all'){
    for(let i=11;i>=0;i--){const d=new Date(now.getFullYear(),now.getMonth()-i,1);const k=d.getFullYear()*100+d.getMonth()+1;bars.push({label:'JFMAMJJASOND'[d.getMonth()],ms:byKey.get(k)||0,current:i===0});}
  }
  const max=Math.max(1,...bars.map(b=>b.ms));
  return bars.map(b=>({...b,height:b.ms?Math.max(4,Math.round(b.ms/max*100)):0}));
}

export function setupSuaOnda({getTracks,play,escape=v=>String(v),icon=()=>'',notify=()=>{},bridge=globalThis.OndaAndroid,doc=document}){
  const $=id=>doc.getElementById(id);
  const supported=typeof bridge?.listeningStats==='function';
  const native=bridge?.nativeSuaOndaAvailable?.()===true;
  let period='month',report=cleanReport({},period);
  const load=p=>{try{return cleanReport(JSON.parse(bridge.listeningStats(p)||'{}'),p);}catch{return cleanReport({},p);}};
  const byId=()=>new Map(getTracks().map(t=>[t.id,t]));
  const artFor=(tracks,id)=>escape(tracks.get(id)?.artwork||'assets/icon-192.png'); // faixa fora da biblioteca: ícone neutro

  // Cartão no Início
  const card=$('home-sua-onda');
  function renderCard(){
    if(!card)return;card.hidden=!supported;if(!supported)return;
    if(native&&typeof bridge.nativeSuaOndaSummary==='function'){bridge.nativeSuaOndaSummary();return;}
    renderMonthCard(load('month'));
  }
  function renderMonthCard(month){
    if(!card)return;
    const tracks=byId(),top=month.tracks[0],artist=month.artists[0];
    card.innerHTML=`<button class="sua-onda-card" type="button" id="sua-onda-open" aria-haspopup="dialog">
      <span class="sua-onda-eyebrow">${icon('wave-notes')}SUA ONDA</span>
      <span class="sua-onda-card-title">Sua Onda neste mês</span>
      <strong class="sua-onda-card-time">${month.totalMs?escape(formatListening(month.totalMs)):'Cada minuto tem uma trilha sonora.'}</strong>
      <span class="sua-onda-card-detail">${top?`${top.id&&tracks.get(top.id)?`<img src="${artFor(tracks,top.id)}" alt="">`:''}<span>Mais ouvida: <b>${escape(top.title||'Música')}</b>${artist?` · Artista: <b>${escape(artist.name)}</b>`:''}</span>`:'<span>Dê play: suas estatísticas aparecem aqui.</span>'}</span>
      <span class="sua-onda-card-more">Ver Sua Onda ${icon('arrow')}</span>${ondaArt()}</button>`;
    $('sua-onda-open').addEventListener('click',()=>{if(native){const theme=doc.documentElement.getAttribute('data-theme')||'dark';const motion=doc.getElementById('settings-animations')?.checked!==false&&!globalThis.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches;bridge.nativeSuaOndaOpen(JSON.stringify({theme,motion}));}else open();});
  }

  // Native page ownership is unconditional on Android. Only this empty modal marker remains in the shell.
  // It tells the other native viewports/hotbar that a full-screen page is covering them.
  if(native){
    const page=doc.createElement('dialog');page.id='sua-onda';page.hidden=true;page.setAttribute('aria-hidden','true');doc.body.append(page);
    let nativeCloses=0;
    function open(){
      const theme=doc.documentElement.getAttribute('data-theme')||'dark';
      const motion=doc.getElementById('settings-animations')?.checked!==false&&!globalThis.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches;
      bridge.nativeSuaOndaOpen(JSON.stringify({theme,motion}));
    }
    globalThis.__ondaSuaOndaVisibility=visible=>{
      if(visible&&!page.open)page.showModal();else if(!visible&&page.open){nativeCloses++;page.close();}
      if(!visible)renderCard();
    };
    globalThis.__ondaSuaOndaSummary=raw=>{try{renderMonthCard(cleanReport(typeof raw==='string'?JSON.parse(raw):raw,'month'));}catch{}};
    page.addEventListener('cancel',event=>{event.preventDefault();bridge.nativeSuaOndaClose?.();});
    page.addEventListener('close',()=>{if(nativeCloses>0)nativeCloses--;else bridge.nativeSuaOndaClose?.();});
    renderCard();
    doc.addEventListener('visibilitychange',()=>{if(!doc.hidden)renderCard();});
    $('section-home')?.addEventListener('click',()=>setTimeout(renderCard,0));
    return {open,refresh:renderCard,page};
  }

  // Tela Sua Onda
  const page=doc.createElement('dialog');page.id='sua-onda';page.className='sua-onda-page';page.setAttribute('aria-labelledby','sua-onda-title');
  page.innerHTML=`<div class="sua-onda-scroll">
    <header class="sua-onda-header"><button class="icon-button" type="button" id="sua-onda-back" aria-label="Voltar">${icon('down')}</button><div><p class="eyebrow">SUAS ESTATÍSTICAS</p><h1 id="sua-onda-title">Sua Onda<span>.</span></h1><p class="sua-onda-subtitle">Cada minuto tem uma trilha sonora.</p></div></header>
    <div class="sua-onda-filters" role="tablist" aria-label="Período">${PERIODS.map(([id,label])=>`<button type="button" role="tab" data-sua-period="${id}" aria-selected="false">${label}</button>`).join('')}</div>
    <div id="sua-onda-body"></div>
    <footer class="sua-onda-footer"><p>${icon('info')} Suas estatísticas ficam somente neste aparelho. Nada é enviado para a internet.</p><button type="button" class="subtle-button danger-link" id="sua-onda-clear">${icon('trash')} Apagar histórico e estatísticas</button></footer>
  </div>`;
  doc.body.append(page);
  const confirm=doc.createElement('dialog');confirm.id='sua-onda-confirm';confirm.className='vault-confirm';confirm.setAttribute('aria-labelledby','sua-onda-confirm-title');
  confirm.innerHTML=`<h2 id="sua-onda-confirm-title">Apagar sua história musical?</h2><p>O tempo ouvido, os rankings, o histórico e as Últimas tocadas deste aparelho serão apagados. Suas músicas, playlists e favoritas continuam como estão. Isso não pode ser desfeito.</p><div class="vault-actions"><button type="button" class="subtle-button" id="sua-onda-keep">Manter</button><button type="button" class="primary-button" id="sua-onda-erase">Apagar tudo</button></div>`;
  doc.body.insertBefore(confirm,page); // o botão Voltar do Android fecha primeiro a confirmação

  function section(title,content,extra=''){return content?`<section class="sua-onda-section"><div class="sua-onda-section-heading"><h2>${title}</h2>${extra}</div>${content}</section>`:'';}
  function render(){
    const tracks=byId(),r=report;
    page.querySelectorAll('[data-sua-period]').forEach(b=>b.setAttribute('aria-selected',String(b.dataset.suaPeriod===period)));
    if(!r.totalMs&&!r.plays){
      $('sua-onda-body').innerHTML=`<div class="sua-onda-hero"><p class="sua-onda-hero-label">Sua Onda ${periodPhrase(period)}</p><strong>0 minutos</strong><p class="sua-onda-hero-detail">${r.totals.all?'Nada tocou neste período. Escolha outro filtro ou dê play.':'Cada minuto tem uma trilha sonora. Dê play e acompanhe aqui quanto tempo você passa ouvindo, seus artistas, músicas e álbuns.'}</p></div>`;
      return;
    }
    const bars=chartBars(r);
    const chart=bars.length?`<div class="sua-onda-chart" role="img" aria-label="Tempo ouvido por ${period==='year'||period==='all'?'mês':'dia'}">${bars.map(b=>`<span class="sua-onda-bar${b.current?' is-current':''}" title="${escape(formatShort(b.ms))}"><i style="height:${b.height}%"></i><small>${escape(b.label)}</small></span>`).join('')}</div>`:'';
    const topTrack=r.tracks[0],topArtist=r.artists[0],topAlbum=r.albums[0];
    const tile=(label,value,detail='',art='')=>`<div class="sua-onda-tile">${art}<span><small>${label}</small><strong>${value}</strong>${detail?`<em>${detail}</em>`:''}</span></div>`;
    const summary=`<div class="sua-onda-tiles">
      ${topTrack?tile('Música mais ouvida',escape(topTrack.title||'Música'),escape(topTrack.artist||''),`<img src="${artFor(tracks,topTrack.id)}" alt="">`):''}
      ${topArtist?tile('Artista mais ouvido',escape(topArtist.name),escape(formatShort(topArtist.ms)),`<img src="${artFor(tracks,topArtist.track)}" alt="">`):''}
      ${topAlbum?tile('Álbum mais ouvido',escape(topAlbum.name),escape(topAlbum.artist||''),`<img src="${artFor(tracks,topAlbum.track)}" alt="">`):''}
      ${tile('Músicas reproduzidas',escape(new Intl.NumberFormat('pt-BR').format(r.plays)),escape(`${r.distinctTracks} ${r.distinctTracks===1?'faixa diferente':'faixas diferentes'}`))}
      ${tile('Tempo total de escuta',escape(formatListening(r.totals.all)),'desde o começo')}
    </div>`;
    const artists=r.artists.slice(0,10).map((a,i)=>`<li class="sua-onda-row"><span class="sua-onda-rank">${i+1}</span><img class="is-round" src="${artFor(tracks,a.track)}" alt=""><span class="sua-onda-row-text"><strong>${escape(a.name)}</strong><small>${escape(playsLabel(a.plays))}</small></span><span class="sua-onda-row-value">${escape(formatShort(a.ms))}</span></li>`).join('');
    const songs=r.tracks.slice(0,20).map((t,i)=>`<li><button type="button" class="sua-onda-row" data-sua-play="${escape(t.id)}"${tracks.has(t.id)?'':' disabled'}><span class="sua-onda-rank">${i+1}</span><img src="${artFor(tracks,t.id)}" alt=""><span class="sua-onda-row-text"><strong>${escape(t.title||'Música')}</strong><small>${escape(t.artist||'')}</small></span><span class="sua-onda-row-value">${escape(playsLabel(t.plays))}<small>${escape(formatShort(t.ms))}</small></span></button></li>`).join('');
    const albums=r.albums.slice(0,10).map(a=>`<li class="sua-onda-album"><img src="${artFor(tracks,a.track)}" alt=""><strong>${escape(a.name)}</strong><small>${escape(a.artist||'')} · ${escape(formatShort(a.ms))}</small></li>`).join('');
    const history=r.history.slice(0,30).map(h=>`<li class="sua-onda-row"><img src="${artFor(tracks,h.id)}" alt=""><span class="sua-onda-row-text"><strong>${escape(h.title||'Música')}</strong><small>${escape(h.artist||'')}</small></span><span class="sua-onda-row-value">${escape(timeAgo(h.at))}</span></li>`).join('');
    $('sua-onda-body').innerHTML=`<div class="sua-onda-hero"><p class="sua-onda-hero-label">Sua Onda ${periodPhrase(period)}</p><strong>${escape(formatListening(r.totalMs))}</strong><p class="sua-onda-hero-detail">${escape(playsLabel(r.plays))} · ${r.distinctTracks} ${r.distinctTracks===1?'música':'músicas'}</p>${chart}</div>
      ${section('Resumo',summary)}
      ${section('Seus artistas',artists&&`<ol class="sua-onda-list">${artists}</ol>`)}
      ${section('Suas músicas',songs&&`<ol class="sua-onda-list">${songs}</ol>`)}
      ${section('Seus álbuns',albums&&`<ul class="sua-onda-albums">${albums}</ul>`)}
      ${section('Seu histórico',history&&`<ul class="sua-onda-list">${history}</ul>`,'<small>Reproduções válidas: metade da música ou mais</small>')}`;
  }
  function select(next){period=next;report=load(period);render();page.querySelector('.sua-onda-scroll').scrollTo?.({top:0});}
  function open(){if(!supported)return;report=load(period);render();page.showModal();page.querySelector('.sua-onda-scroll').scrollTop=0;}
  page.querySelectorAll('[data-sua-period]').forEach(b=>b.addEventListener('click',()=>select(b.dataset.suaPeriod)));
  $('sua-onda-back').addEventListener('click',()=>page.close());
  page.addEventListener('click',event=>{const button=event.target.closest('[data-sua-play]');if(button&&!button.disabled){const ids=report.tracks.map(t=>t.id).filter(id=>byId().has(id));page.close();play(ids.slice(ids.indexOf(button.dataset.suaPlay)));}});
  page.addEventListener('close',renderCard);
  $('sua-onda-clear').addEventListener('click',()=>confirm.showModal());
  $('sua-onda-keep').addEventListener('click',()=>confirm.close());
  $('sua-onda-erase').addEventListener('click',()=>{
    try{bridge.clearListeningStats?.();}catch{}
    globalThis.__ondaClearListening?.();
    confirm.close();report=load(period);render();renderCard();notify('Histórico e estatísticas apagados deste aparelho.',5000);
  });

  renderCard();
  doc.addEventListener('visibilitychange',()=>{if(!doc.hidden){renderCard();if(page.open){report=load(period);render();}}});
  $('section-home')?.addEventListener('click',()=>setTimeout(renderCard,0));
  setInterval(()=>{if(!doc.hidden&&doc.querySelector('#home-screen:not([hidden])'))renderCard();},60000);
  return {open,refresh:renderCard,page};
}

