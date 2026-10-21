// Tema: Escuro, AMOLED, Branco ou Automático (0.200: segue o tema do celular e troca sozinho).
export function cleanAppearance(value={}){value=value&&typeof value==='object'?value:{};return {theme:['light','amoled','auto'].includes(value.theme)?value.theme:'dark',glass:value.glass===true};}
/** Tema do celular agora: o Android informa pela ponte; no navegador, pelo prefers-color-scheme. */
export function systemTheme(win=globalThis){
  try{const value=win.OndaAndroid?.systemTheme?.();if(value==='light'||value==='dark')return value;}catch{}
  try{return win.matchMedia?.('(prefers-color-scheme: light)')?.matches?'light':'dark';}catch{return 'dark';}
}
export const resolveTheme=(theme,system='dark')=>theme==='auto'?(system==='light'?'light':'dark'):theme;
export function applyAppearance(root,value,system=undefined){
  const appearance=cleanAppearance(value);
  root.dataset.theme=resolveTheme(appearance.theme,appearance.theme==='auto'?(system??systemTheme()):'dark');root.dataset.glass=String(appearance.glass);
  if(appearance.theme==='auto')root.dataset.themeSetting='auto';else delete root.dataset.themeSetting;
  return appearance;
}
