# ishell para Android — documento de decisão

> **Revisão (tarefa 2):** a visão de produto e o núcleo compartilhado (identidade de
> faixas, playlists versionadas, protocolo social P2P) agora vivem em
> [docs/vision.md](./vision.md) e [docs/core.md](./core.md). Isso muda o que o "Rust
> seletivo" da opção F carrega — deixou de ser só podcasts/OPML/scrobbles para incluir
> identidade, CRDT de playlist e o protocolo social inteiro, todos num repositório novo
> (`ishell-core`) em vez de reaproveitado direto do `ishell`. A opção F **continua
> valendo** como forma (Kotlin/Media3 para tudo que é áudio/plataforma; Rust para o que é
> lógica de domínio pura), mas a seção 7 e o plano da seção 9 foram reescritos para isso
> — leia a nota no início de cada uma.

## 1. Resumo e recomendação

Recomendo a **opção F**: UI em Jetpack Compose com estética de terminal/ricing própria
(sobre `compose-foundation`, não Material padrão); reprodução, serviço em segundo plano,
notificação, foco de áudio e botões de fone via **Media3/ExoPlayer** (Kotlin puro); e o
núcleo Rust reaproveitado/compartilhado **só** onde não há acoplamento com o motor de
áudio — hoje isso é mais do que só podcasts/OPML e scrobbles: com as decisões da tarefa 2,
inclui identidade de faixas, playlists versionadas (CRDT) e o protocolo social P2P
inteiro, todos vivendo no crate `ishell-core` (ver [docs/core.md](./core.md)), consumido
via `uniffi` + `cargo-ndk` — sem gRPC. **Correção da tarefa 3**: nem tudo é
request/response puro. O transporte P2P de `jam with me`/círculo/scrobbling roda dentro
do Rust (iroh), e eventos que chegam de forma assíncrona de dentro dele — um convite de
rede, uma mudança de estado de jam, uma renovação de presença no círculo — precisam
notificar o Kotlin sem polling. Isso é feito por **callback interfaces/foreign traits**
do uniffi: uma interface definida no `core-ffi` e implementada em Kotlin, que o Rust
chama quando quiser (não é um stream/`Flow` nativo, que o uniffi de fato não tem —
confirmado abaixo — mas também não é só request/response originado do Kotlin). Fonte:
[Foreign traits — uniffi-rs](https://mozilla.github.io/uniffi-rs/latest/foreign_traits.html).

Por quê: `cpal` no Android exige inicializar manualmente `ndk-context` a partir de
`JNI_OnLoad` e esse caminho já é o motivo documentado do panic atual no ishell fora de um
contexto de Activity (`playback/src/backends/rusty/mod.rs:632-667`); rodar um servidor
`tonic`/gRPC dentro do próprio processo do app (opções B/C/D) não tem precedente
documentado e não compra nada, já que num app Android não existe a separação
processo-servidor/processo-cliente que esse transporte resolve no desktop; e `uniffi`
hoje não tem suporte nativo a streams (exigiria um wrapper manual de callback para
`SubscribeServerUpdates`/`SubscribeVisualizer`). Media3 resolve sozinho o que mais
importa num celular — foreground service, notificação, foco de áudio, bluetooth — e o
`TeeAudioProcessor` dá acesso ao PCM para o visualizador sem precisar de `cpal`. Ou seja:
E/F (Kotlin fazendo o trabalho pesado de áudio) é objetivamente melhor que a ideia
original B/C para a parte que importa mais; a diferença entre E e F é só quanto do
Rust de produto (podcasts, scrobbles, temas) vale a pena reaproveitar em vez de
reescrever — e eu acho que vale, dado que é lógica pura, sem IO de áudio.

Com as decisões da tarefa 2, esse "vale a pena reaproveitar" ficou ainda mais claro a
favor de F: identidade de faixas, CRDT de playlist e o protocolo social (chaves,
assinatura, log de scrobbles, sincronização de jam) são **código sensível a
segurança/consistência** — ter uma única implementação em Rust, compartilhada
byte-a-byte entre desktop e Android, não é só "economizar trabalho", é evitar que duas
implementações independentes do mesmo protocolo (uma em Rust, outra em Kotlin)
divirjam silenciosamente e quebrem interoperabilidade entre um ishell desktop e um
ishell Android no mesmo círculo social. Isso não existia como argumento na tarefa 1
(podcasts/scrobbles locais não têm essa exigência de interoperabilidade entre
processos de usuários diferentes) — é um motivo novo e mais forte para F sobre E.

## 2. Estado atual do caminho Termux no ishell

O backend Termux (`playback/src/backends/termux/mod.rs`, 473 linhas, doc de módulo nas
linhas 1-16) fala com o processo `termux-media-player` via `std::process::Command`
(linha ~19-21) e é deliberadamente limitado: sem seek, volume só pelo stream de sistema
`music` (`termux-volume music <nível>`), sem controle de velocidade, sem gapless real
(só uma faixa carregada por vez) e sem eventos push — posição e fim de faixa são
inferidos por *polling* de `info` a cada 1s (`POLL_INTERVAL`, linha 32). Depende do
pacote `termux-api` e do app companion separado Termux:API; o `install.sh` já avisa que
isso "not fatal if this fails" (linhas 122-129) — ou seja, sem o companion instalado e
pareado, a reprodução simplesmente não funciona.

A seleção desse backend é por `#[cfg(target_os = "android")]`
(`playback/src/backends/mod.rs:13,24,76,93,133`), e **um APK normal também tem
`target_os = "android"`** — então hoje, sem nenhuma mudança, compilar o ishell para um
APK cairia neste mesmo backend, que por sua vez tenta invocar um binário
`termux-media-player` que não existe fora do Termux. Esse caminho não é reaproveitável
como está para um app de verdade; teria que ser substituído por uma `feature` de
compilação explícita (ver seção 7), independente de qual arquitetura for escolhida.

O backend padrão `rusty` (`cpal`/`rodio`) já documenta o motivo de não funcionar sem
contexto de Activity: `open_output_stream`
(`playback/src/backends/rusty/mod.rs:638-667`) envolve a abertura do dispositivo em
`std::panic::catch_unwind` porque o backend AAudio do `cpal` no Android chama
`ndk-context`, que panica com "android context was not initialized" fora de um processo
com JNI/Activity (comentário nas linhas 632-636). Versões no `Cargo.lock`: `cpal`
0.17.3, `rodio` 0.22.2, `ndk` 0.9.0, `symphonia` 0.6.0, `rustfft` 6.2.0 — confirmado.

## 3. Inventário de produto/UX do ishell

O que existe hoje no TUI, com arquivo de referência, e o que faz sentido levar para o
celular:

| Área | Onde está hoje | O que faz | No celular |
|---|---|---|---|
| Barra `:` | `tui/src/ui/components/command_line.rs` | Comandos: `presence on/off`, `volume [N\|+N\|-N]`, `play`, `pause`, `stop`, `next`, `previous`/`prev`, `shuffle`, `repeat`/`loop`, `queue`, `q`/`kill`/`exit`, `?`/`help`; e comandos de layout combináveis com `+` (`player`, `playlist`, `lyric`/`lyrics`, `library`) mais os standalone `ishell` (reset total) e `podcast` (troca sidebar para feeds/episódios) — ver `apply_layout_command`, linhas ~234-295 | **Mantém**: a barra em si é a interação principal, mapeada 1:1 para os mesmos comandos (toque abre o teclado; ver seção 6 para gestos equivalentes). **Muda**: comandos de layout fazem menos sentido com telas pequenas — tela única por vez, navegação por swipe/tabs substitui a composição `player+playlist+lyric` |
| Now playing | `tui/src/ui/components/now_playing.rs` (89 linhas) | Título/artista/álbum + capa | **Mantém**, tela principal |
| Progresso | `tui/src/ui/components/progress.rs` (196 linhas) | Barra de progresso + tempo | **Mantém** |
| Visualizador FFT | `tui/src/ui/components/visualizer.rs` (406 linhas) | Espectro a partir do PCM do backend `rusty` | **Mantém a ideia**, troca a fonte de PCM (ver seção 4 — `TeeAudioProcessor` em vez de captura direta via `cpal`) |
| Fila/playlist | `tui/src/ui/components/playlist/` (`playlist_comp.rs`, `playlist_widget.rs`, `playlist_mock.rs`) | Lista reordenável, swap de faixas, shuffle, sort | **Mantém**, como tela/bottom-sheet; reordenar por toque+arrastar em vez de teclado |
| Letras | `tui/src/ui/components/lyric.rs` (455 linhas) | Letra sincronizada | **Mantém** |
| Podcasts | `tui/src/ui/components/podcast.rs` (1190 linhas) | Feeds, episódios, OPML | **Mantém**, é metade do inventário de UX |
| Popups | `tui/src/ui/components/popups/` (`help.rs`, `error.rs`, `message.rs`, `quit.rs`, `sort.rs`, `saveplaylist.rs`, `deleteconfirm.rs`, `general_search.rs`, `podcast.rs`) | Diálogos modais | **Mantém o conceito**, como diálogos/bottom-sheets Compose |
| HUD da fila | `show_message_timeout_label_help` (usado por `apply_volume_command`, `command_line.rs`) | Toast efêmero (ex. volume) que pode ser "roubado" pelo HUD da fila | **Mantém**, como *snackbar*/toast |
| Capa | `viuer`-based, protocolos Kitty/Sixel opcionais (`tui/src/ui/model/mod.rs:418-446`) e *overlay* via `ueberzug` (`tui/src/ui/ueberzug.rs`) | Capa em terminal real, ANSI como fallback universal | **Muda**: num celular a capa é sempre um bitmap real (`ImageBitmap`/Coil); a estética "capa pixelada/ANSI" vira uma *opção visual* deliberada (ver seção 6), não mais uma necessidade técnica |
| Scrobbles | `lib/src/new_database/track_ops.rs`, `lib/src/player.rs`, `tui/src/ui/model/update.rs`/`mod.rs`, usado também por `playback/src/discord.rs` (contagem de plays) | Histórico local em SQLite (`rusqlite`, `lib/Cargo.toml:43`; schema em `lib/src/new_database/design.sql`) | **Mantém**, é dado local sem dependência de plataforma |
| Discord Rich Presence | `playback/src/discord.rs`, ligado sem `cfg` em `playback/src/lib.rs:380,432-433,497-504` (só checagem de config em runtime) | Status no Discord | **Sai** (ou fica atrás de uma flag nunca ativada): Discord não tem cliente relevante de "rich presence" pra celular; o valor do recurso é essencialmente desktop |
| Temas | `lib/themes/*.yml` (218 arquivos, formato base16: `primary`/`cursor`/`normal`/`bright`) | Paleta de cores do terminal | **Mantém o arquivo, não o Rust**: é só mapa de cores, dá pra ler em Kotlin direto (ver seção 7) |
| MPRIS | `playback/src/mpris.rs` (`souvlaki`) | Media controls do SO (Linux/macOS/Windows) | **Sai** o código, mas o conceito já existe nativo no Android via `MediaSession`/notificação `MediaStyle` do Media3 — é o mesmo papel, só que a plataforma já resolve isso por padrão |

## 4. Opções de arquitetura

**A. Só Termux.**
Prós: zero trabalho novo, já funciona hoje para quem tem Termux + Termux:API.
Contras: não é "um app" de verdade — sem ícone na launcher comum, sem notificação nativa
de mídia, sem integração com o seletor de áudio do sistema além do que o próprio
Termux:API expõe; audiência limitada a quem já usa Termux.
Riscos: baixo (não piora nada).
Esforço: **P** — o que falta é só UX dentro do que o Termux permite (ex. melhorar o
polling de 1s, reduzir timeout de 5s do `CMD_TIMEOUT`).

**B. App nativo + núcleo Rust embutido (cargo-ndk), áudio via cpal/AAudio, UI Compose
falando por gRPC (tonic in-process) com cliente Kotlin.**
Prós: reaproveita o máximo de código Rust (playback, server, proto) sem reescrever nada
da lógica de domínio.
Contras: `cpal` no Android precisa de `ndk_context::initialize_android_context` chamado
manualmente a partir de `JNI_OnLoad`, algo que o próprio `rusty/mod.rs:632-667` já mostra
que falha silenciosamente (panic) se mal feito; rodar `tonic`+`tokio` dentro do mesmo
processo do app só para falar com você mesmo (não há processo servidor separado num
celular) é complexidade sem contrapartida — todo o valor do gRPC no ishell desktop vem
de separar processo servidor de processo cliente, separação que não existe aqui.
Riscos: **altos** — nenhum exemplo documentado de tonic-in-process num app Android; foco
de áudio, bluetooth e notificação teriam que ser reimplementados manualmente em Kotlin
do lado de fora do núcleo Rust de qualquer forma, então o núcleo Rust não entrega
"o difícil" (que é plataforma), só a lógica (que dá pra reaproveitar sem gRPC).
Esforço: **G**.

**C. Igual a B, mas por JNI direto (`jni-rs`), callbacks para os streams.**
Prós: evita o overhead de rodar um servidor gRPC inteiro dentro do processo.
Contras: `jni-rs` é JNI manual — mais boilerplate e mais superfície de erro (gestão de
referências globais/locais, threads attach/detach) que `uniffi`, sem ganho equivalente;
ainda carrega o mesmo problema de `cpal`/`ndk-context` de B.
Riscos: altos (mesmos riscos de áudio de B, mais risco de bugs de JNI de baixo nível).
Esforço: **G**.

**D. Híbrido B/C: JNI para ciclo de vida/contexto, gRPC para controle.**
Prós: nenhum real sobre B ou C isoladamente.
Contras: soma a complexidade dos dois (inicialização JNI manual do contexto do NDK +
ainda ter um servidor gRPC in-process) sem eliminar o problema de fundo, que é usar
`cpal` como motor de áudio num app Android.
Riscos: altos.
Esforço: **G**.

**E. App 100% Kotlin: Media3/ExoPlayer toca, `MediaSessionService`, lógica de domínio
reescrita em Kotlin usando o ishell como especificação.**
Prós: cada parte crítica de plataforma (foreground service, foco de áudio, bluetooth,
notificação, gapless) é feita pela lib que o Android espera que você use, com toda a
documentação, exemplos e suporte de longo prazo da própria Google; zero problema de
`cpal`/NDK/toolchain duplo; APK menor (sem `.so` Rust); build mais simples (um único
toolchain Gradle/Kotlin); debugar é debugar Kotlin normal.
Contras: reescreve do zero parsing de podcast/OPML, schema de scrobbles e toda a lógica
de domínio que já existe e funciona no ishell — trabalho real perdido.
Riscos: baixo tecnicamente, médio em esforço de produto (duplicar lógica já testada).
Esforço: **M-G**, dependendo de quanto da lógica de podcast/scrobble for reescrita.

**F. Híbrido E + Rust seletivo: Media3 toca o áudio; `uniffi`/`cargo-ndk` só para o que
vale reaproveitar/compartilhar (podcasts/RSS/OPML, identidade de faixas, playlists
versionadas, protocolo social P2P — agora todos em `ishell-core`, ver
[docs/core.md](./core.md)).**
Prós: tudo que é "plataforma" (áudio, foreground service, foco, bluetooth, notificação,
visualizador via `TeeAudioProcessor`) fica 100% em Media3/Kotlin, do jeito que a
plataforma espera; o que é lógica pura e sem IO de tempo real (parsing de OPML, queries
SQL de histórico) é request/response simples — exatamente onde `uniffi` é forte e onde a
ausência de suporte a streams não importa (confirmada como limitação atual: issues
[#3073](https://github.com/mozilla/uniffi-rs/issues/3073) e
[#2953](https://github.com/mozilla/uniffi-rs/issues/2953) do próprio `uniffi-rs`).
Contras: ainda exige manter dois toolchains (Gradle + `cargo-ndk`), e decidir onde cortar
"o que vale reaproveitar" é uma escolha de produto, não só técnica.
Riscos: baixos a médios — o precedente mais sólido encontrado é a Mozilla usando
exatamente este padrão (núcleo Rust + `uniffi` para request/response, sem tentar fazer o
Rust tocar áudio) em produção há anos nos componentes `fxa-client`/`places` do
[application-services](https://mozilla.github.io/application-services/book/android-faqs.html),
consumidos pelo Firefox Android.
Esforço: **M**.

**G. Outras consideradas e descartadas.** Nenhuma alternativa de motor de áudio Rust no
Android (ex. `oboe-rs` direto, bindings manuais pra AAudio) mudaria a conclusão: todas
precisam do mesmo contexto JNI/Activity que o `cpal` já documenta precisar, então
trocariam uma biblioteca por outra sem resolver o problema de fundo — por isso não
abro uma opção separada para elas.

### Tabela comparativa

| Critério | A (só Termux) | B/C/D (núcleo Rust + cpal + gRPC/JNI) | E (100% Kotlin) | F (Kotlin + Rust seletivo) |
|---|---|---|---|---|
| Qualidade de reprodução (bg, gapless, foco, bluetooth, bateria) | Limitada (sem seek, sem gapless real, polling 1s) | Arriscada — `cpal` precisa de init manual de `ndk-context`; foco/bluetooth/notificação teriam que ser Kotlin de qualquer forma | Ótima — é exatamente o que Media3 existe para fazer | Ótima — mesma base de B/C/D não entra no caminho do áudio |
| Visualizador | Nenhum (backend Termux não suporta) | PCM via `cpal` direto, mas sujeito ao mesmo risco de inicialização | `TeeAudioProcessor` (`@UnstableApi`) do Media3 — ver nota abaixo | Igual a E |
| Reuso de código Rust | Nenhum novo, mas 100% do que já existe | Máximo (motor de áudio + domínio) | Nenhum | Seletivo (domínio, não motor de áudio) |
| Complexidade de build | Nenhuma nova | Alta (NDK + `cargo-ndk` + `tonic`/`jni-rs` + Gradle) | Baixa (só Gradle/Kotlin) | Média (Gradle/Kotlin + `cargo-ndk`/`uniffi` para poucos crates) |
| Tamanho do APK | N/A (não é APK) | Maior (`.so` por ABI + runtime Rust/tokio) | Menor | Pequeno-médio — **correção da tarefa 3**: não é "sem tokio" — `iroh` (transporte do protocolo social, seção 7) traz `tokio` como dependência, então o `.so` do `ishell-core` carrega um runtime async de qualquer forma; o que ele continua sem é o *audio stack* (`cpal`/`rodio` nunca entram, esses continuam fora). Tamanho real só medível num spike (etapa 1b) |
| Depuração | Shell/logs Termux | Dois mundos (lldb/Rust + Kotlin/Android Studio), pior experiência | Só Kotlin/Android Studio | Kotlin/Android Studio + Rust isolado nos poucos crates reaproveitados |
| Panic do Rust | N/A | Pode derrubar o processo do app inteiro se cruzar a fronteira JNI sem `catch_unwind`, ou — pior — travar silenciosamente o motor de áudio | N/A | Isolado: um panic num crate de domínio (ex. parser de OPML malformado) afeta aquela chamada, não o player, que está em Kotlin |
| Manutenção de longo prazo | Baixa (recurso congelado) | Alta carga — dois ecossistemas acoplados na parte mais sensível (áudio) | Alta carga de duplicação de lógica, mas um só ecossistema | Equilibrado: plataforma evolui com o Android/Media3; domínio evolui compartilhado com o ishell desktop |

Nota sobre visualizador: `AudioProcessor`/`TeeAudioProcessor` do Media3 são
[marcados `@UnstableApi`](https://developer.android.com/reference/androidx/media3/exoplayer/audio/TeeAudioProcessor) —
sem garantia de compatibilidade binária/semântica entre versões menores. Isso é um custo
real (precisa fixar a versão do Media3 e revisar esse ponto a cada bump), mas é um custo
conhecido e documentado, diferente do risco não-documentado de embutir `cpal` num app
Android fora de um jogo/`NativeActivity`.

**Honestidade sobre B/C/D vs E/F:** a ideia original (núcleo Rust fazendo tudo, UI
Kotlin por cima) perde para E/F justamente na parte que mais importa num celular —
áudio em segundo plano confiável. B/C/D forçam resolver o problema mais arriscado
(`cpal` sem contexto JNI robusto) exatamente na peça que tem menos margem para erro.

**Ciclo de vida do runtime Rust dentro do processo do app (tarefa 3):** como `iroh`
traz `tokio`, o `ishell-core` não é "sem runtime" — ele precisa de um runtime `tokio`
vivo para o transporte P2P funcionar. Esse runtime não é criado por chamada: é
inicializado uma vez (ex. na primeira carga da lib via `core-ffi`, de forma análoga a
um `JNI_OnLoad`) e mantido vivo pelo tempo de vida do **processo** do app, rodando em
threads próprias, paralelas ao event loop principal do Android/Compose — não pelo
tempo de vida do `MediaSessionService` especificamente, que o Android pode destruir e
recriar independentemente do processo continuar vivo. Isso não é um problema
introduzido pelo `ishell-core`: é o padrão de qualquer app que embute um runtime
async nativo via FFI. Mas precisa ser projetado explicitamente — onde inicializar o
runtime, e como encerrá-lo de forma limpa (fechar conexões iroh, parar de responder a
convites) se o processo for encerrado pelo sistema — e validado no spike da etapa 1b,
não assumido.

## 5. Projetos open source úteis

**Players Android (Kotlin/Compose/Media3):**

- **[PixelPlayerOSS](https://github.com/PixelPlayerHQ/PixelPlayerOSS)** (fork aberto do
  PixelPlayer fechado/Play Store, mantido, também na
  [F-Droid](https://f-droid.org/en/packages/com.lostf1sh.pixelplayeross/)) — Kotlin +
  Compose + Media3 + Material 3. Licença **GPL-3.0-or-later**. Útil como referência de
  UI Compose+Media3 moderna; copiar *código* obriga o app a GPLv3.
- **[Auxio](https://github.com/OxygenCobalt/Auxio)** (ativo,
  [F-Droid](https://f-droid.org/en/packages/org.oxycblt.auxio/)) — Kotlin, Media3
  ExoPlayer, filosofia "poucas features, bem feitas", próxima do espírito do ishell.
  Licença **GPL-3.0** ([wiki de licenças](https://github.com/OxygenCobalt/Auxio/wiki/Licenses)).
  Vale como referência de arquitetura (separação player/UI); copiar código obriga GPLv3.
- **[Gramophone](https://github.com/FoedusProgramme/Gramophone)** (ativo) — Kotlin +
  Media3 + Material, "segue as convenções do Android estritamente". Licença
  **GPL-3.0**. Útil como referência de aderência a `MediaSession`/convenções do sistema
  — importante para os comandos `:` conviverem bem com botões de fone/bluetooth/
  notificação do sistema. Copiar código obriga GPLv3.
- **[AntennaPod](https://github.com/AntennaPod/AntennaPod)** (projeto estabelecido,
  ativo) — Kotlin/Java, não usa Media3/Compose. Licença **GPL-3.0**. Relevante
  especificamente por podcasts: referência de UX para fila de episódios, velocidade de
  reprodução e downloads — não por código reaproveitável (stack antiga + GPLv3).
- Busca por outros players Compose+Media3 recentes (ex. Rift, HyperMusic) só achou
  projetos pequenos sem histórico claro de manutenção — **não confirmado** que valham
  como referência; a cena é ativa mas fragmentada.

**Download:**

- **[youtubedl-android](https://github.com/yausername/youtubedl-android)** (licença
  **GPL-3.0**) — wrapper Android do `yt-dlp` para baixar mídia de sites suportados pelo
  yt-dlp; usado pelo [Seal](https://github.com/JunkFood02/Seal) (Compose + Media3) como
  dependência de download (ver [releases do Seal](https://github.com/JunkFood02/Seal/releases)
  com bumps de versão dessa lib). **Atenção**: isso resolve um problema diferente do que
  o ishell tem hoje — downloads do ishell são enclosures de podcast já linkados no feed
  RSS (um HTTP GET simples), não extração de mídia de sites arbitrários. Não recomendo
  essa dependência a menos que o produto decida, no futuro, baixar áudio de sites
  genéricos; qualquer uso dela também herda GPL-3.0 para o app.

**Rust + Android:**

- **[cargo-ndk](https://github.com/bbqsrc/cargo-ndk)** (ativo, Apache-2.0/MIT) —
  automatiza a compilação cruzada de crates Rust para Android, gera a estrutura
  `jniLibs` correta por ABI.
- **[uniffi-rs](https://github.com/mozilla/uniffi-rs)** (ativo, mantido pela Mozilla) —
  gera bindings Kotlin/Swift a partir de uma interface Rust; usado em produção nos
  componentes `fxa-client`/`places` do
  [application-services](https://mozilla.github.io/application-services/book/android-faqs.html),
  consumidos pelo Firefox Android — é o precedente mais sólido encontrado para o padrão
  "núcleo Rust de domínio + bindings Kotlin via uniffi" que a opção F propõe.

**Licenciamento, resumido:** GPLv3 "pega" quando se copia *código* (ou se linka
estaticamente/dinamicamente um módulo GPLv3 dentro do binário do app, que é a leitura
conservadora padrão para bibliotecas Rust compiladas num `.so`); usar só a *ideia*
(arquitetura, UX, convenções) de um projeto GPLv3 sem copiar seu código não carrega essa
obrigação. Isso é especialmente relevante para o próprio ishell: `lib/src/podcast/mod.rs`
é GPLv3 (herdado do shellcaster, fato 10) — reaproveitar esse módulo Rust especificamente
(não só a ideia de como ele funciona) muito provavelmente obriga **este app** a ser
GPLv3 também. Isso é levantado como pergunta em aberto na seção 10.

## 6. Design: traduzindo a estética terminal/ricing para Compose

Nada de Material padrão: componentes próprios sobre `compose-foundation`
(`Canvas`/`Layout`/`drawBehind`), não `androidx.compose.material3`. Elementos:

- **Fonte monoespaçada com licença OFL** (JetBrains Mono, Iosevka ou uma variante Nerd
  Font para ícones embutidos como glifos de texto) carregada como `FontFamily` custom.
- **Painéis com borda e gaps estilo i3/Hyprland**: cada "tela" é uma `Box` com borda de
  1px (cor do tema) e um `padding`/gap fixo entre painéis — nunca cards com elevação/
  sombra Material.
- **Barra de status estilo waybar**: linha fixa no topo ou rodapé (bateria, volume,
  estado de playback, indicador de shuffle/repeat) em texto monoespaçado denso.
- **Barra `:` como interação principal**: um campo de texto estilo terminal que abre
  com um toque (ou um gesto, ex. swipe-down a partir do topo) e aceita os mesmos
  comandos do TUI (`play`, `pause`, `next`, `volume +10`, `shuffle`, `queue`, ...) **e**
  os comandos de modo/layout (`ishell`, `player`, `podcast`, `player+lyric`, ...) — ver
  "Modos" abaixo; gestos mapeiam para os mesmos comandos por trás (swipe horizontal
  dentro de um modo = `next`/`previous` de painel ou de faixa, long-press no progresso =
  `seek`, double-tap = `play`/`pause`) — a barra `:` continua existindo para quem
  prefere digitar, os gestos não a substituem, só oferecem um atalho.

### Modos: unidade de organização da UI

Decisão de produto (tarefa 4): o ishell continua organizado em **modos**
(`ishell`, `player`, `podcast`, `jam`, ...), como no TUI hoje — não telas soltas
desenhadas uma a uma.

**Modo = conjunto declarativo de painéis com prioridade**, não uma tela desenhada à
mão. Lendo `apply_layout_command` em `tui/src/ui/components/command_line.rs:245-313`
do repositório `ishell` e o enum `Panel` em `tui/src/ui/model/mod.rs:79-92`, os
modos/comandos de hoje já são exatamente isso — um conjunto de painéis (`NowPlaying`, `Playlist`, `Progress`,
`Lyric`) mais duas flags (`show_sidebar`, `show_visualizer`) mais um eixo de conteúdo
da sidebar (`MainLayoutMsg::TreeView` vs `Podcast`):

| Modo/token | Painéis | Sidebar | Visualizer | Eixo da sidebar |
|---|---|---|---|---|
| `ishell` (reset total) | `Panel::ALL` (NowPlaying+Playlist+Progress+Lyric) | on | on | TreeView (biblioteca) |
| `podcast` (standalone, não combinável) | `Panel::ALL` | on | on | Podcast (feeds/episódios) |
| `player` (combinável) | NowPlaying+Progress (+Spacer se sozinho) | — | on | — |
| `playlist` (combinável) | Playlist | — | — | — |
| `lyric`/`lyrics` (combinável) | Lyric | — | — | — |
| `library` (combinável) | — | on | — | — |

No celular, a opção F acrescenta um modo que não existe no TUI hoje: **`jam`**
(participantes, fila sugerida, controles de anfitrião/sugestão — seção 7 do
docs/core.md). O arranjo visual (quantos painéis cabem, lado a lado ou um a um) **não**
faz parte da definição do modo — é decidido pela plataforma a partir do tamanho de
tela disponível: em retrato no celular, mostra 1-2 painéis pela ordem de prioridade e
o resto fica a um swipe horizontal (dentro do mesmo modo, não troca de modo); em
paisagem/tablet, mostra mais painéis lado a lado, respeitando a mesma prioridade. O
TUI, se um dia adotar a mesma definição, aplicaria o mesmo princípio dentro do que o
terminal permite (hoje ele já se aproxima disso com o `ORDER` const em
`command_line.rs:300-313`, só que hardcoded por token, não por uma prioridade
declarativa reutilizável).

**Onde a definição mora**: um arquivo de dados declarativo (TOML), não código Rust com
lógica — cada modo é só uma lista ordenada de painéis com prioridade, mais as duas
flags e o eixo de sidebar quando aplicável. A cópia canônica vive em `ishell-core`
(consistente com o padrão já estabelecido em [docs/core.md, seção 0](./core.md#0-onde-mora-o-núcleo-compartilhado)
para o que é compartilhado entre desktop e Android), e cada lado (TUI em Rust, app em
Kotlin) lê e interpreta esse mesmo arquivo com sua própria lib de parsing TOML — exatamente
a mesma estratégia de "cópia versionada, parser por plataforma" já decidida para os
temas YAML (item "Temas" acima), **não** uma chamada via `uniffi`/`core-ffi`. Motivo de
não passar pela ponte FFI: definição de modo é configuração estática de UI, não lógica
sensível a bugs/segurança como identidade ou criptografia — forçar uma travessia de
processo pra isso a cada render seria complexidade sem ganho. Isso implica um PR novo
no `ishell` (seção 7): adotar esse arquivo compartilhado no lugar do `Panel`/`ORDER`
hardcoded hoje em `tui/src/ui/model/mod.rs`/`command_line.rs`, sem mudar o
comportamento visível do TUI.

**Visual de workspace i3/Hyprland**: a barra de status mostra o modo atual numerado e
nomeado (ex. `1:ishell 2:player 3:podcast 4:jam`), no espírito dos módulos de workspace
do waybar/polybar. Swipe horizontal na área de conteúdo troca de **modo** (diferente do
swipe *dentro* de um modo para revelar painéis que não couberam — ver acima); tocar no
indicador abre a lista/grade de modos disponíveis. Os comandos `:` de layout continuam
valendo exatamente como hoje, incluindo combinações com `+` (`:player+lyric`): digitar
um comando que bate com um modo nomeado navega pra aquele modo; uma combinação que não
bate com nenhum nome vira um arranjo ad-hoc, mostrado no indicador como "custom" (sem
número fixo) em vez de inventar um workspace numerado para toda combinação possível.

**Modo ≠ sessão**: trocar de modo só muda quais painéis aparecem — nunca para ou
altera a reprodução, nem uma sessão de `jam` em andamento. O indicador de `jam` (ex.
`♪ jam: 3` participantes) fica permanente na barra de status **em qualquer modo**, não
só no modo `jam`; o modo `jam` em si só mostra os painéis detalhados daquela sessão
(participantes, sugestões, controles) — saído dele, a sessão continua, só os painéis
ficam escondidos. Isso espelha a independência que já existe entre o estado de
reprodução (no `MediaSessionService`/`ViewModel`, sobrevivendo a qualquer troca de UI)
e a composição de tela.

**Android — navegação e ciclo de vida do modo**: o gesto/botão de voltar do sistema
retorna ao modo `ishell` (o "home" do app); já no `ishell`, voltar sai do app. Tocar na
notificação de mídia abre o app direto no modo `player`. O modo atual sobrevive a
rotação de tela e à morte do processo pelo sistema via `SavedStateHandle` — a doc
oficial confirma que esses valores "persist after the process is killed by the system
and remain available through the same object"
([Saved State module for ViewModel](https://developer.android.com/topic/libraries/architecture/viewmodel/viewmodel-savedstate))
— guardando só o identificador do modo atual (um enum/string pequeno, exatamente o
tipo de dado leve que esse mecanismo recomenda).

*Navigation Compose vs estado próprio — recomendo estado próprio.* O Navigation
Compose modela navegação como uma pilha (back stack): "As the user navigates forward
to new content, it is pushed on top of the stack... When they go back... it is popped
off" ([doc oficial](https://developer.android.com/guide/navigation/navigation-3/basics)) —
pensado para navegação hierárquica entre telas-filhas, não para alternar entre
workspaces paralelos sem relação de hierarquia (modo `player` não é "filho" de modo
`podcast`). Forçar isso numa `NavController` exigiria manter a pilha artificialmente
limitada a profundidade 1 só para o botão de voltar sempre cair no `ishell`, anulando a
vantagem de usar a lib. Recomendo: o modo atual é um valor único (enum) num `ViewModel`
com `SavedStateHandle`, com o comportamento específico de voltar (→ `ishell`; e dali,
sair do app) implementado via
[`BackHandler`](https://developer.android.com/guide/navigation/custom-back) do Compose,
que intercepta o evento de voltar do sistema para rodar lógica própria em vez de
depender de uma pilha de destinos.
- **Temas dos mesmos YAML de `lib/themes`**: o formato (`colors.primary.background/
  foreground`, `colors.cursor`, `colors.normal.{black..white}`,
  `colors.bright.{black..white}`) é um mapa de cores simples — um parser YAML em Kotlin
  (ex. `snakeyaml`, ou um parser mínimo escrito à mão dado o formato fixo) resolve sem
  precisar de nenhum código Rust.
- **Capa pixelada/ANSI como opção**, não fallback técnico: no celular a capa real
  (bitmap, via Coil) sempre existe, então "ANSI/pixelado" vira um filtro visual
  deliberado — ex. um `Canvas` que reduz a capa a um grid de blocos coloridos imitando
  um terminal, selecionável nas configurações de tema.

**Usabilidade no toque:** alvos de toque ≥48dp (grade do próprio Android); barra `:`
e controles de transporte (play/pause/next/prev) sempre alcançáveis com uma mão no terço
inferior da tela em retrato; em paisagem, now-playing + visualizador lado a lado com a
fila. A densidade "terminal" (texto pequeno, muita informação por tela) precisa de um
ajuste deliberado de escala em telas pequenas — tamanho de fonte mínimo legível antes de
"densidade autêntica".

**Esboço ASCII das telas principais** (agora com o indicador de workspace no topo —
modos numerados/nomeados, `●` marca o modo atual; `♪jam:N` é o indicador permanente de
sessão de jam, visível em qualquer modo quando há uma ativa):

```
┌─ Retrato, modo "player" ───────────┐   ┌─ Retrato, modo "playlist" ─────────┐
│ ◂ 1:ishell 2:●player 3:podcast ▸   │   │ ◂ 2:player 3:●playlist 4:jam ▸     │
│ 00:42 ▮▮ 87% ░shuffle ░repeat       │   │ 00:42 ▮▮ 87%          [queue: 12]  │
├─────────────────────────────────────┤   ├─────────────────────────────────────┤
│                                     │   │ ▸ 1. Song Title — Artist      3:21 │
│         ▓▓▓▓▓▓▓▓▓▓▓▓               │   │   2. Next Song    — Artist    4:02 │
│         ▓▓  capa  ▓▓               │   │   3. Another One  — Artist    2:58 │
│         ▓▓ (pixel) ▓▓               │   │   4. ...                           │
│         ▓▓▓▓▓▓▓▓▓▓▓▓               │   │                                     │
│                                     │   │                                     │
│   Song Title                       │   ├─────────────────────────────────────┤
│   Artist — Album                   │   │ ▂▃▅▇▆▄▂▁▂▃▅▇ (visualizador)          │
├─────────────────────────────────────┤   ├─────────────────────────────────────┤
│ ▂▃▅▇▆▄▂▁▂▃▅▇▆▄ (visualizador FFT)   │   │ ⏮  ⏯  ⏭        [: comando]          │
├─────────────────────────────────────┤   └─────────────────────────────────────┘
│ ──────●────────────── 1:20 / 3:21  │
├─────────────────────────────────────┤
│ ⏮        ⏯        ⏭      [: cmd]   │
└─────────────────────────────────────┘

┌─ Retrato, modo "jam" (sessão ativa, indicador visível mesmo fora deste modo) ──┐
│ ◂ 3:podcast 4:●jam 5:library ▸                              ♪jam:3 ▮▮        │
├─────────────────────────────────────────────────────────────────────────────┤
│ anfitrião: você                              [liberar fila para todos]      │
│ ▸ você        — tocando                                                     │
│   @mari       — tocando                                                     │
│   @duda       — waiting (sem a faixa) [sugerir download]                    │
├─────────────────────────────────────────────────────────────────────────────┤
│ sugestões da fila:  "Next Track" — @mari   [aceitar] [recusar]              │
├─────────────────────────────────────────────────────────────────────────────┤
│ Song Title — Artist              ──●──────────── 1:20/3:21   [: comando]    │
└─────────────────────────────────────────────────────────────────────────────┘

┌─ Paisagem, MESMO modo "player" (mais painéis lado a lado, mesma prioridade) ───────────────┐
│ ◂ 1:ishell 2:●player 3:podcast 4:jam ▸                                      ♪jam:3 ▮▮      │
├───────────────────────────┬────────────────────────────────────────────────────────────── ┤
│   ▓▓▓▓▓▓▓▓▓▓▓▓            │ ▸ 1. Song Title — Artist              3:21      (fila — cabe   │
│   ▓▓  capa  ▓▓            │   2. Next Song    — Artist            4:02       por ter mais  │
│   ▓▓▓▓▓▓▓▓▓▓▓▓            │   3. Another One  — Artist            2:58       largura; em   │
│   Song Title / Artist     │   4. ...                                        retrato ficaria│
│   ▂▃▅▇▆▄▂▁ (visualizer)   │                                                  a um swipe)   │
│   ──●──── 1:20 / 3:21     │                                                                │
│   ⏮  ⏯  ⏭   [: comando]  │                                                                │
└───────────────────────────┴────────────────────────────────────────────────────────────── ┘
```

## 7. Relação entre os repositórios

> **Revisão (tarefa 2):** esta seção mudou de "dois repositórios" para **três**:
> `ishell` (desktop/Termux, inalterado em licença e comportamento), `ishell-core` (novo,
> GPL-3.0-or-later, o núcleo compartilhado descrito em [docs/core.md](./core.md) —
> identidade, playlists versionadas, protocolo social) e `ishell-android` (este
> repositório). A decisão de onde mora o núcleo e como ele é consumido está detalhada em
> [docs/core.md, seção 0](./core.md#0-onde-mora-o-núcleo-compartilhado) — o resumo:
> `ishell-android` deixa de depender diretamente do `lib/src/podcast`/`new_database` do
> `ishell` (como a tarefa 1 recomendava) e passa a depender do `ishell-core`, que por sua
> vez é quem pode incorporar (migrar, não relicenciar) esse código do `ishell`.

**O que ainda vem direto do `ishell` (não do `ishell-core`):** nada de código Rust — só
os **temas** (`lib/themes/*.yml`, dados, não código), via a mesma cópia versionada já
recomendada na tarefa 1 (script que copia de um commit fixo do `ishell` para
`app/src/main/assets/themes/`). O `.proto` (`lib/proto/player.proto`) continua não sendo
necessário aqui, pela mesma razão da tarefa 1 (sem gRPC/tonic nesta opção).

**O que vem do `ishell-core` (novo):** identidade de faixas, playlists versionadas
(CRDT), contas/chaves, protocolo social, e — migrados do `ishell` para dentro do
`ishell-core` — o parsing de podcast/OPML e o schema de scrobbles que a tarefa 1 já
recomendava reaproveitar. Consumido via `uniffi` + `cargo-ndk`, dependência Cargo por
git com tag/commit fixo (`git = "https://github.com/2gab/ishell-core", rev = "<commit>"`
dentro do crate Rust deste repositório) — mesma lógica de "nunca branch móvel" já
justificada na tarefa 1.

**Mudanças necessárias NO `ishell`** (PRs separados, sem mudar build/comportamento do
desktop) — revisadas da tarefa 1:

1. ~~Extrair `lib/src/podcast/`/`lib/src/new_database/` para consumo direto por um
   `cdylib` Android~~ — superado: esse código agora migra para `ishell-core` (não é
   relicenciamento, ver [docs/core.md](./core.md)); o PR correspondente é no
   `ishell-core`, não no `ishell`. O `ishell` ganha, em troca, uma dependência nova
   apontando para `ishell-core` onde hoje usa `lib/src/podcast`/`new_database`
   diretamente — trabalho de troca de import, sem mudar comportamento.
2. Trocar a seleção do backend Termux de `#[cfg(target_os = "android")]` para uma
   `feature` Cargo explícita (ex. `backend-termux`), já que hoje um APK normal também
   cai nesse `cfg` (seção 2) — continua necessário, independente de `ishell-core`.
3. Tornar os caminhos resolvidos por `dirs::config_dir()`/`dirs::audio_dir()`
   (`lib/src/utils.rs:65`; `lib/src/config/v2/server/mod.rs:47,361`) injetáveis pelo
   chamador em vez de fixos — continua necessário.
4. Deixar `souvlaki` (mpris) e `discord-rich-presence` atrás de uma `feature` Cargo —
   continua necessário pelos mesmos motivos da tarefa 1.
5. TLS fora do Termux — **correção da tarefa 3**: o problema específico não é
   "aws-lc-sys" em abstrato, é que o build script do `aws-lc-sys` **espera um layout
   estilo Android-NDK** e o clang do próprio Termux (não-NDK) não segue esse layout —
   é exatamente o que o comentário em `lib/Cargo.toml:65-67` do `ishell` diz: "whose
   build script auto-detects an Android-NDK-style layout that Termux's own (non-NDK)
   clang doesn't follow". Isso é uma pista forte de que, ao compilar de verdade contra
   um **NDK real** via `cargo-ndk` (não o clang do Termux), o `aws-lc-rs`/`aws-lc-sys`
   padrão pode simplesmente funcionar — mas é uma pista, não uma prova. Confirmado
   separadamente: o provider de criptografia padrão do `rustls` usado pelo `reqwest`
   hoje é mesmo o `aws-lc-rs` ([docs.rs/rustls](https://docs.rs/rustls/latest/rustls/#crate-features),
   feature `aws_lc_rs` habilitada por padrão); o provider alternativo `ring` existe e é
   suportado oficialmente pelo `rustls`, mas o `reqwest` não expõe um *feature flag*
   simples pra ele — trocar exigiria desabilitar o provider padrão (feature
   `rustls-no-provider` do `reqwest`) e montar manualmente um `rustls::ClientConfig`
   sobre `rustls::crypto::ring::default_provider()`, não é só mudar uma flag no
   `Cargo.toml`. **Decisão de processo (tarefa 3)**: isso vira **critério de pronto da
   etapa 1b do plano** (seção 9) — só depois de provar, num spike real, se o
   `aws-lc-rs` padrão compila limpo contra o NDK via `cargo-ndk` (caminho mais simples
   se funcionar) ou se é preciso migrar para `ring` manualmente (mais trabalho, mas sem
   depender de C/assembly auto-detectando layout) é que o `ishell-core` fixa sua
   escolha de crypto provider — não antes, e não só por analogia com o que o Termux
   precisou.

Nenhuma dessas mudanças altera o comportamento ou o processo de build do desktop/Termux
existente — todas são aditivas (nova feature flag, novo parâmetro injetável, nova
dependência de crate) ou isoladas ao próprio Android.

## 8. Plataforma

**Armazenamento:** `READ_MEDIA_AUDIO` no API 33+ (Android 13), `READ_EXTERNAL_STORAGE`
em versões anteriores — ambas só são necessárias se o app ler arquivos de áudio fora do
próprio sandbox via caminho de arquivo direto; preferir `MediaStore` (biblioteca do
usuário) e Storage Access Framework (SAF, para o usuário apontar uma pasta específica)
em vez de pedir acesso amplo ao armazenamento. Downloads de podcast (enclosures)
ficam no sandbox do app (`Context.filesDir`/`getExternalFilesDir`), sem precisar de
permissão de armazenamento nenhuma, exceto se o usuário quiser exportar para uma pasta
pública via SAF.

**Áudio em segundo plano:** `MediaSessionService` do Media3 (versão estável atual
**1.11.1**, [changelog oficial](https://developer.android.com/jetpack/androidx/releases/media3))
se promove a foreground service ao iniciar a reprodução e cria a notificação
`MediaStyle` automaticamente
([doc oficial](https://developer.android.com/reference/androidx/media3/session/MediaSessionService)).
A partir do Android 14 (API 34), apps que visam essa API **precisam declarar o tipo** de
foreground service no manifest e no `startForeground()` em runtime — para áudio, o tipo é
`mediaPlayback`/`FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK`
([doc oficial](https://developer.android.com/about/versions/14/changes/fgs-types-required);
discussão relacionada no [ExoPlayer#11239](https://github.com/google/ExoPlayer/issues/11239)).
Foco de áudio é automático desde o ExoPlayer 2.9 bastando configurar `AudioAttributes`
com `setUsage(C.USAGE_MEDIA)`; botões de fone/bluetooth chegam pela própria
`MediaSession`. Doze não afeta reprodução ativa com foreground service rodando, mas a
isenção não é permanente — a orientação é encerrar o foreground service após uma pausa
longa sem interação (fonte consolidada, não oficial atual:
[artigo sobre Doze e streaming de áudio](https://medium.com/spreaker-developers/fighting-with-doze-app-standby-and-audio-streaming-234249197241);
**não confirmado** o link canônico vigente da doc oficial do Doze).

**Visualizador:** `TeeAudioProcessor`/`AudioProcessor` do Media3
([doc](https://developer.android.com/reference/androidx/media3/exoplayer/audio/TeeAudioProcessor))
dá acesso ao PCM decodificado sem precisar da permissão de captura de áudio que o
`android.media.audiofx.Visualizer` do SO exigiria — mas ambos estão sob `@UnstableApi`,
então fixar a versão do Media3 e revisar esse ponto a cada atualização.

**TLS:** o app não depende de OpenSSL do sistema para HTTPS — Media3/HttpDataSource e
qualquer chamada de rede em Kotlin usam a stack TLS nativa do Android; se algum crate
Rust reaproveitado fizer chamadas HTTP (ex. buscar um feed RSS), usar `reqwest` com
`rustls` (hoje padrão desde a 0.13, ver seção 7, item 5) em vez de `native-tls`.

**Descoberta P2P (tarefa 2):** o protocolo social do `ishell-core` (ver
[docs/core.md, seção 5](./core.md#5-transporte-e-descoberta-p2p)) adiciona constraints
de plataforma novas, a reter desde já no planejamento mesmo que a implementação venha
só nas etapas finais: BLE no Android 12+ exige as permissões de runtime
`BLUETOOTH_SCAN`/`BLUETOOTH_ADVERTISE` (com `neverForLocation` quando aplicável); e, a
partir do **Android 17 (API 37)**, uma nova permissão `ACCESS_LOCAL_NETWORK` passa a ser
**obrigatória** para qualquer descoberta via mDNS/`NsdManager` na rede local
([doc oficial](https://developer.android.com/privacy-and-security/local-network-permission))
— isso significa que o `targetSdk` deste app, quando chegar perto dessa API, vai
precisar ou pedir essa permissão explicitamente ou usar o picker de sistema do
`NsdManager`, sob pena de a descoberta por mDNS simplesmente parar de funcionar.

**minSdk/targetSdk/ABIs:** proponho **minSdk 26** (Android 8.0) — é o piso em que canais
de notificação existem (exigidos pela notificação `MediaStyle` do foreground service) e
é também o piso que o próprio ecossistema `cpal` documenta como mínimo para AAudio, uma
referência conservadora razoável mesmo não usando `cpal` diretamente. **targetSdk**:
acompanhar o mínimo exigido pela Play Store/AGP no momento da implementação — hoje isso
já cobre, no mínimo, as regras do Android 14 (API 34) citadas acima; não travo um número
exato aqui para não ficar desatualizado antes mesmo do primeiro build. **ABIs**
(decidido na tarefa 2, seção 10): só `arm64-v8a` para build publicado (cobre a vasta
maioria dos aparelhos reais em uso); `x86_64` apenas para builds de debug/emulador,
nunca publicado; `armeabi-v7a` fora.

**Estrutura inicial proposta deste repositório:**

```
ishell-android/
├── app/                      # Activity única, navegação Compose, DI
├── core-player/              # Wrapper de Media3 (MediaSessionService, AudioProcessor/visualizer tap)
├── core-design/               # Sistema de design "ricing": painéis, fontes, parser de temas YAML
├── core-domain-rs/            # Wrapper cargo-ndk/uniffi sobre o ishell-core (identidade, podcast, scrobbles, playlists, protocolo social)
├── assets/themes/              # Cópia versionada dos YAML de lib/themes do ishell
├── gradle/                   # Catálogo de versões (libs.versions.toml), convenção de build
├── .github/workflows/        # CI: ktlint/detekt, testes unitários, assembleDebug; cargo-ndk build do core-domain-rs
└── docs/                     # Este documento e futuros ADRs
```

## 9. Plano em etapas

> **Revisão (tarefa 3):** inserida uma etapa "player utilizável" e uma etapa de
> podcasts logo depois do spike, antes da camada de identidade — hoje podcasts não
> apareciam em etapa nenhuma, e "player" sem biblioteca/fila/barra `:` não é utilizável.
> A "trilha paralela" de polimento de plataforma foi desmontada: o que era hardening de
> Android 14+/Doze virou critério de pronto das etapas de player e podcasts (onde
> realmente se testa reprodução em segundo plano de verdade); temas/design "ricing"
> entraram na etapa de player utilizável; downloads entraram na etapa de podcasts. Tudo
> renumerado. Ordem macro mantida: player → player utilizável → podcasts → identidade →
> histórico/estatísticas locais → playlists versionadas → chaves + pareamento por QR →
> fastdream → círculo temporário → scrobbling descentralizado → jam with me → social
> circle.

**Etapa 1 — Player (spike, duas pernas independentes).**
- **1a. Reprodução mínima em segundo plano**, repositório `ishell-android`. Objetivo:
  provar que Media3 toca um arquivo local em segundo plano com notificação e
  visualizador cru. Arquivos: `app/` mínimo (uma Activity, um `MediaSessionService`, um
  `TeeAudioProcessor` plugado a um `Canvas` simples mostrando barras). Como testar:
  `./gradlew assembleDebug`, `./gradlew testDebugUnitTest`. Como testar no celular
  (passo a passo seu): instalar o APK debug via `adb install`, abrir o app, tocar play,
  apertar home, confirmar que a notificação de mídia aparece e o áudio continua, apertar
  pause/next pela notificação, testar fone/bluetooth se tiver, girar a tela. Critério de
  pronto: áudio sobrevive ao app em background, notificação funciona, visualizador
  reage ao áudio. Risco: baixo tecnicamente — o risco real é só confirmar que
  `TeeAudioProcessor` entrega PCM utilizável na prática.
- **1b. Fundação do `ishell-core`**, repositório novo `ishell-core`. Objetivo: criar o
  esqueleto do workspace (`core/` + `core-ffi/`, licença GPL-3.0-or-later, `LICENSE` na
  raiz) e provar `cargo-ndk` + `uniffi` numa função trivial real (não mais um crate
  descartável — este É o repositório que vai crescer nas etapas seguintes), chamada de
  um teste Kotlin/instrumentado em `ishell-android`, **sem** nenhuma ligação com áudio.
  **Critério adicional (correção da tarefa 3):** este é o PR onde se decide o crypto
  provider do TLS — ver seção 7, item 5 revisado; a etapa só é considerada pronta
  depois de confirmado qual dos dois caminhos (provider `ring` ou `aws-lc-rs` provado
  compilando limpo contra o NDK real) vai ser usado por padrão nos crates do
  `ishell-core` que fizerem HTTP. Como testar: `cargo build`/`cargo test` do workspace
  `ishell-core`, depois `./gradlew connectedAndroidTest` em `ishell-android` chamando a
  função gerada. Como testar no celular: rodar o teste instrumentado via Android Studio
  contra um aparelho/emulador conectado, confirmar o resultado no logcat. Critério de
  pronto: a função Rust é chamada via `core-ffi` e retorna o valor esperado sem crash, e
  o crypto provider de TLS está decidido e documentado. Risco: baixo-médio.

**Etapa 2 — Player utilizável**, repositório `ishell-android`. Objetivo: biblioteca
local via `MediaStore`/SAF (seção 8), fila/playlist reordenável (tela, não CRDT ainda —
isso vem na etapa 6), **o sistema de modos** (seção 6 — arquivo TOML declarativo de
painéis+prioridade, modos `ishell`/`player`/`playlist`/`lyric`/`library` do TUI hoje,
indicador de workspace na barra de status, swipe entre modos e entre painéis que não
couberam, `BackHandler` + `SavedStateHandle` para o modo sobreviver a rotação/morte de
processo), a barra `:` com os comandos já existentes no TUI (`play`, `pause`, `stop`,
`next`, `previous`, `shuffle`, `repeat`, `volume`, `queue`, mais os comandos de
modo/layout — seção 3) + gestos equivalentes, sync de temas (`lib/themes` do `ishell`,
cópia versionada) e a primeira passada do sistema de design "ricing" (painéis com
borda/gap, fonte monoespaçada, paleta vinda do tema — seção 6). Como testar:
`./gradlew testDebugUnitTest` (parser de comandos, parser de tema, parser do arquivo
de modos); manual no celular: importar a biblioteca local, montar uma fila, usar a
barra `:` para todos os comandos do inventário da seção 3 (incluindo troca de modo e
combinações com `+`), trocar entre 2-3 temas, girar a tela e confirmar que o modo atual
não muda, forçar o sistema a matar o processo em segundo plano e reabrir confirmando
que o modo é restaurado, testar o gesto de voltar (→ `ishell`, depois sai do app),
testar com Bluetooth e em modo Doze/battery saver real (esta é a etapa onde o
hardening de foreground service do Android 14+ citado na seção 8 é testado de fato,
não um item isolado). Critério de pronto: biblioteca, fila, modos, barra `:` e troca de
tema funcionam juntos; modo atual sobrevive a rotação e a morte de processo; reprodução
sobrevive a Doze e a troca de dispositivo de áudio. Risco: médio — é a primeira etapa
que integra várias peças (áudio + storage + UI + modos + persistência de tema) ao
mesmo tempo.

**Etapa 3 — Podcasts**, repositórios `ishell-core` + `ishell-android`. **Correção da
tarefa 4**: não escrever parsing de RSS/OPML em Kotlin para migrar depois — a ponte
`cargo-ndk`/`uniffi` já existe e foi provada desde a etapa 1b, então não há motivo pra
implementar duas vezes a mesma lógica. Objetivo: migrar `lib/src/podcast/` (GPLv3,
herdado do shellcaster) do `ishell` para um módulo do `ishell-core` desde o início —
isso é **migração**, não relicenciamento (ambos já são GPLv3-or-later, ver
[docs/core.md, seção 0](./core.md#0-onde-mora-o-núcleo-compartilhado)); calcular
`podcast:guid` (UUIDv5 da URL do feed, spec oficial do Podcasting 2.0) **já nesta
etapa** — ele não depende da camada de identidade de música (fingerprint/AcoustID/
MBID da etapa 4), é só um hash determinístico da URL do feed, calculável
independentemente; expor assinatura de feeds, listagem de episódios e import/export
de OPML via `core-ffi`, consumido por `ishell-android` pela mesma ponte da etapa 1b.
Downloads de enclosure ficam no lado Kotlin (persistência local no sandbox do app, SAF
opcional para exportar — seção 8), por ser I/O de arquivo puro sem motivo pra passar
pelo Rust. Como testar: `cargo test` do parsing de RSS/OPML migrado contra feeds reais
de teste, e da geração de `podcast:guid` contra vetores de teste da spec oficial;
`./gradlew connectedAndroidTest` chamando as funções reais via `core-ffi`. Como testar
no celular: assinar um feed real, baixar um episódio, tocar offline, importar um OPML
com várias assinaturas. Critério de pronto: um episódio baixado toca sem rede; um OPML
real importa todas as assinaturas; `podcast:guid` calculado bate com o valor esperado
pela spec. Risco: baixo-médio — o parsing em si já existe e funciona no `ishell`, o
trabalho novo é empacotar para `cargo-ndk`/`uniffi`, caminho já provado na etapa 1b.

**Etapa 4 — Camada de identidade**, repositório `ishell-core`. Objetivo: modelo
`Recording`/`File` para **música** (`Episode`/`podcast:guid` já ficaram prontos na
etapa 3 — correção da tarefa 4: esta etapa não "migra podcasts" de novo, foca só na
identidade de gravações musicais), ID interno (ULID) sempre presente e **local** (nunca
trafega em mensagem nenhuma — ver correção da seção 2/3/6 do core.md), fingerprint
Chromaprint opcional + lookup AcoustID opcional (anexando MBID quando resolvido, nunca
substituindo o ID interno; e permitindo ao usuário configurar sua própria `user key`
do AcoustID nas configurações — core.md seção 2), e a **referência de gravação
portátil** (MBID, senão fingerprint+duração, senão metadados normalizados — core.md
seção 2) usada em qualquer troca entre aparelhos/contas.
**Spike obrigatório incluído nesta etapa (decisão da tarefa 3):** comparar a saída do
`chromaprint-next` com a do `fpcalc` oficial (lib C) nos mesmos arquivos de teste, para
validar a promessa de saída bit-idêntica antes de depender dele. Como testar:
`cargo test` cobrindo resolução com/sem rede (mockando o AcoustID) e o spike de
comparação `chromaprint-next` vs `fpcalc`. Como testar no celular: nenhum teste manual de UI ainda
necessário — só confirmar via `core-ffi`/teste instrumentado que uma chamada real de
`ishell-android` recebe um `Recording` com ID interno estável. **Critério de pronto
(ampliado na tarefa 3):** dois arquivos idênticos (hash igual) resolvem para o mesmo
`Recording.id`; **e** o mesmo som obtido de fontes diferentes (ex. um rip de um
YouTube e um FLAC do mesmo álbum) resolve para a mesma referência de gravação
portátil, com e sem rede disponível (com rede: via MBID/AcoustID; sem rede: via
similaridade de fingerprint — ver core.md seção 2 revisada). Risco: médio-alto — soma o risco original
(integração com AcoustID) ao risco novo de validar similaridade de fingerprint sem
rede, que é lógica própria do projeto, sem prior art direto (core.md seção 2).

**Etapa 5 — Histórico/estatísticas locais**, repositórios `ishell-core` +
`ishell-android`. Objetivo: `Account` real com chave Ed25519 **gerada já nesta etapa**
(correção da tarefa 3 — não mais uma "chave de dispositivo provisória"; a estratégia de
guarda da chave no Android — software + wrap por AES do Keystore, dado que Ed25519
nativo do Keystore só chega no Android 13 e o minSdk é 26 — está em core.md, seção
revisada), log de scrobble assinado por essa chave (seção 3 do core.md), agregação
local (mais ouvidas, histórico) migrando o schema de `new_database`. Como testar:
`cargo test` contra o encadeamento de hash do log e a assinatura; unitário Kotlin
chamando a query real via `core-ffi`. Como testar no celular: tocar algumas faixas no
app das etapas 1-2 e confirmar que aparecem num histórico simples, assinado pela conta
recém-criada; desinstalar e reinstalar o app e confirmar que a conta (chave) **não**
sobrevive sem um backup exportado manualmente (ver correção abaixo). **Critério de
pronto (correção da tarefa 4):** histórico persiste entre reinícios do app; confirmado
— não presumido — que a chave Ed25519 é **sempre perdida** ao desinstalar o app, sem
exceção: chaves do Android Keystore são removidas quando o app é desinstalado
(confirmado pela própria doc oficial de Restore Credentials, que usa o mesmo
mecanismo: "Restore keys are deleted on the device when the user uninstalls your
app" — [Restore Credentials | Android Developers](https://developer.android.com/identity/sign-in/restore-credentials-implementation-common))
e **nunca entram no Auto Backup**: a [doc oficial do Auto Backup](https://developer.android.com/identity/data/autobackup)
só cobre arquivos/SharedPreferences/banco de dados nos diretórios do app — material de
Keystore nunca é um arquivo nesses diretórios, já que "key material never enters the
application process" ([Android Keystore system](https://developer.android.com/privacy-and-security/keystore)).
Como a conta **é** a chave, perdê-la sem backup não é um detalhe — é perder a
identidade toda (ver vision.md). Por isso, a partir desta etapa, **nenhum recurso
social pode ser liberado** antes do mecanismo de backup/recuperação da etapa 7 estar
pronto. Risco: médio. *(Opcional, não bloqueante: um PR espelho no
`ishell` trocando `lib/src/new_database` por uma dependência do `ishell-core`, sem
mudar comportamento do desktop — pode esperar a API do `ishell-core` estabilizar.)*

**Etapa 6 — Playlists versionadas**, repositórios `ishell-core` + `ishell-android`.
**Spike de maturidade obrigatório imediatamente antes desta etapa (decisão da tarefa
3):** avaliar Loro em uniffi/Android (bindings geram limpo? impacto no tamanho do
`.so`? o formato salvo é estável entre versões da lib, dado que isso vira dado
persistido do usuário?) — se reprovar, usar Automerge (plano B já definido). Objetivo:
documento CRDT por playlist, com histórico/checkpoints locais — **ainda sem rede**, só
`:log`/`:diff`/`:fork` operando no próprio dispositivo (o `:fetch` de outro usuário
depende da etapa 7+). Cada item da playlist no CRDT guarda a **referência de gravação
portátil** da etapa 4, nunca o ULID local (correção da tarefa 3 — o ULID de quem recebe
nunca é o mesmo ULID de quem criou o item). Como testar: `cargo test` cobrindo merge
determinístico de operações concorrentes simuladas localmente, e resolução da
referência portátil para o ULID local de um dispositivo receptor simulado. Como testar
no celular: criar uma playlist, editá-la, usar `:fork`, confirmar que o histórico
aparece em `:log`. Critério de pronto: `:log`/`:diff`/`:fork` funcionam sobre uma única
conta/dispositivo; um item de playlist importado resolve para o `Recording` local
correto. Risco: médio. *(Pode também ganhar um espelho dos mesmos comandos na barra `:`
do `tui/src/ui/components/command_line.rs` do `ishell` desktop — PR separado e
opcional, não bloqueante para o Android.)*

**Etapa 7 — Chaves, backup/recuperação e pareamento por QR**, repositórios
`ishell-core` + `ishell-android`. A chave Ed25519 já existe desde a etapa 5 — esta
etapa é sobre **pareamento** e, obrigatoriamente antes de qualquer etapa social
seguinte, sobre **backup/recuperação da conta** (correção da tarefa 4 — como a
etapa 5 já estabeleceu que a chave é sempre perdida ao desinstalar sem backup, e a
conta *é* a chave, nenhum recurso social pode liberar sem isto pronto, no máximo
aqui). **Mecanismo recomendado**: frase de recuperação (mnemônico, estilo BIP39) de
24 palavras derivada da seed de 32 bytes do par Ed25519, mostrada uma vez na criação
da conta — precedente direto: o [Session Messenger](https://docs.getsession.org/session-network/session-protocol/account-restoration)
(também sem servidor central, conta = par de chaves) usa exatamente esse padrão,
gerando 16 bytes de entropia codificados num mnemônico de 13 palavras para recuperar
a identidade em outro aparelho. Oferecer, como opção secundária, exportação de um
arquivo encriptado por senha (AES-GCM, chave derivada da senha via uma KDF como
Argon2) para quem preferir guardar um arquivo em vez de uma frase em papel. Objetivo
adicional: geração/leitura de QR contendo chave pública + endereço iroh, handshake
inicial de conexão via iroh, e a decisão do **schema do protocolo v1** (CBOR,
alinhado ao `p2panda-core` — ver core.md seção 6 revisada e justificativa). Como
testar: `cargo test` da geração/verificação de assinatura, da derivação determinística
do mnemônico (mesma seed → mesmo mnemônico → mesma chave recuperada) e do
(de)serializador CBOR dos envelopes de mensagem; manual no celular: anotar a frase de
recuperação de uma conta, desinstalar o app, reinstalar, recuperar a conta pela frase
e confirmar que o `account_id` é idêntico ao de antes; em dois aparelhos reais (QR e
câmera): aparelho A mostra o QR, aparelho B escaneia, os dois confirmam o
`account_id` um do outro na tela. Critério de pronto: conta recuperável só pela frase
de recuperação, sem depender do Keystore/backup do sistema; dois aparelhos reais
trocam e confirmam identidade via QR, usando o schema CBOR decidido. Risco:
médio-alto — primeira vez abrindo uma conexão P2P real (iroh) entre dois aparelhos
físicos, mais a UX sensível de mostrar/confirmar uma frase de recuperação sem
perder o usuário no processo.

**Etapa 8 — fastdream**, repositórios `ishell-core` + `ishell-android`. Objetivo:
mensagens `invite:fastdream`/`accept`/`decline` + `fastdream:summary` (seção 6 do
core.md), cálculo do resumo local sobre o histórico da etapa 5, tela de consentimento
mostrando o escopo antes do aceite — e, nesta etapa ou antes, a tela curta de
LGPD/privacidade da primeira vez que um recurso social é usado (decisão da tarefa 3,
vision.md). Como testar: `cargo test` do cálculo de resumo; manual em dois aparelhos
pareados (etapa 7): A convida B, B vê o convite com o escopo exato, aceita, A recebe o
resumo. Critério de pronto: fluxo de convite→aceite→resumo completo entre dois
aparelhos reais, sem histórico bruto trafegando (confirmar inspecionando o payload).
Risco: médio.

**Etapa 9 — Círculo temporário por aproximação**, repositórios `ishell-core` +
`ishell-android`. Objetivo: descoberta mDNS (`NsdManager`, com atenção à permissão
`ACCESS_LOCAL_NETWORK` do Android 17 — seção 8) e BLE (`BLUETOOTH_SCAN`/
`BLUETOOTH_ADVERTISE`, `neverForLocation`), modelo de círculo com TTL **de 24h,
renovado a cada novo encontro, configurável** (decisão da tarefa 3 — core.md seção 3/5
revisada), ação de fixar conta. Como testar: `cargo test` da expiração/renovação de
TTL; manual em dois aparelhos reais na mesma rede/Bluetooth: confirmar que aparecem um
pro outro, que o TTL renova num segundo encontro, que expira depois de 24h sem
encontro, e que fixar impede isso. Critério de pronto: descoberta funciona nas duas
camadas testadas, TTL se comporta como especificado, fixar persiste. Risco: alto — é a
etapa mais dependente de hardware/rede real e de permissões runtime variadas por
versão de Android.

**Etapa 10 — Scrobbling descentralizado**, repositórios `ishell-core` +
`ishell-android`. Objetivo: troca real do log de scrobbles (assinado, seção 3) entre
contas do círculo que optaram por compartilhar, usando o transporte da etapa 7 e
**`p2panda-core` como dependência direta, escondido atrás de um trait/interface próprio
do `ishell-core`, com versão fixada** (decisão da tarefa 3 — trocar a implementação no
futuro não pode vazar pro resto do código). Como testar: `cargo test` do merge de logs
de dois autores; manual em dois aparelhos no círculo: tocar faixas nos dois, confirmar
que aparecem no histórico combinado de ambos; e, separadamente: remover um aparelho do
círculo e confirmar que os dados já recebidos ficam marcados "de conexão encerrada"
(decisão da tarefa 3 sobre dados recebidos de alguém removido — vision.md). Critério de
pronto: scrobbles de dois usuários se combinam sem servidor central; remoção do círculo
marca, não apaga, dados já recebidos. Risco: alto.

**Etapa 11 — jam with me**, repositórios `ishell-core` + `ishell-android`. Objetivo:
`jam:state`/`jam:clock_sync` (seção 6 do core.md), política **anfitrião controla por
padrão, outros sugerem via `:jam suggest`, anfitrião pode liberar controle para todos**
(decisão da tarefa 3), wiring real no `MediaSessionService` das etapas 1-2 para
tocar/pausar/buscar conforme o estado remoto, e tratamento de participante sem a
faixa: ele fica em estado "waiting" naquela faixa, a fila mostra quem está faltando,
ele recebe a oferta de baixar pela fonte que ele mesmo configurou, e pular a faixa para
todos é uma opção exclusiva do anfitrião (nunca transmitir áudio — decisão da tarefa
3). Como testar: `cargo test` da estimativa de offset de relógio e da máquina de estado
"waiting"; manual em dois aparelhos reais com fones (inclusive Bluetooth, pra sentir a
latência real) tocando a mesma faixa em jam, e um terceiro cenário sem a faixa
localmente para testar o "waiting". Critério de pronto: dois aparelhos ficam
audivelmente sincronizados dentro de uma margem aceitável a definir no teste manual;
pausar num aparelho pausa no outro; o fluxo de "waiting" funciona. Risco: alto —
depende de latência de hardware variável (seção 6 do core.md).

**Etapa 12 — Social circle**, repositórios `ishell-core` + `ishell-android`. Objetivo:
`invite:circle`/`accept`/`decline` para tornar uma relação persistente (não mais só
"fixada" unilateralmente como na etapa 9, e sim um convite mútuo explícito), UI de
gerenciamento do círculo persistente (listar, remover). Como testar: `cargo test` da
transição círculo-temporário→persistente; manual entre dois aparelhos: convite, aceite,
confirmar que a relação sobrevive a sair de alcance. Critério de pronto: círculo
persistente funciona e é revogável. Risco: médio — a essa altura o protocolo subjacente
já foi validado pelas etapas anteriores.

## 10. Decisões e perguntas em aberto

**Decisões tomadas (tarefa 2 — respondem as perguntas em aberto da tarefa 1):**

1. **Licença**: `ishell-android` e `ishell-core` são GPL-3.0-or-later. Nenhum arquivo
   MIT já existente no `ishell` é relicenciado (ver justificativa completa em
   [docs/core.md, seção 0](./core.md#0-onde-mora-o-núcleo-compartilhado) e a matriz de
   compatibilidade de dependências na seção 1 do mesmo documento — nenhuma incompatível
   com GPLv3).
2. **Cabeçalho de licença**: uma linha SPDX igual em Rust e Kotlin
   (`SPDX-License-Identifier: GPL-3.0-or-later`), mais um arquivo `LICENSE` na raiz de
   `ishell-android` e de `ishell-core`.
3. **Discord Rich Presence**: descartado no Android — não entra em nenhuma etapa do
   plano.
4. **ABIs**: só `arm64-v8a` para build publicado; `x86_64` apenas para emulador/debug,
   nunca publicado. `armeabi-v7a` fora.
5. **Variante sem o crate Rust**: não, por enquanto — toda a identidade/social da
   tarefa 2 depende do `ishell-core`, então uma variante "100% Kotlin" deixou de ser só
   sobre podcasts e teria que renunciar a boa parte do produto; não vale o esforço agora.

**Decisões tomadas (tarefa 3 — respondem as perguntas em aberto da tarefa 2; ver
[docs/core.md, seção 7](./core.md#7-decisões-vs-perguntas-em-aberto) e
[docs/vision.md, seção 3](./vision.md#3-regras-de-consentimento-e-privacidade) para o
texto completo de cada uma):**

6. `p2panda-core` como dependência direta, escondida atrás de um trait próprio do
   `ishell-core`, versão fixada.
7. Spike de maturidade do Loro obrigatório imediatamente antes da etapa 6 (playlists
   versionadas); Automerge como plano B.
8. Em `jam with me` (etapa 11): anfitrião controla a fila por padrão; participantes
   sugerem via `:jam suggest`; anfitrião pode liberar o controle para todos.
9. Participante sem a faixa localmente fica em `waiting`, recebe oferta de download
   pela própria fonte configurada; pular para todos é só do anfitrião; nunca transmitir
   áudio.
10. TTL do círculo temporário: 24h, renovado a cada novo encontro, configurável.
11. LGPD: revisão jurídica real antes do lançamento público; no app, tela curta na
    primeira vez que um recurso social é usado, explicando o que sai do aparelho e para
    quem — não bloqueia o uso do player/podcasts/playlists locais.
12. Dados recebidos de conexão removida do círculo: ficam, marcados como "de conexão
    encerrada", usuário pode apagar; UI do convite avisa antes do aceite que cópias já
    enviadas não podem ser apagadas remotamente.
13. Chromaprint: spike na etapa 4 (identidade) comparando `chromaprint-next` com o
    `fpcalc` oficial nos mesmos arquivos.
14. Schema do protocolo v1: CBOR, alinhado ao `p2panda-core`, decidido na etapa 7
    (chaves + QR).

**Decisões tomadas (tarefa 4):**

15. **Modos como abstração de UI** (seção 6): modo = conjunto declarativo de
    painéis+prioridade, não tela desenhada à mão; definição canônica num arquivo TOML
    em `ishell-core/config/` (dado puro, sem FFI), lido por TUI e Android cada um com
    seu próprio parser — mesma estratégia já usada para os temas YAML. Indicador de
    workspace na barra de status (numerado/nomeado, i3/Hyprland), swipe troca de modo,
    comandos `:` continuam valendo. Estado próprio (`ViewModel`+`SavedStateHandle`) em
    vez de Navigation Compose, com `BackHandler` para a regra "voltar → `ishell` →
    sair" — justificativa completa na seção 6.
16. **Etapa 3 (podcasts) migra `lib/src/podcast/` do `ishell` para o `ishell-core`
    desde o início** (não escreve parsing em Kotlin para substituir depois); `podcast:guid`
    calculado já nesta etapa, sem depender da camada de identidade (etapa 4). Etapa 4
    não "migra podcasts" de novo, foca só em identidade musical.
17. **Chaves do Android Keystore são removidas ao desinstalar e nunca entram em backup
    automático** (confirmado com doc oficial — seção 7, etapa 5) — isso deixou de ser
    hipótese ("só se o backup permitir") e passou a critério de pronto confirmado.
    Nenhum recurso social é liberado antes do mecanismo de backup/recuperação da etapa
    7 existir.
18. **Backup/recuperação de conta**: frase de recuperação (mnemônico de 24 palavras
    derivado da seed Ed25519) como mecanismo primário, exportação por senha como
    secundário — decidido e justificado na etapa 7 (precedente: Session Messenger).
19. **AcoustID**: mantida a exigência de `user key` a partir de 2027 com a citação
    literal do webservice oficial (não removida); o app deve permitir ao usuário
    configurar sua própria `user key` nas configurações, em vez de embutir uma chave
    compartilhada.
20. **chromaprint-next**: as duas medições de velocidade (0.1.0 publicada: ~4%, 269 vs
    258 Melem/s; `main` atual, não publicada: ~2x, tabela 4.1x-1.9x) são citadas lado a
    lado, sem escolher uma — são versões diferentes do projeto, não uma contradição a
    resolver; a versão real a confiar é a que o spike da etapa 4 medir.

**Perguntas em aberto remanescentes (ver também
[docs/core.md, seção 7](./core.md#7-decisões-vs-perguntas-em-aberto)):**

1. Estratégia de **guarda do dia a dia** da chave Ed25519 no Android (software + wrap
   por AES do Keystore — seção 7, item 4 revisado) ainda não validada num spike real;
   critério de pronto da etapa 5. (Diferente da pergunta de **backup/recuperação**,
   já decidida no item 18 acima — uma é "onde a chave mora no aparelho", a outra é "o
   que fazer se o aparelho sumir".)
2. Crypto provider de TLS (`aws-lc-rs` provado contra o NDK, ou migração manual para
   `ring`) — critério de pronto da etapa 1b (seção 7, item 5 revisado).
3. Formato exato do arquivo TOML de modos (nomes de campo, como representar
   prioridade — número inteiro? ordem na lista?) — a ser definido junto da
   implementação da etapa 2, não travado neste documento.

## 11. Fontes

> Fontes da camada de identidade/playlists/protocolo social (MusicBrainz, AcoustID,
> Chromaprint, ListenBrainz, Podcasting 2.0, Loro, Automerge, iroh, p2panda,
> rust-libp2p, ed25519-dalek, permissões BLE/mDNS/`ACCESS_LOCAL_NETWORK`, latência de
> áudio/Bluetooth, risco de retransmissão de áudio, compatibilidade de licenças com
> GPLv3) estão listadas em [docs/core.md](./core.md), não repetidas aqui.

- Media3 — versão estável e changelog: [developer.android.com/jetpack/androidx/releases/media3](https://developer.android.com/jetpack/androidx/releases/media3)
- `MediaSessionService`: [developer.android.com/reference/androidx/media3/session/MediaSessionService](https://developer.android.com/reference/androidx/media3/session/MediaSessionService); [código-fonte](https://github.com/androidx/media/blob/release/libraries/session/src/main/java/androidx/media3/session/MediaSessionService.java)
- `AudioProcessor`: [developer.android.com/reference/kotlin/androidx/media3/common/audio/AudioProcessor](https://developer.android.com/reference/kotlin/androidx/media3/common/audio/AudioProcessor)
- `TeeAudioProcessor`: [developer.android.com/reference/androidx/media3/exoplayer/audio/TeeAudioProcessor](https://developer.android.com/reference/androidx/media3/exoplayer/audio/TeeAudioProcessor)
- Foreground service types obrigatórios no Android 14: [developer.android.com/about/versions/14/changes/fgs-types-required](https://developer.android.com/about/versions/14/changes/fgs-types-required); issue relacionada: [google/ExoPlayer#11239](https://github.com/google/ExoPlayer/issues/11239)
- Foco de áudio / botões de mídia: [Advanced Guide to Media3 — Part 1](https://medium.com/@debz_exe/advanced-guide-to-media3-part-1-33c1275eaf68); [AudioFocusManager.java (ExoPlayer2, mesmo princípio)](https://github.com/google/ExoPlayer/blob/release-v2/library/core/src/main/java/com/google/android/exoplayer2/AudioFocusManager.java)
- Doze e streaming de áudio (não oficial, consolidado): [Fighting with Doze, App Standby and Audio Streaming](https://medium.com/spreaker-developers/fighting-with-doze-app-standby-and-audio-streaming-234249197241)
- `cpal` no Android: [github.com/RustAudio/cpal](https://github.com/RustAudio/cpal), [README](https://github.com/RustAudio/cpal/blob/master/README.md)
- `cargo-ndk`: [github.com/bbqsrc/cargo-ndk](https://github.com/bbqsrc/cargo-ndk)
- `uniffi-rs`: [github.com/mozilla/uniffi-rs](https://github.com/mozilla/uniffi-rs); limitação de streams: [issue #3073](https://github.com/mozilla/uniffi-rs/issues/3073), [issue #2953](https://github.com/mozilla/uniffi-rs/issues/2953)
- Precedente de produção (Mozilla application-services): [mozilla.github.io/application-services/book/android-faqs.html](https://mozilla.github.io/application-services/book/android-faqs.html), [building.md](https://mozilla.github.io/application-services/book/building.md)
- `tonic` sobre Unix Domain Socket: [docs.rs/tonic/latest/tonic/transport/server](https://docs.rs/tonic/latest/tonic/transport/server/index.html)
- `reqwest` 0.13 com `rustls` padrão: [anúncio oficial](https://seanmonstar.com/blog/reqwest-v013-rustls-default/); exemplos de configuração `rustls-tls`: [spruceid/ssi#715](https://github.com/spruceid/ssi/pull/715), [spruceid/openid4vp#81](https://github.com/spruceid/openid4vp/pull/81)
- PixelPlayerOSS: [github.com/PixelPlayerHQ/PixelPlayerOSS](https://github.com/PixelPlayerHQ/PixelPlayerOSS)
- Auxio: [github.com/OxygenCobalt/Auxio](https://github.com/OxygenCobalt/Auxio), [licenças](https://github.com/OxygenCobalt/Auxio/wiki/Licenses)
- Gramophone: [github.com/FoedusProgramme/Gramophone](https://github.com/FoedusProgramme/Gramophone)
- AntennaPod: [github.com/AntennaPod/AntennaPod](https://github.com/AntennaPod/AntennaPod)
- youtubedl-android: [github.com/yausername/youtubedl-android](https://github.com/yausername/youtubedl-android); uso pelo Seal: [github.com/JunkFood02/Seal](https://github.com/JunkFood02/Seal), [releases](https://github.com/JunkFood02/Seal/releases)
- Repositório ishell (referência, branch `main`): [github.com/2gab/ishell](https://github.com/2gab/ishell)
- `SavedStateHandle` sobrevive à morte do processo: [Saved State module for ViewModel](https://developer.android.com/topic/libraries/architecture/viewmodel/viewmodel-savedstate)
- Modelo de back stack do Navigation Compose: [Navigation 3 — Basics](https://developer.android.com/guide/navigation/navigation-3/basics)
- `BackHandler`/navegação de volta customizada: [Provide custom back navigation](https://developer.android.com/guide/navigation/custom-back)
- Auto Backup for Apps (domínios cobertos, Keystore não é um deles): [developer.android.com/identity/data/autobackup](https://developer.android.com/identity/data/autobackup)
- Chaves do Keystore nunca saem do processo do sistema: [Android Keystore system](https://developer.android.com/privacy-and-security/keystore)
- Chaves do Keystore são removidas ao desinstalar o app: [Restore Credentials | Android Developers](https://developer.android.com/identity/sign-in/restore-credentials-implementation-common)
- Precedente de frase de recuperação para identidade P2P sem servidor: [Session Protocol — Account restoration](https://docs.getsession.org/session-network/session-protocol/account-restoration)
- `chromaprint-next` 0.1.0 publicada: [docs.rs/crate/chromaprint-next/0.1.0](https://docs.rs/crate/chromaprint-next/0.1.0); README atual do repositório: [raw.githubusercontent.com/attilagyorffy/chromaprint-next/main/README.md](https://raw.githubusercontent.com/attilagyorffy/chromaprint-next/main/README.md)
