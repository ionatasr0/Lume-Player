# Publicação do checkpoint Compose Total

27/10/2026. Branch `labs/compose-total`. Não representa a conclusão das cinco etapas.

O Git HTTPS do terminal não tinha credenciais de escrita. A publicação foi realizada pela conexão autenticada do GitHub, recriando os commits locais em ordem, com as mesmas árvores Git (conferidas por SHA), os mesmos pais remotos existentes e os pais locais correspondentes. Os novos hashes decorrem dos metadados de publicação. Cada mensagem contém `Original-Commit` e `Original-Author`. O merge preserva os commits K1 remotos e o histórico V2; a branch principal não foi alterada.

| Commit local original | Commit publicado |
| --- | --- |
| `06026e40f7040b7d1c6c21e6a64c09c30efc0e69` | `a772a46815610e78a0041bc23935d09983d5ae77` |
| `865cf0296cd14496e3fced89e30cfc621b705402` | `280c8b77dc1eb02e56ae610ac151658cf97a06fe` |
| `26de1a0870476c9793587285a02f526806987eae` | `17ed48d7d652df747545573c076c6f56dd535cbc` |
| `c5d75b68b238109b7530238e3b326de085ac64e2` | `e4cbce411fe69c8fab2e76b68f05f2b5eeace6a2` |
| `22bc9ccdfb243120c2fafd548c001c2d468cb683` | `ce62005672c6673ef781235b57b1cd2b0e537229` |
| `22304c11aae535a3f933d5c8e1fc3f3b6e768685` | `77f29361ed45bba409b06c0b1aac00f3a3896e96` |
| `64b36b7c2f18660a422c2367373a99655daeb0cb` | `bd1bc4b51df239a560df18c172b6173073ba1e95` |
| `a68d14622989711cc2754fa1b986a5cfc3275bf5` | `375cb375267085175975348c77fa2f67d522c238` |
| `dcb965ed072e28424c6d63d41610440cc1ab3ced` | `727aab7daccf6e84a2d5aa8275fa11945c5e764e` |
| `297b94906029e13118c19c872f091854863c1384` | `e240e75518dc91b13901574ad6937771e3d00317` |

O código validado está integralmente na árvore `8b576cdf1fa709c5c09d9e64010de041ea9d3d48`, associada ao commit publicado `e240e75518dc91b13901574ad6937771e3d00317`. Este anexo acrescenta apenas documentação.

Validação local: 324 testes JS, 247 testes Android, JSDOM geral e de abertura Compose, verificação de amostras FLAC/MP3, Gradle assembleDebug/testDebugUnitTest/lintDebug. Zero falhas na execução final; lint sem erros, 79 avisos e 1 hint. O teste Chromium local não executou por bloqueio do download pela rede; incluído na CI, cujo resultado deve ser consultado separadamente. Nenhum teste físico ou benchmark foi declarado.

APK de checkpoint: `Onda-Player-Compose-Integracao-Checkpoint.apk`; SHA-256 `3d6548dec272c35ed1e51badd70b480a1999061164a8a764c5ae63b988202f21`. Inclui entrada automática em Compose e retirada do fallback musical antigo; não conclui letras embutidas, menu completo, ferramentas sem JS, fila Compose, miniplayer Compose ou vinil nativo. Referências visuais aprovadas e decisão sobre persistência de playlists continuam pendentes, conforme `COMPOSE-TOTAL-AUDITORIA.md`.
