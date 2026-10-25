import test from 'node:test';
import assert from 'node:assert/strict';
import {createNativeMedia} from '../app/src/main/assets/www/android-media.js';

function setup(snapshot={}){
  const commands=[],files=new Map(),parts=new Map();
  const bridge={
    version:()=> 'test',snapshot:()=>JSON.stringify(snapshot),
    command:json=>commands.push(JSON.parse(json)),
    hasTrack:id=>files.has(id),
    beginTrack:(id,size)=>{parts.set(id,{size,chunks:[]});return true;},
    appendTrack:(id,data)=>{parts.get(id).chunks.push(Buffer.from(data,'base64'));return true;},
    finishTrack:id=>{const part=parts.get(id),bytes=Buffer.concat(part.chunks);if(bytes.length!==part.size)return false;files.set(id,bytes);parts.delete(id);return true;},
    abortTrack:id=>parts.delete(id),removeTrack:id=>files.delete(id),saveArtwork:()=>{}
  };
  globalThis.OndaAndroid=bridge;
  globalThis.document={hidden:false};
  const element=new EventTarget();
  Object.assign(element,{paused:true,ended:false,currentTime:0,duration:33,volume:1,muted:false,videoWidth:0,videoHeight:0,src:'',load(){},play(){this.paused=false;this.dispatchEvent(new Event('play'));return Promise.resolve();},pause(){this.paused=true;this.dispatchEvent(new Event('pause'));},getAttribute(name){return this[name];},removeAttribute(name){delete this[name];},canPlayType(){return 'probably';}});
  return {bridge,commands,files,parts,element,media:createNativeMedia(element)};
}
const a={id:'demo-orbita',title:'Órbita',artist:'ONDA',album:'Teste',url:'audio/orbita.mp3',duration:32,demo:true};
const b={...a,id:'demo-mare',title:'Maré',url:'audio/mare.mp3'};

test('Explorer timing is sent once with the intended Play and never serialized into queue metadata',async()=>{
  const {media,bridge,commands}=setup();bridge.hasTrack=()=>true;
  media.restoreNativeSession();media.beginExplorerTrace(a.id,{token:'xp-test',startedAt:performance.now()});
  media.setTrack(a);media.setQueue([a,b],'off');await media.play();
  const first=commands.find(c=>c.action==='play');assert.equal(first.explorerTrace,'xp-test');assert.ok(first.webTapToCommandMs>=0);
  assert.ok(first.queue.every(t=>!('explorerTrace' in t)));assert.ok(!('explorerTrace' in first.track));
  await media.play();assert.ok(!('explorerTrace' in commands.filter(c=>c.action==='play').at(-1)));
  media.beginExplorerTrace(a.id,{token:'xp-obsolete',startedAt:performance.now()});media.setTrack(b);await media.play();
  assert.ok(!('explorerTrace' in commands.filter(c=>c.action==='play').at(-1)));
});

test('identified device audio uses the existing native player without copying the audio bytes',async()=>{
  const {media,bridge,commands}=setup();let copies=0;
  bridge.hasTrack=id=>id==='device-reference';bridge.beginTrack=()=>{copies++;throw Error('Native references must not be copied');};
  const track={id:'device-reference',title:'Local FLAC',artist:'Artist',album:'Album',url:'native:device-reference',duration:122,nativeSource:{provider:'mediastore',uri:'content://media/external_primary/audio/media/1'}};
  media.setTrack(track);media.src=track.url;media.load();media.restoreNativeSession();await media.play();
  assert.equal(copies,0);assert.equal(commands.find(c=>c.action==='play').track.id,track.id);assert.equal(media.src,track.url);
  const sd={...track,nativeSource:{provider:'document-tree',uri:'content://com.android.externalstorage.documents/tree/SD%3AMusic/document/SD%3AMusic%2Ftrack.flac'}};
  media.setTrack(sd);media.src=sd.url;await media.play();assert.equal(copies,0,'SD references never enter the Blob copy path');assert.equal(commands.filter(c=>c.action==='play').length,2);
  bridge.hasTrack=()=>false;await assert.rejects(media.cacheTrack(track),/original está sem acesso/);assert.equal(copies,0);
});

