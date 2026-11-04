# Transplante DSP — doador 1.0.3 build 42

## Origem comprovada antes de alterar o DSP

Doador: `f4716858cec5c03ec9bb9b7f66b709cfa4648815`, ponta de
`labs/pastas-v2-full-compose`, Gradle `versionCode 42`, `versionName 1.0.3`.
[Actions original aprovado](https://github.com/ionatasr0/Onda-Player/actions/runs/40749614224).
[APK original](https://github.com/ionatasr0/Onda-Player/actions/runs/40749614224/artifacts/12843468130).
O APK foi baixado e inspecionado com aapt: pacote `com.interbus.ondaplayer`, 42 / 1.0.3.
SHA-256: `f8ab3e033bdf04178b6ed6afdd4d1a3772b009397a6298ff9405c9437ee59c2a`.

Outras branches solicitadas: `labs/1.0.3-pastas` aponta para `1a543ee`, build 38;
`labs/pastas-v2-compact-playback-kotlin` aponta para `5f4719f`, também build 42,
com alterações posteriores de apresentação/reprodução. Os algoritmos RoomEffects
dessas referências são os mesmos. Nenhuma release publicada foi encontrada.
O artefato do workflow de Pastas V2 Compose identifica o doador sem depender de uma tag.

Arquivos originais utilizados:

- `app/src/main/java/com/interbus/ondaplayer/RoomEffects.java`: sala e crossfeed;
- `app/src/main/java/com/interbus/ondaplayer/SamplePeakLimiter.java`: lei de ganho;
- `app/src/main/kotlin/com/interbus/ondaplayer/OndaDspAudioProcessor.kt`: ordem, escala e lifecycle;
- `app/src/main/java/com/interbus/ondaplayer/DspConfig.java`: limites/configuração original.

Hashes dos fontes e oráculos: `app/src/test/resources/build42/manifest.json`.

## Diagnóstico da build 61

O RoomEffects do doador é idêntico ao núcleo Java usado como referência na
recuperação anterior (`169e53b`). A discrepância principal está depois dos efeitos:
a build 61 introduziu atenuação baseada no pior caso L1 dos filtros, permanentemente
aplicada mesmo em música/sinais baixos. Em Sala 50%, 48 kHz, esse fator converge
para aproximadamente 0,12824, **-17,84 dB extras**, além do dry/wet original.
Isso explica uma forte perda de nível. Não é prova auditiva de que todo abafamento
relatado resulte desse fator: uma atenuação uniforme não é um filtro de agudos.

O doador não tem reflexões iniciais separadas: a primeira reflexão vem dos combs
29,7/37,1/41,1/43,7 ms, mais 1,3 ms por canal. Dois all-pass g=0,5 difundem a sala.
O amortecimento `.65*y + .35*low` atua só no feedback; nenhum filtro de sala atua
diretamente sobre o dry. A mistura original é `(1-wet)*dry + wet*room`, com 20 ms
de suavização. Logo 50% implica dry 0,5: tornar o dry sempre unitário alteraria o
algoritmo aprovado. Isso não foi feito.

Crossfeed original: passa-baixas 700 Hz, sem atraso adicional, mistura
`(L + intensidade*lowR)/(1+intensidade)` e recíproca, 20 ms de suavização.
A normalização reduz o componente direto de alta frequência por `1/(1+intensidade)`;
a 50%, isso corresponde a -3,52 dB. Essa diferença é prevista no doador, não uma
filtragem nova. Nenhuma compensação de pré-amplificação foi adicionada.

## Transplante e diferenças explícitas

Cadeia receptora única: EQ/pré-amplificação existentes → sala histórica → crossfeed
histórico → proteção de pico **original** → conversão PCM → AudioTrack.
O cálculo conservador de margem e seus filtros auxiliares foram removidos.
`HistoricalSamplePeakLimiter` porta exatamente a lei do doador: teto -0,5 dBFS,
ataque imediato, release 80 ms, ganho unitário enquanto não há sobrecarga real.
Não é true-peak, compressor permanente ou correção de escala PCM. A comparação
com o doador inclui sinais que realmente acionam essa proteção e sua recuperação.

Precisão Double nos filtros/feedback e Float entre estágios, conforme a interface
PCM atual; o doador usava Double entre sala/crossfeed/proteção e saída PCM16 com
escala 32767. O receptor preserva sua conversão simétrica PCM16/24/float existente.
Não transplantamos essa quantização antiga, nem truncamos FLAC24 para PCM16.

Sala (.8 s/.35/0 ms) e Natural (700 Hz/0 ms) correspondem ao doador. Ajustes salvos
e extensões de decay, damping e delay existentes permanecem disponíveis, com
suavização. Não se apagam preferências: selecionar esses presets explicitamente
aplica a referência. Zero% em fluxo limpo é bypass exato, inclusive full-scale;
desativar durante reprodução termina o fade e devolve o ganho da proteção à unidade
com suavização adicional de 20 ms antes do bypass exato. Essa adaptação de lifecycle
evita um degrau de 0,5 dB ao desligar sobre PCM full-scale; não muda o processamento
ativo do doador. Seek/flush/troca de
fluxo limpam buffers e proteção. A cauda não estende a duração do arquivo.

Na base receptora auditada há decodificador FLAC **Kotlin**, fallback MediaCodec e
`AudioTrackAudioOutputProvider`; não há libFLAC/JNI. Mantivemos esse motor e não
inventamos uma migração de decodificador. Sem AAudio, Java no aplicativo, segundo
player, mudança de interface, fila, shuffle, playlists ou biblioteca.

## Validação

Geradores executam os fontes Java reais do commit doador num diretório temporário,
fora do aplicativo, sem reprodução física. O manifesto registra hashes dos fontes
e vetores. Não se usa a implementação Kotlin como oráculo de si mesma.

`Build42TransplantTest` compara a saída efetiva sem desfazer atenuação:

- impulso, seno, DC full-scale, sobrecarga e recuperação, 44,1/48 kHz;
- reverb isolado, crossfeed isolado e ambos na ordem original;
- RMS por canal, pico, ganho de proteção e amostras saturadas a 100/1000/10000 Hz;
- ganho direto original antes das reflexões, com damping 0/35/95%;
- bypass zero% exato, full-scale e separação estéreo do crossfeed;
- desligamento após sobrecarga full-scale, limitado a degraus abaixo de 0,001.

As suítes existentes cobrem FLAC16/44,1 e FLAC24/48, conversão PCM, EQ + efeitos,
escritas parciais sem reaplicar DSP, controles Compose, persistência, reset, seek,
trocas e segundo plano simulados. Execução local em 2026-11-04: `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`
concluída com sucesso, JDK 17 / SDK 36 / Gradle 8.13. **131 testes, zero falhas,
erros ou ignorados**; lint sem erros/fatais (37 avisos, 1 hint).
Comparação completa com o doador: tolerância absoluta 2e-6, sem compensar ganho;
RMS/pico por frequência: tolerância 1e-6. Nenhuma saturação nos sinais de
frequência de baixo nível e ganho da proteção exatamente 1 nesses sinais.
O desligamento após sobrecarga full-scale também passou.
Log local: `/tmp/onda-transplant-release.log`.

Sem dispositivo Android físico. Escuta A/B com volume baixo, estalos audíveis,
DAC/rotas, desempenho/bateria e segundo plano real continuam pendentes. Aprovação
sonora depende da comparação auditiva do usuário. Testes numéricos não comprovam
que o usuário perceberá a ambiência como natural.

## Entrega e reversão

Branch própria `recovery/dsp-transplant-build42`, baseada em `0d4b633` (APK 61).
Build experimental 62. A branch estável e a árvore de playlists não foram alteradas.
Reversão: reverter o commit do transplante nesta branch e gerar uma nova build
com versionCode maior que 62, mantendo a assinatura. O Android normalmente bloqueia
instalação direta de APK 61 sobre 62; não orientar desinstalação que apague dados.
Nenhuma migração destrutiva de dados é introduzida.

Para avaliar: sair do bit-perfect, selecionar Sala e Natural, começar com volume
baixo sem fones. Comparar com a build 42 usando o mesmo arquivo, intensidade e
volume; documentar qualquer ajuste persistido que seja diferente dos presets.
