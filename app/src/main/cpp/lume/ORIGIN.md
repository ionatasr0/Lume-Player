# Onda Player com núcleo Lume

Base do aplicativo [Onda #542](https://github.com/ionatasr0/Onda-Player/actions/runs/49967223791), commit 2578756ba11fae04a82eb1e37c374d2a87c96894.

Origem nativa [PlayerMusica 0.3.1](https://github.com/ionatasr0/PlayerMusica/tree/374367a9d7372d216841626cd1d1f89307d14df4/app/src/main/cpp). As referências e atribuições dos decodificadores e tabelas ficam nos respectivos arquivos.

Com o motor do Labs ligado, LumeSource abre o descritor local. OndaBridge chama o modo síncrono de pm::Engine. Cada fonte tem decodificador, buffer circular e posição próprios. A taxa de saída da ponte acompanha a da fonte. O modo de leitura não inicia uma segunda thread de reprodução, não aplica fades e não abre AAudio ou OpenSL ES. A saída do Onda controla os efeitos e o volume. A conversão de multicanal para estéreo é a do Lume.

O cabeçalho WAV existe apenas em memória. O Media3 continua responsável pela fila, relógio, transições, foco e sessão. A leitura das tags de normalização usa o arquivo original. Esta integração não comprova Bit-Perfect.

O modo desligado encaminha o arquivo original ao MediaCodec do Android, com os extratores do Media3. PCM já descomprimido segue para a saída. Não há renderer alternativo em caso de falha. Alternar o motor reabre o item na posição atual, preservando a fila e o estado de pausa.

A biblioteca lê as tags de WMA e APE diretamente nos cabeçalhos. A duração ASF pode diferir em milissegundos da saída efetiva. O seek WMA Lossless ainda pode percorrer a faixa desde o início.

O teste de host test/PullTest.cpp gera seus próprios dados temporários e é executado no workflow. No Android, validar a faixa WMA Lossless estéreo 16 bits, um álbum FLAC contínuo, avançar e voltar com letras, fila, controles da tela de bloqueio, troca de saída e ajustes do Labs.
