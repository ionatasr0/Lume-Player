// Onda 0.200 b3 — Capas do Onda: 8 artes azuis para playlists. Você escolhe uma e o nome da playlist
// é escrito na capa (muda sozinho se você renomear). Só SVG: leve, nítido em qualquer tamanho, offline.

const esc=value=>String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
function wave(y,amp,period,width=640,x0=-64){let d=`M${x0} ${y}`;for(let x=x0;x<width;x+=period)d+=` q${period/4} ${-amp} ${period/2} 0 t${period/2} 0`;return d;}
const grad=(id,stops,x2=0,y2=1)=>`<linearGradient id="${id}" x1="0" y1="0" x2="${x2}" y2="${y2}">${stops.map(([o,c])=>`<stop offset="${o}" stop-color="${c}"/>`).join('')}</linearGradient>`;
const note=(x,y,s=1,c='#cfe0ff')=>`<g transform="translate(${x} ${y}) scale(${s})" fill="${c}" stroke="${c}" stroke-width="2.4" stroke-linecap="round"><ellipse rx="7" ry="5.2" transform="rotate(-20)"/><path d="M6 -1V-26" fill="none"/><path d="M6 -26c6 2 11 6 9 14c-2-5-5-7-9-7Z"/></g>`;
const seq=(n,fn)=>Array.from({length:n},(_,i)=>fn(i)).join('');

