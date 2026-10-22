// Onda 0.14.2.4 — "Ouvindo agora": cartão vertical (story 1080×1920) do que está tocando.
// Compartilhar pelo Android ou salvar em Imagens/Onda. Só capa, título, artista e a marca; nada de áudio.
import {formatTime} from './core.js';

export const STORY_WIDTH=1080,STORY_HEIGHT=1920;

/** Quebra o texto em até `max` linhas que cabem em `width` (a última ganha "…"). */
export function wrapLines(measure,text,width,max){
  const words=String(text||'').trim().split(/\s+/).filter(Boolean),lines=[];let line='';
  for(const word of words){
    const next=line?`${line} ${word}`:word;
    if(measure(next)<=width||!line){line=next;continue;}
    lines.push(line);line=word;if(lines.length===max)break;
  }
  if(lines.length<max&&line)lines.push(line);
  if(lines.length===max&&words.join(' ')!==lines.join(' ')){
    let last=lines[max-1];while(last.length>1&&measure(last+'…')>width)last=last.slice(0,-1);lines[max-1]=last.trimEnd()+'…';
  }
  // Palavra única mais larga que a linha: corta e põe reticências sem passar da largura.
  return lines.map(l=>{if(measure(l)<=width)return l;let v=l.replace(/…$/,'');while(v.length>1&&measure(v.trimEnd()+'…')>width)v=v.slice(0,-1);return v.trimEnd()+'…';});
}

const loadImage=src=>new Promise(resolve=>{if(!src){resolve(null);return;}const img=new Image();img.onload=()=>resolve(img);img.onerror=()=>resolve(null);img.src=src;});
function roundRect(ctx,x,y,w,h,r){ctx.beginPath();ctx.moveTo(x+r,y);ctx.arcTo(x+w,y,x+w,y+h,r);ctx.arcTo(x+w,y+h,x,y+h,r);ctx.arcTo(x,y+h,x,y,r);ctx.arcTo(x,y,x+w,y,r);ctx.closePath();}
function cover(ctx,img,x,y,w,h){const s=Math.max(w/img.naturalWidth,h/img.naturalHeight),iw=img.naturalWidth*s,ih=img.naturalHeight*s;ctx.drawImage(img,x+(w-iw)/2,y+(h-ih)/2,iw,ih);}

/** Desenha o cartão. `accent` = cor média da capa (rgb), usada no fundo e na barra. */
export async function drawStory(canvas,{title,artist,album,artwork,position=0,duration=0,accent=[48,64,40]}){
  canvas.width=STORY_WIDTH;canvas.height=STORY_HEIGHT;const ctx=canvas.getContext('2d');
  const img=await loadImage(artwork),[r,g,b]=accent;
  // Fundo: capa ampliada e desfocada + véu escuro com a cor da capa.
  ctx.fillStyle=`rgb(${r},${g},${b})`;ctx.fillRect(0,0,STORY_WIDTH,STORY_HEIGHT);
  if(img){ctx.save();ctx.filter='blur(70px) saturate(120%)';cover(ctx,img,-200,-200,STORY_WIDTH+400,STORY_HEIGHT+400);ctx.restore();}
  const veil=ctx.createLinearGradient(0,0,0,STORY_HEIGHT);
  veil.addColorStop(0,'rgba(8,8,10,.35)');veil.addColorStop(.55,'rgba(8,8,10,.55)');veil.addColorStop(1,'rgba(8,8,10,.88)');
  ctx.fillStyle=veil;ctx.fillRect(0,0,STORY_WIDTH,STORY_HEIGHT);
  // Marca.
  ctx.fillStyle='#fff';ctx.font='700 64px Inter, system-ui, sans-serif';ctx.textBaseline='alphabetic';ctx.fillText('onda.',96,190);
  ctx.font='600 30px Inter, system-ui, sans-serif';ctx.fillStyle='rgba(255,255,255,.72)';ctx.fillText('OUVINDO AGORA',96,250);
  // Capa grande com sombra.
  const size=820,x=(STORY_WIDTH-size)/2,y=380;
  ctx.save();ctx.shadowColor='rgba(0,0,0,.45)';ctx.shadowBlur=80;ctx.shadowOffsetY=30;roundRect(ctx,x,y,size,size,48);ctx.fillStyle='#111';ctx.fill();ctx.restore();
  ctx.save();roundRect(ctx,x,y,size,size,48);ctx.clip();
  if(img)cover(ctx,img,x,y,size,size);else{ctx.fillStyle=`rgb(${r},${g},${b})`;ctx.fillRect(x,y,size,size);ctx.fillStyle='rgba(255,255,255,.85)';ctx.font='700 120px Inter, system-ui, sans-serif';ctx.fillText('onda.',x+170,y+460);}
  ctx.restore();
  // Título, artista e álbum.
  let ty=y+size+130;ctx.fillStyle='#fff';ctx.font='700 72px Inter, system-ui, sans-serif';
  for(const line of wrapLines(t=>ctx.measureText(t).width,title||'Sem título',STORY_WIDTH-192,2)){ctx.fillText(line,96,ty);ty+=84;}
  ctx.font='500 46px Inter, system-ui, sans-serif';ctx.fillStyle='rgba(255,255,255,.82)';
  ctx.fillText(wrapLines(t=>ctx.measureText(t).width,artist||'Artista desconhecido',STORY_WIDTH-192,1)[0]||'',96,ty+8);
  if(album){ctx.font='400 36px Inter, system-ui, sans-serif';ctx.fillStyle='rgba(255,255,255,.58)';ctx.fillText(wrapLines(t=>ctx.measureText(t).width,album,STORY_WIDTH-192,1)[0]||'',96,ty+70);}
  // Barra de progresso.
  const by=STORY_HEIGHT-250,bw=STORY_WIDTH-192,p=duration>0?Math.max(0,Math.min(1,position/duration)):0;
  ctx.fillStyle='rgba(255,255,255,.22)';roundRect(ctx,96,by,bw,12,6);ctx.fill();
  ctx.fillStyle='#fff';roundRect(ctx,96,by,Math.max(12,bw*p),12,6);ctx.fill();
  ctx.font='500 32px Inter, system-ui, sans-serif';ctx.fillStyle='rgba(255,255,255,.72)';
  ctx.fillText(formatTime(position),96,by+66);const end=formatTime(duration);ctx.fillText(end,96+bw-ctx.measureText(end).width,by+66);
  // Onda no rodapé.
  ctx.strokeStyle='rgba(255,255,255,.55)';ctx.lineWidth=6;ctx.lineCap='round';ctx.beginPath();
  for(let i=0;i<=40;i++){const px=96+i*(bw/40),py=STORY_HEIGHT-100+Math.sin(i/40*Math.PI*4)*16;i?ctx.lineTo(px,py):ctx.moveTo(px,py);}
  ctx.stroke();
  return canvas;
}

