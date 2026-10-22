# Auditoria — InterBus × Onda 2026

Base remota: `main`, commit `9b65864ed63f568cdf1febe790fa7ab963c329af`, versão Android **0.14.2.3**, consultada em 21/10/2026. Branch exclusiva `feat/interbus-onda-account-2026`. Trabalhos locais posteriores em outros diretórios não fazem parte desta base e não foram modificados.

## Arquitetura encontrada antes das alterações

- Android Java, AGP 8.13.0, compile/target SDK 36, mínimo 26, Java 8; interface HTML/CSS/ES modules empacotada em `app/src/main/assets/www`.
- `MainActivity`: Activity, WebView com origem local HTTPS, CSP restrita, ponte `OndaAndroid`, navegação limitada aos assets. Não inserir SDK web remoto nem tokens na página.
- `PlaybackService`, `OndaAudioController`, `SessionTransport`: Media3/ExoPlayer **1.11.1**, MediaSession, segundo plano e notificações já migrados. Não repetir migração.
- `app.js`, `navigation.js`, `android-shell.js`: início, biblioteca, configurações, fila e navegação existentes. `appearance.js`, `appearance-init.js`, `themes.css`, `android-glass.css`: dark/light/amoled e Glass, aplicados por atributos CSS.
- Preferências web em `onda:settings` no localStorage; arquivos/playlists web em IndexedDB; `LibraryEngine` usa SQLite; sessão, aparência e configurações nativas usam SharedPreferences. Sem Room/DataStore e sem necessidade de migrar dados existentes.
- `android-motion.js`, CSS e preferência `animations` já tratam movimento reduzido. Reutilizar essa preferência e `prefers-reduced-motion`.
- Não há Firebase, OAuth, Conta Onda ou backend. Manifesto não solicita internet. Nenhuma configuração real de Firebase foi fornecida.

## Proposta técnica e decisão de compatibilidade

Firebase Authentication + Credential Manager são compatíveis com Java e minSdk 26. Implementar adaptador nativo opcional, selecionado em source sets no Gradle, mantendo o build local sem dependências Firebase. Configuração real será fornecida por recursos locais privados; nenhuma chave administrativa ou service account no APK. Tokens permanecem nos SDKs nativos.

Compatibilidade verificada no build: Firebase BoM 34.12.0 foi fixado para preservar o AGP 8.13.0 e a análise lint existente. A linha 35 compila, mas seus metadados Kotlin excedem a versão compreendida por esse lint; não atualizar esse conjunto sem repetir as verificações.

O motor de temas adiciona uma camada colecionável sobre o tema base, sem duplicar telas nem tocar no player. Direitos são recebidos pelo adaptador nativo exclusivamente do backend e armazenados no diretório privado para cache offline, por UID; localStorage contém somente preferência visual. Logout remove cache e restaura a aparência base. Prévia de desenvolvimento é temporária e não concede direito.

Backend separado: Cloud Functions callable, Auth e Firestore. Campanha sem data inicial predefinida, fechada por padrão; duração validada em 604800000 ms. Direito por UID e campanha em transação idempotente, relógio do servidor, leituras restritas e nenhuma escrita de cliente. Exclusão exige autenticação recente, bloqueia resgates concorrentes e remove dados/identidade.

## Riscos de regressão

1. Precedência de CSS e Glass: limitar seletores ao atributo da edição e testar temas base/Glass.
2. Inicialização/recriação de Activity: callbacks descartados após encerramento; não bloquear reprodução na rede.
3. Troca de usuário e respostas atrasadas: conferir UID e geração da operação antes de usar direitos/cache.
4. Rede interrompida após commit: retry devolve o mesmo direito; erro não concede nem apaga direitos anteriores.
5. Nova dependência nativa: build com conta separado; funcionalidades de conta indisponíveis sem configuração; teste real OAuth e aparelho pendente.
6. Distribuição: campanha fechada até Firebase, regras, testes de emulador e testes físicos aprovados. Não publicar backend/cobrança nesta entrega.

Referências oficiais consultadas: https://firebase.google.com/docs/auth/android/google-signin ; https://firebase.google.com/docs/functions/callable ; https://firebase.google.com/docs/firestore/manage-data/transactions .
