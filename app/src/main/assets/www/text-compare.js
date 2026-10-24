// Onda 1.0 beta — comparação e normalização de texto rápidas.
// localeCompare(..., 'pt-BR', opções) cria um comparador novo a cada chamada; com milhares de músicas isso travava
// a troca de abas. Aqui o comparador é criado uma vez por conjunto de opções, com o mesmo resultado.
const collators=new Map();
export function collator(options={}){
  const key=JSON.stringify(options);let value=collators.get(key);
  if(!value){value=new Intl.Collator('pt-BR',options);collators.set(key,value);}
  return value;
}
export const BASE_NUMERIC=collator({sensitivity:'base',numeric:true});
export const NUMERIC=collator({numeric:true});
export const BASE=collator({sensitivity:'base'});
/** Guarda o resultado de uma normalização pura de texto (nomes de artista, álbum e gênero se repetem muito). */
export function memoText(fn,limit=50000){
  const cache=new Map();
  return value=>{const key=String(value??'');let out=cache.get(key);if(out===undefined){out=fn(key);if(cache.size>=limit)cache.clear();cache.set(key,out);}return out;};
}
