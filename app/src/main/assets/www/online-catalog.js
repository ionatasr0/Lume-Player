// Independent implementation. MusicBrainz supplies metadata, never playback rights.
export const CATALOG_PAGE_SIZE=20;
export const CATALOG_PLACEHOLDER='assets/online-cover.svg';
const commons='https://commons.wikimedia.org/wiki/File:';
const recordings=[
  {id:'online-moonlight-adagio',title:'Sonata ao Luar · I. Adagio sostenuto',duration:336,url:'https://upload.wikimedia.org/wikipedia/commons/4/48/Ludwig_van_Beethoven_-_sonata_no._14_in_c_sharp_minor_%27moonlight%27%2C_op._27_no._2_-_i._adagio_sostenuto.ogg',sourcePage:commons+"Ludwig_van_Beethoven_-_sonata_no._14_in_c_sharp_minor_'moonlight',_op._27_no._2_-_i._adagio_sostenuto.ogg"},
  {id:'online-moonlight-presto',title:'Sonata ao Luar · III. Presto agitato',duration:494,url:'https://upload.wikimedia.org/wikipedia/commons/1/1d/Moonlight_Sonata_Presto.ogg',sourcePage:commons+'Moonlight_Sonata_Presto.ogg'}
];
export function onlineTrack(id){
  const item=recordings.find(value=>value.id===id);if(!item)return null;
  return {...item,artist:'Paul Pitman · Ludwig van Beethoven',album:'Sonata ao Luar · Musopen',artwork:CATALOG_PLACEHOLDER,kind:'audio',format:'OGG',mime:'audio/ogg',online:true,demo:false,color:0,addedAt:0,license:'Domínio público · Paul Pitman / Musopen',description:'Paul Pitman / Musopen · Domínio público. Capa ilustrativa Onda.'};
}
export function onlineTracks(){return recordings.map(item=>onlineTrack(item.id));}
export function restoreOnlineTracks(saved){return [...new Set(Array.isArray(saved)?saved:[])].map(onlineTrack).filter(Boolean);}
const validId=id=>typeof id==='string'&&/^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(id);
const text=value=>typeof value==='string'?value.slice(0,500):'';
function credit(row){return (Array.isArray(row['artist-credit'])?row['artist-credit']:[]).map(c=>text(c.name||c.artist?.name)+text(c.joinphrase)).join('')||'Artista não informado';}
export function catalogRows(data,request){
  if(!data||typeof data!=='object')throw Error('Resposta inválida do catálogo. Tente novamente.');
  let kind=request.kind||request.op,rows=[],count=0;
  if(request.op==='artist')kind='release-group';
  if(request.op==='album')kind='release';
  if(request.op==='release'){
    rows=(Array.isArray(data.media)?data.media:[]).flatMap(m=>Array.isArray(m.tracks)?m.tracks:[]).map(t=>({...t.recording,title:t.title||t.recording?.title,length:t.length||t.recording?.length,'artist-credit':t['artist-credit']||t.recording?.['artist-credit']||data['artist-credit']}));
    kind='recording';count=rows.length;
  }else if(request.op==='recording'){
    rows=Array.isArray(data.releases)?data.releases:[];kind='release';count=rows.length;
  }else{
    const key=({'recording':'recordings','artist':'artists','release-group':'release-groups','release':'releases'})[kind];
    rows=Array.isArray(data[key])?data[key]:[];count=Number(data[`${kind}-count`]??data.count??rows.length)||0;
  }
  return {count:Math.max(0,count),rows:rows.slice(0,300).filter(row=>row&&validId(row.id)).map(row=>({
    id:row.id,kind,title:text(row.title||row.name)||'Sem título',artist:kind==='artist'?text(row.disambiguation||row.country||row.type):credit(row),
    date:text(row['first-release-date']||row.date),duration:Math.max(0,Number(row.length)||0)/1000,artwork:CATALOG_PLACEHOLDER,
    source:`https://musicbrainz.org/${kind}/${row.id}`
  }))};
}
export async function requestCatalog(request,{fetcher=globalThis.fetch,signal}={}){
  const params=new URLSearchParams(request);
  const response=await fetcher(`online-catalog?${params}`,{signal,cache:'no-store'});
  let data;try{data=await response.json();}catch(error){if(error.name==='AbortError')throw error;throw Error('Resposta inválida do catálogo. Tente novamente.');}
  if(!response.ok||data.error)throw Error(data.error||'Catálogo indisponível. Tente novamente.');
  return catalogRows(data,request);
}
