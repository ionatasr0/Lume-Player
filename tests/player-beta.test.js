import test from 'node:test';
import assert from 'node:assert/strict';
import {playbackOrigin} from '../app/src/main/assets/www/player-beta.js';

test('playback origin names the screen the queue came from',()=>{
  assert.equal(playbackOrigin({section:'home',title:'Minha Biblioteca'}),'Início');
  assert.equal(playbackOrigin({section:'search',title:'Pesquisar'}),'Pesquisar');
  assert.equal(playbackOrigin({section:'folders',title:'meus forró'}),'meus forró');
  assert.equal(playbackOrigin({section:'files',title:'  Suas   favoritas '}),'Suas favoritas');
  assert.equal(playbackOrigin({section:'files',title:''}),'Minha Biblioteca');
  assert.equal(playbackOrigin({section:'folders',title:''}),'Pastas');
  assert.equal(playbackOrigin({section:'files',title:'x'.repeat(61)}),'Minha Biblioteca');
  assert.equal(playbackOrigin(),'Minha Biblioteca');
});
