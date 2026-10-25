// Local lyrics only. Pure parsing and source selection are shared with the tests.
import {enter} from './android-motion.js';
export const MAX_LYRICS_CHARS=128000;
const MAX_LINES=5000;
export function decodeLyrics(bytes){
  try{return new TextDecoder('utf-8',{fatal:true}).decode(bytes);}
  catch{return new TextDecoder('iso-8859-1').decode(bytes);}
}
/** Linha sem letra nem número ("", "...", "…", "—", "-", "♪", "♫", "•"): marca de pausa/instrumental. */
export const isPauseText=text=>!/[\p{L}\p{N}]/u.test(String(text??''));
/**
 * 0.14.2.2 — texto do verso sem "..." e sem marcas de tempo por palavra.
 * - LRC "enhanced" (<00:12.34> antes de cada palavra) não aparece mais no texto.
 * - Reticências e pontinhos no começo/fim somem; no meio viram um espaço ("Eu sei... que" → "Eu sei que").
 */
export function cleanLyricText(value){
  return String(value??'')
    .replace(/<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>/g,' ')
    .replace(/\s*(?:\.\s*){2,}|\s*…+\s*/g,' ')
    .replace(/^[\s.·•\-–—~_]+|[\s.·•\-–—~_]+$/g,'')
    .replace(/\s{2,}/g,' ')
    .trim();
}
export function parseLrc(value){
  const text=typeof value==='string'?value.replace(/^\uFEFF/,'').replace(/\r\n?/g,'\n'):'';
  if(!text.trim()||text.length>MAX_LYRICS_CHARS)return {synced:false,lines:[]};
  let offset=0;for(const match of text.matchAll(/^\s*\[offset:\s*([+-]?\d+)\s*\]\s*$/gim))offset=Math.max(-3600000,Math.min(3600000,Number(match[1])))/1000;
  const timed=[],plain=[];
  for(const row of text.split('\n').slice(0,MAX_LINES)){
    if(/^\s*\[(?:ar|al|ti|au|by|re|ve|length|offset):.*\]\s*$/i.test(row))continue;
    const times=[];let end=0;
    for(const match of row.matchAll(/\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]/g)){
      // Tags must form a prefix; timestamps in ordinary prose are not cues.
      if(row.slice(end,match.index).trim()||Number(match[2])>=60)break;
      times.push(Math.max(0,Number(match[1])*60+Number(match[2])+Number(`0.${match[3]||0}`)-offset));end=match.index+match[0].length;
    }
    if(times.length){const line=cleanLyricText(row.slice(end)),isPause=isPauseText(line);for(const time of times)if(timed.length<MAX_LINES)timed.push({time,text:isPause?'':line,isPause});}
    else{const line=cleanLyricText(row);plain.push({time:null,text:isPauseText(line)?'':line,isPause:isPauseText(line)});}
  }
  if(timed.length)return {synced:true,lines:timed.sort((a,b)=>a.time-b.time)};
  return {synced:false,lines:plain.some(line=>!line.isPause)?plain:[]};
}
export function chooseLyricsSource({sidecar='',synced='',plain='',user={}}={}){
  for(const [text,source,label] of [[sidecar,'sidecar','LRC da pasta'],[synced,'synced','Letra embutida sincronizada'],[plain,'plain','Letra embutida'],[user?.text,'user',user?.name||'Letra adicionada']]){
    const parsed=parseLrc(text);if(parsed.lines.length)return {...parsed,source,label,text};
  }
  return {synced:false,lines:[],source:null,label:'',text:''};
}
/**
 * 0.14.2.2 — o que aparece na tela: só versos com texto. As pausas (linhas vazias, "...", ♪) não são
 * desenhadas nem recebem destaque; marcam só quando o verso anterior "descansa" (rest = início da pausa).
 * Letra sem tempos: pausas viram um respiro (gap) entre estrofes, sem pontinhos.
 */
