import test from 'node:test';
import assert from 'node:assert/strict';
import {migrateNativePlaylists,persistNativePlaylist,readNativePlaylistTracks} from '../app/src/main/assets/www/android-player-library.js';
test('native playlist migration preserves IDs, order, covers and timestamps and never reimports stale backup',async()=>{
 let ready=false,staging=[],records=[];
 globalThis.OndaAndroid={playerLibrary(operation,raw){const data=JSON.parse(raw);let result={ok:true};
  if(operation==='status')result.ready=ready;
  if(operation==='begin')staging=[];
  if(operation==='import')staging.push(data.record);
  if(operation==='commit'){records=staging;ready=true;}
  if(operation==='list')Object.assign(result,{records,more:false});
  if(operation==='put'){records=[{...data.record,nativeRevision:1}];result.record=records[0];}
  return JSON.stringify(result);
 }};
 try{
  const cover=new Blob([new Uint8Array([0,128,255,45])],{type:'image/png'});
  const old={id:'original',name:'Escolha',trackIds:['b','a'],createdAt:12,updatedAt:20,cover};
  const result=(await migrateNativePlaylists([old]))[0];assert.equal(result.id,old.id);assert.deepEqual(result.trackIds,old.trackIds);assert.equal(result.createdAt,12);assert.equal(result.cover.type,cover.type);assert.deepEqual(new Uint8Array(await result.cover.arrayBuffer()),new Uint8Array(await cover.arrayBuffer()));
  await persistNativePlaylist({...result,trackIds:['b','a','c']});
  assert.deepEqual((await migrateNativePlaylists([old]))[0].trackIds,['b','a','c']);
 }finally{delete globalThis.OndaAndroid;}
});
test('native imported tracks are read in bounded pages without invoking browser persistence',()=>{
 const requests=[];
 globalThis.OndaAndroid={playerLibrary(operation,raw){const data=JSON.parse(raw);requests.push([operation,data]);assert.equal(operation,'native-tracks');return JSON.stringify({ok:true,records:[{id:'track-'+data.offset,nativeSource:{uri:'content://'+data.offset}}],more:data.offset===0});}};
 try{
  assert.deepEqual(readNativePlaylistTracks().map(t=>t.id),['track-0','track-100']);
  assert.deepEqual(requests.map(([,data])=>data),[{offset:0,limit:100},{offset:100,limit:100}]);
 }finally{delete globalThis.OndaAndroid;}
});

