import {cleanTrackEdit,hasAlbum} from './track-metadata.js';

export function setupTrackEditor({getTrack,persist,onChange,notify}){
  const $=id=>document.getElementById(id),dialog=$('track-editor'),form=$('track-edit-form');
  let editing=null,busy=false,returnFocus=null;
  const fields=['title','artist','album','albumArtist'];
  function message(value){$('track-edit-message').textContent=value;$('track-edit-message').hidden=!value;}
  function open(id){
    const track=getTrack(id);if(!track||busy)return;
    editing=id;returnFocus=document.activeElement;message('');
    for(const field of fields)$(`edit-${field}`).value=field==='album'&&!hasAlbum(track)?'':track[field]||'';
    $('track-edit-file').textContent=track.fileName||'Instrumental da Sessão ONDA';
    dialog.showModal();$('edit-title').focus();$('edit-title').select();
  }
  form.addEventListener('submit',async event=>{
    event.preventDefault();if(busy||!editing)return;
    const track=getTrack(editing);if(!track)return;
    const values=Object.fromEntries(fields.map(field=>[field,$(`edit-${field}`).value]));
    const edit=cleanTrackEdit(values,track);
    if(!edit){message('Dê um nome para a faixa.');$('edit-title').focus();return;}
    const next={...track,...edit,metadataEditedAt:Date.now(),tagVersion:2};
    busy=true;dialog.setAttribute('data-busy','');$('save-track-edit').disabled=true;message('Salvando…');
    try{
      const durable=await persist(next);
      Object.assign(track,next);onChange(track);
      dialog.close();notify(durable?'Informações da faixa atualizadas.':'Informações atualizadas apenas nesta sessão.');
    }catch{message('Não foi possível salvar. Suas alterações estão aqui para tentar novamente.');}
    finally{busy=false;dialog.removeAttribute('data-busy');$('save-track-edit').disabled=false;}
  });
  dialog.addEventListener('cancel',event=>{if(busy)event.preventDefault();});
  dialog.addEventListener('close',()=>{editing=null;if(returnFocus?.isConnected&&!returnFocus.closest('dialog:not([open])'))returnFocus.focus({preventScroll:true});});
  return {open};
}
