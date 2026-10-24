// Operação FLAC nativo / Objetivo 3: Configurações › Seu som mostra o diagnóstico (sem chave de alta resolução).
// Ponte nativa simulada (os números do diagnóstico vêm do Media3 só no aparelho).
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const root=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-flac-native';fs.mkdirSync(out,{recursive:true});
const shared=fs.readFileSync(path.join(__dirname,'beta10-screens-browser.cjs'),'utf8');
const initSource=shared.slice(shared.indexOf('function init(){'),shared.indexOf('\n(async()=>'));
function diagnosticsDouble(){
 const base=window.OndaAndroid;
 base.openPlaybackDiagnostics=theme=>{window.fullOpened=theme;return true;};
 base.playbackDiagnostics=()=>JSON.stringify({decoder:'c2.android.flac.decoder',decoderOutput:'PCM float 32 bits',path:'fiel',blocker:'',mixerSampleRate:48000,
  source:{mime:'audio/flac',sampleRate:96000,channels:2,bits:24,bitrate:0},output:{encoding:'PCM float 32 bits',bits:24,sampleRate:96000},
  normalization:{enabled:true,source:'measured',gainDb:-6.3,appliedDb:-6.3,lufs:-9.7,target:-16},
  device:{type:'USB (DAC ou fone USB)',name:'DAC X',sampleRates:[44100,96000],bitPerfectAvailable:false},verdict:'Entregue ao Android sem reduzir bits'});
}
const server=http.createServer((req,res)=>{const file=path.resolve(root,'.'+(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!file.startsWith(root+'/')){res.writeHead(403).end();return;}fs.readFile(file,(err,data)=>{if(err){res.writeHead(404).end();return;}res.setHeader('Content-Type',{'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml'}[path.extname(file)]||'application/octet-stream');res.end(data);});});
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});const context=await browser.newContext({viewport:{width:390,height:844},isMobile:true,hasTouch:true});await context.addInitScript({content:`${initSource}\ninit();(${diagnosticsDouble})();`});const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}`);await page.waitForFunction(()=>!!window.__ondaNativeState);await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 await page.locator('#onda-navigation [data-section="settings"]').click();
 const order=await page.evaluate(()=>{const n=document.getElementById('settings-normalize').closest('.settings-row');return n.nextElementSibling?.id==='settings-playback-diagnostics';});
 assert.equal(order,true,'diagnostics right below Normalização de volume');
 // Objetivo 3: sem chave de alta resolução; normalização ligada e caminho fiel ao mesmo tempo.
 assert.equal(await page.locator('#settings-hires').count(),0,'no hi-res toggle');
 assert.equal(await page.locator('#settings-normalize').isChecked(),true);
 await page.locator('#settings-playback-diagnostics summary').click();
 await page.waitForFunction(()=>/Entregue ao Android sem reduzir bits/.test(document.querySelector('#settings-playback-diagnostics dl').textContent),{},{timeout:5000});
 assert.match(await page.locator('#settings-playback-diagnostics .diagnostics-note').textContent(),/Alta resolução é automática/);
 const text=await page.locator('#settings-playback-diagnostics dl').textContent();
 for(const part of ['FLAC · 96 kHz · 24 bits','c2.android.flac.decoder','PCM float 32 bits · 96 kHz','Fiel (sem processamento do Onda)','o Android converte 96 kHz para 48 kHz','Não disponível nesta saída','-9,7 LUFS (medida pelo Onda) · -6,3 dB no volume, sem alterar o áudio'])assert.ok(text.includes(part),part);
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true);
 // Objetivo 2: Tela cheia abre o mesmo diagnóstico na tela nativa (Compose), com o tema atual.
 await page.locator('#settings-playback-diagnostics [data-diagnostics-full]').click();assert.equal(await page.evaluate(()=>window.fullOpened),'dark');
 await page.locator('#settings-playback-diagnostics').scrollIntoViewIfNeeded();await page.screenshot({path:path.join(out,'diagnostico.png')});
 assert.deepEqual(errors,[]);console.log('FLAC diagnostics browser passed: no hi-res toggle, normalization shown as volume gain with the faithful path, diagnostics show file, decoder, PCM, path, mixer resampling and output; Tela cheia opens the native Compose screen.');
}catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