export function displayLines(parsed){
  const lines=parsed?.lines||[];
  if(!parsed?.synced){
    const out=[];for(const line of lines){if(line.isPause){if(out.length&&!out.at(-1).gap)out.push({time:null,text:'',gap:true});}else out.push({...line});}
    while(out.at(-1)?.gap)out.pop();return out;
  }
  const out=[];
  for(const line of lines){
    if(line.isPause){const last=out.at(-1);if(last&&last.rest===null&&line.time>last.time)last.rest=line.time;continue;}
    out.push({time:line.time,text:line.text,rest:null});
  }
  return out;
}
export function activeLyricIndex(lines,seconds){
  if(!Number.isFinite(seconds)||!lines.length||lines[0].time===null)return -1;
  let low=0,high=lines.length;
  while(low<high){const mid=(low+high)>>>1;if(lines[mid].time<=seconds)low=mid+1;else high=mid;}
  return low-1;
}

/**
 * 0.14.2 — relógio das letras que não anda para trás.
 * O MediaPlayer às vezes informa uma posição um pouco atrás da anterior (MP3 VBR). Enquanto toca sem seek,
 * o tempo exibido só avança: uma amostra atrasada é "segurada" até o áudio alcançar.
 * Volta para trás só com reset (seek, troca de faixa, toque num verso) ou queda real maior que 1,5 s.
 */
export const BACKWARD_TOLERANCE=1.5;
export function advanceClock(shown,sample,reset=false){
  if(!Number.isFinite(sample))return shown;
  if(reset||!Number.isFinite(shown)||sample<shown-BACKWARD_TOLERANCE)return sample;
  return Math.max(shown,sample);
}

/** 0.14.2: opacidade do verso pela distância ao verso ativo (vizinhos mais visíveis, distantes mais apagados; passados um pouco menos). */
export const LYRIC_FADE=[1,.62,.47,.37,.31];
export function lyricOpacity(distance,past=false){
  const d=Math.abs(Math.round(Number(distance)));
  const base=Number.isFinite(d)?LYRIC_FADE[Math.min(d,LYRIC_FADE.length-1)]:LYRIC_FADE.at(-1);
  return d===0?1:Math.round(base*(past?.82:1)*100)/100;
}
/** Rolagem com easing próprio (ease-out quártico), duração pela distância. */
export const glideDuration=distance=>Math.round(Math.min(720,380+Math.abs(distance)*.55));
export const easeOutQuart=p=>1-Math.pow(1-Math.min(1,Math.max(0,p)),4);

/** Ajuste de sincronia por música (s): positivo = a letra estava atrasada e passa a vir antes. */
export const SHIFT_STEP=.5,SHIFT_LIMIT=10;
export const clampShift=value=>Math.round(Math.max(-SHIFT_LIMIT,Math.min(SHIFT_LIMIT,Number(value)||0))*10)/10;
export const formatShift=value=>{const v=clampShift(value);return v===0?'No tempo do arquivo':`Letra ${String(Math.abs(v)).replace('.',',')} s mais ${v>0?'cedo':'tarde'}`;};
const SHIFT_KEY='onda:lyrics-shift';
function readShifts(){try{const v=JSON.parse(localStorage.getItem(SHIFT_KEY)||'{}');return v&&typeof v==='object'?v:{};}catch{return {};}}
function writeShift(id,value){try{const all=readShifts();if(value)all[id]=value;else delete all[id];const keys=Object.keys(all);if(keys.length>500)delete all[keys[0]];localStorage.setItem(SHIFT_KEY,JSON.stringify(all));}catch{}}

