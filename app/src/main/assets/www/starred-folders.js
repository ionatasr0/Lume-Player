// Onda 1.0.3 — Biblioteca › Pastas favoritadas (no lugar de Gêneros).
// Uma pasta favoritada (estrela em Pastas) mostra as músicas da biblioteca que estão nela ou nas subpastas.
// Só lê caminhos: nada é movido, e tirar a estrela não remove músicas.
import {BASE_NUMERIC,NUMERIC} from './text-compare.js';
import {folderOf} from './android-folders.js';

export const STARRED_KIND=Object.freeze({title:'Pastas favoritadas',one:'pasta favoritada',many:'pastas favoritadas',back:'Todas as pastas favoritadas',unknown:''});
const INTERNAL='Armazenamento interno',SD='Cartão SD';
const storageOf=volume=>!volume||/^(primary|external_primary)$/i.test(volume)||/^emulated/.test(volume)?INTERNAL:SD;
const clean=path=>String(path||'').replace(/\\/g,'/').split('/').map(p=>p.trim()).filter(Boolean);
export const starredKey=item=>JSON.stringify(Object.fromEntries(Object.entries(item?.location||{}).filter(([k])=>!k.startsWith('_')).sort(([a],[b])=>a.localeCompare(b))));

/** Onde a pasta está, no mesmo formato de folderOf: {storage, path} ("" = raiz). */
export function starredScope(item){
  const loc=item?.location||{};
  if(loc.kind==='media')return {storage:storageOf(loc.volume),path:clean(loc.path).join('/')};
  if(loc.kind==='tree'){
    const match=/^([^:]+):(.*)$/.exec(String(loc.documentId||''));if(!match||/^(msf|raw|audio|document|media)$/i.test(match[1]))return null;
    return {storage:storageOf(match[1]),path:clean(match[2]).join('/')};
  }
  return null;
}
/** A faixa está na pasta ou em alguma subpasta dela. */
export function inStarred(track,scope,known={}){
  if(!scope||!track||track.demo||track.kind==='video'||track.external)return false;
  const f=folderOf(track,known);if(!f||f.storage!==scope.storage)return false;
  const path=f.path==='/'?'':f.path;
  return !scope.path||path===scope.path||path.startsWith(scope.path+'/');
}
const displayName=item=>{const n=String(item?.name||'').trim();return /^(primary|external_primary)$/i.test(n)?INTERNAL:/^[0-9a-f]{4}-[0-9a-f]{4}$/i.test(n)?SD:n||'Pasta';};
const order=(a,b)=>NUMERIC.compare(String(a.folderPath||''),String(b.folderPath||''))||NUMERIC.compare(String(a.fileName||a.title),String(b.fileName||b.title));

/** Lista de pastas favoritadas com as músicas de cada uma (mesmo formato dos grupos de Artistas). */
export function starredGroups(tracks,folders,known={},query=''){
  const q=String(query||'').trim().toLocaleLowerCase('pt-BR');
  const list=(folders||[]).map(item=>{
    const scope=starredScope(item),members=scope?(tracks||[]).filter(t=>inStarred(t,scope,known)):[];
    return {id:starredKey(item),name:displayName(item),unknown:false,tracks:members,albums:new Set(members.map(t=>String(t.album||'').toLocaleLowerCase('pt-BR')).filter(Boolean)).size,
      artwork:members.find(t=>t.artwork&&!/assets\/local-/.test(t.artwork))?.artwork||'assets/local-orbita.svg',path:scope?`${scope.storage}${scope.path?' › '+scope.path.replace(/\//g,' › '):''}`:'',item};
  }).sort((a,b)=>BASE_NUMERIC.compare(a.name,b.name));
  return q?list.filter(g=>`${g.name} ${g.path}`.toLocaleLowerCase('pt-BR').includes(q)):list;
}
/** Músicas de uma pasta favoritada, pela ordem das subpastas e dos arquivos. */
export function starredMembers(tracks,folders,known,id){
  const item=(folders||[]).find(f=>starredKey(f)===id),scope=starredScope(item);if(!scope)return [];
  return (tracks||[]).filter(t=>inStarred(t,scope,known)).map(t=>({t,folderPath:folderOf(t,known)?.path||'',fileName:t.fileName,title:t.title})).sort(order).map(x=>x.t);
}
/** Pasta do aparelho de uma pasta da biblioteca, para abrir em Pastas (índice do Android). */
export function deviceLocationOf(group){
  const source=(group?.tracks||[]).map(t=>t.nativeSource).find(s=>s?.provider==='mediastore'&&s.volume&&typeof s.relativePath==='string');
  if(!source)return null;
  return {name:group.name||clean(source.relativePath).at(-1)||'Pasta',location:{kind:'media',volume:source.volume,path:source.relativePath}};
}