test('opening the interface never pauses or changes the volume of an existing native session',()=>{
  const {media,commands}=setup({id:b.id,playing:true,position:14,duration:32,volume:.65,muted:false,queue:[b,a],repeat:'one'});
  media.volume=.5;media.volume=.75;media.muted=false;
  media.setTrack(a);media.src=a.url;media.load();media.setQueue([a,b],'off');
  assert.deepEqual(commands,[]);
  let restored;
  media.onNativeTrack=(id,state,restore)=>{restored={id,state,restore};media.adoptTrack(b);media.setTrack(b);media.src=b.url;media.load();};
  media.restoreNativeSession();
  assert.equal(restored.id,b.id);assert.equal(restored.restore,true);assert.equal(restored.state.queue[0].id,b.id);
  assert.equal(media.paused,false);assert.equal(media.currentTime,14);assert.equal(media.volume,.65);
  assert.deepEqual(commands,[]);
});

test('play carries metadata, native queue, repeat mode and volume without web audio playback',async()=>{
  const {media,commands,element}=setup();
  media.setTrack(a);media.src=a.url;media.load();media.setQueue([a,b],'all');media.restoreNativeSession();
  media.volume=.45;await media.play();
  const play=commands.find(c=>c.action==='play');
  assert.equal(play.track.id,a.id);assert.equal(play.track.asset,'audio/orbita.mp3');
  assert.deepEqual(play.queue.map(t=>t.id),[a.id,b.id]);assert.equal(play.repeat,'all');assert.equal(play.volume,.45);
  assert.equal(element.paused,true);assert.equal(media.paused,false);
});

test('queue advancement from the notification adopts the native track without restarting it',async()=>{
  const {media,commands}=setup();
  media.setTrack(a);media.src=a.url;media.load();media.setQueue([a,b],'off');media.restoreNativeSession();await media.play();
  globalThis.__ondaNativeState({id:a.id,playing:true,position:5,duration:32});
  let adopted;
  media.onNativeTrack=id=>{adopted=id;media.adoptTrack(b);media.setTrack(b);media.src=b.url;media.load();};
  commands.length=0;
  globalThis.__ondaNativeState({id:b.id,playing:true,position:3,duration:32});
  assert.equal(adopted,b.id);assert.equal(media.currentTime,3);assert.equal(media.paused,false);assert.equal(media.src,b.url);
  assert.deepEqual(commands,[]);
});

test('late native state from a previous song cannot undo a manual selection',async()=>{
  const {media}=setup();
  media.setTrack(a);media.src=a.url;media.load();media.setQueue([a,b],'off');media.restoreNativeSession();await media.play();
  globalThis.__ondaNativeState({id:a.id,playing:true,position:8,duration:32});
  media.setTrack(b);media.src=b.url;media.load();
  let changed=false;media.onNativeTrack=()=>{changed=true;};
  globalThis.__ondaNativeState({id:a.id,playing:false,position:8,duration:32});
  assert.equal(changed,false);assert.equal(media.src,b.url);assert.equal(media.currentTime,0);
  await media.play();globalThis.__ondaNativeState({id:b.id,playing:true,position:1,duration:32});
  assert.equal(media.currentTime,1);
});

test('pre-existing legacy audio can play while Alpha 9 never creates another private copy',async()=>{
  const {media,files}=setup();
  const bytes=Buffer.alloc(540000);for(let i=0;i<bytes.length;i++)bytes[i]=i%251;
  const track={...a,id:'local-1',demo:false,file:new Blob([bytes])};
  files.set(track.id,bytes);
  await media.cacheTrack(track);assert.deepEqual(files.get(track.id),bytes);
  track.file=new Blob([Buffer.alloc(3)]);await media.cacheTrack(track);assert.deepEqual(files.get(track.id),bytes);
  media.removeCachedTrack(track.id);assert.equal(files.has(track.id),false);
  await assert.rejects(media.cacheTrack(track),/Localize o arquivo original/);assert.equal(files.size,0);
});

test('a Blob without an accessible legacy copy requests its original instead of transferring bytes',async()=>{
  const {media,bridge,parts,files}=setup();bridge.appendTrack=()=>false;
  await assert.rejects(media.cacheTrack({...a,id:'bad',demo:false,file:new Blob(['test'])}));
  assert.equal(parts.size,0);assert.equal(files.size,0);
});

test('pause cancels a pending asynchronous play request',async()=>{
  const {media,commands}=setup();media.setTrack(a);media.load();media.restoreNativeSession();
  let finish;media.cacheTrack=()=>new Promise(resolve=>{finish=resolve;});
  const playing=media.play();media.pause();finish();
  await assert.rejects(playing,{name:'AbortError'});assert.equal(commands.some(c=>c.action==='play'),false);
});

