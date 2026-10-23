// Display only metadata supplied by the file reader. Unknown formats get no invented badge.
export function trackFormatLabel(track){
  const format=String(track?.format||'').trim().toUpperCase();
  if(!format||['AUDIO','ÁUDIO','UNKNOWN','DESCONHECIDO','LOCAL','VIDEO','VÍDEO'].includes(format))return '';
  return format;
}

export function setupFolderSourceKeys(source){
  const tabs=[...source.querySelectorAll('[data-source]')];
  source.addEventListener('keydown',event=>{
    const current=tabs.indexOf(event.target);if(current<0)return;
    const next=event.key==='Home'?0:event.key==='End'?tabs.length-1:event.key==='ArrowRight'?(current+1)%tabs.length:event.key==='ArrowLeft'?(current+tabs.length-1)%tabs.length:-1;
    if(next<0)return;event.preventDefault();tabs[next].click();tabs[next].focus({preventScroll:true});
  });
}
