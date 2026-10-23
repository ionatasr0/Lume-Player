import test from 'node:test';
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
import {trackFormatLabel,setupFolderSourceKeys} from '../app/src/main/assets/www/main-screens.js';

test('format badges show supplied file metadata and leave unknown formats unlabelled',()=>{
 for(const format of ['FLAC','MP3','AAC','OGG','OPUS','WAV','ALAC'])assert.equal(trackFormatLabel({format}),format);
 assert.equal(trackFormatLabel({format:' mp3 '}),'MP3');
 for(const format of [undefined,'','Áudio','Unknown','Local','Vídeo'])assert.equal(trackFormatLabel({format}),'');
 const track={format:'FLAC',sampleRate:96000};trackFormatLabel(track);assert.deepEqual(track,{format:'FLAC',sampleRate:96000});
});
test('folder source tabs support arrow, home and end keys through the existing click action',()=>{
 const dom=new JSDOM('<div id="source"><button data-source="library">Na biblioteca</button><button data-source="device">No aparelho</button></div>');
 const source=dom.window.document.getElementById('source'),tabs=[...source.children],selected=[];setupFolderSourceKeys(source);
 source.addEventListener('click',e=>selected.push(e.target.dataset.source));
 tabs[0].dispatchEvent(new dom.window.KeyboardEvent('keydown',{key:'ArrowRight',bubbles:true,cancelable:true}));assert.equal(dom.window.document.activeElement,tabs[1]);
 tabs[1].dispatchEvent(new dom.window.KeyboardEvent('keydown',{key:'Home',bubbles:true,cancelable:true}));assert.equal(dom.window.document.activeElement,tabs[0]);
 tabs[0].dispatchEvent(new dom.window.KeyboardEvent('keydown',{key:'End',bubbles:true,cancelable:true}));assert.deepEqual(selected,['device','library','device']);dom.window.close();
});