test('a video handoff keeps the original video element and its source',()=>{
  const {media,element}=setup();media.setTrack(a);media.load();media.restoreNativeSession();
  const video={id:'video-1',kind:'video',url:'blob:local-video',duration:40};
  media.onNativeTrack=()=>{media.adoptTrack(video);media.setTrack(video);media.src=video.url;media.load();};
  globalThis.__ondaNativeState({id:video.id,video:true,playing:false,duration:40});
  assert.equal(media.nativeBacked,false);assert.equal(element.src,video.url);assert.equal(element.paused,false);
});

test('native playback errors reach the interface with an error code',async()=>{
  const {media}=setup();media.setTrack(a);media.src=a.url;media.load();media.restoreNativeSession();await media.play();
  let errors=0;media.addEventListener('error',()=>errors++);
  globalThis.__ondaNativeState({id:a.id,playing:false,duration:32,error:'Arquivo indisponível'});
  assert.equal(errors,1);assert.equal(media.error.code,4);assert.equal(media.paused,true);
});


test('renaming the current audio updates notification metadata without transport or source changes',async()=>{
  const {media,commands}=setup();media.setTrack(a);media.src=a.url;media.load();media.setQueue([a,b],'off');media.restoreNativeSession();await media.play();
  globalThis.__ondaNativeState({id:a.id,playing:true,position:17,duration:32});commands.length=0;
  media.updateMetadata({...a,title:'Meu nome novo',album:'Meu álbum'});
  assert.deepEqual(commands.map(c=>c.action),['metadata']);assert.equal(commands[0].track.title,'Meu nome novo');
  assert.equal(media.src,a.url);assert.equal(media.currentTime,17);assert.equal(media.paused,false);
  media.updateMetadata({...b,title:'Outro nome'});assert.equal(commands.length,1,'metadata for a different track cannot replace the current native session');
});

test('a paused native bookmark restores silently and carries its exact position when the user presses play',async()=>{
  const {media,commands}=setup({id:b.id,playing:false,position:17.35,duration:32,volume:.6,muted:false,queue:[b,a],repeat:'all'});
  media.setTrack(a);media.src=a.url;media.load();
  media.onNativeTrack=(id,state)=>{assert.equal(id,b.id);media.adoptTrack(b);media.setTrack(b);media.src=b.url;media.load();media.setQueue([b,a],state.repeat);};
  media.restoreNativeSession();
  assert.equal(media.currentTime,17.35);assert.equal(media.paused,true);assert.equal(commands.filter(c=>['play','pause','seek'].includes(c.action)).length,0);
  await media.play();const play=commands.find(c=>c.action==='play');assert.equal(play.track.id,b.id);assert.equal(play.position,17350);assert.deepEqual(play.queue.map(t=>t.id),[b.id,a.id]);
});

test('selecting a web video marks the native widget session as video instead of resuming previous audio',async()=>{
  const {media,commands,element}=setup();media.setTrack(a);media.load();media.setQueue([a,b],'off');media.restoreNativeSession();await media.play();commands.length=0;
  const video={id:'video-new',title:'Meu vídeo',kind:'video',url:'blob:video',duration:40};media.setTrack(video);media.src=video.url;media.load();await media.play();
  const handoff=commands.find(c=>c.action==='video');assert.equal(handoff.track.id,video.id);assert.equal(handoff.track.video,true);assert.deepEqual(handoff.queue.map(t=>t.id),[a.id,b.id]);
  assert.equal(commands.filter(c=>c.action==='play').length,0);assert.equal(element.paused,false);
});

test('equalizer changes use their own native command without changing track, queue, volume or position',async()=>{
  const {media,commands}=setup();media.setTrack(a);media.src=a.url;media.load();media.setQueue([a,b],'all');media.restoreNativeSession();await media.play();
  globalThis.__ondaNativeState({id:a.id,playing:true,position:17.25,duration:32,volume:.65});commands.length=0;
  media.setEqualizer({version:1,enabled:true,gains:[4,3,2,1,0,-1,-1,0,1,1]});
  assert.deepEqual(commands.map(c=>c.action),['equalizer']);assert.equal(commands[0].settings.gains.length,10);
  assert.equal(media.currentTime,17.25);assert.equal(media.src,a.url);assert.equal(media.volume,.65);assert.equal(media.paused,false);
  let events=0;media.addEventListener('equalizerchange',()=>events++);
  globalThis.__ondaEqualizerState({enabled:true,status:'active',bands:10});assert.equal(events,1);assert.equal(media.equalizerState().bands,10);
  media.setEqualizer({enabled:false,gains:commands[0].settings.gains});assert.deepEqual(commands[1].settings.gains,commands[0].settings.gains);
});