export function setupStory({dialog,getTrack,media,notify,accent=()=>null}){
  if(!dialog)return null;
  const canvas=dialog.querySelector('canvas'),status=dialog.querySelector('[data-story-status]');
  const share=dialog.querySelector('[data-story-share]'),save=dialog.querySelector('[data-story-save]');
  let requestId='',busy=false,timeout=null,track=null;
  const enable=()=>{share.disabled=save.disabled=busy||!track;};
  async function open(){
    track=getTrack();if(!track){notify?.('Escolha uma música primeiro.');return;}
    status.textContent='Preparando o cartão…';busy=true;enable();dialog.showModal();
    await drawStory(canvas,{title:track.title,artist:track.artist,album:track.album,artwork:track.artwork,position:Number(media.currentTime)||0,duration:Number(media.duration)||track.duration||0,accent:accent()||undefined});
    busy=false;enable();status.textContent='Compartilhe com os amigos ou salve na galeria.';
  }
  globalThis.__ondaShareEvent=(previous=>event=>{
    if(!requestId||event?.requestId!==requestId){previous?.(event);return;}
    clearTimeout(timeout);busy=false;enable();requestId='';
    if(event.type==='saved'){status.textContent='Salvo em Imagens/Onda.';notify?.('Cartão salvo na galeria (Imagens/Onda).');}
    else if(event.type==='ready')status.textContent='Escolha onde compartilhar.';
    else status.textContent=event.message||'Não foi possível concluir.';
  })(globalThis.__ondaShareEvent);
  async function send(toGallery){
    if(busy||!track)return;busy=true;enable();
    const jpeg=canvas.toDataURL('image/jpeg',.9);
    if(globalThis.OndaAndroid?.shareStory){
      requestId=`story-${Date.now()}`;timeout=setTimeout(()=>{busy=false;enable();requestId='';status.textContent='Demorou demais. Tente de novo.';},15000);
      OndaAndroid.shareStory(requestId,jpeg,!!toGallery,track.title||'');return;
    }
    // Navegador: compartilhar arquivo quando der; senão, baixar.
    try{
      const blob=await new Promise(resolve=>canvas.toBlob(resolve,'image/jpeg',.9)),file=new File([blob],'Onda-tocando.jpg',{type:'image/jpeg'});
      if(!toGallery&&navigator.canShare?.({files:[file]}))await navigator.share({files:[file],title:'Ouvindo agora no Onda'});
      else{const url=URL.createObjectURL(blob),a=document.createElement('a');a.href=url;a.download=file.name;a.click();setTimeout(()=>URL.revokeObjectURL(url),10000);}
      status.textContent=toGallery?'Imagem baixada.':'Pronto.';
    }catch(error){if(error.name!=='AbortError')status.textContent=error.message;}
    busy=false;enable();
  }
  share.addEventListener('click',()=>send(false));save.addEventListener('click',()=>send(true));
  return {open};
}
