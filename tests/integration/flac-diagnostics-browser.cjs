// Operação FLAC nativo: Configurações › Seu som mostra "Saída em alta resolução" e o diagnóstico.
// Ponte nativa simulada (os números do diagnóstico vêm do Media3 só no aparelho).
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),assert=require('node:assert/strict');
let chromium;try{({chromium}=require('playwright'));}catch{({chromium}=require(path.join(process.env.CODEX_PRIMARY_RUNTIME_NODE_MODULES,'playwright')));}
const root=path.resolve(__dirname,'../../app/src/main/assets/www'),out=process.env.ONDA_QA_OUTPUT||'/tmp/onda-flac-native';fs.mkdirSync(out,{recursive:true});
const shared=fs.readFileSync(path.join(__dirname,'beta10-screens-browser.cjs'),'utf8');
const initSource=shared.slice(shared.indexOf('function init(){'),shared.indexOf('\n(async()=>'));
function diagnosticsDouble(){
 let hiRes=false;const base=window.OndaAndroid,command=base.command;
 base.openPlaybackDiagnostics=theme=>{window.fullOpened=theme;return true;};
 base.command=raw=>{command(raw);const d=JSON.parse(raw);if(d.action==='hires')hiRes=!!d.enabled;};
 base.playbackDiagnostics=()=>JSON.stringify({hiRes,decoder:'c2.android.flac.decoder',decoderOutput:hiRes?'PCM float 32 bits':'PCM 16 bits',path:hiRes?'fiel':'processado',blocker:hiRes?'':'Saída em alta resolução desligada',mixerSampleRate:48000,
  source:{mime:'audio/flac',sampleRate:96000,channels:2,bits:24,bitrate:0},output:{encoding:hiRes?'PCM float 32 bits':'PCM 16 bits',bits:hiRes?24:16,sampleRate:96000},
  device:{type:'USB (DAC ou fone USB)',name:'DAC X',sampleRates:[44100,96000],bitPerfectAvailable:false},verdict:hiRes?'Entregue ao Android sem reduzir bits':'Reduzido de 24 para 16 bits antes do Android'});
}
const server=http.createServer((req,res)=>{const file=path.resolve(root,'.'+(req.url.split('?')[0]==='/'?'/index.html':req.url.split('?')[0]));if(!file.startsWith(root+'/')){res.writeHead(403).end();return;}fs.readFile(file,(err,data)=>{if(err){res.writeHead(404).end();return;}res.setHeader('Content-Type',{'.html':'text/html','.css':'text/css','.js':'application/javascript','.svg':'image/svg+xml'}[path.extname(file)]||'application/octet-stream');res.end(data);});});
(async()=>{let browser;try{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));browser=await chromium.launch({headless:true});const context=await browser.newContext({viewport:{width:390,height:844},isMobile:true,hasTouch:true});await context.addInitScript({content:`${initSource}\ninit();(${diagnosticsDouble})();`});const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}`);await page.waitForFunction(()=>!!window.__ondaNativeState);await page.evaluate(()=>document.querySelectorAll('dialog[open]').forEach(d=>d.close()));
 await page.locator('#onda-navigation [data-section="settings"]').click();
 const order=await page.evaluate(()=>{const n=document.getElementById('settings-normalize').closest('.settings-row');return n.nextElementSibling?.querySelector('#settings-hires')!==null&&n.nextElementSibling.nextElementSibling?.id==='settings-playback-diagnostics';});
 assert.equal(order,true,'toggle and diagnostics right below Normalização de volume');
 assert.equal(await page.locator('#settings-hires').isChecked(),false);
 await page.locator('#settings-playback-diagnostics summary').click();
 await page.waitForFunction(()=>/Reduzido de 24 para 16/.test(document.querySelector('#settings-playback-diagnostics dl').textContent));
 await page.locator('#settings-hires').check();await page.waitForFunction(()=>window.commands.some(c=>c.action==='hires'&&c.enabled===true));
 await page.waitForFunction(()=>/Entregue ao Android sem reduzir bits/.test(document.querySelector('#settings-playback-diagnostics dl').textContent),{},{timeout:5000});
 const text=await page.locator('#settings-playback-diagnostics dl').textContent();
 for(const part of ['FLAC · 96 kHz · 24 bits','c2.android.flac.decoder','PCM float 32 bits · 96 kHz','Fiel (sem processamento do Onda)','o Android converte 96 kHz para 48 kHz','Não disponível nesta saída'])assert.ok(text.includes(part),part);
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),true);
 // Objetivo 2: Tela cheia abre o mesmo diagnóstico na tela nativa (Compose), com o tema atual.
 await page.locator('#settings-playback-diagnostics [data-diagnostics-full]').click();assert.equal(await page.evaluate(()=>window.fullOpened),'dark');
 await page.locator('#settings-playback-diagnostics').scrollIntoViewIfNeeded();await page.screenshot({path:path.join(out,'diagnostico.png')});
 assert.deepEqual(errors,[]);console.log('FLAC diagnostics browser passed: hi-res toggle sends the command, diagnostics show file, decoder, PCM, path, mixer resampling and output; Tela cheia opens the native Compose screen.');
}catch(e){console.error(e);process.exitCode=1;}finally{await browser?.close();server.close();}})();
