import test from 'node:test';
import assert from 'node:assert/strict';
import {coverTiles,collectionMeta,sameQueue} from '../app/src/main/assets/www/android-library-v2.js';
test('library mosaics use real distinct album covers, never placeholder assets or invented artwork',()=>{
 const tracks=[{artwork:'assets/local-orbita.svg'},{album:'A',artist:'X',artwork:'native-art/1.jpg'},{album:'A',artist:'X',artwork:'native-art/2.jpg'},{album:'B',artist:'Y',artwork:'native-art/3.jpg'}];const before=JSON.stringify(tracks);
 assert.deepEqual(coverTiles(tracks),['native-art/1.jpg','native-art/3.jpg']);assert.equal(JSON.stringify(tracks),before);assert.deepEqual(coverTiles(),[]);
});
test('folder sizes require complete supplied byte metadata and source restoration requires the same queue',()=>{
 assert.equal(collectionMeta([{fileSize:1073741824},{fileSize:1073741824}]),'2 GB · 2 faixas');assert.equal(collectionMeta([{fileSize:500},{}]),'2 faixas');assert.equal(collectionMeta([]),'0 faixas');
 assert.equal(sameQueue(['a','b'],['b','a']),true);assert.equal(sameQueue(['a'],['b']),false);assert.equal(sameQueue(['a','b'],['a']),false);
});

import {JSDOM} from 'jsdom';
import {setupLibraryV2} from '../app/src/main/assets/www/android-library-v2.js';
test('green source border follows explicit identity, pause and live membership rather than browsing or shared tracks',()=>{
 const dom=new JSDOM('<div id="library-collection"><div id="library-v2-folders"></div><div id="library-v2-playlists"></div></div>',{url:'https://onda.test'}),doc=dom.window.document,track={id:'a',title:'A',artist:'Artist',artwork:'native-art/a.jpg',album:'Album',duration:60};
 const folders=['one','two'].map(id=>({id,name:id,tracks:[track]})),playlists=[{id:'p',name:'P',trackIds:['a']}];let playing=true,currentId='a',queue=['a'];
 dom.window.localStorage.setItem('onda:library-playlist-stars',JSON.stringify(['p']));
 const ui=setupLibraryV2({doc,storage:dom.window.localStorage,getData:()=>({folders,playlists,favorites:[],byId:new Map([['a',track]])}),getPlayback:()=>({currentId,playing,queue}),cover:()=>'',escape:String,icon:()=>'',onRefresh(){}});
 ui.render();assert.equal(doc.querySelectorAll('.is-playing-source').length,0);ui.setSource('folder','one',['a']);assert.equal(doc.querySelector('.is-playing-source').dataset.sourceId,'one');assert.equal(doc.querySelectorAll('.is-playing-source').length,1);
 folders[0].tracks.push({...track,id:'b'});ui.render();ui.setFolderFromQueue('one',['a']);currentId='b';queue=['a','b'];ui.updatePlaying();assert.equal(doc.querySelector('.is-playing-source').dataset.sourceId,'one','progressive folder queue keeps its source when the next known track arrives');currentId='a';queue=['a'];
 playing=false;ui.updatePlaying();assert.equal(doc.querySelectorAll('.is-playing-source').length,0);playing=true;ui.setSource('playlist','p',['a']);assert.equal(doc.querySelector('.is-playing-source').dataset.sourceId,'p');
 playlists[0].trackIds=[];ui.render();assert.equal(doc.querySelectorAll('.is-playing-source').length,0,'removing current membership cannot leave a false border');dom.window.close();
});
