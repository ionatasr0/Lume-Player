"""Apply Android-only direct-storage behavior after syncing the shared web UI."""
from pathlib import Path

def patch(web: Path):
    p=web/'app.js';s=p.read_text()
    s=s.replace("import {setupMusicDiscovery}","import {commitDirectTracks,isDirectTrack} from './android-library.js';\nimport {setupMusicDiscovery}",1)
    s=s.replace("'mediastore','document-tree'","'mediastore','document-tree','document'")
    s=s.replace('function showMediaProblem() {','function showMediaProblem(error=null) {')
    s=s.replace('else showMediaProblem();','else showMediaProblem(error);')
    s=s.replace('if(track?.nativeSource)message=',"if(track&&!track.demo&&error?.message)message=error.message;\n  else if(track?.nativeSource)message=")
    s=s.replace('url:`native:${record.id}`',"url:record.kind==='video'?`native-media/${record.id}`:`native:${record.id}`")
    s=s.replace('let playlists=null,','let musicDiscoveryControls=null;\nlet playlists=null,',1)
    s=s.replace("if(savedTrackIds.has(track.id))try{await dbRequest('readwrite',store=>store.put(toRecord(track)));}catch{}",'// Hash legacy bytes in memory; do not rewrite their Blob during discovery.')
    s=s.replace("try { await dbRequest('readwrite',store=>store.put(record)); } catch {}",'// A legacy Blob is retained until its original has been linked and committed.')
    a=s.index('async function importFiles(files) {');b=s.index('async function trackFingerprint(',a)
    s=s[:a]+'''async function importFiles(files) {
  if(state.importing){toast('Aguarde a operação atual terminar.');return;}
  await dbReady;musicDiscoveryControls?.chooseNativeFiles({allFormats:true});
}

'''+s[b:]
    a=s.index('async function addIdentifiedTracks(entries){');b=s.index('async function removeTrack()',a)
    s=s[:a]+'''async function addIdentifiedTracks(entries){
  await dbReady;
  if(state.importing)throw Error('Aguarde a operação atual terminar.');
  if(!db)throw Error('O armazenamento dos vínculos está indisponível. Tente novamente.');
  state.importing=true;document.body.classList.add('is-importing');
  try{
    const result=await commitDirectTracks(entries,{
      getTracks:()=>state.tracks,
      persist:record=>dbRequest('readwrite',store=>store.put(record)),
      apply:(record,old)=>{
        const next=materialize({...record,addedAt:record.addedAt||Date.now(),color:record.color??state.tracks.length%3});
        if(old){
          state.tracks[state.tracks.indexOf(old)]=next;
          if(state.currentId===old.id){audio.relinkTrack?.(next);updateCurrentMetadata(next);}
          if(old.kind!=='video'||state.currentId!==old.id)URL.revokeObjectURL(old.url);
          if(old.artwork?.startsWith('blob:'))URL.revokeObjectURL(old.artwork);
        }else{state.tracks.push(next);state.queue.push(next.id);state.baseQueue.push(next.id);}
        savedTrackIds.add(next.id);
      },
      commitLink:id=>audio.commitLinkedTrack?.(id)
    });
    if(result.added||result.linked){
      if(!state.currentId){state.currentId=state.queue[0];loadCurrent();}
      saveSettings();state.query='';$('search').value='';setFilter('imports',false);renderQueue();updateSettingsPanel();
    }
    return result;
  }finally{state.importing=false;document.body.classList.remove('is-importing');offlineControls?.refreshLibrary();}
}

'''+s[b:]
    s=s.replace("if(!state.importing) $('file-input').click();","if(!state.importing) importFiles([]);")
    s=s.replace('setupMusicDiscovery({ready:', 'musicDiscoveryControls=setupMusicDiscovery({ready:')
    s+='''
globalThis.__ondaChooseNativeFiles=()=>musicDiscoveryControls?.chooseNativeFiles({allFormats:true});
document.getElementById('android-link-originals')?.addEventListener('click',()=>{
  document.getElementById('settings-dialog').close();musicDiscoveryControls.dialog.showModal();
});
'''
    s=s.replace('const referenced=materialize(record);state.tracks.push(referenced);savedTrackIds.add(record.id);', 'const referenced=materialize(record);state.tracks.push(referenced);savedTrackIds.add(record.id);\n        if(record.storageVersion===3)audio.commitLinkedTrack?.(record.id);')
    anchor="function updateSettingsPanel() {"
    if anchor not in s: anchor="function updateSettingsPanel(){"
    assert anchor in s
    s=s.replace(anchor,anchor+'''
  const legacy=state.tracks.filter(t=>!t.demo&&!isDirectTrack(t));
  const linked=state.tracks.filter(t=>!t.demo&&isDirectTrack(t)).length;
  let report={};try{report=JSON.parse(globalThis.OndaAndroid?.storageReport?.()||'{}');}catch{}
  const legacyBytes=legacy.reduce((n,t)=>n+(t.file?.size||0),0)+(report.legacyBytes||0);
  const legacyCount=new Set([...legacy.map(t=>t.id),...(report.legacyIds||[])]).size;
  const summary=document.getElementById('android-storage-summary');
  if(summary)summary.textContent=`${linked} arquivos vinculados · ${legacyCount} faixas ainda têm cópias antigas${legacyBytes?' · '+(legacyBytes/1048576).toFixed(1)+' MB em cópias antigas':''}. Localize os originais para liberar espaço. Se uma cópia estiver tocando, a liberação termina ao trocar de faixa.`;
''',1)
    p.write_text(s)
    p=web/'music-discovery.js';s=p.read_text()
    s=s.replace('directory=false}={})','directory=false,allowVideos=false}={})',1)
    s=s.replace("info.kind==='audio'&&(!flacOnly", "(info.kind==='audio'||allowVideos&&info.kind==='video')&&(!flacOnly",1)
    s=s.replace('directory=false,existing=[]','directory=false,allowVideos=false,linkLegacy=false,existing=[]',1)
    s=s.replace('const tracks=[],hashes=', 'const legacyByHash=new Map();\n  const rememberLegacy=(track,hash)=>{if(!track.nativeSource&&hash&&!track.demo){const group=legacyByHash.get(hash)||[];if(!group.includes(track.id))group.push(track.id);legacyByHash.set(hash,group);}};\n  for(const track of existing)rememberLegacy(track,track.contentHash);\n  const tracks=[],hashes=',1)
    s=s.replace('flacOnly,path,directory}', 'flacOnly,path,directory:directory&&item.nativeSource?.provider!==\'document\',allowVideos}')
    s=s.replace('if(hash)hashes.add(hash);','if(hash){hashes.add(hash);rememberLegacy(old,hash);}')
    s=s.replace('uris.has(item.nativeSource.uri)){', 'uris.has(item.nativeSource.uri)&&!(linkLegacy&&existing.some(t=>!t.demo&&!t.nativeSource))){')
    s=s.replace('if(hashes.has(contentHash)){stats.duplicates++;continue;}', 'const legacyIds=linkLegacy&&item.nativeSource?(legacyByHash.get(contentHash)||[]):[];\n      if(hashes.has(contentHash)&&!legacyIds.length){stats.duplicates++;continue;}')
    s=s.replace('...tags,...item,file:item.file,path,contentHash,','...tags,...item,legacyIds:legacyIds.length?legacyIds:undefined,file:item.file,path,contentHash,')
    s=s.replace("scanFolder:(flacOnly,options)=>request('scanMusicFolder',[flacOnly],options),", "scanFolder:(flacOnly,options)=>request('scanMusicFolder',[flacOnly],options),pickFiles:(flacOnly,videos,options)=>request('pickMusicFiles',[flacOnly,videos],options),")
    s=s.replace("JSON.stringify(tracks.map(t=>t.token))", "JSON.stringify(tracks.flatMap(t=>t.legacyIds?.length?t.legacyIds.map(id=>({token:t.token,id,expectedHash:t.contentHash})):t.token))")
    p.write_text(s)
    p=web/'music-discovery-ui.js';s=p.read_text()
    s=s.replace("const nativeFolders=", "const nativeFiles=!!native&&typeof globalThis.OndaAndroid?.pickMusicFiles==='function';\n  const nativeFolders=",1)
    s=s.replace("$('environment').textContent=native?", "$('environment').textContent=native?")
    s=s.replace("No Android, encontre músicas em Music e Download no armazenamento interno e no cartão SD. A busca e a seleção de pasta usam referências aos arquivos, sem copiar o áudio.","Músicas e vídeos ficam no armazenamento interno ou no cartão SD. O Onda salva somente os vínculos, informações e miniaturas. Cópias antigas serão substituídas apenas ao reconhecer e vincular os originais.")
    s=s.replace("async function scan(source,{directory=false,nativeScan=false,sdFolder=false}={})", "async function scan(source,{directory=false,nativeScan=false,sdFolder=false,selectedFiles=false,allowVideos=false}={})")
    s=s.replace("(sdFolder?native.scanFolder:native.scan)($('flac').checked,{signal,onProgress:progress})", "(selectedFiles?native.pickFiles($('flac').checked,allowVideos,{signal,onProgress:progress}):(sdFolder?native.scanFolder:native.scan)($('flac').checked,{signal,onProgress:progress}))")
    s=s.replace("directory:directory||nativeScan,existing:", "directory:directory||nativeScan,allowVideos,linkLegacy:true,existing:")
    s=s.replace("if(!items.length)$('status')", "const links=items.reduce((sum,t)=>sum+(t.legacyIds?.length||0),0);\n      if(links)$('status').textContent+=` ${links} cópias antigas poderão ser vinculadas aos originais, liberando espaço após confirmar.`;\n      if(!items.length)$('status')",1)
    s=s.replace("path.textContent=(item.storageLabel?", "if(item.legacyIds?.length)details.textContent+=' · Vincular original';path.textContent=(item.storageLabel?",1)
    s=s.replace("$('files').addEventListener('click',()=>{$('file-input').value='';$('file-input').click();});", "$('files').addEventListener('click',()=>{if(nativeFiles){scan(null,{nativeScan:true,selectedFiles:true});return;}$('file-input').value='';$('file-input').click();});")
    s=s.replace("$('confirm').textContent=`Adicionar ${selected.size||''} ${selected.size===1?'música':'músicas'}`;", "const linking=[...selected].some(i=>items[i]?.legacyIds?.length);\n    $('confirm').textContent=linking?'Vincular originais e adicionar':`Adicionar ${selected.size||''} ${selected.size===1?'música':'músicas'}`;")
    s=s.replace("novas para revisar", "para revisar")
    s=s.replace("${result.duplicates?' · '", "${result.linked?' · '+result.linked+' originais vinculados':''}${result.duplicates?' · '")
    s=s.replace("selection();return {dialog};", "selection();return {dialog,chooseNativeFiles:({allFormats=false}={})=>{if(!dialog.open)dialog.showModal();if(allFormats)$('flac').checked=false;return scan(null,{nativeScan:true,selectedFiles:true,allowVideos:allFormats});}};")
    p.write_text(s)
    p=web/'index.html';s=p.read_text()
    section='''<div class="settings-section"><h3>Arquivos no aparelho</h3><p id="android-storage-summary">Lendo vínculos e cópias de versões anteriores…</p><button class="settings-link" id="android-link-originals"><span><strong>Localizar originais de versões anteriores</strong><small>Vincular os arquivos e liberar cópias antigas sem perder playlists ou favoritos.</small></span><svg><use href="#i-arrow"/></svg></button></div>'''
    s=s.replace('<div class="settings-section"><h3>Neste aparelho</h3>',section+'<div class="settings-section"><h3>Neste aparelho</h3>',1)
    s=s.replace('A biblioteca do aplicativo é independente da biblioteca do navegador. Desinstalar ou limpar os dados do aplicativo remove as importações.','O APK lê os arquivos originais do aparelho e do cartão. Desinstalar ou limpar os dados remove vínculos e configurações; os originais permanecem nos seus locais.')
    s=s.replace('Arquivos salvos neste aplicativo','Arquivos no aparelho e no cartão')
    p.write_text(s)

if __name__=='__main__':
    patch(Path(__file__).resolve().parent/'app/src/main/assets/www')
