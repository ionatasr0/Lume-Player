// Onda 0.200 — Pastas: a Biblioteca reconhece as pastas de onde as músicas vieram
// (Music/Rock, Download/WhatsApp Audio, cartão SD…) e você escolhe qual quer ouvir, sem misturar tudo.
// Só lê o caminho do arquivo; nada é movido nem renomeado.

const STORAGE={primary:'Armazenamento interno'};
const storageName=volume=>!volume||volume==='primary'||volume==='external_primary'||/^emulated/.test(volume)?STORAGE.primary:'Cartão SD';
const clean=path=>String(path||'').replace(/\\/g,'/').split('/').map(p=>p.trim()).filter(Boolean);

/** "primary:Music/Rock/x.mp3" → {storage:'Armazenamento interno', parts:['Music','Rock']} */
function fromDocumentId(id){
  const match=/^([^:]+):(.*)$/.exec(String(id||''));if(!match)return null;
  const parts=clean(match[2]);if(parts.length&&/\.[a-z0-9]{2,5}$/i.test(parts.at(-1)))parts.pop();
  if(/^(msf|raw|audio|document|media)$/i.test(match[1]))return null; // ids sem caminho (seletor de arquivos)
  return {storage:storageName(match[1]),parts};
}
/** Caminho completo do Android ("/storage/emulated/0/Music/Rock/x.mp3") → partes relativas. */
export function fromAbsolutePath(path){
  const match=/^\/storage\/(emulated\/\d+|[^/]+)\/(.*)$/.exec(String(path||''));if(!match)return null;
  const parts=clean(match[2]);if(parts.length&&/\.[a-z0-9]{2,5}$/i.test(parts.at(-1)))parts.pop();
  return {storage:match[1].startsWith('emulated')?STORAGE.primary:'Cartão SD',parts};
}

/** Pasta da faixa: {key,name,path,storage} ou null (demonstrações, vídeos e arquivos sem caminho). */
export function folderOf(track,known={}){
  if(!track||track.demo)return null;
  const source=track.nativeSource||{};let found=null;
  if(typeof source.relativePath==='string'&&source.relativePath)found={storage:storageName(source.volume),parts:clean(source.relativePath)};
  else if(source.documentId)found=fromDocumentId(source.documentId);
  if(!found&&known[track.id])found=typeof known[track.id]==='string'?fromAbsolutePath(known[track.id])||{storage:STORAGE.primary,parts:clean(known[track.id])}:known[track.id];
  if(!found&&typeof track.path==='string'&&track.path.includes('/')){const parts=clean(track.path);parts.pop();found={storage:storageName(source.volume),parts};}
  if(!found)return null;
  const parts=found.parts||[],path=parts.join('/');
  return {key:`${found.storage}|${path}`,name:parts.at(-1)||(found.storage===STORAGE.primary?'Raiz do aparelho':'Raiz do cartão'),path:path||'/',storage:found.storage};
}

/** Agrupa as faixas por pasta. Ordem: nome da pasta (A–Z); faixas pela ordem do arquivo. */
export function groupFolders(tracks,known={},query=''){
  const groups=new Map(),q=String(query||'').trim().toLocaleLowerCase('pt-BR');
  for(const track of tracks||[]){
    if(track.kind==='video')continue;
    const folder=folderOf(track,known);if(!folder)continue;
    const group=groups.get(folder.key)||{...folder,id:folder.key,tracks:[]};group.tracks.push(track);groups.set(folder.key,group);
  }
  // Nomes repetidos ("CD1" em dois álbuns): mostra a pasta de cima junto.
  const names=new Map();for(const g of groups.values())names.set(g.name,(names.get(g.name)||0)+1);
  const list=[...groups.values()].map(g=>{
    const parts=g.path.split('/'),label=names.get(g.name)>1&&parts.length>1?`${parts.at(-2)}/${g.name}`:g.name;
    const tracks=[...g.tracks].sort((a,b)=>String(a.fileName||a.title).localeCompare(String(b.fileName||b.title),'pt-BR',{numeric:true}));
    return {...g,label,tracks,artwork:tracks.find(t=>t.artwork)?.artwork||'assets/local-orbita.svg',duration:tracks.reduce((n,t)=>n+(Number(t.duration)||0),0)};
  }).sort((a,b)=>a.label.localeCompare(b.label,'pt-BR',{sensitivity:'base',numeric:true}));
  return q?list.filter(g=>`${g.label} ${g.path} ${g.storage}`.toLocaleLowerCase('pt-BR').includes(q)):list;
}

