// Onda 1.0 Beta — Etapa 6: Configurações. Acrescenta o card do app, Sobre, Seu dispositivo, Perguntas e rodapé.
// Os ajustes que já existiam continuam nos mesmos elementos; aqui só entram blocos novos.
export const REPO_LABEL='ionatasr0/onda-player';
export const FAQ=[
  {q:'Por que minhas músicas não aparecem na biblioteca?',a:'Nenhuma música entra sozinha. Abra Pastas › No aparelho, ouça o que quiser e adicione à biblioteca o que for ficar.'},
  {q:'Como guardo o miniplayer?',a:'Arraste o miniplayer para a direita. Para trazer de volta, toque na aba que fica na borda da tela.'},
  {q:'O que é o Onda Labs?',a:'É onde ficam os recursos em teste, como o Fade de saída e o Audio Lab. Eles podem mudar até a versão final.'},
  {q:'O que a Sua Onda mostra?',a:'Quanto você ouviu no mês e qual foi a sua música mais ouvida.'}
];

export function readDeviceInfo(bridge){
  try{const value=JSON.parse(bridge?.deviceInfo?.()||'{}');return value&&typeof value==='object'?value:{};}catch{return {};}
}

export function versionLabel(info={},fallback=''){
  const name=String(info.versionName||fallback||'').trim(),code=Number(info.versionCode);
  if(!name)return 'Versão indisponível';
  return 'Versão '+name+(Number.isFinite(code)&&code>0?' · build '+code:'');
}

// Só o que o aparelho informou; o que faltar aparece como "Indisponível", sem inventar.
export function deviceRows(info={},{trackCount=0,fallbackVersion=''}={}){
  const missing='Indisponível',join=(...parts)=>parts.map(p=>String(p||'').trim()).filter(Boolean).join(' ');
  const maker=String(info.manufacturer||'').trim(),model=String(info.model||'').trim();
  const device=model.toLowerCase().startsWith(maker.toLowerCase())?model:join(maker&&maker[0].toUpperCase()+maker.slice(1),model);
  const sdk=Number(info.sdk),release=String(info.release||'').trim();
  const android=release?join(release,Number.isFinite(sdk)&&sdk>0?'· API '+sdk:''):missing;
  const name=String(info.versionName||fallbackVersion||'').trim(),code=Number(info.versionCode);
  return [
    {label:'Aparelho',value:device||missing},
    {label:'Android',value:android},
    {label:'Versão do Onda',value:name?name+(Number.isFinite(code)&&code>0?' ('+code+')':''):missing},
    {label:'Músicas na biblioteca',value:String(Math.max(0,Number(trackCount)||0))},
    {label:'Saída de áudio',value:String(info.output||'').trim()||missing}
  ];
}

export function deviceReport(rows){return ['Onda — informações do aparelho',...rows.map(row=>row.label+': '+row.value)].join('\n');}

const icon={
  code:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m8 7-5 5 5 5M16 7l5 5-5 5"/></svg>',
  alert:'<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 8v5M12 16v.5"/></svg>',
  external:'<svg class="settings-trailing" viewBox="0 0 24 24" aria-hidden="true"><path d="M7 17 17 7M9 7h8v8"/></svg>',
  copy:'<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="8" y="8" width="12" height="12" rx="2"/><path d="M16 8V5a1 1 0 0 0-1-1H5a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h3"/></svg>',
  ask:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M21 12a8 8 0 0 1-11.6 7.1L4 20l1-4.6A8 8 0 1 1 21 12z"/></svg>'
};

function el(doc,tag,className,text){const node=doc.createElement(tag);if(className)node.className=className;if(text!=null)node.textContent=text;return node;}

