// Onda 0.14.2 — movimento: tokens centralizados, só transform/opacity, opacidade por distância e rolagem com easing próprio.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {lyricOpacity,LYRIC_FADE,glideDuration,easeOutQuart} from '../app/src/main/assets/www/android-lyrics.js';

const www=fileURLToPath(new URL('../app/src/main/assets/www/',import.meta.url));
const read=file=>readFileSync(path.join(www,file),'utf8');

test('verso ativo em 1, vizinhos mais visíveis que os distantes, passados um pouco mais apagados',()=>{
  assert.equal(lyricOpacity(0),1);
  for(let d=1;d<LYRIC_FADE.length;d++){assert.ok(lyricOpacity(d)<lyricOpacity(d-1),`distância ${d}`);assert.ok(lyricOpacity(-d,true)<lyricOpacity(d),`passado ${d}`);assert.ok(lyricOpacity(d)>.2);}
  assert.equal(lyricOpacity(40),LYRIC_FADE.at(-1),'distantes param num piso legível');
  assert.equal(lyricOpacity(-2),lyricOpacity(2));
});

test('rolagem até o verso: easing próprio, termina exato e dura mais para saltos maiores (com teto)',()=>{
  assert.equal(easeOutQuart(0),0);assert.equal(easeOutQuart(1),1);assert.equal(easeOutQuart(2),1);
  assert.ok(easeOutQuart(.25)>.6,'começa rápido e assenta devagar');
  for(let p=.1;p<1;p+=.1)assert.ok(easeOutQuart(p)>=easeOutQuart(p-.1));
  assert.ok(glideDuration(40)<glideDuration(400));assert.ok(glideDuration(-400)===glideDuration(400));assert.ok(glideDuration(99999)<=720);
});

test('tokens de movimento centralizados e carregados por último',()=>{
  const css=read('android-motion.css');
  for(const token of ['--ease-out','--ease-in','--ease-spring','--dur-fast','--dur-med','--dur-slow','--dur-lyric','--dur-ambient','--stagger'])assert.match(css,new RegExp(token+':'),token);
  assert.match(css,/--ease-out:cubic-bezier\(\.22,1,\.36,1\)/);assert.match(css,/--dur-lyric:350ms/);
  const html=read('index.html'),links=[...html.matchAll(/href="([^"]+\.css)"/g)].map(m=>m[1]);
  assert.equal(links.at(-2),'android-motion.css','motion depois dos estilos de componentes');assert.equal(links.at(-1),'design-tokens.css');
  assert.match(html,/<script type="module" src="android-motion.js"><\/script>/);
});

test('só transform e opacity se movem; nada de blur, largura, altura ou top animados',()=>{
  const css=read('android-motion.css').replace(/\/\*[\s\S]*?\*\//g,'');
  // color/background-color: troca de cor do botão e do verso (pintura, sem layout); overlay/display: saída do diálogo.
  const allowed=new Set(['none','transform','opacity','color','background-color','overlay','display']);
  for(const [,value] of css.matchAll(/transition:([^;}]+)/g))
    for(const part of value.split(','))assert.ok(allowed.has(part.trim().split(/\s+/)[0]),`propriedade animada: ${part.trim()}`);
  assert.doesNotMatch(css,/transition-property|@keyframes/);
  const js=read('android-motion.js')+read('android-lyrics.js');
  for(const keyframes of js.matchAll(/(?:enter\([^,]+,|animate\(\[)\{([^}]*)\}/g))
    for(const prop of keyframes[1].matchAll(/([a-zA-Z]+):/g))assert.ok(['offset','opacity','transform'].includes(prop[1]),`keyframe com ${prop[1]}`);
  assert.match(read('android-lyrics.js'),/viewport\.scrollTop=start\+delta\*easeOutQuart/,'rolagem própria escreve só scrollTop');
  assert.doesNotMatch(read('android-lyrics.js'),/behavior:'smooth'/);
});

test('sem movimento quando as animações estão desligadas ou o sistema pede menos movimento',()=>{
  const css=read('android-motion.css'),js=read('android-motion.js');
  assert.match(css,/@media\(prefers-reduced-motion:reduce\)/);assert.match(css,/body\.reduce-motion \.lyrics-viewport/);assert.match(css,/body\.reduce-motion dialog/);
  assert.match(js,/reduce-motion/);assert.match(js,/prefers-reduced-motion: reduce/);
  assert.match(js,/if\(reducedMotion\(\)\)return track\(element\.animate\(\[\{offset:0,opacity:0\}\]/,'reduzido: só opacidade');
  assert.match(read('android-ambient.js'),/layer\.style\.transition=motionEnabled\(\)&&native\?\.ambientMotionAllowed\?\.\(\)!==false\?'':'none'/);
});

test('o movimento nunca toca no áudio',()=>{
  const js=read('android-motion.js');
  assert.doesNotMatch(js,/command\(|OndaAndroid|\.play\(|\.pause\(|currentTime\s*=/);
});