let requestSerial=0;
function nativeClient(bridge){
  const pending=new Map();
  globalThis.__ondaLyricsEvent=event=>{
    const request=pending.get(event?.requestId);if(!request||event.id!==request.id)return;
    pending.delete(event.requestId);clearTimeout(request.timer);
    if(event.type==='error')request.reject(Error(event.message));else request.resolve(event);
  };
  return (method,id,...args)=>new Promise((resolve,reject)=>{
    const requestId=`lyrics-${++requestSerial}`;
    const timer=setTimeout(()=>{pending.delete(requestId);reject(Error('A leitura da letra demorou mais que o esperado. Tente novamente.'));},60000);
    pending.set(requestId,{id,resolve,reject,timer});
    try{bridge[method](requestId,id,...args);}catch(error){clearTimeout(timer);pending.delete(requestId);reject(error);}
  });
}
function webStore(){
  let database;
  async function open(){
    if(database)return database;
    database=await new Promise((resolve,reject)=>{const r=indexedDB.open('onda-lyrics',1);r.onupgradeneeded=()=>r.result.createObjectStore('lyrics',{keyPath:'id'});r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error);});return database;
  }
  return async(id,user)=>{
    const db=await open();return new Promise((resolve,reject)=>{
      const tx=db.transaction('lyrics',user?'readwrite':'readonly'),store=tx.objectStore('lyrics');
      const request=user?store.put({id,...user}):store.get(id);let result;
      request.onsuccess=()=>{result=request.result;};tx.oncomplete=()=>resolve(user||result||{});tx.onerror=()=>reject(tx.error);tx.onabort=()=>reject(tx.error||Error('A letra não foi guardada.'));
    });
  };
}
export function setupLyrics({panel,viewport,media,getTrack,seek,motionEnabled,notify}){
  const follow=document.getElementById('lyrics-follow'),share=document.getElementById('lyrics-share');
  const list=viewport.querySelector('.lyrics-lines'),status=viewport.querySelector('.lyrics-status'),source=panel.querySelector('.lyrics-source');
  const dialog=document.getElementById('lyrics-dialog'),textarea=document.getElementById('lyrics-text'),dialogStatus=document.getElementById('lyrics-dialog-status');
  const bridge=globalThis.OndaAndroid,request=bridge?.readLyrics?nativeClient(bridge):null,store=webStore(),cache=new Map(),cacheAt=new Map();
  let shift=0,resting=null,glideFrame=null,renders=0,shownTime=NaN,resetClock=true,trackKey='',trackId=null,data={},chosen=chooseLyricsSource(),nodes=[],active=-1,visible=false,frame=null,manualUntil=0,anchorTime=0,anchorWall=0,dialogTrack=null,loadSerial=0;
  function key(track){return track?`${track.id}|${track.lastModified||0}|${track.fileSize||0}|${track.nativeSource?.uri||''}`:'';}
  function remember(k,value){cache.delete(k);cache.set(k,value);cacheAt.set(k,performance.now());if(cache.size>20){const oldest=cache.keys().next().value;cache.delete(oldest);cacheAt.delete(oldest);}}
  // 0.14: a posição do verso é medida em relação à área de rolagem (getBoundingClientRect).
  // A 0.13 subtraía o offsetTop da própria área, e a letra deixava de acompanhar a música.
  function scrollToActive(instant=false){
    if(!visible||active<0||performance.now()<manualUntil)return;
    const line=nodes[active];if(!line)return;
    // Layout é lido só quando o verso muda, nunca a cada quadro.
    const top=line.getBoundingClientRect().top-viewport.getBoundingClientRect().top+viewport.scrollTop;
    const target=Math.max(0,Math.min(top-viewport.clientHeight*.32,viewport.scrollHeight-viewport.clientHeight));
    if(instant||!motionEnabled()){stopGlide();viewport.scrollTop=target;}else glide(target);
  }
  // 0.14.2: rolagem própria em vez do "smooth" padrão. Só escreve scrollTop por quadro (sem ler layout);
  // um toque do usuário cancela na hora.
  function stopGlide(){if(glideFrame!==null)cancelAnimationFrame(glideFrame);glideFrame=null;}
  function glide(target){
    stopGlide();
    const start=viewport.scrollTop,delta=target-start;if(Math.abs(delta)<1)return;
    const duration=glideDuration(delta),began=performance.now();
    // Arrastando o player: vai direto ao destino para não disputar quadros com o gesto.
    const step=now=>{const progress=document.body.classList.contains('is-dragging-player')?1:(now-began)/duration;viewport.scrollTop=start+delta*easeOutQuart(progress);glideFrame=progress<1?requestAnimationFrame(step):null;};
    glideFrame=requestAnimationFrame(step);
  }
  // Opacidade por distância: só os versos perto do anterior e do novo verso ativo são reescritos.
  function paint(around){
    for(let i=Math.max(0,around-5);i<=around+5&&i<nodes.length;i++)
      nodes[i].style.setProperty('--lyric-o',String(active<0?lyricOpacity(i+1):lyricOpacity(i-active,i<active)));
  }
  // Entrada da tela de letras: só os versos visíveis aparecem em cascata (fade + subida curta).
  function cascade(){
    if(!visible||!nodes.length)return;
    const box=viewport.getBoundingClientRect();let shown=0;
    for(const node of nodes){
      const rect=node.getBoundingClientRect();
      if(rect.bottom<box.top)continue;if(rect.top>box.bottom||shown>=14)break;
      enter(node,{opacity:0,transform:'translateY(14px)'},{delay:shown++*30});
    }
  }
  function highlight(raw,instant=false){
    const seconds=raw+shift;
    const next=chosen.synced?activeLyricIndex(chosen.lines,seconds):-1;
    // Verso "descansando": a pausa dele já começou e o próximo ainda não. Só apaga um pouco (sem pontinhos).
    const rest=next>=0&&chosen.lines[next].rest!==null&&seconds>=chosen.lines[next].rest?nodes[next]:null;
    if(rest!==resting){resting?.classList.remove('is-resting');rest?.classList.add('is-resting');resting=rest;}
    if(next===active)return;
    const from=Math.max(0,Math.min(active,next)),to=Math.max(active,next);
    if(active>=0){nodes[active]?.classList.remove('is-current');nodes[active]?.removeAttribute('aria-current');}
    for(let i=from;i<=to&&i<nodes.length;i++)nodes[i].classList.toggle('is-past',i<next);
    const previous=active;active=next;
    if(active>=0){nodes[active]?.classList.add('is-current');nodes[active]?.setAttribute('aria-current','true');}
    paint(previous);paint(active);
    scrollToActive(instant);
  }
  function render(){
    const picked=chooseLyricsSource(data);chosen={...picked,lines:displayLines(picked)};
    share.disabled=!chosen.lines.some(line=>!line.gap&&line.text.trim());follow.hidden=true;active=-1;resting=null;nodes=[];list.replaceChildren();source.textContent=chosen.label;
    shift=chosen.synced?clampShift(readShifts()[trackId]):0;showShift();
    viewport.dataset.synced=String(chosen.synced);status.hidden=chosen.lines.length>0;
    status.querySelector('p').textContent='Sem letras por enquanto. A música continua.';
    const fragment=document.createDocumentFragment();
    for(const [index,line] of chosen.lines.entries()){
      // 0.14.2.2: pausas não aparecem (displayLines); na letra sem tempos, um respiro entre estrofes.
      if(line.gap){const node=document.createElement('div');node.className='lyric-gap';node.setAttribute('aria-hidden','true');nodes.push(node);fragment.append(node);continue;}
      const node=document.createElement(chosen.synced?'button':'p');node.className='lyric-line';node.textContent=line.text;
      if(chosen.synced){node.type='button';node.dataset.lyricIndex=String(index);node.setAttribute('aria-label',`${line.text} — ${Math.floor(line.time/60)}:${String(Math.floor(line.time%60)).padStart(2,'0')}`);}
      nodes.push(node);fragment.append(node);
    }
    stopGlide();list.append(fragment);viewport.scrollTop=0;resetClock=true;renders++;paint(0);highlight(clock(Number(media.currentTime)||0),true);
    cascade();
  }
  function clock(sample){shownTime=advanceClock(shownTime,sample,resetClock);resetClock=false;return shownTime;}
  function sync(){anchorTime=Number(media.currentTime)||0;anchorWall=performance.now();const time=clock(anchorTime);if(visible)highlight(time);schedule();}
  const jump=()=>{resetClock=true;sync();};
  function tick(){
    frame=null;if(!visible||media.paused||media.ended||!chosen.synced)return;
    const elapsed=(performance.now()-anchorWall)/1000;
    // Native state already arrives twice a second. Bound stale interpolation
    // during buffering/disconnection so it cannot run away from the real clock.
    highlight(clock(anchorTime+Math.min(.65,elapsed)*(Number(media.playbackRate)||1)));
    // Once this native sample is stale, sleep until the next real media event.
    // This also avoids an idle animation loop during buffering/disconnection.
    if(elapsed<.65)schedule();
  }
  function schedule(){
    if(!visible||media.paused||media.ended||!chosen.synced){if(frame!==null)cancelAnimationFrame(frame);frame=null;return;}
    if(frame===null)frame=requestAnimationFrame(tick);
  }
  async function load(force=false){
    const track=getTrack();if(!track)return;const k=key(track),serial=++loadSerial;if(trackKey!==k)manualUntil=0;trackId=track.id;trackKey=k;
    if(!force&&cache.has(k)&&performance.now()-(cacheAt.get(k)||0)<5000){data=cache.get(k);render();return;}
    data={};render();status.querySelector('p').textContent='Conferindo letras locais…';
    try{
      const value=request?await request(force&&typeof bridge.readLyricsFresh==='function'?'readLyricsFresh':'readLyrics',track.id):{user:await store(track.id)};
      if(serial!==loadSerial||k!==key(getTrack()))return;
      data=value;remember(k,value);render();
      if(value.warnings?.length)source.textContent=[chosen.label,...value.warnings].filter(Boolean).join(' · ');
    }catch(error){if(serial===loadSerial){data={};render();source.textContent=error.message;}}
  }
  function refresh(value){
    const becoming=!!value&&!visible,before=renders;visible=!!value;
    if(!visible)stopGlide();
    if(visible&&(trackKey!==key(getTrack())||becoming&&(!cache.has(trackKey)||performance.now()-(cacheAt.get(trackKey)||0)>=5000)))load();
    if(becoming){manualUntil=0;sync();scrollToActive(true);if(renders===before)cascade();}schedule();
  }
  const manual=()=>{stopGlide();manualUntil=performance.now()+4500;follow.hidden=!chosen.synced;};
  follow.addEventListener('click',()=>{manualUntil=0;follow.hidden=true;scrollToActive();});
  for(const name of ['touchstart','touchmove','wheel','pointerdown','keydown'])viewport.addEventListener(name,manual,{passive:true});
  // scrollend also accounts for momentum after the user's finger leaves.
  viewport.addEventListener('scrollend',()=>{if(performance.now()<manualUntil)manual();},{passive:true});
  function resumeFollow(){if(manualUntil&&performance.now()>=manualUntil){manualUntil=0;follow.hidden=true;scrollToActive();}}
  // Reuse native timeupdate; no polling timer for manual-follow recovery.
  media.addEventListener('timeupdate',()=>{sync();if(visible)resumeFollow();});
  for(const event of ['play','pause','ratechange'])media.addEventListener(event,sync);
  // Seek, fim e troca de faixa liberam o relógio para voltar.
  for(const event of ['seeking','seeked','ended','emptied','loadstart'])media.addEventListener(event,jump);
  list.addEventListener('click',event=>{const button=event.target.closest('[data-lyric-index]');if(!button||!chosen.synced)return;manualUntil=0;follow.hidden=true;resetClock=true;seek(Math.max(0,chosen.lines[Number(button.dataset.lyricIndex)].time-shift));jump();});
  // 0.14.2.2: ajuste de sincronia por música (MP3 VBR ou LRC de outra versão da música).
  const shiftBox=document.getElementById('lyrics-shift'),shiftStatus=document.getElementById('lyrics-shift-status');
  function showShift(){
    if(shiftBox)shiftBox.hidden=!chosen.synced;
    if(shiftStatus)shiftStatus.textContent=formatShift(shift);
  }
  for(const button of document.querySelectorAll('[data-lyrics-shift]'))button.addEventListener('click',()=>{
    if(!chosen.synced||!trackId)return;
    const delta=Number(button.dataset.lyricsShift);
    shift=delta===0?0:clampShift(shift+delta);writeShift(trackId,shift);showShift();
    manualUntil=0;follow.hidden=true;if(Number.isFinite(shownTime))highlight(shownTime);scrollToActive();
  });
  function openDialog(){
    dialogTrack=getTrack()?.id;if(!dialogTrack)return;
    textarea.value=data.user?.text||'';dialogStatus.textContent=chosen.source&&chosen.source!=='user'?'A letra da pasta ou embutida tem prioridade sobre a letra adicionada.':'Letras adicionadas ficam só no Onda. O arquivo de música permanece intacto.';
    document.getElementById('lyrics-platform-note').textContent=request?'Letras embutidas funcionam offline. Para ler o .lrc com o mesmo nome da música, autorize a pasta no Explorer. Arquivos .txt precisam ser escolhidos como letra.':'No navegador, escolha um arquivo de letra ou cole o texto. A busca em pastas e tags embutidas fica disponível no APK.';
    showShift();dialog.showModal();
  }
  for(const button of document.querySelectorAll('[data-add-lyrics]'))button.addEventListener('click',openDialog);
  document.getElementById('lyrics-refresh').addEventListener('click',()=>{dialog.close();load(true);});
  function updateUser(id,user){
    for(const [k,value] of cache)if(k.startsWith(id+'|'))cache.set(k,{...value,user});
    if(id===getTrack()?.id){data={...data,user};remember(key(getTrack()),data);render();}
  }
  async function saveUser(text,name='Letra adicionada'){
    const id=dialogTrack;if(!id)return;
    if(text.length>MAX_LYRICS_CHARS||text.includes('\0')){dialogStatus.textContent='Use uma letra de até 128 mil caracteres.';return;}
    dialog.dataset.busy='true';
    try{
      const value=request?await request('saveLyrics',id,text):{user:await store(id,{text,name})};
      updateUser(id,value.user);
      dialog.close();notify('Letra guardada no Onda.');
    }catch(error){dialogStatus.textContent=error.message||'Não foi possível guardar a letra.';}
    finally{delete dialog.dataset.busy;}
  }
  document.getElementById('lyrics-save').addEventListener('click',()=>saveUser(textarea.value));
  const input=document.getElementById('lyrics-file');
  document.getElementById('lyrics-choose').addEventListener('click',async()=>{
    if(!request){input.click();return;}
    const id=dialogTrack;if(!id)return;dialog.dataset.busy='true';
    try{
      const value=await request('chooseLyrics',id);if(value.type==='cancelled')return;
      updateUser(id,value.user);dialog.close();notify('Letra guardada no Onda.');
    }catch(error){dialogStatus.textContent=error.message;}
    finally{delete dialog.dataset.busy;}
  });
  input.addEventListener('change',async()=>{
    const file=input.files?.[0];input.value='';if(!file)return;
    if(file.size>512*1024){dialogStatus.textContent='Escolha um arquivo de até 512 KB.';return;}
    try{await saveUser(decodeLyrics(await file.arrayBuffer()),file.name);}catch{dialogStatus.textContent='Não foi possível ler este arquivo.';}
  });
  return {refresh,trackChanged(){if(visible&&trackKey!==key(getTrack()))load();},
    // Immutable local lyric snapshot for Share; it never controls playback.
    snapshot:()=>({trackId,source:chosen.source,synced:chosen.synced,lines:chosen.lines.map(line=>({...line}))})};
}
