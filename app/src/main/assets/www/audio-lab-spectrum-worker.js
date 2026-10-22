import {spectrum} from './audio-lab-spectrum.js';
self.onmessage=event=>{try{const result=spectrum(event.data.samples,event.data.rate);self.postMessage({...result,frame:event.data.frame},[result.db.buffer]);}catch{self.postMessage({error:true});}};
