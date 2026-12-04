# ishell para Android — documento de decisão

## 1. Resumo e recomendação

Recomendo a **opção F**: UI em Jetpack Compose com estética de terminal/ricing própria
(sobre `compose-foundation`, não Material padrão); reprodução, serviço em segundo plano,
notificação, foco de áudio e botões de fone via **Media3/ExoPlayer** (Kotlin puro); e o
núcleo Rust do ishell reaproveitado **só** onde não há acoplamento com o motor de áudio —
parsing de podcasts/OPML, o schema SQLite de scrobbles/biblioteca e os YAML de tema — via
`uniffi` + `cargo-ndk`, chamado em request/response (sem gRPC, sem streams uniffi).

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
vale reaproveitar (podcasts/RSS/OPML, banco/scrobbles, parsing de temas).**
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
| Tamanho do APK | N/A (não é APK) | Maior (`.so` por ABI + runtime Rust/tokio) | Menor | Pequeno-médio (`.so` só das partes de domínio, sem tokio/audio stack) |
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
  comandos do TUI (`play`, `pause`, `next`, `volume +10`, `shuffle`, `queue`, ...);
  gestos mapeiam para os mesmos comandos por trás (swipe horizontal = `next`/`previous`,
  long-press no progresso = `seek`, double-tap = `play`/`pause`) — a barra `:` continua
  existindo para quem prefere digitar, os gestos não a substituem, só oferecem um
  atalho.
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

**Esboço ASCII das telas principais:**

```
┌─ Retrato: Now Playing ─────────────┐   ┌─ Retrato: Fila ────────────────────┐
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

┌─ Paisagem: Now Playing + Fila ─────────────────────────────────────────────┐
│ 00:42 ▮▮ 87%                                          [queue: 12]          │
├───────────────────────────┬─────────────────────────────────────────────── ┤
│   ▓▓▓▓▓▓▓▓▓▓▓▓            │ ▸ 1. Song Title — Artist              3:21      │
│   ▓▓  capa  ▓▓            │   2. Next Song    — Artist            4:02      │
│   ▓▓▓▓▓▓▓▓▓▓▓▓            │   3. Another One  — Artist            2:58      │
│   Song Title / Artist     │   4. ...                                        │
│   ▂▃▅▇▆▄▂▁ (visualizer)   │                                                 │
│   ──●──── 1:20 / 3:21     │                                                 │
│   ⏮  ⏯  ⏭   [: comando]  │                                                 │
└───────────────────────────┴─────────────────────────────────────────────── ┘
```

## 7. Relação entre os dois repositórios

**O que reaproveitar e como:** dependência Cargo por git com tag/commit fixo (não
submodule, não cópia manual). Recomendo — para os poucos crates que a opção F reutiliza
(podcast/OPML, `new_database`/scrobbles) — apontar o `Cargo.toml` do crate Rust deste
repositório para `git = "https://github.com/2gab/ishell", rev = "<commit fixo>"`, e
atualizar esse `rev` deliberadamente (um PR dedicado) quando quiser puxar mudanças do
ishell — nunca uma branch móvel. Submodule git foi descartado porque adiciona um segundo
sistema de versionamento por cima do que o Cargo já resolve nativamente para dependências
Rust; cópia com script de sincronização foi descartada porque divergiria silenciosamente
do original sem o Cargo forçar a decisão explícita de atualizar.

Para os **temas** (`lib/themes/*.yml`, que não são código Rust, só dados), recomendo uma
cópia versionada simples (script que copia de um commit fixo do ishell para
`app/src/main/assets/themes/` ou similar) — não vale a pena puxar o crate `lib` inteiro
do ishell só para ler YAML.

Para o `.proto` (`lib/proto/player.proto`): **não** é necessário neste app, dado que a
opção F não usa gRPC/tonic — o `.proto` só seria relevante se uma opção B/C/D fosse
escolhida.

**Mudanças necessárias NO ishell (PRs separados, sem mudar build/comportamento do
desktop):**

