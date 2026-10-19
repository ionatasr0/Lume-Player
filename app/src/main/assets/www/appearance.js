export function cleanAppearance(value={}){value=value&&typeof value==='object'?value:{};return {theme:['light','amoled'].includes(value.theme)?value.theme:'dark',glass:value.glass===true};}
export function applyAppearance(root,value){
  const appearance=cleanAppearance(value);root.dataset.theme=appearance.theme;root.dataset.glass=String(appearance.glass);return appearance;
}
