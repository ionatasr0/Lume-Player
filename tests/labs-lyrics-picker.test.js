// .lrc: o arquivo da letra precisa ser escolhível, e o .lrc "com o nome da faixa" precisa ser achado.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=p=>readFileSync(new URL(`../${p}`,import.meta.url),'utf8');

test('o input de letras da WebView abre um seletor sem filtro, não o seletor de músicas',()=>{
  const main=read('app/src/main/java/com/interbus/ondaplayer/MainActivity.java');
  const chooser=main.slice(main.indexOf('onShowFileChooser'),main.indexOf('onShowCustomView'));
  assert.match(chooser,/v\.equals\("\.lrc"\)\|\|v\.equals\("\.txt"\)\|\|v\.startsWith\("text\/"\)/);
  assert.match(chooser,/if\(!text&&\(accepts\.length==0/,'letra não cai no __ondaChooseNativeFiles (audio/*)');
  assert.match(read('app/src/main/assets/www/index.html'),/id="lyrics-file" type="file" accept="\.lrc,\.txt,text\/plain"/);
});

test('seletor nativo mostra todos os arquivos e aceita a letra pelo conteúdo',()=>{
  assert.match(read('app/src/main/kotlin/com/interbus/ondaplayer/NativePlayerTools.kt'),/picker\.launch\(arrayOf\("\*\/\*"\)\)/);
  const store=read('app/src/main/kotlin/com/interbus/ondaplayer/NativeLyricsStore.kt');
  assert.match(store,/require\(LyricsFileCheck\.looksLikeText\(text\)\)/);
  assert.doesNotMatch(store,/endsWith\("\.lrc"\)\|\|it\.endsWith\("\.txt"\)/,'o nome sem extensão não barra mais a letra');
});

test('.lrc ao lado da música: mesmo nome, nome parecido ou título; empate não escolhe',()=>{
  const repo=read('app/src/main/kotlin/com/interbus/ondaplayer/LyricsRepository.kt');
  assert.equal((repo.match(/LyricsSidecarMatch\.pick\(/g)||[]).length,2,'pasta autorizada e leitura direta usam a mesma regra');
  assert.match(repo,/MEDIA_DOCUMENTS = "com\.android\.providers\.media\.documents"/);
  assert.match(repo,/s\.volume == "external_primary" \|\| s\.volume == "external" \|\| s\.volume\.isEmpty\(\)/);
});
