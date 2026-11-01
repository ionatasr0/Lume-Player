# Correção dos controles do equalizador — APK 53

Base: `codex/labs-interfaces-pcm`, commit `3969d3652967b39876d88f8332e0674a758240cc`.

O equalizador iniciava com ajustes bloqueados, enquanto os presets pareciam ativos e ignoravam o toque. A chave personalizada também não expunha o estado ligado/desligado à semântica Android nem aceitava arrastar o pino.

Agora instalações novas permitem ajustar bandas e presets. Bloqueios explicitamente salvos são preservados e mostram **Desbloquear ajustes**. Os controles indisponíveis ficam visualmente desativados. A chave tem estado acessível, alvo de toque de 48 dp de altura e aceita toque ou arrasto horizontal. As bandas continuam exigindo segurar e arrastar para evitar alterações acidentais.

Em bit-perfect a chave mostra o equalizador suspenso e desativado, com ação explícita para sair desse modo. A configuração de ativação anterior é preservada. Nenhum algoritmo DSP, decodificador FLAC ou motor de reprodução foi alterado.

Validação: quatro testes de regressão reproduziram falhas antes da correção. A suíte de interface cobre ligar/desligar, arrasto da chave em ambas as direções, seleção de bandas/presets, desbloqueio salvo, suspensão bit-perfect e arrasto deliberado de banda. Suíte completa aprovada: 58 testes, nenhuma falha; lint sem erros; APK 53 compilado e assinatura verificada. A validação automatizada não substitui a escuta em aparelho Android real.
