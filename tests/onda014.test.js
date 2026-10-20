import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,existsSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {cleanCoverStyle,migratePlayerSettings,presentation,averageColor,calmColor} from '../app/src/main/assets/www/android-player-modes.js';
import {trackArtwork} from '../app/src/main/assets/www/android-vinyl.js';
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');

test('player presentation: Capa ou Vinil nas Configurações; configurações da 0.13 e 0.14 migram',()=>{
  assert.equal(cleanCoverStyle('vinyl'),'vinyl');assert.equal(cleanCoverStyle('unknown'),'cover');
  assert.deepEqual(migratePlayerSettings({playerMode:'vinyl'}),{coverStyle:'vinyl'});
  assert.deepEqual(migratePlayerSettings({playerMode:'lyrics'}),{coverStyle:'cover'});
  assert.deepEqual(migratePlayerSettings({coverStyle:'vinyl',lyricsOpen:true}),{coverStyle:'vinyl'});
  assert.equal(presentation({coverStyle:'vinyl'}),'vinyl');assert.equal(presentation({coverStyle:'cover'}),'classic');
  assert.equal(trackArtwork({artwork:'assets/local-mare.svg'}),'');assert.equal(trackArtwork({artwork:'native-art/a.jpg'}),'native-art/a.jpg');
});
test('fundo dinâmico: cor da capa calma, sem neon',()=>{
  assert.deepEqual(averageColor(new Uint8ClampedArray([200,40,40,255,200,40,40,255])),[200,40,40]);assert.equal(averageColor(new Uint8ClampedArray([0,0,0,0])),null);
  const toHsl=([r,g,b])=>{r/=255;g/=255;b/=255;const max=Math.max(r,g,b),min=Math.min(r,g,b),l=(max+min)/2,s=max===min?0:l>.5?(max-min)/(2-max-min):(max-min)/(max+min);return {s,l};};
  for(const neon of [[255,230,0],[0,255,40],[255,0,200],[250,250,250],[5,5,5]]){const {s,l}=toHsl(calmColor(neon));assert.ok(s<=.63&&l>=.21&&l<=.59,JSON.stringify({neon,s,l}));}
  assert.equal(calmColor(null),null);
});
test('0.14.1: Onda Letras removido por completo',()=>{
  for(const file of ['app/src/main/assets/www/android-lyrics.js','app/src/main/assets/www/android-lyrics.css','app/src/main/java/com/interbus/ondaplayer/NativeLyrics.java','app/src/main/java/com/interbus/ondaplayer/LyricsMetadata.java'])assert.ok(!existsSync(path.join(root,file)),file);
  const html=readFileSync(path.join(root,'app/src/main/assets/www/index.html'),'utf8'),bridge=readFileSync(path.join(root,'app/src/main/java/com/interbus/ondaplayer/MainActivity.java'),'utf8');
  assert.ok(!/lyric/i.test(html),'sem letras na tela');assert.ok(!/readLyrics|saveLyrics|chooseLyrics/.test(bridge),'sem letras na ponte Android');
});
test('0.14.1: controlador sem Volume, EQ no topo',()=>{
  const html=readFileSync(path.join(root,'app/src/main/assets/www/index.html'),'utf8');
  const player=html.slice(html.indexOf('id="expanded-player"'),html.indexOf('id="player-queixo"'));
  assert.ok(!player.includes('data-volume-popup')&&!player.includes('expanded-volume')&&!player.includes('expanded-bottom-tools'),'sem volume no player');
  const header=player.slice(player.indexOf('expanded-header'),player.indexOf('expanded-pages'));
  assert.ok(/class="player-eq-button" data-open-equalizer[^>]*>EQ</.test(header),'EQ no topo abre o equalizador existente');
  assert.ok(html.includes('id="settings-dynamic-bg"'),'opção de fundo dinâmico');
});

// 0.14 — recepção e saudação
import {cleanName,cleanProfile,dayPeriod,greeting,greetingEyebrow} from '../app/src/main/assets/www/android-welcome.js';
test('greeting follows the time of day and the saved name',()=>{
  const at=h=>new Date(2026,9,19,h,30);
  assert.equal(greeting('Jooj',at(15)),'Boa tarde, Jooj');
  assert.equal(greeting('',at(8)),'Bom dia');
  assert.equal(greeting('  Jooj  ',at(21)),'Boa noite, Jooj');
  assert.equal(greeting('Jooj',at(2)),'Boa madrugada, Jooj');
  assert.deepEqual([4,5,11,12,17,18,23].map(h=>dayPeriod(at(h))),['madrugada','manha','manha','tarde','tarde','noite','noite']);
  assert.equal(greetingEyebrow(at(2)),'O SOM BAIXINHO É TODO SEU');
  assert.equal(cleanName('<b>Jooj</b>\n'),'bJooj/b');assert.equal(cleanName('a'.repeat(40)).length,24);
  assert.deepEqual(cleanProfile({name:'Jooj',welcomed:true,scope:'device'}),{name:'Jooj',welcomed:true,scope:'device',lastScan:0});
  assert.deepEqual(cleanProfile(null),{name:'',welcomed:false,scope:'folders',lastScan:0});
});
