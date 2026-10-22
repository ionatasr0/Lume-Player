# Audio Lab — Etapa 2

Base: `onda-0.14.15.2`, commit `a1c3061347243c1dd165b1cf113269a931eaee6e`. Versão e dependências mantidas. Implementação original em Java, sem NDK e sem copiar engines externos.

## Entrega

- Dez seções peaking independentes por canal, frequências 31/63/125/250/500/1k/2k/4k/8k/16k Hz, ganho ±12 dB e Q 1,4.
- Low-shelf adicional em 100 Hz, 0–6 dB; presets Neutro, Graves suaves e Voz; bypass.
- `DspConfig` imutável; `BiquadDesigner`/`BiquadCascade` com coeficientes e estados double, separados por canal.
- `AudioLabBackend` publica bancos preparados fora do processamento estável. `OndaDspAudioProcessor` faz a conversão PCM, normalização, boost, EQ e proteção numa passagem; não há segundo player.
- Rampa/crossfade de 5 ms para mudanças de banco; estados limpos em flush/seek/formato. O último ajuste enviado prevalece após a transição corrente.
- `onda_audio_lab/config` guarda preferências nativas. Antes do primeiro uso, copia os ganhos antigos como valores iniciais, mantendo o Lab desligado.
- O Lab suspende/libera o efeito nativo, inclusive em mudanças de audioSessionId. Ao desligar, o EQ anterior é restaurado depois de o banco DSP desligado ser aplicado. Se pausado, o status pode permanecer PENDING até retomar o áudio.
- Fade, temporizador, volume e foco continuam no serviço existente. A suspensão elimina a margem adicional do EQ legado.
- Painel básico funcional em Onda Labs → Audio Lab. Fechar a tela mantém o processamento e remove observadores/timers. Não é o editor avançado do Pro.

## Contrato e limitações deliberadas

O sink fixa float output desativado para garantir passagem pela cadeia PCM16 do Media3 1.11.1. Cálculo interno double não significa saída 24-bit/bit-perfect. Não anunciar suporte hi-res ponta a ponta.

Contrato inicial: PCM16 mono/estéreo, taxas a partir de 8 kHz. Canais adicionais seguem com a normalização existente, sem filtros do Lab e status BYPASSED_UNSUPPORTED. Frequências acima de 0,45 × taxa são excluídas: 8 kHz tem sete bandas válidas, sem remapear dez controles para sete filtros escondidos. O painel desabilita explicitamente as bandas fora da taxa atual.

`bands` é a quantidade de seções configuráveis válidas; `activeFilters` conta as seções com ganho não nulo, incluindo o shelf. Dez bandas zeradas são neutras e não executam dez filtros inúteis.

Headroom inicial conservador: negativo da soma de todos os reforços positivos + graves. Pode reduzir bastante o volume em curvas de muitos reforços. Proteção final reutiliza softLimit; não é limitador true-peak, compressor avançado nem proteção contra volume físico alto. O aperfeiçoamento da margem/limitador fica para o Pro.

Sem FFT, A/B, 16/31/64 bandas, reverb ou virtualização nesta etapa. Não iniciar essas etapas sem autorização.

## API para a continuação

`media.setAudioLab({enabled, gains:[10 números], bassDb, preset})` envia configuração completa. `media.audioLabState()` retorna cópia do snapshot nativo. O evento `audiolabchange` atualiza confirmação; não marcar ACTIVE com base apenas no gesto da interface.

Ponte nativa: `OndaAndroid.audioLabSettings()`; comando JSON `{action:"audioLab",settings:{...}}`. Limite do comando Audio Lab: 16 KiB; filas/comandos de reprodução mantêm o contrato anterior. `status`: OFF, PENDING, ACTIVE ou BYPASSED_UNSUPPORTED. Snapshot inclui bands, activeFilters, headroomDb, sampleRate, revision e processedFrames.

Revisões são locais ao backend e não são versões persistentes do aplicativo. `processedFrames` é diagnóstico, não um analisador.

## Verificação

- `node --test tests/audio-lab.test.js`: resposta medida em seno das dez bandas em 44,1/48/96/192 kHz, graves, canais isolados, estabilidade/limites e painel JSDOM com descarte dos listeners.
- `AudioLabTest` (Robolectric): processador Media3 real, PCM alterado em −6 dB na banda solicitada, bypass byte a byte, atualização/disable, mudanças rápidas, flush/formato, multicanal sem falsa ativação, boost/proteção, persistência e suspensão do EQ legado.
- Rodar regressões existentes, `:app:testDebugUnitTest`, `:app:assembleDebug` e `:app:lintDebug`.
- Validação em aparelho e medição de tempo p99/underruns/bateria continuam pendentes. JVM/CI não homologam codecs físicos, Bluetooth ou DAC. Não declarar a Etapa 5 concluída.

## Resultado observado em CI

Workflow inicial 39819074024, commit e8f1ca8: suíte completa Node/regras nativas, integração JSDOM, Gradle (compilação + Robolectric + lint), assinatura de teste e publicação do APK concluídos com sucesso. Os refinamentos posteriores de limite do comando e continuidade do ganho requerem conferir o workflow do commit final da branch.

## Instruções ao Claude

Continuar a partir da branch de Audio Lab, preservando a base e a ausência de mudança de versão. Revisar a validação/CI do commit antes de mesclar. Para testes físicos: MP3/FLAC, tela apagada, notificação, widgets, Bluetooth, fade, boost, velocidade, seek e troca de faixa. Conferir audivelmente cada banda e desligar/religar sem reiniciar a faixa.

Rollback: desligar o Lab no painel restaura o EQ antigo. Reverter o commit remove a integração. OndaLoudness e LoudnessAudioProcessor legados foram preservados para comparação. A evolução do Pro deverá reaproveitar a cascata e definir uma estratégia explícita para PCM de alta resolução.
