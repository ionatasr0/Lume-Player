import {createThemeEngine, INTERBUS_THEME, themeStatus, ownsTheme} from './theme-engine.js';
import {reducedMotion} from './android-motion.js';

const $ = id => document.getElementById(id);
const engine = createThemeEngine({root:document.documentElement, storage:localStorage});
let account = {configured:false, campaign:'unavailable', entitlements:[]}, redeemRequested = false;
let nativeAppearance = '';
function syncAppearance(force = false) {
  const root = document.documentElement, special = engine.active === INTERBUS_THEME;
  const base = ['light','amoled'].includes(root.dataset.theme) ? root.dataset.theme : 'dark';
  const signature = `${engine.active}:${base}:${root.dataset.glass}`;
  if (force || signature !== nativeAppearance) {
    globalThis.OndaAndroid?.setAppearance?.(special ? 'dark' : base);
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.content = special ? '#0A1725' : base === 'light' ? '#f5f7f1' : base === 'amoled' ? '#000000' : '#101210';
    nativeAppearance = signature;
  }
}
new MutationObserver(() => syncAppearance(true)).observe(document.documentElement,{attributes:true,attributeFilter:['data-theme','data-glass']});
const labels = {active:'Ativo', owned:'Resgatado', loading:'Consultando coleção…', unavailable:'Indisponível temporariamente', ended:'Evento encerrado', scheduled:'Campanha ainda não iniciada', login:'Login necessário', available:'Disponível para resgate'};
function command(action) {
  if (action === 'redeem') redeemRequested = true;
  globalThis.OndaAndroid?.account?.(action);
}
function render() {
  syncAppearance();
  const signed = !!account.user?.uid, owned = ownsTheme(account, INTERBUS_THEME);
  const status = themeStatus(account, engine.active);
  $('onda-account-name').textContent = signed ? account.user.name || 'Conta Onda' : 'Sua música local continua livre';
  $('onda-account-detail').textContent = !account.configured ? 'Conta Onda em preparação. O login depende da configuração do serviço.'
    : account.error ? account.error === 'REAUTH_REQUIRED' ? 'Entre novamente para confirmar sua identidade e tente excluir a conta outra vez.'
    : account.error === 'FAILED_PRECONDITION' ? 'O resgate não está disponível. Atualize a coleção para conferir a campanha.'
    : account.error === 'NO_CREDENTIAL' ? 'Nenhuma credencial Google disponível. Confira se há uma Conta Google configurada neste aparelho e tente novamente.'
    : account.error === 'CANCELLED' ? 'Entrada cancelada. Você pode continuar ouvindo suas músicas locais.'
    : 'Não foi possível concluir a operação. Confira a conexão e tente novamente. Seus resgates anteriores foram preservados.'
    : account.busy ? 'Aguarde…' : signed ? 'Coleção vinculada à sua conta. Você pode recuperá-la em outro aparelho.' : 'Entre com Google para resgatar e recuperar seus temas.';
  $('onda-login').hidden = signed; $('onda-login').disabled = !account.configured || account.busy;
  $('onda-reauth').hidden = !signed; $('onda-reauth').disabled = account.busy;
  for (const id of ['onda-logout','onda-delete']) { $(id).hidden = !signed; $(id).disabled = account.busy; }
  $('onda-refresh').disabled = !account.configured || account.busy;
  $('interbus-status').textContent = redeemRequested && account.busy ? 'Resgatando…' : labels[status];
  $('interbus-status').dataset.state = status;
  $('interbus-redeem').hidden = owned;
  $('interbus-redeem').disabled = account.busy || !account.configured || !['available','login'].includes(status);
  $('interbus-redeem').textContent = status === 'login' ? 'Entrar para resgatar' : 'Resgatar gratuitamente';
  $('interbus-activate').hidden = !owned;
  $('interbus-activate').disabled = engine.active === INTERBUS_THEME;
  $('interbus-default').disabled = engine.active === 'default';
  $('interbus-preview').hidden = !account.development;
  $('interbus-badge').hidden = !owned;
  $('interbus-preview-note').hidden = !(engine.active === INTERBUS_THEME && !owned);
}
globalThis.__ondaAccountState = next => {
  if (!next || typeof next !== 'object') return;
  const previouslyOwned = ownsTheme(account, INTERBUS_THEME);
  account = next; engine.reconcile(account);
  if (redeemRequested && !account.busy) {
    redeemRequested = false;
    if (!previouslyOwned && ownsTheme(account, INTERBUS_THEME)) {
      $('interbus-unlocked').showModal();
      if (!reducedMotion()) $('interbus-unlocked-card').animate?.([{opacity:0,transform:'translateY(14px)'},{opacity:1,transform:'translateY(0)'}],{duration:320,easing:'ease-out'});
    }
  }
  render();
};
$('onda-login').addEventListener('click', () => command('login'));
$('onda-reauth').addEventListener('click', () => command('login'));
$('onda-refresh').addEventListener('click', () => command('refresh'));
$('onda-logout').addEventListener('click', () => { engine.activate('default', account); command('logout'); });
$('onda-delete').addEventListener('click', () => $('onda-delete-dialog').showModal());
$('onda-delete-confirm').addEventListener('click', () => { $('onda-delete-dialog').close(); command('delete'); });
$('onda-delete-cancel').addEventListener('click', () => $('onda-delete-dialog').close());
$('interbus-redeem').addEventListener('click', () => command(account.user?.uid ? 'redeem' : 'login'));
$('interbus-activate').addEventListener('click', () => { engine.activate(INTERBUS_THEME, account); render(); });
$('interbus-default').addEventListener('click', () => { engine.activate('default', account); render(); });
$('interbus-preview').addEventListener('click', () => { engine.preview(account); render(); });
$('interbus-unlocked-close').addEventListener('click', () => $('interbus-unlocked').close());
render(); command('snapshot');
