/* ONDA offline shell. Bump VERSION whenever a cached application asset changes. */
const VERSION = '1.9.7';
const CACHE_PREFIX = 'onda-offline-';
const CACHE_NAME = CACHE_PREFIX + VERSION + '-library-player-refinement';
const BASE = self.registration.scope;
const SHELL = [
  './', 'library-compose-adapter.js', 'integrated-refinement.css', 'card-liquid-motion.js', 'android-card-art.js', 'android-card-art.css', 'android-vinyl.js', 'android-vinyl.css', 'explorer-queue.js', 'android-explorer.js', 'android-explorer.css', 'pastas-103.css', 'starred-folders.js', 'audio-fidelity.js', 'content-hash.js', 'music-discovery.js', 'music-discovery-ui.js', 'music-discovery.css', 'app.js', 'queue.js', 'queue-ui.js', 'track-metadata.js', 'track-editor.js', 'music-file.js', 'player-pages.js', 'player-pages.css', 'appearance.js', 'appearance-init.js', 'equalizer.js', 'player-refresh.css', 'themes.css', 'design-tokens.css', 'navigation.js', 'navigation.css', 'navigation-beta.css', 'miniplayer.css', 'miniplayer.js', 'main-screens.css', 'main-screens.js', 'player-beta.css', 'player-beta.js', 'settings-beta.css', 'settings-beta.js', 'videos-beta.css', 'videos-beta.js', 'core.js', 'text-compare.js', 'offline.js', 'audio-engine.js', 'player-motion.js', 'style.css', 'expanded.css', 'offline.css', 'motion.css', 'workspace.css', 'playlists.js', 'playlist-ui.js', 'interface-motion.js',
  'manifest.webmanifest', 'assets/icon.svg', 'assets/icon-192.png', 'assets/icon-512.png', 'assets/icon-maskable-512.png',
  'assets/cover-orbita.svg', 'assets/cover-horizonte.svg', 'assets/cover-mare.svg',
  'assets/local-orbita.svg', 'assets/local-horizonte.svg', 'assets/local-mare.svg', 'assets/local-video.svg',
  'audio/orbita.mp3', 'audio/horizonte.mp3', 'audio/mare.mp3'
].map(path => new URL(path, BASE).href);
const SHELL_SET = new Set(SHELL);
const APP_PATH = new URL(BASE).pathname;
let preparation = null;

async function validatedResponse(url) {
  const response = await fetch(new Request(url, {credentials:'same-origin',cache:'reload',redirect:'error'}));
  if (!response.ok || response.status !== 200 || response.type === 'opaque') throw new Error('offline_asset_unavailable');
  const type = response.headers.get('Content-Type') || '';
  const path = new URL(url).pathname;
  if (url === SHELL[0]) {
    const html = await response.clone().text();
    if (!type.includes('text/html') || !html.includes('<meta name="onda-version" content="'+VERSION+'">')) throw new Error('offline_document_mismatch');
  } else if (/\.js$/.test(path) && !/(javascript|ecmascript)/i.test(type)) throw new Error('offline_script_mismatch');
  else if (/\.css$/.test(path) && !type.includes('text/css')) throw new Error('offline_style_mismatch');
  else if (/\.(svg|png)$/.test(path) && !type.startsWith('image/')) throw new Error('offline_image_mismatch');
  else if (/\.mp3$/.test(path) && !/^(audio\/|application\/octet-stream)/.test(type)) throw new Error('offline_audio_mismatch');
  return response;
}

function prepareShell() {
  if (preparation) return preparation;
  preparation = (async () => {
    // Validate the complete release first: an authentication page must never replace the app.
    const responses = await Promise.all(SHELL.map(validatedResponse));
    const cache = await caches.open(CACHE_NAME);
    for (let index=0;index<SHELL.length;index++) await cache.put(SHELL[index], responses[index]);
    return shellStatus();
  })().finally(() => { preparation = null; });
  return preparation;
}

async function shellStatus() {
  const cache = await caches.open(CACHE_NAME);
  const stored = await Promise.all(SHELL.map(url => cache.match(url, {ignoreVary:true})));
  const ready = stored.every(response => response?.ok);
  return {ready,version:VERSION,assets:stored.filter(Boolean).length,total:SHELL.length};
}

async function rangeResponse(response, header) {
  const match = /^bytes=(\d*)-(\d*)$/i.exec(header.trim());
  // A server may ignore multipart or unknown range syntax and return the full representation.
  if (!match || (!match[1] && !match[2])) return response;
  const data = await response.arrayBuffer();
  const length = data.byteLength;
  const suffix = match[1] === '';
  const first = suffix ? Math.max(0,length-Number(match[2])) : Number(match[1]);
  const last = suffix || match[2] === '' ? length-1 : Math.min(Number(match[2]),length-1);
  const headers = new Headers({'Accept-Ranges':'bytes','Content-Type':response.headers.get('Content-Type') || 'application/octet-stream'});
  if (!Number.isSafeInteger(first) || !Number.isSafeInteger(last) || first<0 || first>=length || last<first) {
    headers.set('Content-Range',`bytes */${length}`);
    return new Response(null,{status:416,headers});
  }
  const body=data.slice(first,last+1);
  headers.set('Content-Range',`bytes ${first}-${last}/${length}`);
  headers.set('Content-Length',String(body.byteLength));
  return new Response(body,{status:206,statusText:'Partial Content',headers});
}

async function cachedShell(request, key) {
  const cache=await caches.open(CACHE_NAME);
  const response=await cache.match(key,{ignoreVary:true});
  if (response) return request.headers.has('Range') ? rangeResponse(response,request.headers.get('Range')) : response;
  // An evicted entry is not replaced with a resource from a different app release.
  // The client can explicitly prepare the complete cache again when connected.
  try { return await fetch(request); }
  catch {
    return new Response('Abra o ONDA com conexão uma vez para preparar o modo offline.',{status:503,headers:{'Content-Type':'text/plain; charset=utf-8'}});
  }
}

self.addEventListener('install',event=>{ event.waitUntil(prepareShell()); });
self.addEventListener('activate',event=>{
  event.waitUntil((async()=>{
    const keys=await caches.keys();
    await Promise.all(keys.filter(key=>key.startsWith(CACHE_PREFIX) && key!==CACHE_NAME).map(key=>caches.delete(key)));
    await self.clients.claim();
  })());
});
self.addEventListener('fetch',event=>{
  const request=event.request;
  if (request.method!=='GET') return;
  const url=new URL(request.url);
  if (url.origin!==new URL(BASE).origin || !['http:','https:'].includes(url.protocol)) return;
  if (request.mode==='navigate' && (url.pathname===APP_PATH || url.pathname===APP_PATH+'index.html')) {
    event.respondWith(cachedShell(request,SHELL[0]));
    return;
  }
  url.search='';url.hash='';
  if (SHELL_SET.has(url.href)) event.respondWith(cachedShell(request,url.href));
});
self.addEventListener('message',event=>{
  const type=event.data?.type;
  if (type==='ACTIVATE_UPDATE') { event.waitUntil(self.skipWaiting()); return; }
  if (!['OFFLINE_STATUS','PREPARE_OFFLINE'].includes(type)) return;
  event.waitUntil((async()=>{
    try { event.ports[0]?.postMessage(await (type==='PREPARE_OFFLINE' ? prepareShell() : shellStatus())); }
    catch { event.ports[0]?.postMessage({ready:false,version:VERSION,error:'offline_preparation_failed'}); }
  })());
});