/** As artes (sem texto). `ink` = cor do nome; `bg` = cor de reserva enquanto o SVG carrega. */
export const COVER_TEMPLATES=[
  {id:'mar-aberto',name:'Mar aberto',ink:'#fff',bg:'#1a2a8c',art:g=>`<defs>${grad(g,[[0,'#0a1a5c'],[1,'#2a45e0']])}</defs><rect width="512" height="512" fill="url(#${g})"/><circle cx="380" cy="150" r="80" fill="#cfe0ff" opacity=".12"/><circle cx="380" cy="150" r="54" fill="#cfe0ff" opacity=".9"/>${[['#5c8dff',.35],['#3f6bff',.45],['#2a45e0',.6],['#1a23b8',.8],['#0a0a8c',1]].map(([c,o],i)=>`<path d="${wave(250+i*34,10+i*2,128+i*16)} V512 H-64Z" fill="${c}" opacity="${o}"/>`).join('')}`},
  {id:'madrugada',name:'Madrugada',ink:'#fff',bg:'#050a24',art:g=>`<defs>${grad(g,[[0,'#020412'],[.55,'#0a1440'],[1,'#050a24']])}</defs><rect width="512" height="512" fill="url(#${g})"/>${seq(34,i=>`<circle cx="${(i*97)%480+16}" cy="${(i*53)%220+70}" r="${1+(i%3)*.6}" fill="#fff" opacity="${.35+(i%4)*.15}"/>`)}<path d="M330 108a62 62 0 1 0 54 92a58 58 0 1 1-54-92Z" fill="#e8efff"/><path d="M-10 290H522" stroke="#5c8dff" stroke-width="1.5" opacity=".5"/>${seq(8,k=>`<rect x="${300-k*9}" y="${300+k*14}" width="${40+k*18}" height="4" rx="2" fill="#cfe0ff" opacity="${(.5-k*.05).toFixed(2)}"/>`)}`},
  {id:'ressaca',name:'Ressaca',ink:'#06102e',bg:'#3f6bff',art:g=>`<defs>${grad(g,[[0,'#1a23b8'],[1,'#5c8dff']],1,1)}</defs><rect width="512" height="512" fill="url(#${g})"/><path d="M-20 400C80 400 120 260 230 240C330 222 380 300 330 330C300 348 270 320 290 300C320 270 380 290 400 330C430 390 520 380 540 380V520H-20Z" fill="#e8efff"/><path d="M-20 420C90 420 140 290 240 272C320 260 350 310 330 330" fill="none" stroke="#5c8dff" stroke-width="10" opacity=".7"/>${seq(7,i=>`<circle cx="${200+i*23}" cy="${230-(i%3)*14}" r="${3+(i%2)*2}" fill="#e8efff" opacity=".8"/>`)}`},
  {id:'farol',name:'Farol',ink:'#fff',bg:'#0a1440',art:g=>`<defs>${grad(g,[[0,'#0a1440'],[1,'#2a45e0']])}</defs><rect width="512" height="512" fill="url(#${g})"/><path d="M300 150L560 60V250Z" fill="#cfe0ff" opacity=".18"/><path d="M300 150L-60 70V230Z" fill="#cfe0ff" opacity=".1"/><rect x="282" y="132" width="36" height="30" rx="4" fill="#ffd36e"/><path d="M276 132h48l-6-18h-36z" fill="#e8efff"/><path d="M284 162h32l14 190h-60z" fill="#e8efff"/><path d="M279 210h43l2 26h-47zM275 270h51l2 26h-55z" fill="#1a23b8"/><path d="${wave(352,8,96)} V512 H-64Z" fill="#0a0a8c"/><path d="${wave(376,6,80)} V512 H-64Z" fill="#050a24" opacity=".8"/>`},
  {id:'na-onda',name:'Na onda',ink:'#fff',bg:'#0a0a8c',art:g=>`<defs>${grad(g,[[0,'#0a0a8c'],[1,'#1a23b8']])}</defs><rect width="512" height="512" fill="url(#${g})"/><path d="M40 230C100 110 160 110 210 230S320 350 370 230S450 120 480 180" fill="none" stroke="#fff" stroke-width="32" stroke-linecap="round"/>${note(158,188,1.2,'#0a0a8c')}${note(250,262,1.2,'#0a0a8c')}${note(330,268,1.1,'#0a0a8c')}${note(432,170,1.2,'#0a0a8c')}`},
  {id:'profundo',name:'Profundo',ink:'#fff',bg:'#0a1440',art:g=>`<defs>${grad(g,[[0,'#2a45e0'],[.55,'#0a1440'],[1,'#020412']])}</defs><rect width="512" height="512" fill="url(#${g})"/>${seq(26,i=>`<circle cx="${(i*71)%460+26}" cy="${420-((i*37)%330)}" r="${4+(i*7)%18}" fill="none" stroke="#cfe0ff" stroke-width="2" opacity="${(.25+((i*13)%50)/100).toFixed(2)}"/>`)}<path d="M0 0H512V140C400 170 300 120 200 150C120 172 60 150 0 160Z" fill="#5c8dff" opacity=".18"/>`},
  {id:'fim-de-tarde',name:'Fim de tarde',ink:'#fff',bg:'#5c8dff',art:g=>`<defs>${grad(g,[[0,'#5c8dff'],[.55,'#a9c3ff'],[1,'#e9d7ff']])}</defs><rect width="512" height="512" fill="url(#${g})"/><circle cx="256" cy="270" r="96" fill="#ffb86b"/><rect y="292" width="512" height="220" fill="#0a0a8c"/>${seq(9,k=>`<rect x="${180+k*4}" y="${300+k*12}" width="${150-k*8}" height="5" rx="2.5" fill="#ffb86b" opacity="${(.7-k*.07).toFixed(2)}"/>`)}`},
  {id:'sua-onda',name:'Sua onda',ink:'#fff',bg:'#050a24',art:g=>`<defs>${grad(g,[[0,'#050a24'],[1,'#0a1440']])}</defs><rect width="512" height="512" fill="url(#${g})"/><path d="${wave(330,14,120)} V512 H-64Z" fill="#5c8dff" opacity=".35"/><path d="${wave(352,12,100)} V512 H-64Z" fill="#5c8dff" opacity=".7"/><g transform="translate(256 250)"><path d="M-70 40v-24a70 70 0 0 1 140 0v24" fill="none" stroke="#e8efff" stroke-width="16" stroke-linecap="round"/><rect x="-92" y="18" width="40" height="70" rx="18" fill="#5c8dff" stroke="#e8efff" stroke-width="6"/><rect x="52" y="18" width="40" height="70" rx="18" fill="#5c8dff" stroke="#e8efff" stroke-width="6"/></g>${note(330,150,1.3)}${note(370,120,1)}${note(180,140,1.1)}`}
];
/** V2 (Nova playlist nativa): a onda do logo sobre fundo liso — destaque, escuro ou claro. */
const ondaWave=stroke=>`<path d="M3 13 C6 3 9 3 11 13 S15 23 18 13 S23 3 27 7" transform="translate(56 56) scale(6.8)" fill="none" stroke="${stroke}" stroke-width="3.2" stroke-linecap="round"/>`;
export const V2_COVER_TEMPLATES=[
  {id:'onda-destaque',name:'Onda',ink:'#0b0b0c',bg:'#c8e77a',art:()=>`<rect width="512" height="512" fill="#c8e77a"/>${ondaWave('#0b0b0c')}`},
  {id:'onda-escura',name:'Onda escura',ink:'#fff',bg:'#1c1c1f',art:()=>`<rect width="512" height="512" fill="#1c1c1f"/>${ondaWave('#c8e77a')}`},
  {id:'onda-clara',name:'Onda clara',ink:'#0b0b0c',bg:'#f4f4f5',art:()=>`<rect width="512" height="512" fill="#f4f4f5"/>${ondaWave('#0b0b0c')}`}
];
export const coverTemplate=id=>COVER_TEMPLATES.find(t=>t.id===id)||V2_COVER_TEMPLATES.find(t=>t.id===id)||null;
export const validCoverTemplate=id=>typeof id==='string'&&!!coverTemplate(id);

