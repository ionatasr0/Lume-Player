/** Explicit opt-in, bounded 10 Hz latest-window pulls and one in-flight worker job. */
export function createAnalyzer({media,canvas,status,notify=()=>{},onEnabled=()=>{},WorkerClass=globalThis.Worker}){
  let enabled=false,worker=null,timer=0,busy=false,started=0,lastFrame=-1,generation=0,disposed=false;
  const context=()=>canvas.getContext('2d');
  function clear(message='Analisador desligado'){status.textContent=message;const ctx=context();ctx?.clearRect(0,0,canvas.width,canvas.height);}
  function draw(data){const ctx=context();if(!ctx)return;ctx.clearRect(0,0,canvas.width,canvas.height);
    const style=getComputedStyle(canvas);ctx.strokeStyle=style.getPropertyValue('--accent').trim()||style.color;ctx.lineWidth=1.5;ctx.beginPath();
    ctx.fillStyle=style.getPropertyValue('--muted').trim()||style.color;ctx.font='10px sans-serif';
    for(const db of [-30,-60]){const y=canvas.height*(-db/90);ctx.fillText(`${db}`,3,y-2);}
    const bins=data.db,top=Math.min(20000,data.rate/2),width=canvas.width,height=canvas.height;
    // Peak-bin aggregation per pixel avoids losing a narrow tone on the log axis.
    for(let x=0;x<width;x++){const lo=20*(top/20)**(x/width),hi=20*(top/20)**((x+1)/width);let db=-120;
      for(let k=Math.max(1,Math.floor(lo*data.size/data.rate));k<=Math.min(bins.length-1,Math.ceil(hi*data.size/data.rate));k++)db=Math.max(db,bins[k]);
      const y=height*(1-Math.max(0,Math.min(1,(db+90)/90)));if(x)ctx.lineTo(x,y);else ctx.moveTo(x,y);
    }ctx.stroke();for(const f of [100,1000,10000])if(f<top)ctx.fillText(f>=1000?`${f/1000}k`:`${f}`,Math.log(f/20)/Math.log(top/20)*width,canvas.height-3);status.textContent=`FFT ${data.size} · ${(data.rate/data.size).toFixed(1)} Hz/bin · dBFS antes do volume/fade`;
  }
  function stop(){generation++;clearTimeout(timer);timer=0;worker?.terminate();worker=null;busy=false;lastFrame=-1;try{media.audioLabSpectrum?.(false);}catch{}}
  function poll(){if(!enabled||disposed||document.hidden||media.nativeBacked===false)return;
    if(busy&&performance.now()-started>1500){setEnabled(false);clear('Worker do analisador sem resposta.');notify('Analisador interrompido.');return;}
    if(!busy){try{const data=media.audioLabSpectrum(true);if(data&&data.frame!==lastFrame){lastFrame=data.frame;busy=true;started=performance.now();worker.postMessage(data);}else if(!data)clear('Aguardando PCM · reprodução mono/estéreo');}catch{setEnabled(false);notify('Não foi possível ler o analisador.');return;}}
    timer=setTimeout(poll,100);
  }
  function start(){if(!enabled||disposed||document.hidden||media.nativeBacked===false)return;
    if(!WorkerClass||typeof media.audioLabSpectrum!=='function'){enabled=false;clear('Analisador disponível no Android com worker.');return;}
    try{const token=generation;worker=new WorkerClass(new URL('./audio-lab-spectrum-worker.js',import.meta.url),{type:'module'});
      worker.onmessage=e=>{if(token!==generation||disposed)return;busy=false;if(!e.data.error)draw(e.data);else{setEnabled(false);clear('Dados indisponíveis para o analisador.');}};
      worker.onerror=()=>{if(token!==generation||disposed)return;setEnabled(false);clear('Analisador indisponível neste WebView.');notify('Worker do analisador indisponível.');};poll();
    }catch{enabled=false;stop();clear('Analisador indisponível neste WebView.');}
  }
  function setEnabled(value){enabled=!!value;stop();if(enabled)start();else clear();onEnabled(enabled);return enabled;}
  const resume=()=>{stop();if(enabled){if(document.hidden)clear('Analisador suspenso');else if(media.nativeBacked===false)clear('Vídeos usam o som original.');else start();}};
  document.addEventListener('visibilitychange',resume);media.addEventListener('loadedmetadata',resume);
  return {setEnabled,dispose(){disposed=true;enabled=false;stop();document.removeEventListener('visibilitychange',resume);media.removeEventListener('loadedmetadata',resume);}};
}

