// Onda 2026 — Biblioteca por Artista e por Gênero. Só lê as informações das faixas; nada é alterado.
const norm=v=>String(v||'').normalize('NFD').replace(/[̀-ͯ]/g,'').trim().toLocaleLowerCase('pt-BR').replace(/\s+/g,' ');
// ID3v1: "(17)" ou "17" viram o nome do gênero; "(17)Rock" fica "Rock".
const ID3=['Blues','Classic Rock','Country','Dance','Disco','Funk','Grunge','Hip-Hop','Jazz','Metal','New Age','Oldies','Other','Pop','R&B','Rap','Reggae','Rock','Techno','Industrial','Alternative','Ska','Death Metal','Pranks','Soundtrack','Euro-Techno','Ambient','Trip-Hop','Vocal','Jazz+Funk','Fusion','Trance','Classical','Instrumental','Acid','House','Game','Sound Clip','Gospel','Noise','Alternative Rock','Bass','Soul','Punk','Space','Meditative','Instrumental Pop','Instrumental Rock','Ethnic','Gothic','Darkwave','Techno-Industrial','Electronic','Pop-Folk','Eurodance','Dream','Southern Rock','Comedy','Cult','Gangsta','Top 40','Christian Rap','Pop/Funk','Jungle','Native American','Cabaret','New Wave','Psychedelic','Rave','Showtunes','Trailer','Lo-Fi','Tribal','Acid Punk','Acid Jazz','Polka','Retro','Musical','Rock & Roll','Hard Rock'];
export function cleanGenre(value){
  let v=String(value||'').replace(/\0/g,'').trim();const m=/^\((\d{1,3})\)\s*(.*)$/.exec(v);
  if(m)v=m[2]||ID3[Number(m[1])]||'';else if(/^\d{1,3}$/.test(v))v=ID3[Number(v)]||'';
  return v.split(/\s*[;/]\s*/)[0].trim();
}
const UNKNOWN=new Set(['','<unknown>','unknown','artista desconhecido','desconhecido']);

export const GROUP_KINDS=Object.freeze({
  artists:{title:'Artistas',one:'artista',many:'artistas',unknown:'Artista desconhecido',value:t=>t.albumArtist||t.artist},
  genres:{title:'Gêneros',one:'gênero',many:'gêneros',unknown:'Sem gênero',value:t=>cleanGenre(t.genre)}
});

/** Agrupa faixas (sem vídeos e demonstrações) por artista ou gênero. Desconhecidos vão para o fim. */
export function groupTracks(tracks,kind,query=''){
  const spec=GROUP_KINDS[kind];if(!spec)return [];
  const groups=new Map(),q=norm(query);
  for(const track of tracks||[]){
    if(!track||track.kind==='video'||track.demo)continue;
    const raw=String(spec.value(track)||'').trim(),unknown=UNKNOWN.has(norm(raw)),id=unknown?'':norm(raw);
    let g=groups.get(id);if(!g){g={id,name:unknown?spec.unknown:raw,unknown,tracks:[],albums:new Set()};groups.set(id,g);}
    g.tracks.push(track);if(track.album)g.albums.add(norm(track.album));
  }
  const list=[...groups.values()].map(g=>({id:g.id,name:g.name,unknown:g.unknown,tracks:g.tracks,albums:g.albums.size,
    artwork:g.tracks.find(t=>t.artwork)?.artwork||'assets/local-orbita.svg'}))
    .sort((a,b)=>Number(a.unknown)-Number(b.unknown)||a.name.localeCompare(b.name,'pt-BR',{sensitivity:'base',numeric:true}));
  return q?list.filter(g=>norm(g.name).includes(q)):list;
}
/** Faixas de um grupo, em ordem de álbum e número de faixa. */
export function groupMembers(tracks,kind,id){
  const g=groupTracks(tracks,kind).find(x=>x.id===id);if(!g)return [];
  return [...g.tracks].sort((a,b)=>String(a.album||'').localeCompare(String(b.album||''),'pt-BR',{numeric:true})||(Number(a.discNumber)||0)-(Number(b.discNumber)||0)||(Number(a.trackNumber)||0)-(Number(b.trackNumber)||0)||String(a.title).localeCompare(String(b.title),'pt-BR',{numeric:true}));
}