1. Extrair os módulos que a opção F reaproveita (`lib/src/podcast/`,
   `lib/src/new_database/`) de forma que sejam consumíveis como biblioteca por um
   `cdylib`/`staticlib` Android sem arrastar o resto do workspace (hoje `server` é só
   `[[bin]]`, fato 3 — não precisa de mudança para esta opção, já que não estamos
   embutindo o server inteiro).
2. Trocar a seleção do backend Termux de `#[cfg(target_os = "android")]` para uma
   `feature` Cargo explícita (ex. `backend-termux`), já que hoje um APK normal também
   cai nesse `cfg` (seção 2) — isso é necessário independente da arquitetura escolhida,
   simplesmente porque o `cfg` atual está semanticamente errado para "Android" em geral.
3. Tornar os caminhos resolvidos por `dirs::config_dir()`/`dirs::audio_dir()`
   (`lib/src/utils.rs:65`; `lib/src/config/v2/server/mod.rs:47,361`) injetáveis pelo
   chamador em vez de fixos — num app Android não existem os diretórios XDG que `dirs`
   assume, o app precisa fornecer o diretório de sandbox dele.
4. Deixar `souvlaki` (mpris) e `discord-rich-presence` atrás de uma `feature` Cargo —
   hoje entram sem condição em `playback/Cargo.toml:28,38` (fato 7); isso não afeta esta
   opção diretamente (não estamos linkando `playback` no app Android), mas é prudente
   para não impedir no futuro reaproveitar mais do crate `playback` sem herdar
   dependências de desktop (dbus, etc.) que não compilam/fazem sentido em Android.
