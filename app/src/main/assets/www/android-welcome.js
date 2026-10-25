// Pure profile/greeting compatibility. Build 44 has no automatic library onboarding.
// O perfil fica em localStorage "onda:profile" (separado de "onda:settings", que é regravado inteiro pelo app).

export function cleanName(value){
  return String(value??'').replace(/[\u0000-\u001f\u007f<>]/g,'').replace(/\s+/g,' ').trim().slice(0,24);
}
export function cleanProfile(value){
  const v=value&&typeof value==='object'?value:{};
  return {name:cleanName(v.name),welcomed:v.welcomed===true,scope:v.scope==='device'?'device':'folders',lastScan:Number.isFinite(v.lastScan)?v.lastScan:0};
}
export function dayPeriod(date=new Date()){
  const h=date.getHours();
  return h<5?'madrugada':h<12?'manha':h<18?'tarde':'noite';
}
const SALUTE={madrugada:'Boa madrugada',manha:'Bom dia',tarde:'Boa tarde',noite:'Boa noite'};
const EYEBROW={madrugada:'O SOM BAIXINHO É TODO SEU',manha:'O DIA COMEÇA NO SEU RITMO',tarde:'SUA FREQUÊNCIA',noite:'A NOITE PEDE TRILHA SONORA'};
/** "Boa tarde, Jooj" (sem nome: "Boa tarde"). O ponto de exclamação é desenhado em destaque pela tela. */
export function greeting(name,date=new Date()){const base=SALUTE[dayPeriod(date)],n=cleanName(name);return n?`${base}, ${n}`:base;}
export const greetingEyebrow=(date=new Date())=>EYEBROW[dayPeriod(date)];
