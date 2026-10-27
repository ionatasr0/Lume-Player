import test from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import {readFile} from 'node:fs/promises';
import {fileURLToPath} from 'node:url';
import path from 'node:path';

const root=fileURLToPath(new URL('../app/src/main/assets/www/',import.meta.url));
const source=await readFile(path.join(root,'sw.js'),'utf8');
const origin='https://onda.example/';

class MemoryCache {
  entries=new Map();
  async match(key){return this.entries.get(typeof key==='string' ? key : key.url)?.clone();}
  async put(key,response){assert.equal(response.status,200);this.entries.set(typeof key==='string' ? key : key.url,response.clone());}
}
function harness({rejectFile=null,loginFile=null}={}) {
  const callbacks=new Map();
  const stores=new Map();
  const state={online:true,calls:0,claimed:0,skipped:0};
  const cacheApi={
    async open(name){if(!stores.has(name))stores.set(name,new MemoryCache());return stores.get(name);},
    async keys(){return [...stores.keys()];},
    async delete(name){return stores.delete(name);}
  };
  const self={registration:{scope:origin},clients:{claim:async()=>{state.claimed++;}},skipWaiting:async()=>{state.skipped++;},addEventListener:(name,cb)=>callbacks.set(name,cb)};
  const context=vm.createContext({self,caches:cacheApi,URL,Request,Response,Headers,fetch:async request=>{
    state.calls++;
    if(!state.online)throw new TypeError('network unavailable');
    const url=new URL(typeof request==='string' ? request : request.url);
    const name=url.pathname==='/' ? 'index.html' : url.pathname.slice(1);
    if(name===rejectFile)return new Response('Not found',{status:404});
    if(name===loginFile)return new Response('<html>Sign in</html>',{headers:{'Content-Type':'text/html'}});
    const mime=name.endsWith('.html') ? 'text/html' : name.endsWith('.js') ? 'text/javascript' : name.endsWith('.css') ? 'text/css' : name.endsWith('.svg') ? 'image/svg+xml' : name.endsWith('.png') ? 'image/png' : name.endsWith('.mp3') ? 'audio/mpeg' : 'application/manifest+json';
    return new Response(await readFile(path.join(root,name)),{headers:{'Content-Type':mime}});
  }});
  vm.runInContext(source,context);
  const api=vm.runInContext('({SHELL,CACHE_NAME,VERSION,shellStatus})',context);
  const dispatch=async type=>{let work;callbacks.get(type)({waitUntil:value=>{work=value;}});await work;};
  const fetch=async(url,{navigate=false,range=null,method='GET'}={})=>{
    let result;
    const headers=new Headers();if(range)headers.set('Range',range);
    callbacks.get('fetch')({request:{url,mode:navigate?'navigate':'cors',method,headers},respondWith:value=>{result=value;}});
    return result ? await result : null;
  };
  const message=async type=>{let work;let reply;callbacks.get('message')({data:{type},ports:[{postMessage:value=>{reply=value;}}],waitUntil:value=>{work=value;}});await work;return reply;};
  return {state,stores,cacheApi,api,dispatch,fetch,message};
}

test('prepares a complete release and serves every resource with the network disabled',async()=>{
  const h=harness();await h.dispatch('install');await h.dispatch('activate');
  assert.equal((await h.message('OFFLINE_STATUS')).ready,true);
  h.state.online=false;h.state.calls=0;
  const page=await h.fetch(origin+'?from=homescreen',{navigate:true});
  assert.equal(page.status,200);assert.match(await page.text(),/id="audio"/);
  const index=await h.fetch(origin+'index.html',{navigate:true});assert.equal(index.status,200);
  for(const url of h.api.SHELL) {
    const response=await h.fetch(url);assert.equal(response.status,200,url);assert.ok((await response.arrayBuffer()).byteLength>0,url);
  }
  assert.equal(h.state.calls,0,'a prepared app must not require a network request');
  assert.equal(h.state.claimed,1);
});

test('cached demo media supports seek ranges, suffixes and repeated reads offline',async()=>{
  const h=harness();await h.dispatch('install');h.state.online=false;
  const url=origin+'audio/orbita.mp3';
  const whole=await h.fetch(url);const data=Buffer.from(await whole.arrayBuffer());
  const first=await h.fetch(url,{range:'bytes=0-9'});
  assert.equal(first.status,206);assert.equal(first.headers.get('Content-Range'),`bytes 0-9/${data.length}`);
  assert.deepEqual(Buffer.from(await first.arrayBuffer()),data.subarray(0,10));
  const suffix=await h.fetch(url,{range:'bytes=-128'});assert.deepEqual(Buffer.from(await suffix.arrayBuffer()),data.subarray(-128));
  const open=await h.fetch(url,{range:'bytes=10-'});assert.equal((await open.arrayBuffer()).byteLength,data.length-10);
  const invalid=await h.fetch(url,{range:`bytes=${data.length+1}-`});assert.equal(invalid.status,416);
  assert.equal(invalid.headers.get('Content-Range'),`bytes */${data.length}`);
  const multipart=await h.fetch(url,{range:'bytes=0-3,8-10'});assert.equal(multipart.status,200);
  assert.equal((await (await h.fetch(url)).arrayBuffer()).byteLength,data.length);
});

