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

test('identidade neutra: cinzas no app, verde só na marca, preto profundo no escuro',()=>{
  const files=readdirSync(path.join(root,'app/src/main/assets/www')).filter(f=>f.endsWith('.css')&&f!=='android-neutral.css');
  const colored=[];
  for(const f of files)for(const m of www(f).matchAll(/#([0-9a-fA-F]{6})\b/g)){const {h,s}=hue('#'+m[1]);if(((h>=50&&h<=170)||(h>=200&&h<=250))&&s>.12&&!/^#(5c8dff|7cc6e8|e9f7ff|bfe3f5|e6f3fa|2b6f93|4aa3d0|2b5a73|cfe8f5)$/i.test(m[0]))colored.push(`${f}:${m[0]}`);}
  assert.deepEqual(colored.filter(c=>!/android-card-art\.css|android-labs|android-player-tools\.css|android-explorer\.css:#d0e89d$/.test(c)),[],'sem verde nem azul de identidade sobrando');
  const neutral=www('android-neutral.css');
  assert.match(neutral,/--bg:#000;/);assert.match(neutral,/--accent:#ffffff;/);assert.match(neutral,/--accent:#111;/);
  assert.match(neutral,/--brand:#d0e89d;/,'logo verde no escuro');assert.match(neutral,/--brand:#436525;/,'logo verde no claro');
  assert.match(neutral,/svg:has\(>\[data-logo-wave\]\)/);
  const html=www('index.html');assert.ok(html.indexOf('android-neutral.css')<html.indexOf('android-motion.css'));assert.doesNotMatch(html,/android-blue\.css/);
  assert.match(www('assets/icon.svg'),/#d0e89d/,'ícone verde de antes');
  assert.match(readFileSync(path.join(root,'app/src/main/res/values/styles.xml'),'utf8'),/windowBackground">#000000/);
});

test('Minha Biblioteca no estilo coleção: categorias, voltar e playlists em lista',()=>{
  const html=www('index.html'),app=www('app.js');
  for(const f of ['playlists','albums','all','artists','genres','favorites'])assert.match(html,new RegExp(`data-collection="${f}"`));
  assert.doesNotMatch(html,/data-collection="folders"/,'2026: Pastas é aba da barra, não categoria da Biblioteca');
  assert.doesNotMatch(html,/collection-recent|Atividade recente/,'0.14.15: sem Atividade recente');assert.match(html,/id="library-back"/);assert.match(html,/id="playlist-create"[^>]*hidden>.*Criar…/);
  assert.match(app,/filter:'collection'/,'abre na coleção');assert.match(app,/collection:'Minha Biblioteca', all:'Músicas'/);
  assert.match(app,/const tracks = collectionMode\|\|videoMode \? \[\] : viewTracks\(\);/,'coleção não monta a lista inteira');
  assert.match(www('playlist-ui.js'),/<small class="playlist-card-by">por você<\/small>/);
  assert.match(www('android-neutral.css'),/\.library-tabs\{display:none!important\}/);
});

test('Onda Glass mais transparente, com a cor da capa no fundo',()=>{
  const neutral=www('android-neutral.css');
  assert.match(neutral,/--glass-fill:rgba\(40,40,40,\.16\)/);assert.match(neutral,/--glass-blur:26px/);
  assert.match(www('index.html'),/<div id="glass-ambient" aria-hidden="true"><\/div>/);
  assert.match(www('app.js'),/glow\.style\.background=`radial-gradient/,'só o elemento de fundo muda (sem recalcular a página)');
});
