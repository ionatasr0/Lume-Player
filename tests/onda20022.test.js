// Onda 0.200.22.10b1 — identidade neutra (cinza), logo verde, biblioteca estilo coleção, Glass mais transparente e Capas do Onda.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,readdirSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {COVER_TEMPLATES,coverSvg,coverTitle,validCoverTemplate} from '../app/src/main/assets/www/android-covers.js';
import {cleanPlaylist} from '../app/src/main/assets/www/playlists.js';

const root=fileURLToPath(new URL('..',import.meta.url));
const www=file=>readFileSync(path.join(root,'app/src/main/assets/www',file),'utf8');
const hue=hex=>{const [r,g,b]=[1,3,5].map(i=>parseInt(hex.slice(i,i+2),16)/255),max=Math.max(r,g,b),min=Math.min(r,g,b),d=max-min;if(!d)return {h:0,s:0};
  const l=(max+min)/2,s=d/(1-Math.abs(2*l-1));let h=max===r?((g-b)/d)%6:max===g?(b-r)/d+2:(r-g)/d+4;return {h:(h*60+360)%360,s};};

test('capas do Onda: 8 artes, nome escrito na capa, seguro e cabendo',()=>{
  assert.equal(COVER_TEMPLATES.length,8);assert.equal(new Set(COVER_TEMPLATES.map(t=>t.id)).size,8);
  for(const t of COVER_TEMPLATES){const svg=coverSvg(t.id,'Playlist do Jooj');assert.match(svg,/^<svg class="onda-cover" viewBox="0 0 512 512"/);assert.match(svg,/>Playlist do<\/text>/);assert.match(svg,/>Jooj<\/text>/);}
  assert.doesNotMatch(coverSvg('farol','<img onerror=x>'),/<img/,'nome escapado');
  assert.doesNotMatch(coverSvg('farol',''),/<text/,'sem nome, só a arte');
  assert.deepEqual(coverTitle('Rock'),{size:60,lines:['Rock']});
  const long=coverTitle('Músicas para estudar de madrugada com chuva lá fora');assert.equal(long.lines.length,2);assert.ok(long.lines[1].endsWith('…'));
  // Ids de gradiente únicos: várias capas iguais na mesma tela não se confundem.
  const ids=[coverSvg('mar-aberto','a'),coverSvg('mar-aberto','b')].map(s=>s.match(/linearGradient id="([^"]+)"/)[1]);assert.notEqual(ids[0],ids[1]);
  assert.equal(validCoverTemplate('farol'),true);assert.equal(validCoverTemplate('nada'),false);
});

test('playlist guarda a capa escolhida (e só quando escolhida)',()=>{
  assert.equal(cleanPlaylist({id:'p',name:'X',trackIds:[],coverTemplate:'farol'}).coverTemplate,'farol');
  assert.equal('coverTemplate' in cleanPlaylist({id:'p',name:'X',trackIds:[]}),false);
  assert.equal('coverTemplate' in cleanPlaylist({id:'p',name:'X',trackIds:[],coverTemplate:'<script>'}),false);
  const ui=www('playlist-ui.js');
  assert.match(ui,/if\(validCoverTemplate\(record\.coverTemplate\)\)return coverSvg\(record\.coverTemplate,record\.name\);/,'o nome atual vai na capa (renomear atualiza)');
  assert.match(ui,/draft\.cover=cover;delete draft\.coverTemplate;/,'foto da galeria substitui a capa do Onda');
  assert.match(www('index.html'),/id="cover-templates"/);
});

test('identidade oficial: paletas centralizadas, marca verde e controles sem cores fixas',()=>{
  const files=readdirSync(path.join(root,'app/src/main/assets/www')).filter(f=>f.endsWith('.css')&&f!=='design-tokens.css'&&f!=='home44.css');
  for(const f of files)assert.doesNotMatch(www(f).replace(/\/\*[\s\S]*?\*\//g,''),/#[0-9a-fA-F]{3,8}\b/,f+' usa tokens');
  const tokens=www('design-tokens.css');
  assert.match(tokens,/--color-bg:#000000;/);assert.match(tokens,/--color-brand:#C8E77A;/);
  assert.match(tokens,/:root\[data-theme=classic\]/);assert.match(tokens,/--color-bg:#FFFFFF;/);
  assert.match(tokens,/--color-action:#FFFFFF;/);assert.match(tokens,/--color-action:#111111;/);
  assert.match(www('android-neutral.css'),/svg:has\(>\[data-logo-wave\]\)/);
  assert.match(www('assets/icon.svg'),/#d0e89d/,'o asset atual é preservado até a etapa de navegação');
});


test('Glass is removed from settings, startup and the shipped visual effects',()=>{
  assert.doesNotMatch(www('index.html'),/settings-style|Onda Glass|glass-ambient|android-glass/);
  assert.doesNotMatch(www('design-tokens.css')+www('android-neutral.css'),/data-glass=true|--glass-/);
  assert.doesNotMatch(www('app.js'),/glow\.style\.background|settings-style|state\.glass/);
});