5. TLS fora do Termux: a troca para `native-tls` (commit `939709a3`) foi feita porque o
   `aws-lc-sys` (backend padrão do `reqwest`) não compilava de forma confiável contra o
   clang do Termux (comentários em `lib/Cargo.toml:68`, `playback/Cargo.toml:57-62`,
   `tui/Cargo.toml:72`) — isso é específico do toolchain do Termux, não necessariamente
   do NDK real usado por `cargo-ndk`. Como a partir do **reqwest 0.13.0** `rustls`
   passou a ser o backend TLS *padrão* (TLS puro-Rust, sem depender de OpenSSL do
   sistema — [anúncio oficial](https://seanmonstar.com/blog/reqwest-v013-rustls-default/)),
   a recomendação é: ao compilar os crates reaproveitados para o NDK via `cargo-ndk`,
   testar se o `aws-lc-sys`/`rustls` padrão compila limpo contra o NDK (provavelmente
   sim, por ser um toolchain clang padrão, diferente do Termux) antes de simplesmente
   herdar o `native-tls` que resolve um problema que pode nem existir fora do Termux.

Nenhuma dessas mudanças altera o comportamento ou o processo de build do desktop/Termux
existente — todas são aditivas (nova feature flag, novo parâmetro injetável) ou isoladas
ao próprio Android (`#[cfg(target_os = "android")]` continua existindo, só não é mais a
*única* condição).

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

**minSdk/targetSdk/ABIs:** proponho **minSdk 26** (Android 8.0) — é o piso em que canais
de notificação existem (exigidos pela notificação `MediaStyle` do foreground service) e
é também o piso que o próprio ecossistema `cpal` documenta como mínimo para AAudio, uma
referência conservadora razoável mesmo não usando `cpal` diretamente. **targetSdk**:
acompanhar o mínimo exigido pela Play Store/AGP no momento da implementação — hoje isso
já cobre, no mínimo, as regras do Android 14 (API 34) citadas acima; não travo um número
exato aqui para não ficar desatualizado antes mesmo do primeiro build. **ABIs**:
`arm64-v8a` como principal (cobre a vasta maioria dos aparelhos reais em uso),
`armeabi-v7a` opcional (aparelhos antigos de 32-bit, avaliar se vale o peso extra no
APK), `x86_64` apenas para builds de debug/emulador — nunca publicado.

**Estrutura inicial proposta deste repositório:**

```
ishell-android/
├── app/                      # Activity única, navegação Compose, DI
├── core-player/              # Wrapper de Media3 (MediaSessionService, AudioProcessor/visualizer tap)
├── core-design/               # Sistema de design "ricing": painéis, fontes, parser de temas YAML
├── core-domain-rs/            # Crate(s) Rust reaproveitados do ishell via cargo-ndk/uniffi (podcast, scrobbles)
├── assets/themes/              # Cópia versionada dos YAML de lib/themes do ishell
├── gradle/                   # Catálogo de versões (libs.versions.toml), convenção de build
├── .github/workflows/        # CI: ktlint/detekt, testes unitários, assembleDebug; cargo-ndk build do core-domain-rs
└── docs/                     # Este documento e futuros ADRs
```

## 9. Plano em etapas

**Etapa 1 — Spike (de-risking), duas pernas independentes, repositório `ishell-android`:**

- **1a. Reprodução mínima em segundo plano.** Objetivo: provar que Media3 toca um
  arquivo local em segundo plano com notificação e visualizador cru. Arquivos: `app/`
  mínimo (uma Activity, um `MediaSessionService`, um `TeeAudioProcessor` plugado a um
  `Canvas` simples mostrando barras). Como testar: `./gradlew assembleDebug`,
  `./gradlew testDebugUnitTest`. Como testar no celular (passo a passo seu): instalar o
  APK debug via `adb install`, abrir o app, tocar play, apertar home (app vai pra
  background), confirmar que a notificação de mídia aparece e o áudio continua, apertar
  pause/next pela notificação, testar fone/bluetooth se tiver, girar a tela. Critério de
  pronto: áudio sobrevive ao app em background, notificação funciona, visualizador
  mostra alguma reação visual ao áudio. Risco: baixo tecnicamente (é o caminho "feito
  pra isso" do Media3) — o risco real é só confirmar que `TeeAudioProcessor` entrega PCM
  utilizável na prática.
- **1b. Ponte Rust↔Kotlin isolada.** Objetivo: provar `cargo-ndk` + `uniffi` numa
  função Rust trivial (ex. parsear uma string OPML de teste e devolver os títulos dos
  feeds), chamada de um teste Kotlin/instrumentado — **sem** nenhuma ligação com áudio.
  Arquivos: um crate novo e isolado (não copiado do ishell ainda), config de
  `cargo-ndk` no Gradle. Como testar: `cargo build` do crate isolado, depois
  `./gradlew connectedAndroidTest` chamando a função gerada. Como testar no celular:
  rodar o teste instrumentado via `adb` ou Android Studio contra um aparelho/emulador
  conectado, confirmar que o resultado aparece no logcat. Critério de pronto: a função
  Rust é chamada e retorna o valor esperado sem crash. Risco: baixo-médio — a parte
  possivelmente chata é a primeira configuração do `cargo-ndk` no Gradle, não a lógica.

**Etapa 2 — `ishell` (PRs 2a-2e, cada um independente e sem mudar comportamento do
desktop):** extrair `podcast`/`new_database` como reaproveitáveis (item 7.1); trocar
`cfg(target_os)` do backend Termux por `feature` (7.2); injetar caminhos em vez de
`dirs::` fixo (7.3); `feature`-gate `souvlaki`/discord (7.4); revisar TLS padrão vs
`native-tls` para o toolchain NDK (7.5). Como testar: `cargo build --workspace`,
`cargo test --workspace`, `cargo clippy --workspace` sem regressão, mais uma instalação
manual no Termux confirmando que nada mudou lá. Critério de pronto por PR: build e
testes verdes, comportamento desktop/Termux idêntico ao de antes do PR.

**Etapa 3 — `ishell-android`:** substituir o crate Rust isolado da etapa 1b pelo
`core-domain-rs` real, apontando via `git`+`rev` fixo para o ishell pós-etapa 2 (item
7). Arquivos: `core-domain-rs/`, `app/` consumindo a função real de parsing de OPML.
Teste: unitário Kotlin mockando o resultado real do parser; manual no celular,
importar um OPML de teste e ver os feeds aparecerem. Critério de pronto: um feed real
importado e salvo. Risco: médio (primeira vez que o binding real cruza a fronteira).

**Etapa 4 — `ishell-android`:** sync de temas (script que copia `lib/themes` de um
commit fixo) + parser YAML em Kotlin + primeira passada do sistema de design "ricing"
(painéis com borda/gap, fonte monoespaçada, paleta vinda do tema). Teste: unitário do
parser contra um YAML de tema real; visual, manual no celular, trocar entre 2-3 temas e
confirmar que as cores do app mudam. Critério de pronto: pelo menos 3 temas aplicáveis
sem reiniciar o app. Risco: baixo.

**Etapa 5 — `ishell-android`:** barra `:` real (reaproveitando o parser de comandos como
especificação, reescrito em Kotlin — não precisa vir do Rust, é só parsing de string) +
gestos equivalentes, ligados aos controles reais do `MediaSessionService` da etapa 1.
Teste: unitário do parser de comandos; manual no celular, digitar `volume +10`,
`shuffle`, `next` e confirmar o efeito. Critério de pronto: os comandos do inventário da
seção 3 (exceto os de layout, adaptados para navegação por tela) funcionam. Risco:
baixo.

**Etapa 6 — `ishell-android`:** histórico/scrobbles reais via o crate `new_database`
reaproveitado (schema SQLite). Teste: unitário Kotlin chamando a query real; manual no
celular, tocar algumas faixas e confirmar que aparecem no histórico. Critério de pronto:
histórico persiste entre reinícios do app. Risco: médio (primeira escrita real via a
ponte Rust).

**Etapa 7 — `ishell-android`:** hardening de plataforma — compliance com tipos de
foreground service do Android 14+, teste de Doze/battery saver real, teste de
fone/bluetooth com dispositivos reais, teste de rotação e modo paisagem. Teste: manual
extensivo no celular (bateria sob restrição, Bluetooth real, viagem de tela). Critério
de pronto: reprodução sobrevive a Doze por tempo razoável, sobrevive a troca de
dispositivo de áudio, notificação nunca "pendura" sem player. Risco: médio-alto — é a
etapa mais dependente de testar em hardware real variado.

**Etapa 8 — `ishell-android`:** downloads de episódios de podcast (persistência local,
SAF opcional para exportar). Teste: manual no celular, baixar um episódio, confirmar
que fica disponível offline. Critério de pronto: download + playback offline funcionam.
Risco: baixo.

## 10. Perguntas em aberto

1. **Licença deste app.** `lib/src/podcast/mod.rs` do ishell é GPLv3 (shellcaster); se
   este app reaproveitar esse módulo via `uniffi` (não só a ideia, o código), a leitura
   conservadora é que o app precisa ser GPLv3 também — o que, de qualquer forma, está em
   boa companhia (Auxio, Gramophone, PixelPlayerOSS, AntennaPod são todos GPLv3).
   Recomendo GPLv3 para o app por simplicidade e consistência com o ecossistema de
   referência, mas é sua decisão. Se preferir manter algo mais permissivo (MIT/Apache),
   a alternativa é reescrever o parsing de podcast em Kotlin do zero (opção E para essa
   parte específica), evitando herdar o módulo GPLv3.
2. Cabeçalho de licença para arquivos novos: Rust (`core-domain-rs/`) e Kotlin (`app/`,
   `core-player/`, `core-design/`) — mesmo texto/SPDX para os dois, ou licenças
   diferentes por linguagem (ex. domínio Rust reaproveitado sob GPLv3 herdado, UI Kotlin
   sob outra licença permissiva)? Misturar licenças dentro do mesmo binário distribuído
   geralmente não evita a obrigação do GPLv3 sobre o todo — vale decidir isso junto com
   a pergunta 1, não separadamente.
3. Vale a pena reaproveitar Discord Rich Presence de alguma forma (ex. um widget/atalho
   que abre o Discord desktop do usuário com o status), ou é definitivamente descartado
   para o celular?
4. Quão crítico é o suporte a `armeabi-v7a` (32-bit)? Afeta o tamanho do APK e se vale
   manter uma segunda ABI Rust compilada.
5. O app deve oferecer, desde já, uma variante de build sem o crate Rust de podcasts
   (só música local, 100% Kotlin) para quem quer o app mais leve, ou isso é prematuro
   antes de medir o impacto real no tamanho do APK?

## 11. Fontes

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