export function setupSettingsBeta({root,bridge=globalThis.OndaAndroid,trackCount=()=>0,toast=()=>{},openNews=null,clipboard=globalThis.navigator?.clipboard}={}){
  if(!root)return {refresh(){}};
  const doc=root.ownerDocument,heading=root.querySelector('.dialog-heading'),intro=root.querySelector('.settings-intro');
  const fallbackVersion=()=>{try{return bridge?.version?.()||'';}catch{return '';}};
  let info=readDeviceInfo(bridge);

  // Card do app
  const card=el(doc,'section','settings-app-card');card.setAttribute('aria-label','Sobre este app');
  const appIcon=el(doc,'img','settings-app-icon');appIcon.src='assets/icon.svg';appIcon.alt='';appIcon.width=56;appIcon.height=56;
  const copy=el(doc,'div','settings-app-copy'),titleRow=el(doc,'div','settings-app-title');
  titleRow.append(el(doc,'strong','', 'Onda'),el(doc,'span','settings-beta-badge','BETA'));
  const version=el(doc,'p','settings-app-version');copy.append(titleRow,version);
  const news=el(doc,'button','settings-news','Novidades');news.type='button';
  news.addEventListener('click',()=>{if(openNews)openNews();else doc.getElementById('about-dialog')?.showModal?.();});
  card.append(appIcon,copy,news);
  (intro||heading)?.after(card);

  // Sobre o Onda
  const about=el(doc,'section','settings-section settings-about-beta');about.setAttribute('aria-labelledby','settings-about-title');
  const aboutTitle=el(doc,'h3','', 'Sobre o Onda');aboutTitle.id='settings-about-title';
  const link=(key,title,subtitle,svg)=>{
    const button=el(doc,'button','settings-link settings-external');button.type='button';button.dataset.externalLink=key;
    button.innerHTML=svg;const text=el(doc,'span');text.append(el(doc,'strong','',title));if(subtitle)text.append(el(doc,'small','',subtitle));
    button.append(text);button.insertAdjacentHTML('beforeend',icon.external);
    button.setAttribute('aria-label',title+(subtitle?', '+subtitle:'')+'. Abre o navegador.');
    button.addEventListener('click',()=>{let opened=false;try{opened=!!bridge?.openLink?.(key);}catch{}if(!opened)toast('Não foi possível abrir o navegador agora.');});
    return button;
  };
  const dev=el(doc,'div','settings-dev');const avatar=el(doc,'span','settings-dev-avatar','J');avatar.setAttribute('aria-hidden','true');
  const devText=el(doc,'span');devText.append(el(doc,'strong','', 'JoojDevs'),el(doc,'small','', 'Design e desenvolvimento'));dev.append(avatar,devText);
  about.append(aboutTitle,link('repo','Código no GitHub',REPO_LABEL,icon.code),link('issues','Reportar um problema','',icon.alert),dev);

  // Seu dispositivo
  const device=el(doc,'section','settings-section settings-device');device.setAttribute('aria-labelledby','settings-device-title');
  const deviceHead=el(doc,'div','settings-device-head'),deviceTitle=el(doc,'h3','', 'Seu dispositivo');deviceTitle.id='settings-device-title';
  const copyButton=el(doc,'button','settings-copy');copyButton.type='button';copyButton.innerHTML=icon.copy;copyButton.append(el(doc,'span','', 'Copiar'));
  copyButton.setAttribute('aria-label','Copiar informações do dispositivo');deviceHead.append(deviceTitle,copyButton);
  const list=el(doc,'dl','settings-device-list');
  const note=el(doc,'p','settings-device-note','Copie e cole ao reportar um problema. Nada é enviado sozinho.');
  device.append(deviceHead,list,note);
  // Progressive enhancement: existing rows/copy remain usable on web and older APKs.
  if(typeof bridge?.openDeviceInfo==='function'){
    const details=el(doc,'button','settings-copy settings-device-details','Ver detalhes');details.type='button';
    details.setAttribute('aria-label','Abrir informações do dispositivo');
    details.addEventListener('click',()=>{
      const raw=Number(trackCount()),count=Number.isFinite(raw)?Math.min(2147483647,Math.max(0,Math.floor(raw))):0;
      const requested=doc.documentElement.dataset.theme,theme=['dark','classic','light'].includes(requested)?requested:'dark';
      let accepted=false;try{accepted=!!bridge.openDeviceInfo(theme,count);}catch{}
      if(!accepted)toast('Não foi possível abrir os detalhes. As informações continuam disponíveis aqui.');
    });
    device.append(details);
  }
  let rows=[];
  copyButton.addEventListener('click',async()=>{
    const text=deviceReport(rows);let copied=false;
    try{copied=!!bridge?.copyText?.(text);}catch{}
    if(!copied){try{await clipboard?.writeText?.(text);copied=!!clipboard?.writeText;}catch{copied=false;}}
    toast(copied?'Informações copiadas.':'Não foi possível copiar agora.');
  });

  // Perguntas frequentes: uma aberta por vez.
  const faq=el(doc,'section','settings-section settings-faq');faq.setAttribute('aria-labelledby','settings-faq-title');
  const faqTitle=el(doc,'h3','', 'Perguntas frequentes');faqTitle.id='settings-faq-title';faq.append(faqTitle);
  const items=FAQ.map((entry,index)=>{
    const details=el(doc,'details','settings-faq-item');if(index===0)details.open=true;
    const summary=el(doc,'summary');summary.append(el(doc,'span','',entry.q));const sign=el(doc,'span','settings-faq-sign');sign.setAttribute('aria-hidden','true');summary.append(sign);
    details.append(summary,el(doc,'p','',entry.a));faq.append(details);return details;
  });
  for(const item of items)item.addEventListener('toggle',()=>{if(item.open)for(const other of items)if(other!==item)other.open=false;});
  const ask=link('issues','Fazer uma pergunta','',icon.ask);ask.dataset.externalLink='issues';ask.classList.add('settings-ask');faq.append(ask);

  const footer=el(doc,'p','settings-footer','Feito por JoojDevs');

  // Ordem: depois dos ajustes que já existiam.
  root.append(about,device,faq,footer);

  const refresh=()=>{
    info=readDeviceInfo(bridge);
    version.textContent=versionLabel(info,fallbackVersion());
    rows=deviceRows(info,{trackCount:trackCount(),fallbackVersion:fallbackVersion()});
    list.replaceChildren(...rows.flatMap(row=>{const term=el(doc,'dt','',row.label),value=el(doc,'dd','',row.value);const wrap=el(doc,'div','settings-device-row');wrap.append(term,value);return [wrap];}));
  };
  refresh();
  const screen=root.closest('.app-screen'),Observer=doc.defaultView?.MutationObserver;
  if(screen&&Observer)new Observer(()=>{if(!screen.hidden)refresh();}).observe(screen,{attributes:true,attributeFilter:['hidden']});
  return {refresh,rows:()=>rows};
}