/** Faixas MediaStore antigas não guardavam a pasta: o Android responde uma vez e o Onda lembra. */
const CACHE='onda:folders';
export function loadKnownFolders(storage=globalThis.localStorage){try{const v=JSON.parse(storage?.getItem(CACHE)||'{}');return v&&typeof v==='object'?v:{};}catch{return {};}}
export function saveKnownFolders(map,storage=globalThis.localStorage){try{storage?.setItem(CACHE,JSON.stringify(map));}catch{}}
export function missingFolderIds(tracks,known={}){return (tracks||[]).filter(t=>!t.demo&&t.kind!=='video'&&t.nativeSource?.provider==='mediastore'&&!folderOf(t,known)).map(t=>t.id);}
/** Pergunta ao Android os caminhos que faltam. Devolve o mapa atualizado. */
export function resolveFolders(ids,{bridge=globalThis.OndaAndroid,timeout=8000}={}){
  if(!ids.length||typeof bridge?.resolveFolders!=='function')return Promise.resolve({});
  return new Promise(resolve=>{
    const request=`folders-${Date.now().toString(36)}`;const previous=globalThis.__ondaFolders;
    const done=value=>{clearTimeout(timer);globalThis.__ondaFolders=previous;resolve(value||{});};
    const timer=setTimeout(()=>done({}),timeout);
    globalThis.__ondaFolders=message=>{if(message?.requestId===request)done(message.folders);else previous?.(message);};
    try{bridge.resolveFolders(request,JSON.stringify(ids.slice(0,5000)));}catch{done({});}
  });
}

/** Ordem escolhida e pastas fixadas no Início. */
const PREFS='onda:folder-prefs';
export function loadFolderPrefs(storage=globalThis.localStorage){
  try{const v=JSON.parse(storage?.getItem(PREFS)||'{}');return {order:Array.isArray(v.order)?v.order.filter(k=>typeof k==='string'):[],pinned:Array.isArray(v.pinned)?v.pinned.filter(k=>typeof k==='string'):[]};}catch{return {order:[],pinned:[]};}
}
export function saveFolderPrefs(prefs,storage=globalThis.localStorage){try{storage?.setItem(PREFS,JSON.stringify({order:prefs.order.slice(0,2000),pinned:prefs.pinned.slice(0,50)}));}catch{}}
/** As que você ordenou vêm primeiro (na sua ordem); as novas entram depois, em ordem alfabética. */
export function orderFolders(list,order=[]){
  const rank=new Map(order.map((key,index)=>[key,index]));
  return [...list].sort((a,b)=>(rank.has(a.id)?rank.get(a.id):Infinity)-(rank.has(b.id)?rank.get(b.id):Infinity)||0);
}
/** Move uma pasta uma posição para cima (-1) ou para baixo (+1). Devolve a ordem nova (todas as pastas). */
export function moveFolder(list,id,direction){
  const ids=list.map(f=>f.id),from=ids.indexOf(id),to=from+direction;
  if(from<0||to<0||to>=ids.length)return ids;
  ids.splice(to,0,ids.splice(from,1)[0]);return ids;
}
export function togglePin(prefs,id){
  const pinned=prefs.pinned.includes(id)?prefs.pinned.filter(k=>k!==id):[...prefs.pinned,id];
  return {...prefs,pinned};
}

/** 2026 — Pastas em árvore (estilo gerenciador de arquivos): armazenamento › pastas › subpastas.
 *  Cada nó sabe quantas músicas tem abaixo dele e, se a pasta tiver músicas próprias, aponta o grupo. */
