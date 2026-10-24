import test from 'node:test';
import assert from 'node:assert/strict';
import {musicFileAvailable,filePayload,applyFileResult} from '../app/src/main/assets/www/music-file.js';

const bridge={openMusicFile(){return true;}};
const track={id:'device-1',title:'Velho',artist:'Fulano',album:'Disco',albumArtist:'',trackNumber:2,fileName:'velho.flac',fileSize:10,lastModified:20,contentHash:'sha256:aa',
  nativeSource:{provider:'mediastore',uri:'content://media/external/audio/media/5',volume:'external'}};

test('Objetivo 3: a tela nativa só vale para músicas com arquivo e com a ponte nova',()=>{
  assert.equal(musicFileAvailable(track,bridge),true);
  for(const t of [{...track,demo:true},{...track,kind:'video'},{...track,external:true},{...track,preview:true},null])assert.equal(musicFileAvailable(t,bridge),false);
  assert.equal(musicFileAvailable(track,{}),false,'APK antigo: editor da biblioteca');
  assert.deepEqual(JSON.parse(filePayload(track)),{id:'device-1',title:'Velho',artist:'Fulano',album:'Disco',albumArtist:'',trackNumber:'2',fileName:'velho.flac',format:'',demo:false,video:false});
});
test('resultado da edição atualiza informações e o registro do arquivo, sem perder a origem',()=>{
  const next=applyFileResult(track,{id:'device-1',track:{title:'Novo',artist:'',album:'Álbum',albumArtist:'Vários',trackNumber:'3/12',year:'1999',genre:'MPB'},
    file:{fileSize:11,lastModified:30,contentHash:'sha256:bb',fileName:'novo.flac',nativeSource:{uri:'content://media/external/audio/media/5'}}},1000);
  assert.equal(next.title,'Novo');assert.equal(next.artist,'Artista desconhecido');assert.equal(next.album,'Álbum');assert.equal(next.albumArtist,'Vários');
  assert.equal(next.trackNumber,3);assert.equal(next.year,'1999');assert.equal(next.genre,'MPB');assert.equal(next.metadataEditedAt,1000);
  assert.equal(next.fileSize,11);assert.equal(next.lastModified,30);assert.equal(next.contentHash,'sha256:bb');assert.equal(next.fileName,'novo.flac');
  assert.equal(next.nativeSource.provider,'mediastore');assert.equal(track.title,'Velho','original intacto');
  const renamed=applyFileResult(track,{id:'device-1',file:{fileName:'outro.flac'}});
  assert.equal(renamed.fileName,'outro.flac');assert.equal(renamed.title,'Velho');assert.equal(renamed.metadataEditedAt,undefined);
  assert.equal(applyFileResult(track,{id:'device-1',deleted:true}),null);
  assert.equal(applyFileResult(track,{id:'outra'}),null);
  assert.equal(applyFileResult(track,{id:'device-1',track:{title:'  '}}),null,'sem título não muda nada');
});