test('an incomplete download cannot report offline readiness',async()=>{
  const h=harness({rejectFile:'audio/mare.mp3'});
  await assert.rejects(h.dispatch('install'));
  assert.equal((await h.message('OFFLINE_STATUS')).ready,false);
  const cache=await h.cacheApi.open(h.api.CACHE_NAME);assert.equal(cache.entries.size,0);
});

test('never caches a sign-in page or wrong release in place of the offline shell',async()=>{
  for(const loginFile of ['index.html','app.js','style.css','assets/icon.svg','audio/orbita.mp3']) {
    const h=harness({loginFile});await assert.rejects(h.dispatch('install'));
    assert.equal((await h.message('OFFLINE_STATUS')).ready,false);
    assert.equal((await h.cacheApi.open(h.api.CACHE_NAME)).entries.size,0);
  }
});

test('does not intercept private APIs, other sites, blob files or writes',async()=>{
  const h=harness();await h.dispatch('install');
  for(const url of [origin+'api/session',origin+'auth/callback','https://other.example/app.js','blob:https://onda.example/personal-track']) assert.equal(await h.fetch(url),null,url);
  assert.equal(await h.fetch(origin+'app.js',{method:'POST'}),null);
});

test('eviction is detected, and a missing file returns an honest offline failure',async()=>{
  const h=harness();await h.dispatch('install');
  const cache=await h.cacheApi.open(h.api.CACHE_NAME);cache.entries.delete(origin+'core.js');
  assert.equal((await h.message('OFFLINE_STATUS')).ready,false);
  h.state.online=false;assert.equal((await h.fetch(origin+'core.js')).status,503);
  assert.equal((await h.message('PREPARE_OFFLINE')).ready,false);
  h.state.online=true;assert.equal((await h.message('PREPARE_OFFLINE')).ready,true);
});

test('updates wait for explicit activation and only clean ONDA shell caches',async()=>{
  const h=harness();await h.cacheApi.open('unrelated-cache');await h.cacheApi.open('onda-offline-0.1');
  await h.dispatch('install');assert.equal(h.state.skipped,0);
  await h.message('ACTIVATE_UPDATE');assert.equal(h.state.skipped,1);
  await h.dispatch('activate');
  assert.deepEqual((await h.cacheApi.keys()).sort(),['unrelated-cache',h.api.CACHE_NAME].sort());
});

test('the base web shell stays consistent and Android-specific modules are bundled locally',async()=>{
  const h=harness();const urls=new Set(h.api.SHELL);
  const html=await readFile(path.join(root,'index.html'),'utf8');
  const app=await readFile(path.join(root,'app.js'),'utf8');
  const manifest=JSON.parse(await readFile(path.join(root,'manifest.webmanifest'),'utf8'));
  const pkg=JSON.parse(await readFile(new URL('../package.json',import.meta.url),'utf8'));
  assert.equal(pkg.version,h.api.VERSION);
  assert.ok(html.includes(`<meta name="onda-version" content="${pkg.version}">`));
  for(const [,asset] of html.matchAll(/(?:src|href)="([^"#]+)"/g)) {
    if(asset.startsWith('android-'))assert.ok((await readFile(path.join(root,asset))).length>0,asset);
    // Android bundles fonts in the APK; its offline adapter does not register sw.js.
    // Keep the frozen browser service-worker manifest separate from Android font preloads.
    else if(asset.startsWith('assets/fonts/'))assert.equal((await readFile(path.join(root,asset))).toString('ascii',0,4),'wOF2',asset);
    else assert.ok(urls.has(new URL(asset,origin).href),asset);
  }
  for(const [,module] of app.matchAll(/from\s+['"]([^'"]+)['"]/g)) {
    if(module.startsWith('./android-'))assert.ok((await readFile(path.join(root,module))).length>0,module);
    else assert.ok(urls.has(new URL(module,origin).href),module);
  }
  for(const asset of ['local-orbita.svg','local-horizonte.svg','local-mare.svg','local-video.svg']) assert.ok(urls.has(origin+'assets/'+asset));
  assert.equal(manifest.display,'standalone');assert.equal(manifest.scope,'./');assert.equal(manifest.start_url,'./');
  for(const icon of manifest.icons) {
    const png=await readFile(path.join(root,icon.src));
    const [width,height]=icon.sizes.split('x').map(Number);
    assert.equal(png.readUInt32BE(16),width);assert.equal(png.readUInt32BE(20),height);
    assert.ok(urls.has(new URL(icon.src,origin).href));
  }
});
