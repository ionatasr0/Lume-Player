// Onda 0.200.21.10b3 — identidade azul (preto profundo no escuro) e Capas do Onda com o nome da playlist.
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

test('identidade azul: sem verde nas folhas de estilo e preto profundo no escuro',()=>{
  const files=readdirSync(path.join(root,'app/src/main/assets/www')).filter(f=>f.endsWith('.css'));
  const greens=[];
  for(const f of files)for(const m of www(f).matchAll(/#([0-9a-fA-F]{6})\b/g)){const {h,s}=hue('#'+m[1]);if(h>=50&&h<=170&&s>.12)greens.push(`${f}:${m[0]}`);}
  assert.deepEqual(greens,[],'nenhuma cor verde sobrando');
  const blue=www('android-blue.css');assert.match(blue,/--bg:#000;/);assert.match(blue,/--accent:#5c8dff;/);assert.match(blue,/--accent:#1a23b8;/);
  const html=www('index.html');assert.ok(html.indexOf('android-blue.css')<html.indexOf('android-motion.css'));assert.doesNotMatch(html,/<option value="amoled">/);
  assert.match(www('app.js'),/if\(state\.theme==='amoled'\)state\.theme='dark';/);
  assert.match(readFileSync(path.join(root,'app/src/main/res/values/styles.xml'),'utf8'),/colorAccent">#5C8DFF/);
  assert.match(www('assets/icon.svg'),/#0a0a8c/);
});
