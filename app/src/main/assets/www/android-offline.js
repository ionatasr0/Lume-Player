export function setupOffline({getLibrarySummary}) {
  const $=id=>document.getElementById(id);
  function render(){
    const library=getLibrarySummary();
    $('offline-status-title').textContent='Onda API instalado. Biblioteca local independente.';
    $('offline-status-detail').textContent='O player funciona sem internet. Escolha músicas no aparelho ou no cartão SD; o Onda lê os originais, sem guardar outra cópia do áudio.';
    $('offline-status-card').dataset.state='ready';$('offline-button').dataset.state='ready';
    $('offline-indicator-label').textContent='Pronto para offline';
    for(const id of ['offline-status-icon','offline-indicator-icon'])$(id).setAttribute('href','#i-offline-ready');
    $('offline-library-summary').textContent=library.loaded?`${library.saved} arquivos pessoais na biblioteca${library.linked?' · '+library.linked+' vinculados aos originais':''}.`:'Conferindo sua biblioteca…';
    $('offline-temporary').hidden=!library.temporary;
    $('offline-temporary').textContent='Alguns arquivos estão só nesta sessão. Verifique o espaço disponível e importe novamente.';
    $('offline-demo-summary').textContent='Os 3 instrumentais da Sessão ONDA estão disponíveis offline.';
    $('install-onda').textContent='Onda API instalado';$('install-onda').disabled=true;
    $('prepare-offline').hidden=true;$('offline-update').hidden=true;$('install-instructions').hidden=true;
    $('protect-storage').textContent='Leitura direta dos originais';$('protect-storage').disabled=true;
    $('storage-description').textContent='Somente vínculos, informações e miniaturas ficam no Onda. As músicas permanecem onde você as salvou. Se remover o cartão ou mover um arquivo, será preciso recuperar o acesso. Para liberar cópias de versões anteriores, localize e vincule os originais. Desinstalar ou limpar dados remove vínculos e cópias antigas ainda não migradas; os originais ficam intactos.';
    document.querySelector('.offline-footnote').textContent='Os arquivos locais e o player funcionam sem internet. Pesquisa e streaming online precisam de conexão. As atualizações vêm por um novo APK.';
  }
  $('offline-button').addEventListener('click',()=>{render();$('offline-dialog').showModal();});
  $('close-offline').addEventListener('click',()=>$('offline-dialog').close());
  render();return {refreshLibrary:render};
}
