import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {JSDOM} from 'jsdom';
import {onlineTrack,onlineTracks,restoreOnlineTracks,catalogRows,requestCatalog} from '../app/src/main/assets/www/online-catalog.js';
import {setupOnlineCatalog} from '../app/src/main/assets/www/online-catalog-ui.js';
import {restoreQueue} from '../app/src/main/assets/www/queue.js';
const id='550e8400-e29b-41d4-a716-446655440000';
const artist={id,kind:'artist',title:'Belchior',artist:'BR'};
const tick=()=>new Promise(resolve=>setTimeout(resolve,0));
const escape=value=>String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));

test('only audited public-domain tracks survive queue restoration; external URLs are never persisted as authority',()=>{
  const tracks=onlineTracks();assert.equal(tracks.length,2);assert.equal(onlineTrack('https://evil.example/a.mp3'),null);
  assert.deepEqual(restoreOnlineTracks([tracks[1].id,tracks[1].id,'online-unknown',{},null]).map(t=>t.id),[tracks[1].id]);
  const state=restoreQueue({queue:['local',tracks[1].id],currentId:tracks[1].id,baseQueue:['local',tracks[1].id]},[{id:'local'},...restoreOnlineTracks([tracks[1].id])]);
  assert.equal(state.currentId,tracks[1].id);assert.deepEqual(state.queue,['local',tracks[1].id]);
  const java=readFileSync(new URL('../app/src/main/java/com/interbus/ondaplayer/OnlineSources.java',import.meta.url),'utf8');
  for(const track of tracks){assert.match(track.url,/^https:\/\/upload\.wikimedia\.org\/wikipedia\/commons\//);assert.ok(java.includes(track.url));assert.ok(java.includes(track.id));}
});
test('metadata normalizes artists, albums, editions and recordings without inventing a playback URL',()=>{
  const row=catalogRows({recordings:[{id,title:'Coração','artist-credit':[{name:'Belchior',joinphrase:' & '},{artist:{name:'Amigo'}}],length:180000}],count:23},{op:'search',kind:'recording'});
  assert.equal(row.count,23);assert.equal(row.rows[0].artist,'Belchior & Amigo');assert.equal(row.rows[0].duration,180);assert.equal(row.rows[0].url,undefined);
  assert.equal(catalogRows({'release-groups':[{id,title:'Álbum'}],'release-group-count':1},{op:'artist'}).rows[0].kind,'release-group');
  assert.equal(catalogRows({releases:[{id,title:'Edição'}]},{op:'album'}).rows[0].kind,'release');
  assert.equal(catalogRows({media:[{tracks:[{title:'Faixa',recording:{id}}]}]},{op:'release'}).rows[0].title,'Faixa');
  assert.equal(catalogRows({releases:[{id,title:'Edição'}]},{op:'recording'}).rows[0].kind,'release');
  assert.equal(catalogRows({artists:[{id:'bad',name:'X'},null].filter(Boolean)},{op:'search',kind:'artist'}).rows.length,0);
});
test('client calls same-origin semantic endpoint and reports HTTP or invalid JSON failures',async()=>{
  let url;await requestCatalog({op:'search',kind:'artist',q:'A&B'},{fetcher:async value=>{url=value;return {ok:true,json:async()=>({artists:[]})};}});
  assert.ok(url.startsWith('online-catalog?'));assert.ok(url.includes('q=A%26B'));
  await assert.rejects(requestCatalog({op:'search'},{fetcher:async()=>({ok:false,json:async()=>({error:'Sem internet'})})}),/Sem internet/);
  await assert.rejects(requestCatalog({op:'search'},{fetcher:async()=>({ok:true,json:async()=>{throw new SyntaxError();}})}),/Resposta inválida/);
});
function harness(request){
  const html=readFileSync(new URL('../app/src/main/assets/www/index.html',import.meta.url),'utf8'),dom=new JSDOM(html),root=dom.window.document.getElementById('online-screen');
  const played=[],queued=[];setupOnlineCatalog({root,request,escape,icon:()=>'',notify(){},play:id=>played.push(id),enqueue:id=>queued.push(id)});
  const find=s=>root.querySelector(s),submit=(q='Belchior')=>{find('input').value=q;find('form').dispatchEvent(new dom.window.Event('submit',{cancelable:true}));};
  return {dom,root,find,submit,played,queued};
}
test('catalog results navigate artist to albums and back, paginate, escape remote text and never offer unlicensed play',async()=>{
  const calls=[];const h=harness(async req=>{calls.push(req);return {rows:[{...artist,title:'<img src=x onerror=alert(1)>'}],count:40};});
  h.submit();await tick();assert.equal(h.find('[data-online-results] img').getAttribute('src'),'assets/online-cover.svg');assert.equal(h.find('[data-online-results] [onerror]'),null);
  assert.equal(h.find('[data-online-results] [data-online-play]'),null);
  h.find('[data-online-next]').click();await tick();assert.equal(calls.at(-1).offset,20);
  h.find('[data-online-detail]').click();await tick();assert.equal(calls.at(-1).op,'artist');assert.equal(calls.at(-1).id,id);
  h.find('[data-online-back]').click();await tick();assert.equal(calls.at(-1).op,'search');assert.equal(calls.at(-1).offset,20);
  h.find('[data-online-play]').click();h.find('[data-online-enqueue]').click();assert.equal(h.played.length,1);assert.equal(h.queued.length,1);h.dom.window.close();
});
test('errors support retry and stale responses cannot replace a later search',async()=>{
  const pending=[];const h=harness(req=>new Promise((resolve,reject)=>pending.push({req,resolve,reject})));
  h.submit('Primeira');h.submit('Segunda');pending[1].resolve({rows:[artist],count:1});await tick();
  pending[0].resolve({rows:[{...artist,title:'Obsoleto'}],count:1});await tick();assert.equal(h.find('[data-online-results]').textContent.includes('Obsoleto'),false);
  h.submit();pending[2].reject(Error('Sem conexão'));await tick();assert.equal(h.find('[data-online-retry]').hidden,false);
  h.find('[data-online-retry]').click();pending[3].resolve({rows:[],count:0});await tick();assert.equal(h.find('[data-online-status]').textContent,'Nenhum resultado encontrado.');
  h.dom.window.dispatchEvent(new h.dom.window.Event('offline'));assert.match(h.find('[data-online-status]').textContent,/biblioteca local/);h.dom.window.close();
});