/** Quebra o nome em até 2 linhas e escolhe o tamanho da letra para caber (larguras estimadas). */
export function coverTitle(name){
  const words=String(name||'').trim().split(/\s+/).filter(Boolean);if(!words.length)return {size:56,lines:[]};
  for(const [size,max] of [[60,13],[50,16],[42,19],[36,22]]){
    const lines=[];let line='';
    for(const word of words){const next=line?`${line} ${word}`:word;if(next.length<=max||!line)line=next;else{lines.push(line);line=word;}}
    lines.push(line);
    if(lines.length<=2&&lines.every(l=>l.length<=max))return {size,lines};
  }
  // Muito longo: duas linhas e reticências.
  const max=22,lines=[];let line='';
  for(const word of words){const next=line?`${line} ${word}`:word;if(next.length<=max||!line)line=next;else{lines.push(line);line=word;if(lines.length===2)break;}}
  if(lines.length<2&&line)lines.push(line);
  return {size:36,lines:lines.slice(0,2).map((l,i)=>i===1||l.length>max?(l.length>max-1?l.slice(0,max-1).trimEnd():l)+'…':l)};
}

let serial=0;
/** SVG completo da capa com o nome da playlist (ou só a arte, se `name` vazio). */
export function coverSvg(id,name='',{label=''}={}){
  const t=coverTemplate(id)||COVER_TEMPLATES[0],g=`oc${++serial}`;
  const {size,lines}=coverTitle(name),gap=size*1.02,base=470-(lines.length-1)*gap;
  const text=lines.map((line,i)=>`<text x="32" y="${Math.round(base+i*gap)}" fill="${t.ink}" font-family="Inter,system-ui,sans-serif" font-size="${size}" font-weight="800" letter-spacing="${(-size*.035).toFixed(1)}">${esc(line)}</text>`).join('');
  const shade=lines.length?`<rect y="${Math.round(base-size*1.3)}" width="512" height="${Math.round(512-base+size*1.3)}" fill="url(#${g}s)"/>`:'';
  const shadeDef=lines.length?`<linearGradient id="${g}s" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="${t.ink==='#fff'?'#000':'#fff'}" stop-opacity="0"/><stop offset="1" stop-color="${t.ink==='#fff'?'#000':'#fff'}" stop-opacity=".28"/></linearGradient>`:'';
  return `<svg class="onda-cover" viewBox="0 0 512 512" preserveAspectRatio="xMidYMid slice" role="img" aria-label="${esc(label||`Capa ${t.name}${name?`: ${name}`:''}`)}" style="background:${t.bg}">${t.art(g)}<defs>${shadeDef}</defs>${shade}${text}</svg>`;
}
