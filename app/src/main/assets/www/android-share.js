// Independent local-only image composer. No transport commands or audio export.
import {trackArtwork} from './android-vinyl.js';
export const SHARE_SIZE=1080;
export function selectExcerpt(lines,start,end=start){
  if(!Number.isInteger(start)||!Number.isInteger(end))return [];
  const a=Math.min(start,end),b=Math.max(start,end);
  if(a<0||b>=lines.length||b-a>=4)return [];
  return lines.slice(a,b+1).map(line=>String(line.text||''));
}
/** 0.14.2: só versos com texto entram no Share; pausas (••• / linhas vazias) ficam de fora e não contam no limite de 4. */
export const shareVerses=lines=>(lines||[]).filter(line=>!line.isPause&&String(line.text||'').trim());
export function shareable(snapshot){return ['sidecar','synced','plain','user'].includes(snapshot?.source)&&shareVerses(snapshot?.lines).length>0;}
function wrap(ctx,text,width){
  const rows=[];
  for(const paragraph of text.split('\n')){
    let line='';
    for(const word of paragraph.split(/\s+/)){
      if(ctx.measureText(word).width>width){
        if(line){rows.push(line);line='';}
        for(const ch of word){if(ctx.measureText(line+ch).width>width){rows.push(line);line='';}line+=ch;}
      }else if(line&&ctx.measureText(line+' '+word).width>width){rows.push(line);line=word;}else line+=(line?' ':'')+word;
    }
    rows.push(line);
  }
  return rows;
}
async function localCover(url){
  if(!url)return null;
  // App assets/native-art/blob/data only; sharing never downloads an album cover.
  const resolved=new URL(url,location.href);
  if(!['blob:','data:'].includes(resolved.protocol)&&resolved.origin!==location.origin)return null;
  return new Promise(resolve=>{
    const image=new Image();let done=false;
    const finish=value=>{if(done)return;done=true;clearTimeout(timer);image.onload=image.onerror=null;resolve(value);};
    const timer=setTimeout(()=>finish(null),2500);image.onload=()=>finish(image);image.onerror=()=>finish(null);image.src=url;
  });
}
export async function renderShareCard(canvas,{track,lines}){
  const text=lines.join('\n');if(!text.trim()||text.length>1600)throw Error('Escolha um trecho menor para caber na imagem.');
  const image=await localCover(trackArtwork(track));canvas.width=canvas.height=SHARE_SIZE;
  const c=canvas.getContext('2d');c.fillStyle='#0f1016';c.fillRect(0,0,1080,1080);
  const gradient=c.createLinearGradient(0,0,1080,1080);gradient.addColorStop(0,'#1e2332');gradient.addColorStop(1,'#0f1016');c.fillStyle=gradient;c.fillRect(0,0,1080,1080);
  c.fillStyle='#9db6ef';c.fillRect(72,72,56,4);
  c.font='600 20px sans-serif';c.fillText('UM TRECHO DA SUA ONDA',72,120);
  let size=58,rows;
  do{c.font=`700 ${size}px sans-serif`;rows=wrap(c,text,936);if(rows.length*size*1.3<=600)break;size-=2;}while(size>=28);
  if(size<28)throw Error('Esse trecho é muito longo. Selecione menos versos.');
  c.fillStyle='#ebeef6';c.textBaseline='top';rows.forEach((line,i)=>c.fillText(line,72,192+i*size*1.3));
  c.fillStyle='#5c6782';c.fillRect(72,837,936,1);
  c.save();c.beginPath();c.roundRect(72,872,112,112,18);c.clip();c.fillStyle='#293046';c.fillRect(72,872,112,112);
  if(image){const scale=Math.max(112/image.naturalWidth,112/image.naturalHeight),w=image.naturalWidth*scale,h=image.naturalHeight*scale;c.drawImage(image,72+(112-w)/2,872+(112-h)/2,w,h);}c.restore();
  function label(value,y,font,color){c.font=font;c.fillStyle=color;let text=String(value||'');while(c.measureText(text).width>780)text=text.slice(0,-1);if(text!==String(value||''))text=text.slice(0,-1)+'…';c.fillText(text,210,y);}
  label(track.title||'Música',884,'700 34px sans-serif','#ebeef6');label(track.artist||'Artista desconhecido',936,'400 27px sans-serif','#a5adc3');
  c.textBaseline='alphabetic';c.font='750 30px sans-serif';c.fillStyle='#9db6ef';c.textAlign='right';c.fillText('onda.',1008,1040);c.textAlign='left';
  return canvas;
}
export function setupShare({getTrack,snapshot,notify}){
  const dialog=document.getElementById('share-dialog'),list=document.getElementById('share-lines'),canvas=document.getElementById('share-preview'),status=document.getElementById('share-status'),send=document.getElementById('share-send');
  let lyrics,track,anchor=0,end=0,generation=0,ready=false,busy=false,requestId='',timeout;
  const lineButtons=[];
  function enable(){send.disabled=!ready||busy;}
  async function preview(){
    const serial=++generation;ready=false;enable();status.textContent='Preparando a imagem…';
    lineButtons.forEach((button,i)=>button.setAttribute('aria-pressed',String(i>=Math.min(anchor,end)&&i<=Math.max(anchor,end))));
    try{
      // Detached canvas prevents late artwork loads from overwriting a newer selection.
      const draft=await renderShareCard(document.createElement('canvas'),{track,lines:selectExcerpt(lyrics.lines,anchor,end)});
      if(serial!==generation||!dialog.open)return;
      canvas.width=canvas.height=1080;canvas.getContext('2d').drawImage(draft,0,0);ready=true;
      status.textContent=`${Math.abs(end-anchor)+1} verso(s) · imagem 1080 × 1080`;
    }catch(error){if(serial===generation)status.textContent=error.message;}finally{if(serial===generation)enable();}
  }
  document.getElementById('lyrics-share').addEventListener('click',()=>{
    lyrics=snapshot();const current=getTrack();
    if(!shareable(lyrics)||!current||lyrics.trackId!==current.id)return;
    track={...current};lyrics={...lyrics,lines:shareVerses(lyrics.lines)};anchor=end=0;list.replaceChildren();lineButtons.length=0;
    for(const [i,line] of lyrics.lines.entries()){
      const button=document.createElement('button');button.type='button';button.textContent=line.text;button.setAttribute('aria-pressed','false');
      button.addEventListener('click',()=>{if(busy)return;if(anchor===end&&Math.abs(i-anchor)<4)end=i;else anchor=end=i;preview();});
      list.append(button);lineButtons.push(button);
    }
    dialog.showModal();preview();
  });
  dialog.addEventListener('close',()=>{generation++;ready=false;busy=false;clearTimeout(timeout);requestId='';list.replaceChildren();lineButtons.length=0;canvas.width=canvas.height=1;enable();});
  // 0.14.2.4: o cartão story usa o mesmo canal; cada um responde só ao próprio pedido e repassa o resto.
  globalThis.__ondaShareEvent=(previous=>event=>{
    if(!requestId||event?.requestId!==requestId){previous?.(event);return;}clearTimeout(timeout);busy=false;enable();
    if(event.type==='ready'){status.textContent='Imagem enviada ao compartilhamento do Android.';notify('Escolha onde compartilhar a imagem.');}
    else status.textContent=event.message||'Não foi possível compartilhar a imagem.';
  })(globalThis.__ondaShareEvent);
  send.addEventListener('click',async()=>{
    if(!ready||busy)return;busy=true;enable();
    try{
      if(globalThis.OndaAndroid?.shareLyricsImage){
        requestId=`share-${Date.now()}`;const png=canvas.toDataURL('image/png');
        timeout=setTimeout(()=>{busy=false;enable();status.textContent='O compartilhamento demorou. Tente novamente.';requestId='';},15000);
        OndaAndroid.shareLyricsImage(requestId,png);return;
      }
      const blob=await new Promise(resolve=>canvas.toBlob(resolve,'image/png'));if(!blob)throw Error('Não foi possível gerar a imagem.');
      const file=new File([blob],'Onda-trecho.png',{type:'image/png'});
      if(navigator.canShare?.({files:[file]}))await navigator.share({files:[file],title:'Onda Share'});
      else{const url=URL.createObjectURL(blob),a=document.createElement('a');a.href=url;a.download=file.name;a.click();setTimeout(()=>URL.revokeObjectURL(url),10000);}
      status.textContent='Imagem pronta.';
    }catch(error){if(error.name!=='AbortError')status.textContent=error.message;}
    busy=false;enable();
  });
}