export function folderTree(groups){
  const roots=new Map();
  const make=(name,storage,parts)=>({name,storage,parts,children:new Map(),group:null,count:0});
  for(const g of groups||[]){
    const parts=g.path&&g.path!=='/'?g.path.split('/'):[];
    let node=roots.get(g.storage);if(!node){node=make(g.storage,g.storage,[]);roots.set(g.storage,node);}
    node.count+=g.tracks.length;
    parts.forEach((part,i)=>{let child=node.children.get(part);if(!child){child=make(part,g.storage,parts.slice(0,i+1));node.children.set(part,child);}child.count+=g.tracks.length;node=child;});
    node.group=g;
  }
  return [...roots.values()].sort((a,b)=>(a.storage===STORAGE.primary?-1:0)-(b.storage===STORAGE.primary?-1:0)||a.storage.localeCompare(b.storage,'pt-BR'));
}
/** Nó pelo caminho [armazenamento, ...pastas]; null se não existir mais. */
export function treeNode(roots,path){
  if(!path?.length)return null;
  let node=roots.find(r=>r.storage===path[0])||null;
  for(const part of path.slice(1)){node=node?.children.get(part)||null;if(!node)break;}
  return node;
}
/** Filhos em ordem alfabética natural. */
export function treeChildren(node){return [...(node?.children.values()||[])].sort((a,b)=>a.name.localeCompare(b.name,'pt-BR',{sensitivity:'base',numeric:true}));}
/** Caminho da árvore até a pasta-mãe de um grupo (para "voltar" cair no lugar certo). */
export function parentPath(group){const parts=group.path&&group.path!=='/'?group.path.split('/'):[];return [group.storage,...parts.slice(0,-1)];}
/** Todas as músicas de um nó, com as das subpastas (para "Tocar com subpastas"). */
export function subtreeTracks(node){const out=[];const walk=n=>{if(!n)return;if(n.group)out.push(...n.group.tracks);for(const c of treeChildren(n))walk(c);};walk(node);return out;}
/** Ordem das músicas dentro de uma pasta: nome do arquivo, número da faixa ou mais recentes. */
export const FOLDER_SORTS={name:'Nome do arquivo',track:'Número da faixa',recent:'Mais recentes'};
export function sortFolderTracks(tracks,mode='name'){
  const name=t=>String(t.fileName||t.title||''),cmp=(a,b)=>name(a).localeCompare(name(b),'pt-BR',{sensitivity:'base',numeric:true});
  const list=[...(tracks||[])];
  if(mode==='track')return list.sort((a,b)=>(Number(a.discNumber)||0)-(Number(b.discNumber)||0)||(Number(a.trackNumber)||1e6)-(Number(b.trackNumber)||1e6)||cmp(a,b));
  if(mode==='recent')return list.sort((a,b)=>(Number(b.addedAt)||0)-(Number(a.addedAt)||0)||cmp(a,b));
  return list.sort(cmp);
}
/** "1 h 12 min", "48 min" ou "" (sem duração conhecida). */
export function totalDuration(tracks){const s=(tracks||[]).reduce((n,t)=>n+(Number(t.duration)||0),0),m=Math.round(s/60);return !s?'':m>=60?`${Math.floor(m/60)} h ${m%60} min`:`${Math.max(1,m)} min`;}
const RECENT='onda:recent-folders';
export function loadRecentFolders(storage=globalThis.localStorage){try{const v=JSON.parse(storage?.getItem(RECENT)||'[]');return Array.isArray(v)?v.filter(x=>typeof x==='string').slice(0,12):[];}catch{return [];}}
export function rememberFolder(id,storage=globalThis.localStorage){const next=[id,...loadRecentFolders(storage).filter(x=>x!==id)].slice(0,12);try{storage?.setItem(RECENT,JSON.stringify(next));}catch{}return next;}
/** Estante "Suas pastas": fixadas primeiro, depois as tocadas há pouco; sem nenhuma, as que têm mais músicas. */
export function folderShelf(folders,{pinned=[],recent=[],limit=8}={}){
  const byId=new Map((folders||[]).map(f=>[f.id,f])),seen=new Set(),out=[];
  const add=f=>{if(f&&!seen.has(f.id)&&out.length<limit){seen.add(f.id);out.push(f);}};
  pinned.forEach(id=>add(byId.get(id)));recent.forEach(id=>add(byId.get(id)));
  if(!out.length)[...(folders||[])].sort((a,b)=>b.tracks.length-a.tracks.length).slice(0,Math.min(limit,6)).forEach(add);
  return out;
}
