// IDs persistidos: dark = Escuro OLED; classic = verde-escuro; light = Branco.
export const OFFICIAL_THEMES=['dark','classic','light'];
export function systemTheme(win=globalThis){
  try{const value=win.OndaAndroid?.systemTheme?.();if(value==='light'||value==='dark')return value;}catch{}
  try{return win.matchMedia?.('(prefers-color-scheme: light)')?.matches?'light':'dark';}catch{return 'dark';}
}
export function resolveTheme(theme,system='dark'){
  if(theme==='auto')return system==='light'?'light':'dark';
  return OFFICIAL_THEMES.includes(theme)?theme:'dark';
}
export function cleanAppearance(value={},system=undefined){
  value=value&&typeof value==='object'?value:{};
  return {theme:resolveTheme(value.theme,value.theme==='auto'?(system??systemTheme()):'dark'),glass:value.glass===true};
}
export function applyAppearance(root,value,system=undefined){
  const appearance=cleanAppearance(value,system);
  root.dataset.theme=appearance.theme;root.dataset.glass=String(appearance.glass);
  delete root.dataset.themeSetting;
  return appearance;
}
