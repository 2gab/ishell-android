<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# ishell Android — especificação de design (v1.0)

Esta é a especificação visual que todas as etapas de implementação de UI do
app Android devem seguir. A fonte da verdade são os mockups em
[`docs/design/`](design/) (gerados num canvas de design, licença em
[`docs/design/README.md`](design/README.md)); este documento descreve o que
está neles e fixa os tokens/regras derivadas. Onde um mockup é ambíguo, a
dúvida é listada na seção 12 em vez de resolvida por invenção; decisões já
tomadas em revisão (não óbvias a partir dos mockups) estão na seção 11.

Contexto normativo: [`CLAUDE.md`](../CLAUDE.md),
[`docs/roadmap.md`](roadmap.md), [`docs/android.md`](android.md) (seção 6,
"Design: traduzindo a estética terminal/ricing para Compose"),
[`docs/vision.md`](vision.md) e os ADRs em [`docs/adr/`](adr/).

## 1. Princípio

O ishell Android é um app **100% Android** — não um emulador de terminal,
não um wrapper de Termux. A estética é de **ricing de terminal Linux**:
window managers em mosaico (i3, sway, Hyprland), o visualizador de áudio
`cava`, a tela de boas-vindas `neofetch`, o navegador de arquivos `ranger`,
o cliente git de terminal `lazygit`. Essa linguagem visual — painéis com
borda, rótulos monoespaçados, densidade de informação, paleta de cores de
tema — é reconstruída com `compose-foundation` nativo (`Canvas`, `Layout`,
`drawBehind`), não com `androidx.compose.material3` nem com renderização de
texto de um terminal real. O `termusic` (de onde o ishell desktop é fork) é
só referência de comportamento de player, não de visual.

## 2. Tokens do tema `ishell`

`ishell` é o tema padrão (ver [ADR 0005](adr/0005-defaults.md)). Os temas
`tokyonight`, `gruvbox`, `catppuccin`, `nord`, `dracula`, `matrix` e
`discovery` (chave `theme`, §6.9; valores na §2.1) definem o mesmo conjunto de tokens abaixo, só com valores diferentes
(`IshellTokens.forTheme`). Importação de `alacritty`/`kitty`/`base16`/`wal`
(vista em [`09-config.png`](design/09-config.png)) fica para depois da 1.0.
Nenhuma cor da UI é fixa fora do tema: `cava`, `PlayingIndicator`,
`ScrollIndicator`, chips, wallpaper, faixa de paleta da home, capas pixel,
scrim dos pickers e as barras do sistema (status/navegação, com o `bg` do
tema) vêm todos dos tokens.

| Token | Valor | Uso |
|---|---|---|
| `bg` | `#0a0f14` | Fundo da tela, atrás do wallpaper |
| `panel` | `#0f1419` @ 80% opacidade | Fundo de cada painel (translúcido sobre o wallpaper) |
| `border` | `#26323c` | Borda de 1px dos painéis, estilo i3/Hyprland |
| `surface` | `#1a2229` | Fundo de linha selecionada/em foco dentro de um painel (ex. linha de faixa tocando) |
| `fg` | `#d6e4ea` | Texto principal |
| `dim` | `#8a9ba6` | Texto secundário (rótulos de painel, metadados de apoio) |
| `faint` | `#5c6b75` | Decoração/pontuação de apoio (ver nota de contraste na seção 8) |
| `accent` | `#2dd4bf` | Destaque primário (títulos, modo ativo, valores-chave) |
| `accent2` | `#22d3ee` | Destaque secundário (variação dentro do visualizador/progresso) |
| `deep` | `#1e8a9a` / `#18505a` | Tons escuros de acento (barras não-pico do visualizador, silhueta do wallpaper) |
| `selection` | `#f5c26b` com texto `#0f1419` | Só item selecionado (ex. faixa marcada em `library`, estilo ranger) — nunca pendência/novidade |
| `warn` | `#fb923c` | Pendente/novo/em andamento/atenção: `backup pending`, episódio novo (`●`), barra de progresso de download, estado `wait` em `jobs`, ponto de urgência da barra de abas (`5•`) |
| `ok` | `#86efac` | Estado positivo/concluído (ex. job `run`/`done`, match de acoustid) |
| `err` | `#fb7185` | Estado negativo/removido (ex. contagem `-1` de diff em playlist) |

Fonte: **JetBrains Mono** (OFL) — empacotada no APK (a OFL permite
redistribuição), com o arquivo `OFL.txt` junto; não é dependência de fonte
do sistema. Empacotar a fonte é trabalho da etapa 2, não deste documento.
**Wallpaper**, entre a barra de abas e a modeline, em duas chaves (§6.9):
`wallpaper` (padrão `mountains`) vale para todos os modos menos o `player`;
`player_wallpaper` (padrão `cava`), só para o `player`. As duas aceitam:

- **`cava`**: o visualizador no estilo escolhido em `viz`, a 45%. Com
  `viz = off`, dá lugar às montanhas. Na home, tem tantas barras quanto o
  painel `cava`.
- **`mountains`**: três camadas de montanhas em degraus e
  seis estrelas de 2dp. Os polígonos são os do board, em 390×844dp
  (`MountainShape`): x escala com a largura, as camadas ficam presas ao pé da
  tela. As duas de trás são `bg` com 18% e 35% de `deepDark`; a da frente,
  `deepDark` a 55%; as estrelas, `deep` a 50%. No `gruvbox`, em que `deepDark`
  é verde, as camadas são os marrons do tema: bg1 (`#3c3836`) a 50% sobre `bg`,
  bg1 e bg2 (`#504945`).
- **`system`**: o wallpaper do celular, atrás da janela
  (`FLAG_SHOW_WALLPAPER`). O app não pede permissão nem lê a imagem, e uma
  troca de wallpaper aparece na hora. As barras continuam sólidas.
- **`image`**: a imagem escolhida em `:wallpaper pick`, recortada para
  preencher. É uma cópia, na pasta do app; o seletor de fotos do sistema (ou,
  sem ele, o de documentos) também não pede permissão. Sem imagem escolhida,
  `image` abre o seletor. Se a cópia sumir ou não puder ser lida, vale o
  padrão da chave, e a imagem aparece em `:messages`.
- **`none`**: `bg` sólido.

`wallpaper_dim` (padrão 40%) escurece `system` e `image` com `bg`: assim `fg`
passa de 4.5:1 dentro dos painéis em todos os temas, mesmo sobre branco. Texto
fora de painel (o caminho da library, o `[1]` da playlist) ganha, só sobre
esses dois, o fundo sólido das dicas.

**Verificação de cor**: os 8 tokens cromáticos centrais (`panel`, `border`,
`dim`, `fg`, `accent`, `accent2`, `deep`, `selection`) foram conferidos
pixel a pixel contra a faixa de amostra do tema `ishell` em
[`09-config.png`](design/09-config.png) e batem exatamente com os valores
acima; `bg`, `ok` e `err` também foram conferidos em outros mockups e
batem.

**`warn` vs `selection` (decisão)**: nos mockups, todo indicador de
pendente/novo/em andamento (`backup pending`, episódio novo, barra de
download, estado `wait` de job) foi desenhado em `selection` (`#f5c26b`),
a mesma cor do item selecionado em `library`. Essa sobreposição não é a
regra: `selection` significa só "isto está selecionado"; qualquer estado
de pendência/novidade/atenção/andamento usa `warn` (`#fb923c`). A
implementação segue esta regra, não o pixel exato dos mockups nesses
pontos específicos — ver seção 11.

### 2.1 Outros temas

Valores tirados das paletas oficiais (créditos e licenças na §13). Cada
tema passa no teste de contraste WCAG (`ThemeContrastTest`): `fg`/`bg` ≥ 7,
`dim`/`bg` ≥ 4,5, `faint`/`bg` ≥ 3, `selectionText`/`selection` ≥ 4,5,
`accent`/`bg`, `err`/`bg` e `warn`/`bg` ≥ 4,5, e, sobre o fundo das barras
(§3), `dim`, `err` e `warn` ≥ 4,5.

| Token | `tokyonight` (night) | `gruvbox` (dark) | `catppuccin` (mocha) |
|---|---|---|---|
| `bg` | `#16161e` bg_dark | `#1d2021` bg0_h | `#181825` mantle |
| `panel` | `#1a1b26` bg | `#282828` bg0 | `#1e1e2e` base |
| `border` | `#414868` terminal_black | `#504945` bg2 | `#45475a` surface1 |
| `surface` | `#292e42` bg_highlight | `#3c3836` bg1 | `#313244` surface0 |
| `fg` | `#c0caf5` fg | `#ebdbb2` fg1 | `#cdd6f4` text |
| `dim` | `#a9b1d6` fg_dark | `#a89984` gray | `#9399b2` overlay2 |
| `faint` | `#737aa2` dark5 ¹ | `#7c6f64` bg4 | `#6c7086` overlay0 |
| `accent` | `#7aa2f7` blue | `#fe8019` orange | `#cba6f7` mauve |
| `accent2` | `#bb9af7` magenta | `#fabd2f` yellow | `#89b4fa` blue |
| `deep` | `#9ece6a` / `#394b70` blue7 | `#b8bb26` / `#79740e` | `#a6e3a1` / `#45475a` |
| `selection` / texto | `#e0af68` / `#16161e` | `#8ec07c` / `#1d2021` | `#f9e2af` / `#181825` |
| `warn` | `#ff9e64` orange | `#fabd2f` yellow | `#fab387` peach |
| `ok` | `#9ece6a` green | `#b8bb26` green | `#a6e3a1` green |
| `err` | `#f7768e` red | `#fb513d` ⁴ | `#f38ba8` red |

¹ Troca forçada pelo contraste: o `comment` do tokyonight (`#565f89`)
dá 2,9:1 sobre o `bg`, abaixo do piso de 3 para `faint`; usamos o `dark5`
(`#737aa2`, 4,6:1) da mesma paleta.

⁴ O `bright_red` (`#fb4934`) dá 4,3:1 no eco; clareado no mesmo matiz até
4,5:1. É a única cor oficial alterada nestes três temas.

| Token | `nord` | `dracula` | `matrix` | `discovery` |
|---|---|---|---|---|
| `bg` | `#2e3440` nord0 | `#282a36` | `#020702` | `#0f0c11` |
| `panel` | `#3b4252` nord1 | `#21222c` | `#061206` | `#1c1620` |
| `border` | `#4c566a` nord3 | `#44475a` | `#0f2a12` | `#2c2534` |
| `surface` | `#434c5e` nord2 | `#343746` | `#0a1d0c` | `#17121b` |
| `fg` | `#eceff4` nord6 | `#f8f8f2` | `#b6f5c0` | `#d9cbbb` |
| `dim` | `#d8dee9` nord4 | `#a4aac6` | `#5fbf6f` | `#a3907c` |
| `faint` | `#6f7d98` ² | `#6272a4` comment | `#2f6b38` | `#6b5c4b` ² |
| `accent` | `#88c0d0` nord8 | `#bd93f9` purple | `#00ff41` | `#c99a2e` |
| `accent2` | `#8fbcbb` nord7 | `#8be9fd` cyan | `#22b14c` | `#8ca3c7` |
| `deep` ³ | `#5e81ac` nord10 / `#4b6080` | `#6272a4` / `#44475a` | `#008f11` / `#003b00` | `#8a6b24` / `#4a3a1a` |
| `selection` / texto | `#ebcb8b` / `#2e3440` | `#f1fa8c` / `#282a36` | `#b6f5c0` / `#020702` | `#3d3454` / `#d9cbbb` |
| `warn` | `#d99f8c` ² | `#ffb86c` orange | `#ff9f1c` | `#e2591a` |
| `ok` | `#a3be8c` nord14 | `#50fa7b` green | `#00ff41` | `#9fbe84` |
| `err` | `#d89da3` ² | `#ff5555` red | `#ff3b3b` | `#cc5b70` ² |

² Clareadas, no mesmo matiz, só até passar no piso. `faint` é
medido sobre o `bg`; `err` e `warn`, sobre o fundo do eco, que é mais claro.
`nord`: `faint` era `#4c566a` (1,7:1), `err` `#bf616a` (2,5:1) e `warn`
`#d08770` (3,6:1). `discovery`: `faint` era `#675848` (2,8:1) e `err`
`#c4405a` (3,6:1).

³ O tom escuro do par (`deepDark`) não existe em toda paleta: em `nord` e
`discovery` é derivado do `deep`/`accent`.

No `matrix`, `warn` e `err` continuam laranja e vermelho, e `selection` não
é o verde do `accent`: num tema de uma cor só, é o que mantém legíveis o
aviso, o erro e o item selecionado.

**Troca ao vivo**: os tokens chegam por `CompositionLocal`, então trocar de
tema recompõe a árvore sem recriar a `Activity`; as barras do sistema
seguem o `bg` novo na hora.

## 3. Estrutura de tela

Toda tela tem, de cima para baixo: a **barra de abas** (§4), os painéis do
modo atual, a **modeline** (§3.1) e, na última linha, o **eco**/`:`. É a
mesma ordem em retrato e em paisagem. As três barras têm fundo sólido
(`panel` a 92% sobre o `bg`), para o texto passar 4,5:1 em qualquer tema e
sobre qualquer wallpaper.

**Comando/eco**: são a mesma linha em dois estados, como no vim. Em repouso,
mostra o último eco (mensagem do sistema ou o comando `:` equivalente ao
último gesto reconhecido — swipe, tap, long-press — ex. `: lyrics offset
+100 → +120 ms · tap a line: seek`). Ativada por um swipe ↑, por tocar na
própria linha ou pela tecla `:` de um teclado físico, vira um campo de
entrada (ex. `: set viz=mirror`), já com foco e teclado. Qualquer gesto ou
toque fora dela que produza um eco (um picker confirmado, um botão) fecha a
entrada aberta e mostra o eco; ecos de trabalho em segundo plano (scan,
reprodução) não fecham uma entrada em uso e aparecem quando ela fecha.

`:help` lista os comandos; `:messages` lista os arquivos que não puderam ser
lidos, num scan ou ao tocar. Os dois abrem um `RofiPicker` que rola.

### 3.1 Modeline

Uma linha no estilo powerline, com setas entre os segmentos:

```
[user] ▶ [MODO] ▶ [⎇ playlist*] ▶ [temporários] … ◀ [contexto]
```

**A modeline nunca repete um dado que a tela do modo já mostra.** Não há nome
de faixa, tempo, fila nem volume nela. Segmento sem nada a dizer some.

- **user**: o `nick` (`:set nick=2gab`), `fg` sobre `deepDark`. Vazio, some.
  Tocar abre o `[sobre]` enquanto não existe o modo `profile` (1.2).
- **MODO**: `HOME`, `PLAYER`, `PLAYLIST`, `LIBRARY`, `LYRICS`, `MONITOR`,
  `STATS`, `CONFIG`, em negrito, `bg` sobre `accent`. Digitando um comando,
  `CMD`; com a tela travada (§3.2), `LOCKED` sobre `warn`.
- **⎇ playlist**: a playlist em checkout, em `ok` itálico, com `⎇` em `faint`
  e `*` em `warn` só se houver mudança não commitada. Com a fila solta (§6.3),
  some se ela não foi editada; editada, é `⎇ detached*`, no mesmo estilo, e
  tocar abre o `:` com `:branch ` já escrito e o teclado.
- **temporários**, só enquanto acontecem: `⟳ scan 42%`; `⚠ 2`, quantos
  arquivos não puderam ser lidos (tocar roda `:messages`, e abrir a lista
  apaga o aviso, não a lista); e, fora da home e do player, `▶` ou `⏸`.
- **contexto**, à direita: na `library`, o nível e quantos há
  (`artistas · 312`; os nomes já estão no caminho da tela); em `stats`, o
  período (`7d`, `30d`, `2026`, `all`); em `playlist`, a playlist comparada
  enquanto há um diff aberto (`vs estrada`). Nos outros modos, vazio.

Faltando largura, quem encurta é o nome da playlist. Onde `deepDark` ou
`surface` não dão 4,5:1 com o texto (`gruvbox`, `nord`), o fundo do segmento
escurece em direção ao `bg` só até passar. `⎇`, `⟳` e `⏸` são desenhados: a
JetBrains Mono não os tem.

### 3.2 Trava de toque

Tocar no cadeado da barra de abas ou `:lock` trava a tela: o cadeado e o chip
`LOCKED` ficam em `warn` e o eco mostra `-- LOCKED -- segure 🔒 1s` (com o
cadeado desenhado). Travado, todo toque é ignorado, o gesto de voltar também.

- **Destravar**: segurar o cadeado por 1 s, com uma linha em `warn` enchendo
  embaixo dele, num alvo de 48dp; soltar antes cancela. Ou `:unlock`, que só
  dá para digitar com um teclado físico (bluetooth, DeX, Chromebook).
- **Continuam funcionando** os botões de volume, os controles do fone e os da
  notificação e da tela de bloqueio: não passam pela tela do app.
- `lock_on_screen_off = on` (padrão `off`) trava ao apagar a tela.
- O TalkBack encontra só a trava, com a ação "destravar".
- A trava não é gravada: o app sempre abre destravado.

## 4. Modos e numeração

Numeração fixa, mas reordenável pelo usuário em `modes.toml`
(`ishell-core/config`, mesma estratégia de "cópia versionada, parser por
plataforma" do restante da definição de modos — [`docs/android.md`,
seção 6](android.md#modos-unidade-de-organização-da-ui)):

| Token | Modo | Versão |
|---|---|---|
| `1` | ishell (home) | 1.0 |
| `2` | player | 1.0 |
| `3` | playlist | 1.0 |
| `4` | library | 1.0 |
| `5` | podcast | 1.1 |
| `6` | lyrics | 1.0 |
| `7` | monitor | 1.0 |
| `8` | stats | 1.0 |
| `C` | config (scratchpad) | 1.0 |
| `9` | radio | 1.1 |
| `0` | profile | 1.2 |
| a definir | circle | 2.0 |
| `J` | jam | 2.x (efêmero) |

A barra de abas só mostra os modos que existem na versão instalada — por
isso [`07-monitor.png`](design/07-monitor.png) e
[`08-stats.png`](design/08-stats.png) terminam em `8`. **`C` vem sempre
depois do último modo, como um `c` minúsculo** no mesmo estilo dos números
(`dim`, mesmo espaçamento); aberto, ganha o fundo `accent` como qualquer modo
ativo (etapa C1, [`c1-config.png`](design/c1-config.png) — substitui a
regra anterior de só aparecer enquanto aberto). Tocar no `c` roda `:c`. Um modo
com novidade ganha um ponto de urgência em `warn` anexado ao número, visto
em [`04-library.png`](design/04-library.png) e
[`05-podcast.png`](design/05-podcast.png) como `5•` — o mesmo papel do
workspace urgente do i3.

Navegação: botão/gesto de voltar sempre leva ao modo `1`; a partir do modo
`1`, voltar sai do app ([ADR 0005](adr/0005-defaults.md)).

### Barra de abas

Fica no topo, em todos os modos: colada na borda da tela com
`fullscreen = on` (o padrão), logo abaixo da barra do sistema com `off`. Tem
26dp e uma borda embaixo.

- **Esquerda**: só os tokens dos modos, `1 2 3 4 6 7 8 c`, com o atual em `bg`
  sobre `accent`. O nome do modo fica na modeline.
- **Direita**, separados por `·` em `faint`: o cadeado (§3.2), o volume de
  mídia (acompanha os botões físicos; tocar abre o painel de volume do
  sistema) e, só com `fullscreen = on`, a bateria e o relógio, que a barra do
  sistema deixa de mostrar. Ícones desenhados, em `dim`.

Faltando largura, o texto diminui até três tamanhos e, se nem assim couber, a
bateria sai. Nada é cortado.

Além de digitar `:N`, a barra troca de modo por toque. Toda troca roda o mesmo
`:N` do comando, então o eco (`: 2`) e o anúncio do TalkBack ("modo player")
são idênticos aos do comando digitado.

- **Toque num número**: vai para
  aquele modo. Só a área de toque cresce, nunca o desenho: ≥44dp por item
  (a altura da linha em `comfortable`, e largura ampliada simetricamente
  em volta do número). Onde as áreas ampliadas de números vizinhos se
  sobrepõem (números estreitos a 6dp um do outro), vence o número de
  centro mais próximo. Cada número tem `contentDescription`
  "modo N, rótulo" (ex. "modo 2, player"), papel de aba e estado
  selecionado no modo atual.
- **Arraste horizontal sobre a barra**: `←` vai ao próximo modo,
  `→` ao anterior, circulando só entre os modos implementados (do último
  volta ao primeiro e vice-versa). O `c` fica fora desse ciclo: o arraste
  nunca leva ao modo `C`, e a partir dele `←` vai ao `1` e `→` ao último
  modo. Conta como arraste a partir de 56dp de
  distância, ou de 24dp num gesto rápido (≥800dp/s); abaixo disso é tratado
  como toque, para não trocar de modo por tremor do dedo.
- **Onde NÃO vale**: o arraste só é reconhecido dentro da barra de abas.
  Os gestos dentro dos modos continuam iguais e não trocam de modo (`← →`
  skip na capa do player, swipe `←` remove na fila do modo `3`, swipe `→`
  sobe um nível na library), o swipe `↑` na linha de comando/eco continua
  abrindo a entrada `:`, e o gesto de voltar da borda do Android continua
  sendo do sistema (leva ao modo `1`, ver acima) — a barra não
  pede exclusão de gestos do sistema.

## 5. Painéis

Cada painel é uma caixa com borda de 1px (`border`) e um rótulo no estilo
i3, sempre no canto superior esquerdo da própria borda, em `dim` minúsculo
(`cava`, `queue`, `lyrics`, `monitor`, `preview`, `theme`, `look`, `jobs`,
`output`, `levels`, `waveform` — um por painel, em todos os mockups).

Cada painel tem **um só destino**:

- **↗** — abre o modo correspondente aquele painel resume. Visto em
  [`06-lyrics.png`](design/06-lyrics.png) (mini now-playing com `2 ↗` para
  voltar ao player). Pelo mesmo princípio, tocar na capa/álbum no modo
  `ishell` abre o modo `player`.
- **⤢** — dá zoom no próprio painel em tela cheia, sem trocar de modo.
  Visto no canto do painel `cava` em [`02-player.png`](design/02-player.png)
  (abre [`02b-viz.png`](design/02b-viz.png)) e, de volta, como `↙` no canto
  do visualizador em tela cheia. `:viz full` abre o mesmo zoom em qualquer modo,
  inclusive no `player`, que não tem botão para isso; o `⤢` ecoa `: viz full`.
  `↙` e voltar fecham e mostram o modo de antes; ir para outro modo também fecha.

**Um painel só cresce se tiver mais conteúdo para mostrar.** Uma lista com
mais itens do que cabe vai até o rodapé; uma curta para no último item, e
abaixo dela aparece o wallpaper. Nada é esticado para preencher a tela, e
um painel sem o que mostrar (o `preview` sem seleção) não aparece.

### 5.1 Componentes de toque compartilhados

Regra geral: **todo comando `:x` tem um equivalente de toque, e todo toque
ecoa o comando equivalente** na linha de eco (mesmo princípio
do item TalkBack da seção 8 — o eco é sempre o efeito real, nunca o texto
cru do gesto). Quatro componentes cobrem a maior parte das listas/escolhas
do app; todos os quatro existem como `@Composable` reutilizáveis em
`ui/components/` (Compose `foundation`, sem `material3`):

- **`PlayingIndicator`**: mini-equalizador de 3 barras, substitui o antigo
  glifo estático `▶`/`■` em toda linha que marca a faixa tocando — fila
  (modo `3`), library (modo `4`), `queue` (modo `1`) e, no futuro,
  podcast (modo `5`). Tocando:
  barras animadas em `accent` (saltitam); a animação respeita a
  configuração de sistema "remover animações" (`ValueAnimator.areAnimatorsEnabled()`),
  caindo para uma altura fixa quando desligada. Pausado: barras **paradas**
  e em tom esmaecido (`faint`), não some — distinto de "nada tocando", onde
  o indicador simplesmente não é desenhado.
- **`ScrollIndicator`**: barra fina de 3dp na borda direita de toda lista
  rolável — trilho em `surface`/`border`, alça em `accent` — só aparece
  quando o conteúdo excede a área visível (`LazyListState.layoutInfo`).
  Usado em todas as colunas de `library` (artistas/álbuns/faixas) e nos
  painéis `[2]`–`[4]` de `playlist` (fila/playlists/commits).
- **`RofiPicker`**: overlay para toda escolha entre opções — nome em
  referência ao `rofi` de i3/linux, mesmo papel de launcher modal. Fundo
  escurecido; painel com borda de 2dp em `accent`; barra de título em
  `accent` com `✕` para fechar; cabeçalho de contexto opcional (capa pixel
  + título + `artist·album·duração`); campo de filtro com prefixo `›` e
  cursor em bloco (aproximado — a API pública do `BasicTextField` não
  expõe um cursor de bloco real); linhas de opção com alvo ≥44dp (cor
  `selection` quando selecionada); rodapé com chips tocáveis (ex.
  `[↵ escolher]`/`[esc fechar]`, texto configurável por chamada) e, abaixo
  deles, uma legenda em `faint` com o comando equivalente (ex.
  `= :add-to road-trip`). Fecha por back do sistema, toque fora do painel,
  ou o chip `esc`; o campo de filtro só abre o teclado quando o picker tem
  um campo de texto. Usos: menu `⋯` de playlist, `+ nova playlist…`,
  `+ adicionar a…` (seção 6.3).
- **`Stepper`** (`[−] valor [+]`, alvos ≥44dp mesmo com a caixa desenhada
  menor; `ui/components/Stepper.kt`): toque = um passo, segurar = repete com
  leve aceleração, lado no limite em `faint`. Usado no modo `config` (§6.9).

## 6. Modos

### 6.1 `ishell` (home)

Mockups: [`01-ishell.png`](design/01-ishell.png) e, com as barras,
[`01c-ishell-bars.png`](design/01c-ishell-bars.png). Painel "agora": só o que
está acontecendo no momento, para não poluir a home com os outros modos. De
cima para baixo, cada painel com a altura do próprio conteúdo:

- **`now playing`**: capa de 80dp (chave `cover`), título, `artist`/`album`/
  `time`/`codec`/`queue` e, à direita, a logo em ASCII de 32 colunas (§9).
  A logo só usa o espaço que nenhum texto quer: com título longo ou tela
  estreita ela encolhe de 108 até 84dp e, abaixo disso, some — nunca corta
  nem empurra o texto. Tocar nela abre o `[sobre]` (eco `: about`, §6.9).
  Abaixo dos metadados, a faixa de swatches com os 8 tokens centrais do
  tema atual (`panel`, `border`, `dim`, `fg`, `accent`, `accent2`, `deep`,
  `selection`), estilo `neofetch`, desenhada a partir de `IshellTokens`;
  não é paleta extraída da capa.
- **`cava` | `queue`**, com no máximo 228dp, a altura do mockup. `queue` tem
  passado e futuro: as 2 últimas faixas ouvidas em `faint`, com há quanto
  tempo à direita (`12m`, `1h`, `3d`); a atual em `accent` com o
  `PlayingIndicator`, entre duas linhas tracejadas em `border`; as próximas;
  e, na última linha, `+N · mm:ss`: quantas **não** aparecem e quanto duram
  (só `+N` se a duração de alguma não for conhecida; `fim da fila` quando
  todas couberam). Faltando altura, saem primeiro as já ouvidas. Elas vêm
  do histórico de escuta e só os plays que contam (§6.8) entram. Tocar numa
  ouvida toca de novo: volta à entrada dela na fila ou, se não está mais lá,
  entra logo depois da atual. Tocar numa próxima pula para ela. Os dois
  ecoam o comando equivalente. As linhas têm uma linha de texto de altura,
  como no mockup — abaixo dos 48dp da seção 8, exceção deliberada.
- **`lyrics` | `monitor`**: `lyrics` mostra a linha atual no `lyrics_style`
  escolhido (§6.6), inteira (quebra se precisar e, se nem assim couber, fica
  menor) e centralizada, com as já
  cantadas acima em `faint` e as próximas abaixo em `fg` e `dim`, só as que
  cabem inteiras; sem letra, `sem letra` em `faint`; letra simples mostra as
  primeiras linhas em `dim`. Tocar abre o modo `6`. `monitor` resume o modo
  `7` (§6.7) em quatro linhas, só técnicas: `cpu`, `buf`, `jobs` e `out`
  (`speaker · ~82 ms`). É lido a 1 Hz, só com a home na tela, e não captura
  áudio. Tocar abre o modo `7`.
- **`playlist · git`**, na largura toda e só informativo. Linha 1:
  `* <branch>` em `accent` e, com mudança no worktree, `● +A −R` em `warn`
  seguido de `· autosave em Ns` (contagem regressiva) ou, com o autosave
  desligado, `· não commitado · :commit`, em `faint`. Linha 2: o último
  commit, `<hash> +A −R · <tempo> · N branches · M faixas`. Com a fila solta
  (§6.3) não há commit nem autosave: a linha 1 é
  `sem playlist · :branch <nome> para salvar`, em `dim`, ou, se ela foi
  editada, `não salvo` em `warn` e `· :branch <nome>` em `faint`; a linha 2,
  só as contagens. Tocar abre o modo `3` (eco `: 3`).

O resto da tela é wallpaper. A home só rola se a tela for baixa demais para
o `font` escolhido.

Em retrato com menos de 560dp de altura útil, a distância entre os painéis cai
para 8dp. O texto do painel `playlist · git` diminui até três tamanhos
antes de cortar, para o `:commit` caber inteiro.

**Paisagem**: duas colunas, `now playing` e `playlist · git` | os outros
quatro. Cabe sem rolar em 360dp de altura; para isso `now playing` perde a
faixa de swatches.

O cabeçalho de identidade (avatar, backup, `0:profile ↗`) é da 1.2, junto
com o modo `profile` ([`docs/roadmap.md`](roadmap.md)).

### 6.2 `player`

Mockups: [`02c-player-bars.png`](design/02c-player-bars.png) e [`02b-viz.png`](design/02b-viz.png).

O [`02-player.png`](design/02-player.png) é o desenho antigo. No novo, só a linha
`next` difere do app: o volume saiu dela.

**Sem paleta de cores extraída da capa** (a capa pixelada é decorativa, não
alimenta o tema da tela). Tudo centralizado e flutuando sobre o
`player_wallpaper` (§2, por padrão o `cava`), sem painel `cava` próprio. De cima para baixo:

- **Capa** em moldura de 2dp em `accent`, com até 80% da largura, linhas
  escuras por cima como numa TV antiga, `● now playing` interrompendo a borda
  de cima e a posição na fila (`1 / 14`) a de baixo. Arrastar para os lados
  troca de faixa, e o eco mostra também o gesto, com o comando em `ok`
  (`: next ← swipe na capa`); para cima ou para baixo, muda o volume.
- **Título** em `accent` negrito, `artista · álbum · ano` e
  `mp3 320k 44.1k · plays 9`, centralizados num fundo `panel`.
- **Progresso** em `■`, com os tempos nas pontas; tocar ou arrastar busca.
- **Botões** anterior, tocar/pausar e próxima, com ícones desenhados. O do
  meio é mais largo, em `accent`.
- **Linha `next`**: `next <faixa> · ⇄ off · ↻ all`. O volume fica na barra de
  abas.

Faltando altura, quem encolhe é a capa. Em paisagem ela vai para a esquerda e
todo o resto para a direita; cabe em 360dp de altura com o `font` padrão e,
com um maior, a coluna da direita rola em vez de cortar.

[`02b-viz.png`](design/02b-viz.png) é o visualizador em tela cheia (pelo
`⤢` do painel `cava` da home, ou `:viz full` em qualquer modo): cabeçalho com título/artista/tempo e alvo `↙` de volta; dentro do
painel, rótulo de estado (`viz · mirror · auto gain`) e faixa de frequência
(`30 Hz – 16 kHz · log`); seletor de estilo (`bars`, `blocks` — ícone
▁▃▅▇, barras desenhadas com caracteres de bloco Unicode (▁▂▃▄▅▆▇█), como o
`cava` em terminal —, `mirror` selecionado, `wave`); dica de rodapé
`rotate for landscape · ← → skip · ↕ sensitivity`.

### 6.3 `playlist`

Mockup: [`03-playlist.png`](design/03-playlist.png). Estilo `lazygit`, com os painéis numerados `[1]`–`[4]`:

- `[1]` cabeçalho: playlist atual (`daft-mix *`) e referência remota
  (`↓2 @ana/road-trip`).
- `[2]` **fila = working tree**: linhas com prefixo `+`/`-` para
  adicionado/removido (cor `ok`/`err`), contagem de diff no canto (`+2
  -1`), faixa tocando marcada com `PlayingIndicator` (seção 5.1, substitui
  o antigo `▶`). Abaixo da lista, **linha de ações** de uma só linha (ver
  [`03b-actions.png`](design/03b-actions.png)): `▶ tocar · ↑↓ mover · +
  adicionar a… · ✕ remover`, agindo sobre o item selecionado e ecoando,
  respectivamente, `:play`/`:mv up`/`:mv down`/`:add-to <alvo>`/`:rm`.
  `ScrollIndicator` (seção 5.1) na borda da lista quando ela excede a área
  visível.
- `[3]` **playlists = branches**: playlist atual marcada com `*`, contagem
  de faixas à direita; cabeçalho do painel com botão `[+ nova]` e `⋯` por
  linha (ver [`03d-playlist-menu.png`](design/03d-playlist-menu.png) e
  [`03e-new-playlist.png`](design/03e-new-playlist.png)):
  - **`⋯`** abre um `RofiPicker` titulado `<nome> · N faixas` com `abrir`
    (checkout), `renomear`, `duplicar`, `apagar`. `apagar` exige um
    segundo toque para confirmar ("toque de novo para apagar") e ecoa
    `:delete!`; o comando equivalente de cada ação aparece na legenda do
    picker.
  - **`[+ nova]`** abre um `RofiPicker` com duas opções — "criar a partir
    da fila" (ecoa `:branch <nome>`, pede o nome num segundo passo) ou
    "criar vazia" — seguidas de um campo de nome. Um nome duplicado mostra
    o erro `DuplicateName` na área de eco **sem fechar o picker**.
  - **`ScrollIndicator`** (seção 5.1) nesta e na coluna de commits `[4]`
    quando excedem a área visível.
- `[4]` **histórico = commits**: hash curto em `selection`, mensagem,
  tempo relativo.
- Painel contextual inferior, que muda com a seleção: no estado capturado
  pelo mockup, uma faixa está selecionada e o painel mostra **preview**
  (capa + metadados + `state: added, not committed`).
- Para seleção de **playlist** ou **commit** (não capturado em PNG, mas
  existente no canvas interativo), o painel vira **diff**: título
  `diff · <atual>..<selecionada>` para playlist, ou `commit <hash>` para
  commit; linhas `+ faixa` em `ok`, `− faixa` em `err`; uma linha final em
  `faint` com o contexto da seleção (`11 unchanged`, `merged from
  road-trip`, `playlist created`). Selecionar a própria playlist atual
  mostra `no changes vs itself`.
- **Alturas**: em retrato a fila fica com tudo o que os outros não usam, até
  o rodapé (uma fila curta para no último item); `playlists` e `commits`
  têm 19% da altura. O painel contextual só existe com algo selecionado e
  tem a altura do conteúdo, no máximo 40% (um diff maior rola dentro dele).
- **Salvamento automático por padrão**: com uma playlist ativa e o worktree
  sujo, o commit acontece sozinho, agrupando as mudanças — dispara após o
  `autosave_interval` do modo `C` (30s por padrão) sem novas edições, ao sair do modo `3`, ao trocar de playlist (antes do
  checkout) e quando o app vai para segundo plano; mensagem no formato
  automático do próprio core (`+N -M`). Uma rajada de edições gera um único
  commit; uma mudança que não deixa saldo (ex. adicionar e remover a mesma
  faixa antes do commit) não gera commit algum. Tocar da library com a fila
  suja também commita primeiro e só então desvincula a playlist — sem o eco
  `E37`. O timer também parte quando
  o app abre com mudanças pendentes e quando o `autosave` é ligado; desligado,
  nada é commitado sozinho, em nenhum desses momentos. `:w` (ou `:commit`)
  manual e o bloqueio `E37`/`E32` continuam existindo como modo
  opcional (`autosave = off` no modo `C`, seção 6.9).
- **Fila solta** (sem playlist em checkout): tocar da library desvincula a
  playlist, que fica no seu último commit. Mudanças feitas na fila solta nunca
  voltam para ela; só `:branch <nome>` as salva, numa playlist nova. A fila
  solta lembra, também entre aberturas do app, se foi **editada à mão**: faixa
  adicionada, removida ou movida. Tocar da library, pular, mudar de faixa e
  tocar de novo uma já ouvida (§6.1) não contam.
  - **Sem edição**: tocar outra coisa da library ou `:co <playlist>` troca a
    fila direto.
  - **Editada**: `E37: fila não salva — :branch <nome> salva, ! descarta`.
    Tocar de novo em até 5 s, ou `:co!`, descarta.
- `:checkout` é o mesmo que `:co`, como `:commit` é de `:w`.

### 6.4 `library`

Mockup: [`04-library.png`](design/04-library.png), atualizado em
[`04b-library-refb.png`](design/04b-library-refb.png). Estilo `ranger`:
colunas de navegação (breadcrumb `~/music/Daft Punk/
Discovery` no topo; coluna da esquerda = álbuns do artista atual, coluna da
direita = faixas do álbum selecionado). Seleção usa o token `selection`
(`#f5c26b`, texto `#0f1419`) — visto na faixa `Digital Love`. Faixa tocando
marcada com `PlayingIndicator` (seção 5.1) e título em `accent`, no lugar
do antigo `▶`. `ScrollIndicator` (seção 5.1) nas colunas de álbuns e
faixas quando excedem a área visível. Painel `preview` inferior com capa,
duração/codec, contagem e data de plays, status de identidade (`mbid ✓`) e
`[+ adicionar a…]` (abre o `RofiPicker` de "adicionar a…" descrito abaixo,
para a faixa em preview). Rodapé: `swipe → up a level · tap: open ·
hold: queue`.

As colunas têm a altura das próprias linhas, até o limite da tela, e o
`preview` só aparece com uma faixa selecionada. Em paisagem ele é a terceira
coluna, e a raiz lista os artistas em duas colunas, lidas da esquerda para a
direita.

**`+ adicionar a…`** (ver [`03c-add-to.png`](design/03c-add-to.png)),
alcançável da fila (modo `3`, linha de ações) e do preview da library
(modo `4`): `RofiPicker` com cabeçalho de contexto (capa + faixa) e opções
`fila (tocar depois)`, cada playlist existente (ativa marcada com `*`), e
`+ nova playlist…`. Escolher a fila ou a playlist ativa grava direto no
worktree (`QueueController.queueAddRecording`, já suportado); escolher
outra playlist ou "criar vazia" passa por `PlaylistOps`
(`queue/PlaylistOps.kt`), cuja única implementação hoje
(`UnsupportedPlaylistOps`) ecoa `requer ishell-core atualizado` — o
`ishell-core` atual não insere numa playlist que não está com checkout
feito, nem cria uma playlist vazia sem fonte, sem tocar o worktree ou o
checkout ativo; ver seção 12.

### 6.5 `podcast`

Mockup: [`05-podcast.png`](design/05-podcast.png). Abas de assinatura no topo (`[podcast A] 3`, `[podcast B] 1`, `[podcast
C]`, `...`), contagem = não lidos. Painel de episódios com legenda de
estado por glifo: `●` novo (`warn` — o mockup usa `selection`, mas é
estado de novidade, não de seleção; ver seção 2), `↓` salvo, `◐` iniciado,
`✓` concluído (`dim`, linha esmaecida). Painel de detalhe do episódio
selecionado: data, duração+tamanho, barra de progresso de download
(`warn`, mesmo motivo), velocidade de reprodução e toggle `skip silence`, link
`[show notes]`. Linha de ações (`play`/`queue`/velocidade). Eco mostra o
progresso de download ao vivo (`↓ ep.42 38% · 4.1 MB/s · eta 0:12`).

### 6.6 `lyrics`

Mockups: [`06-lyrics.png`](design/06-lyrics.png) (layout aprovado),
[`06a-lyrics-cursor.png`](design/06a-lyrics-cursor.png) (estilo `cursor`,
o padrão) e [`06b-lyrics-typewriter.png`](design/06b-lyrics-typewriter.png)
(estilo `typewriter`). Os PNGs usam fonte substituta e a linha de status
antiga (vale a da seção 4); os horários `1:010`, `1:014`… do `06-lyrics.png`
são erro do mockup — o certo é `1:10`, `1:14`. Toda letra nos mockups,
testes, fixtures e screenshots é inventada: **nunca letra real de música**.

Abre com `:6`, `:lyrics`, o `6` da barra de abas, o arraste circular
(entre `4` e a volta ao `1`) ou um toque no painel `lyrics` da home.

**Layout**, de cima para baixo (em paisagem, mini now playing e botões
empilhados à esquerda, a letra no resto):

- **Mini now playing**: capa, título em `accent`, `artista · 1:12 / 5:20`
  e `2 ↗`. Tocar em qualquer ponto abre o modo `2` (eco `: 2`).
- **Painel da letra** (borda `accent` de 2dp, como o painel principal do
  modo `C`): rótulo `lyrics · synced`, `lyrics · plain` ou só `lyrics` à
  esquerda; à direita, a origem e a granularidade — `lrc · linha`,
  `lrc · palavra`, `tag · linha`, `tag · palavra` ou `plain`.
  - **Sincronizada**: horário da linha à esquerda (`faint`, a da atual em
    `accent`), já cantadas em `faint`, a atual destacada (maior, negrito,
    estilo abaixo), as duas seguintes em `fg` e o resto em `dim`. A
    rolagem acompanha a linha atual perto do centro; se o usuário arrastar
    a lista, a rolagem automática pausa e volta suavemente 5 s depois de
    soltar. Tocar numa linha faz seek para ela (eco `: seek 1:12`, com o
    horário escrito na linha; o seek em si cai exatamente onde a linha
    vira atual com o offset aplicado). Linha sem texto (pausa
    instrumental) aparece como `·`.
  - **Simples** (sem horários): texto estático rolável em `fg`, rótulo
    `lyrics · plain`; os botões de offset ficam desabilitados (`faint`).
  - **Sem letra**: em `faint`, centralizado,
    `sem letra · coloque <nome-do-arquivo>.lrc ao lado do áudio` (com o
    nome real do arquivo); sem faixa, `sem letra · nada tocando`.
- **Offset**: `−100 ms` · `offset +N` · `+100 ms`. O do meio (fundo
  `surface`, borda `accent`) mostra o offset do usuário e, tocado, zera.
  Ecos: `: lyrics offset +100 → +120 ms`, `: lyrics offset -100 → +20 ms`,
  `: lyrics offset 0`.

**Fontes e prioridade** (só locais na 1.0, nada de rede):

1. **`.lrc` ao lado do áudio** — mesmo nome base, mesma pasta
   (`faixa.flac` → `faixa.lrc`, nome comparado sem diferenciar
   maiúsculas). Lido pela mesma permissão de pasta que a library já usa:
   numa pasta SAF, entre os filhos da pasta do áudio, pela concessão
   persistida do scanner; numa faixa do MediaStore, o caminho do arquivo
   é mapeado para a pasta SAF que o cobre, se houver. `READ_MEDIA_AUDIO`
   (API 33+) não dá acesso a arquivos de texto, então uma biblioteca só
   de MediaStore precisa da pasta adicionada uma vez com `:add-folder`
   para enxergar `.lrc`; em API ≤ 32 a leitura direta do arquivo também
   funciona. Arquivos acima de 512 KiB são ignorados. Todas as
   localizações da gravação são tentadas, a preferida primeiro. Abrir o
   modo 6 procura de novo, então um `.lrc` recém-colocado aparece.
2. **Embutida sincronizada** — ID3 `SYLT` (com tempo em ms; `SYLT` em
   quadros MPEG não é suportado). Se as entradas do `SYLT` são sílabas
   (quebras de linha no começo das entradas), viram palavras com tempo.
   Também conta como sincronizada uma tag de texto cujo conteúdo é um LRC
   (taggers costumam gravar o `.lrc` em `LYRICS`/`USLT`).
3. **Embutida simples** — ID3 `USLT`, Vorbis/FLAC/Opus `LYRICS` e
   `UNSYNCEDLYRICS`, MP4 `©lyr`.

As tags vêm da leitura que o player já faz: o `PlaybackService` pega as
entradas de letra do `Metadata` do formato de áudio selecionado no
ExoPlayer (Media3 guarda `USLT`/`SYLT` como `BinaryFrame`, `©lyr` como
`TextInformationFrame` `USLT` e os comentários Vorbis como `VorbisComment`)
e as entrega ao app no mesmo processo; o app decodifica
(`EmbeddedLyricsDecoder`). Nenhum arquivo é aberto duas vezes, nenhuma
biblioteca nova. Busca online (LRCLIB) fica para a 1.1
([`roadmap.md`](roadmap.md)).

**Parser LRC** (`LrcParser`, Kotlin puro, sem Android, documentado para
migrar ao `ishell-core` depois): `[mm:ss]`, `[mm:ss.x]`, `[mm:ss.xx]`,
`[mm:ss.xxx]` (também `:` antes da fração; minutos com até 3 dígitos);
várias marcas por linha (`[00:12.00][01:30.00]texto` vira uma linha por
marca, ordenadas de forma estável); `[offset:±ms]`; `[ar:]`, `[ti:]`,
`[al:]`, `[length:]` (outras tags `[xx:…]` ignoradas); tempo por palavra
do enhanced LRC (`<00:12.50>palavra`, texto antes da primeira marca começa
no tempo da linha, marca final sem texto fecha a última palavra; numa
linha com várias marcas, os tempos das palavras acompanham cada cópia);
linha com marca e sem texto vira pausa; CRLF/CR/LF; BOM UTF-8/UTF-16;
UTF-8 com fallback para Latin-1; linhas inválidas (`[00:75.00]`,
`[refrão]`, texto solto) ignoradas uma a uma, sem derrubar o arquivo. Um
`.lrc` sem nenhuma marca de tempo mas com texto vira letra simples.

**Linha atual e offset** (`LyricsTimeline`): uma linha é atual a partir de
`posição + offset ≥ horário` — offset positivo adianta a letra (mesma
convenção do `[offset:]` do LRC). Antes da primeira linha não há linha
atual; depois da última, fica a última; linhas com o mesmo horário: vale
a última delas no arquivo. O offset efetivo é o `[offset:]` do `.lrc`
**somado** ao do usuário. O do usuário é salvo **por gravação** (recording
id) no app, em `files/lyrics_offsets.tsv` (escrita atômica, como o
`config.toml`), nunca no `.lrc`; volta sozinho quando a faixa toca de
novo, vale para todas as cópias da mesma gravação e fica entre ±30 s.

**Estilo da linha atual** (`[look] lyrics_style`, seção 6.9):

- **`cursor`** (padrão, 06a): `> ` antes da linha atual em `accent`,
  negrito, com um `█` piscando no fim; as outras linhas recuadas pela
  largura do `> `.
- **`typewriter`** (06b): a linha atual preenche da esquerda para a direita,
  de `faint` para `accent`, acompanhando o tempo de cada palavra; o cursor
  vai na ponta do preenchimento como bloco invertido sobre o próximo
  caractere (assim a linha não se move enquanto preenche) e vira `█` no fim
  quando ela termina.
- **Fallback**: com `typewriter` e uma letra **sem** tempo por palavra, usa
  `cursor` automaticamente — nunca preenche por interpolação. O canto do
  painel diz `linha` ou `palavra`, então fica claro qual está valendo. Numa
  letra com tempo por palavra, uma linha que não tenha tempo por palavra
  também é desenhada como `cursor`.
- **Remover animações** (escala de animação do sistema 0): o `█` fica fixo
  e o `typewriter` preenche palavra por palavra, sem transição contínua; a
  rolagem automática pula em vez de deslizar.

O preenchimento contínuo do `typewriter` só roda quadro a quadro enquanto
a faixa toca e o estilo está ativo; parado (ou com `cursor`), o app só
recompõe nas atualizações normais de posição.

**Comandos** (toque e comando digitado ecoam o mesmo texto):

| Comando | Efeito |
|---|---|
| `:6`, `:lyrics` | abre o modo `6` |
| `:lyrics offset +N` / `-N` | soma `N` ms ao offset do usuário (eco `: lyrics offset +100 → +120 ms`) |
| `:lyrics offset N` | define o offset (`0` zera; eco `: lyrics offset 0`) |
| `:seek m:ss` | seek; tocar numa linha ecoa o mesmo |

Sem letra sincronizada, `:lyrics offset` ecoa em `warn`
`: lyrics offset +100 · sem letra sincronizada` e não muda nada.

### 6.7 `monitor`

Mockup: [`07-monitor.png`](design/07-monitor.png). Visual do monitor
inspirado no btop (gráficos braille e medidores de blocos); nenhum código,
fonte ou imagem dele está aqui. Resolve o primeiro gap de
`docs/roadmap.md`. Abre com o `7` da barra de abas (entre o `6` e o `8`,
dentro do swipe ← →), `:7`, `:monitor` ou pelo painel `monitor` da home. Ao
entrar, o eco conta os jobs: `: jobs · 1 run · 3 done` (com `· 1 wait` no
meio só quando algum espera). É a mesma contagem do painel `jobs`, e os
dois mudam juntos até outro eco tomar o lugar.

Regra geral: só aparece o que o app sabe de verdade. O que não dá para
saber vira `—`; nada é consultado na rede e nada é lido por API escondida.

Painéis como os do `stats` (cantos retos, 1px `border`, fundo `panel`), a
6dp um do outro, com o rótulo em `faint` 10sp e as chaves em `accent`
negrito. De cima para baixo:

- **`audio · 30s`**: os picos dos últimos 30 s, espelhados em volta do
  centro, numa grade de pontos (células de 2×4, como braille) **desenhada**
  — nunca caracteres braille, que a fonte pode não ter. A cor muda com a
  distância do centro: `deep` → `accent2` → `accent` → `ok` (em 25%, 50% e
  70% da meia altura). É o painel que cresce: ocupa a sobra da tela. No
  canto, o `fmt` da faixa; embaixo, `−30s · −15s · now`. Enquanto os 30 s
  não enchem, a parte sem dado mostra uma linha de base pontilhada em
  `faint` no centro. Pausado, o gráfico
  para onde estava.
- **`levels`**: RMS de cada canal nos últimos 300 ms, de −60 a 0 dB, em
  `■`: `ok` até 60%, `warn` até 85%, `err` acima. No canto, `rms` dos dois
  canais e `peak` (a maior amostra), na mesma janela. Sem áudio passando,
  tudo apagado e `—`.
- **`track · <título>`**: `codec` e `fmt` vêm do `Format` do Media3.
  `cbr`/`vbr` só aparecem quando o primeiro quadro do MP3 diz (`Info` ou
  `Xing`/`VBRI`). `rate` é o bitrate do `Format` em kbps (`320k`); sem ele
  (FLAC, por exemplo), é a média tamanho × 8 ÷ duração, com `~`. Os bits
  (`16b`) só quando o formato informa — MP3 e afins não têm. `mbid` e
  `acoustid` dizem se o **arquivo** traz o identificador: `✓ tag` em `ok`,
  ou `—`. A busca online no AcoustID fica para a 1.1.
- **`output`**: `media3→track→<rota>`, com a rota real
  (`AudioTrack.getRoutedDevice()`): `speaker`, `wired`, `bt`, `usb`; outra
  qualquer é `—`.
  - `latency ~82 ms` é a distância entre o quadro que o mixer já consumiu
    (`playbackHeadPosition`) e o que está saindo no alto-falante
    (`AudioTrack.getTimestamp()`), as duas APIs públicas. Cobre mixer, HAL e
    aparelho, e não o buffer do próprio Media3. Não é a estimativa que o
    visualizador compensa (seção 7). Sem timestamp válido, `latency —`.
  - `buffer ■■■■■□□□ 32s` é o que está carregado **à frente** da posição
    (`bufferedPosition − currentPosition`), com os 8 `■` relativos ao alvo
    do Media3 para arquivo local (50 s). Cair é normal: o Media3 carrega
    até o alvo e só volta a carregar quando está quase no fim.
  - `cpu` é o uso do processo do app dividido pelo número de núcleos, com
    os últimos 12 s em pontos, na escala de 10, 25, 50 ou 100% (a primeira
    em que tudo cabe).
  - `bat` é a queda da bateria do **aparelho** em %/h (Android não dá a de
    um app só). Aparece depois de 5 minutos de amostras, somando só o
    tempo com o modo `7` ou a home na tela; antes disso, ou se o medidor
    não se moveu, `bat —`.
    Carregando, `bat +`.
- **`jobs`** (borda `accent` de 2dp): os trabalhos em segundo plano que o
  app tem mesmo: `library scan`, `lyrics load`, `playlist autosave`,
  `history checkpoint` e `history record`. `id` é um número sequencial.
  Ordem: `run`, `wait`, `done`, o mais novo primeiro; de cada tipo fica só
  o último terminado. `run` em `ok`, `wait` em **`warn`** (nunca no amarelo
  de `selection`, seção 2) e `done` em `dim`. A barra de 6 células segue a
  porcentagem: `ok` rodando, `deep` terminado, pontinhos `faint` esperando.
  As linhas têm a altura de lista da seção 8 (44dp), não os 32dp do mockup,
  porque são alvo de toque. Embaixo, os totais: `1 run · 1 wait · 5`.
  - `hold :kill`: segurar uma linha equivale a `:kill <n>`. Só o
    `library scan` pode ser parado (eco `: kill 3`; a linha vira `done` com
    a porcentagem a que chegou, e o que já entrou na biblioteca fica). Os
    outros respondem `: job 4 não pode ser parado`, em `warn`, porque
    interrompê-los perderia dados ou não economizaria nada.

`audio` e `levels` usam a mesma captura de PCM do visualizador (seção 7),
sem permissão nova, mas não dependem dele: funcionam com `viz off`. A
captura só roda com o modo `7` na tela, a 10 Hz; o resto é lido a 1 Hz, e
fora da tela tudo para.

**Paisagem**: duas colunas que cabem sem rolar em 360dp de altura: `audio`
sobre `jobs` | `levels` sobre `track` e `output`. `jobs` tem linhas de 24dp,
sem a linha de totais (o eco já diz), e rola dentro do próprio painel quando
passa de 45% da altura.
Em retrato, se faltar altura para `audio` ter 120dp, a tela toda rola.

### 6.8 `stats`

Mockup: [`08-stats.png`](design/08-stats.png) (vale a barra de abas
atual, seção 4, não a do PNG). Resolve o segundo gap de
`docs/roadmap.md`. Abre com o `8` da barra de abas (que fica entre o `6`
e o `c` e entra no swipe ← →), `:8` ou `:stats`. Ao entrar, o eco resume
o dia: `: 31 plays today · 2h14 · streak 6d`.

De cima para baixo, como no mockup:

- **Período**: `week` (últimos 7 dias locais, hoje incluído), `month`
  (últimos 30), `<ano>` (o ano civil atual; o rótulo é o próprio ano e
  vira sozinho na virada) e `all` (todo o histórico). O ativo tem borda
  `accent` de 2dp sobre um leve tom de `accent`; o padrão é o ano. Tocar
  ecoa `: stats month` etc. O período muda `totals` (menos o `trend`),
  `top`, `by hour`, `playlists · git` e `mais puladas` — não o mapa de
  calor — e fica guardado na sessão (rotação e morte do processo), não no
  `config.toml`.
- **`totals`**: `time` (tempo bruto do período: `412h`; abaixo de 1h,
  `42m`), `plays` (só os que contam, com a média por dia: `6830 · 19/d`),
  `streak` (`6d · best 41`, sempre da história inteira) e `new` (`1104
  tracks`: gravações cujo primeiro play contado caiu no período).
  - A média divide pelos dias do período que já passaram; em `all`, desde
    o primeiro dia com play. Menos de meio play por dia é `<1/d`.
  - `trend`: o tempo ouvido em cada uma das últimas 26 semanas, as mesmas
    colunas do mapa de calor (a última é a semana atual, parcial), em
    `accent2`. Uma célula de 2×4 pontos por semana, desenhada, relativa à
    semana com mais tempo; semana sem nada é só a base em `border`.
  - No canto, o tempo contra o período anterior equivalente: `vs 7d
    antes`, `vs 30d antes` ou `vs 2025`, com `▲ 18%` em `ok` ou `▼ 35%` em
    `warn` (0% sem seta). O ano compara com o ano anterior **até a mesma
    data**. Em `all`, ou sem dado no período anterior, não aparece nada.
- **`listening · last 26 weeks`** (borda `accent`): 7 linhas (dias) × 26
  colunas (semanas; 52 em paisagem), a coluna da direita é a semana atual,
  o primeiro dia da semana segue o locale do aparelho e os dias futuros
  da semana atual ficam vazios. Não muda com o período. A cor vem do
  tempo ouvido no dia (`listening_ms`, tempo bruto): `surface` sem nada, e
  3 níveis relativos ao maior dia da janela visível (cada um, um terço
  dele) — `deepDark`, `deep` e `accent`. Ao lado, os dias das linhas 2, 4
  e 6 (`seg qua sex` em pt-BR); embaixo, cada mês no dia 1º dele e, na
  linha seguinte, à direita, a legenda `menos ■■■■ mais`. Tocar num dia
  ecoa `: 12 dez · 1h40 · 23 plays`. Nomes de dia e mês seguem o locale do
  aparelho (abreviados, minúsculos, sem ponto); a legenda é em português
  ou, nos outros idiomas, `less`/`more`.
- **`top · artists albums tracks`**: o ativo em `fg`, os outros em
  `faint`. 5 linhas com um medidor `■` relativo à primeira, que é
  `accent`; as outras são `deep`; a contagem em `dim`. Tocar no título
  alterna `artists → albums → tracks` e ecoa `: stats top albums`. Tocar
  numa linha abre o artista ou o álbum na library (uma faixa abre o álbum
  dela com a faixa focada) e ecoa o caminho que a library mostra no topo
  (`: ~/music/Artista/Álbum`). Plays de arquivos que saíram da biblioteca
  aparecem pelos tags gravados no play, mas não abrem nada: ecoam
  `: arquivo não está mais na biblioteca` em `warn`.
- **`by hour`**: 24 barras sólidas com o **tempo ouvido** por hora local
  de início (`0h 6h 12h 18h 23h` embaixo), em gradiente de `deep` para
  `accent2`, ou para `accent` nas horas acima de ⅔ da maior; abaixo de ⅓,
  só `deep`; hora sem nada é um traço `surface`. No canto, `pico 22h`, a
  hora da barra mais alta. Tocar numa barra ecoa `: 22h · 41 plays ·
  2h10`. É o painel que ocupa a sobra da tela.
- **`playlists · git`**: `commit` e `branch` (playlists criadas) com
  medidores `■` relativos ao maior dos dois, e `diff +A −R faixas`, com
  `+` em `ok` e `−` em `err`. O core também conta merges, que não aparecem:
  ainda não há como fazer um.
- **`mais puladas`**: até 4 faixas que o usuário pulou 2 vezes ou mais
  antes de contarem como play, com uma barra de pontos relativa à primeira
  e `×14` em `warn`. Tocar abre na library, como o `top`. Sem nenhuma,
  `nada pulado` em `faint`.

**Which graph to use** (across the whole app):

| Language | Used for | Examples |
|---|---|---|
| Braille | signals that change over time | audio, cpu, trend |
| Solid bars | static distributions with an axis | by hour |
| ■ meters | quantities | levels, buffer, top, git, progress, volume |
| ishell language | music | cava, pixel cover, lists |

btop elements belong to metric modes; music modes stay with the ishell language.

**Paisagem**: duas colunas que cabem sem rolar em 360dp de altura: os
períodos, o mapa de 52 semanas e `totals` | `top` e `by hour` lado a lado,
sobre `playlists · git` e `mais puladas`. As nove linhas da direita dividem
a altura (de uma linha de texto até os 24dp do retrato), o texto fica um
tamanho menor, a legenda do mapa sobe para o canto do painel, `by hour` fica
sem o `23h` e os botões de período têm ~38dp numa tela de 360dp, 44 nas mais
altas. Só rola se o `font` for grande demais para a tela. Em retrato, rola
quando `by hour` ficaria com menos de 130dp.

**Estados**: sem histórico, os painéis aparecem vazios no mesmo layout
e o eco diz `: toque play — o histórico começa aqui`. Com `history = off`
mostra o que já existe e o eco avisa, em `warn`,
`: histórico desligado · :set history=on`. O fundo é o `wallpaper`
do config, como em qualquer modo fora do `player`.

**Dados**: as consultas do core (`summary`, `new_recordings`,
`listening_streak`, `plays_by_day`, `plays_by_hour`, `top_*`,
`most_skipped`, `playlist_activity`) rodam fora da main thread, só com o
modo na tela: ao entrar, ao trocar de período e quando um play é gravado
ou a playlist muda com o modo aberto. Uma troca rápida de período
cancela a carga anterior. O offset UTC do aparelho é lido uma vez por
carga e vai para todas as consultas dela (intervalos, mapa, horas,
sequência, hoje), para todas concordarem sobre onde um dia começa.

**Comandos** (toque e comando digitado ecoam o mesmo texto):

| Comando | Efeito |
|---|---|
| `:8`, `:stats` | abre o modo `8` |
| `:stats week` / `month` / `year` / `all` | abre o modo `8` nesse período |
| `:stats top artists` / `albums` / `tracks` | abre o modo `8` com esse `top` |

Erros em `err`: `E474: Invalid argument: stats fortnight` (período ou
`top` desconhecido, argumento a mais) e `E471: Argument required: stats
top`.

**Histórico de escuta** (base do `stats`). Local e privado: fica no banco do `ishell-core` no aparelho, nada
sai dele. O core guarda cada evento bruto e decide na leitura se ele
conta:

- **Regra de contagem**: *tempo é sempre bruto* — todo `played_ms`,
  pulos incluídos, entra nos totais de tempo; *contagens seguem
  `counts_as_play`* — um play conta se a faixa tem ≥ 30 s e foi ouvida
  pelo menos metade dela ou 4 min. Faixa < 30 s é gravada mas nunca
  conta. Mudar a regra é código no core, sem migrar dado, e vale para o
  histórico inteiro.
- **O que o tracker grava e quando** (`PlayTracker`, no `PlaybackService`,
  não na UI — vale com o app em segundo plano): uma sessão por faixa,
  aberta quando ela *começa a tocar* (`started_at`; carregada e nunca
  tocada não grava nada). `played_ms` é o tempo em que o áudio estava de
  fato tocando (relógio monotônico): pausa e buffering não contam, seek
  para frente não conta o trecho pulado, voltar e reouvir conta. A sessão
  termina com `end_reason`: `completed` (a faixa tocou até o fim, também a
  última da fila; com `repeat one` cada volta completa é um play separado), `skipped` (só
  quando o usuário pula: próxima, anterior ou outra faixa escolhida; é o
  que alimenta o `mais puladas`), `stopped` (interrompida: stop, fila limpa,
  a faixa atual removida da fila, checkout de outra playlist, serviço
  encerrado, app morto), `error` (erro do player). `context_playlist_id` é a playlist em checkout
  quando a sessão abriu. Uma reconstrução da fila que mantém a mesma
  entrada tocando não divide a sessão.
- **Gravação**: `record_play` fora da main thread, numa fila única e
  ordenada (`PlayHistoryRecorder`); falha vira eco em `warn`, nunca crash.
  Faixas que o core não conhece (não indexadas) não geram play.
- **Checkpoint**: a cada ~30 s a sessão em andamento é gravada em
  `files/play-checkpoint.txt` (escrita atômica). Ao abrir o app, um
  checkpoint pendente (o app morreu no meio da faixa) é gravado como
  `stopped` com o `played_ms` e a hora do checkpoint, e o arquivo é
  apagado. Com `history = off` não há checkpoint, e um pendente é
  descartado.
- **Onde aparece**: o próprio modo `8` (acima), o preview da library
  (`plays 9 · last 2d`; `plays 0 · nunca` sem play contado — seção 6.4)
  e o painel `track` do player (`1 / 14 · plays 14` — seção 6.2). Todos
  contam só plays que contam e se atualizam ao terminar um play, sem
  reabrir a tela.

### 6.9 `config` (`C`, scratchpad)

Mockups: [`c1-config.png`](design/c1-config.png) (tela),
[`c4-config-reset.png`](design/c4-config-reset.png) (restaurar padrões),
[`c5-config-about.png`](design/c5-config-about.png) (`[sobre]`, lá no topo só
para destaque: no app é a última seção);
[`c2-config-theme.png`](design/c2-config-theme.png) e
[`c3-config-viz.png`](design/c3-config-viz.png) são da etapa C2. Os PNGs
usam fonte substituta e a linha de status antiga; vale o layout e as
cores, e as barras como descritas nas seções 3 e 4. O
[`09-config.png`](design/09-config.png) original (painéis `theme`/`look`,
`layout`, `ansi`, `image`, sub-telas) continua como direção de longo prazo,
não como escopo da 1.0.

Abre com `:c`, `:config` ou o `c` da barra de abas. É uma lista no estilo
de um `config.toml`: cabeçalho com o caminho do arquivo e o estado de
gravação, e as seções `[look]`, `[playlist]`, `[history]`, `[lock]` e `[sobre]` num painel com
borda `accent` (`ScrollIndicator` se rolar). Cada linha é `chave = valor`:

- **escolha** (`valor ›`): a linha inteira é tocável e abre um
  `RofiPicker` com as opções, a atual marcada com `●` (o campo de filtro
  não pede foco sozinho, então o teclado não abre);
- **número**: `Stepper` `[−] valor [+]`, o lado no limite em `faint`;
- **booleano**: `on`/`off` inline, o lado ativo em `accent`.

| Seção | Chave | Valores | Padrão |
|---|---|---|---|
| `[look]` | `theme` | `ishell` / `tokyonight` / `gruvbox` / `catppuccin` / `nord` / `dracula` / `matrix` / `discovery` | `ishell` |
| `[look]` | `density` | `comfortable` / `compact` | `comfortable` |
| `[look]` | `viz` | `bars` / `blocks` / `mirror` / `wave` / `off` | `bars` |
| `[look]` | `cover` | `pixel` / `full` | `pixel` |
| `[look]` | `wallpaper` | `cava` / `mountains` / `system` / `image` / `none`, em todos os modos menos o `player` (§2) | `mountains` |
| `[look]` | `player_wallpaper` | `cava` / `mountains` / `system` / `image` / `none`, só no `player` (§2) | `cava` |
| `[look]` | `wallpaper_dim` | 0–90% (passo 10), quanto `system` e `image` escurecem (§2) | 40% |
| `[look]` | `lyrics_style` | `cursor` / `typewriter` | `cursor` |
| `[look]` | `font` | 11–17 (passo 1), tamanho base do texto em sp | 13 |
| `[look]` | `panes` | 60–100% (passo 5), opacidade do fundo dos painéis | 80% |
| `[look]` | `fullscreen` | `on` / `off`, esconde a barra de status do sistema (um arraste do topo a traz de volta por um instante) | `on` |
| `[playlist]` | `autosave` | `on` / `off` | `on` |
| `[playlist]` | `autosave_interval` | 10–120s (passo 10), espera do autosave | 30s |
| `[history]` | `history` | `on` / `off`, grava o histórico de escuta | `on` |
| `[lock]` | `lock_on_screen_off` | `on` / `off`, trava o toque ao apagar a tela (§3.2) | `off` |
| `[profile]` | `nick` | uma palavra de até 16 caracteres, ou vazio; só por `:set`, sem linha na tela | vazio |

**Picker de tema** ([`c2-config-theme.png`](design/c2-config-theme.png)):
cada linha é o nome e uma faixa com a paleta do tema, `●` no atual.
Mover a seleção (↑/↓/tab, ou digitando no filtro) aplica uma
**prévia ao vivo** no app inteiro, barras do sistema incluídas, sem
gravar; `↵` ou toque numa linha confirma, grava e ecoa
`: set theme=<nome>`; `esc`, toque fora ou voltar desfaz a prévia. A
linha `theme` mostra a faixa do tema atual ao lado do valor.

**Picker de viz** ([`c3-config-viz.png`](design/c3-config-viz.png)): nome e
uma miniatura estática do estilo (`off` sem miniatura), `●` no atual;
confirmar ecoa `: set viz=<nome>`.

**Picker de `lyrics_style`**: nome e uma amostra estática do estilo
(`> linha█` para `cursor`, meio preenchida para `typewriter`), `●` no
atual; confirmar ecoa `: set lyrics_style=<nome>` (§6.6).

**`[history]`** (privacidade do histórico de escuta, seção 6.8):
`history = on|off` — `off` para de gravar (e de fazer checkpoint), não
apaga nada; ecoa `: set history=off`. Abaixo, `✕ apagar histórico` em
`err` abre o mesmo `RofiPicker` de confirmação em dois toques do
restaurar, já armado, com `playlists, biblioteca e config não são
apagados`; o segundo toque (`✕ toque de novo para apagar` ou `↵ apagar`)
chama `delete_all_history` (todos os plays, contados ou não) e ecoa
`: history clear`. `:history clear` digitado abre a mesma confirmação.

**`[sobre]`** ([`c5-config-about.png`](design/c5-config-about.png)), estilo
`neofetch`: a logo em ASCII de 40 colunas à esquerda (§9) e, à direita,
`ishell@android`, um traço, e `version`, `core` (o hash curto do
`ishell-core` embutido), `os`, `theme`, `font`, `library`, `plays` (os que
contam, do histórico inteiro) e `license`, com as chaves em `accent`
negrito; embaixo, sete cores do tema, o repositório e `:sponsor · apoiar o
projeto` (só o texto: o comando ainda não existe). Se sobrarem menos de 96dp
ao lado do texto, a logo vai para cima dele. `:about` abre o config já
posicionado aqui. Depois dela vem só o botão `✕ restaurar padrões` em `err`.

**O que cada chave faz no app inteiro:**

- `density = compact`: linhas de lista com 36dp (44dp em `comfortable`) e
  metade dos espaços entre/dentro dos painéis. Botões, `Stepper`, o `on`/`off`,
  as linhas do `RofiPicker` e os números da barra de abas mantêm área de
  toque ≥44dp nas duas densidades; as barras não encolhem.
- `font`: todo texto do app escala proporcionalmente a partir dele (o que
  foi desenhado em 12sp com `font = 13` vira ~15,7sp com `font = 17`).
  Continua em sp, então a escala de fonte do sistema se soma a isso.
- `cover`: todos os lugares que mostram capa (home, player, library,
  preview da fila, cabeçalho do `+ adicionar a…`). `pixel` é o filtro de
  16×16; `full` é a arte sem filtro, recortada ao centro. Sem arte
  embutida, as duas mostram o mesmo placeholder.
- `wallpaper`, `player_wallpaper`: atrás da área dos modos, nunca atrás das
  barras. Um `config.toml` anterior às duas chaves mantém o `wallpaper` que
  tinha, e o `player` ganha o `cava`.
- `lyrics_style`: a linha atual do modo `6` e do painel `lyrics` da home
  (§6.6), com fallback para `cursor` em letra sem tempo por palavra.
- `panes`: alfa do token `panel`; o resto do tema não muda.
- `autosave`/`autosave_interval`: seção 6.3. O intervalo é lido a cada novo timer,
  então uma mudança vale a partir da próxima edição.

**Salvar na hora** (sem `:w`): toda mudança é aplicada na hora e gravada em
seguida; o cabeçalho mostra `salvo` em `ok`, ou `erro ao salvar` em `err`
se a escrita falhar (a mudança continua valendo até fechar o app, e a
próxima mudança tenta gravar de novo). Cada mudança ecoa o comando
equivalente: `: set density=compact`, `: set font=14`, `: set autosave=off`.

**Comandos** (o toque e o comando digitado ecoam o mesmo texto):

| Comando | Efeito |
|---|---|
| `:c`, `:config` | abre o modo `C` |
| `:about` | abre o modo `C` já no `[sobre]` |
| `:theme`, `:viz` | abrem o picker da chave |
| `:theme nome`, `:viz nome` | atalhos de `:set theme=nome` / `:set viz=nome` |
| `:viz full` | abre o visualizador em tela cheia, sem trocar de modo (§5) |
| `:set chave=valor` | muda e grava; `panes`/`autosave_interval` aceitam `80%`/`60s`, `autosave` aceita `on`/`off`/`true`/`false` |
| `:set nick=2gab` | o nome na modeline; `:set nick=` apaga |
| `:lock`, `:unlock` | trava e destrava o toque (§3.2) |
| `:messages` | lista os arquivos que não puderam ser lidos (§3) |
| `:wallpaper pick` | escolhe a imagem de `wallpaper = image` (§2) |
| `:help` | lista os comandos |
| `:set chave?` (ou `:set chave`) | mostra `: chave=valor` na área de eco, sem mudar nada |
| `:set all&` | pede a mesma confirmação do botão e então restaura os padrões |
| `:history clear` | pede a confirmação de `✕ apagar histórico` e então apaga o histórico de escuta |

Erros em `err` na área de eco, no estilo do vim: `E518: Unknown option:
chave` e `E474: Invalid argument: chave=valor` (valor fora da lista, fora
do intervalo ou fora do passo, ex. `panes=82`).

**Restaurar padrões** ([`c4-config-reset.png`](design/c4-config-reset.png)):
dois toques. O primeiro (o botão, ou `:set all&`) abre a confirmação já
armada, com `playlists, histórico e biblioteca não são apagados`; o segundo
(`✕ toque de novo para restaurar` ou `↵ restaurar`) restaura, `theme` e
`viz` incluídos (`ishell` e `bars`). Volta ao
padrão só o que está no `config.toml` (`history` volta a `on`) — playlists,
histórico de commits, histórico de escuta e biblioteca vivem no banco do
`ishell-core` e não são tocados; chaves que o
app não conhece também são mantidas no arquivo.

**Onde e como o config é salvo**: `config.toml` em `filesDir` do app
(`/data/data/com.ishell.app/files/config.toml`, mostrado como
`files/config.toml`), fora de armazenamento externo. Subconjunto simples de
TOML (seções, `chave = "texto"`/inteiro/`true`/`false`, comentários `#`),
sem dependência externa. `schema_version = 1` na raiz. A escrita é atômica
(arquivo temporário no mesmo diretório, `fsync`, `rename` por cima). Chaves
e seções desconhecidas são preservadas em toda gravação (comentários não).
Um `schema_version` maior que o do app é lido no que dá, com aviso, e nunca
rebaixado. Arquivo ilegível ou corrompido: o app abre com os padrões,
mostra um aviso em `warn` na área de eco, guarda uma cópia em
`config.toml.corrupt` e só sobrescreve o arquivo na primeira mudança (o
cabeçalho mostra `padrões` em `warn` até lá); nunca trava. Um valor
inválido numa chave conhecida vira o padrão daquela chave, com aviso. Na
primeira execução com `config.toml`, o `autosave` antigo (SharedPreferences)
é migrado. A chave `[playlist] intervalo`, nome usado antes de
`autosave_interval`, é migrada ao abrir: o valor é lido, o arquivo é
regravado na hora com `autosave_interval` e a chave antiga sai (se as duas
existirem, vale `autosave_interval`).

## 7. Visualizador

Painel reutilizável (aparece no modo `1` e em tela cheia, pelo `⤢` dele ou por
`:viz full` em qualquer modo — não tem estado próprio por modo).
Estilo `cava`:

- Bandas logarítmicas, faixa de frequência `30 Hz – 16 kHz` (rótulo visto
  em [`02b-viz.png`](design/02b-viz.png)).
- Quatro estilos de render: `bars`, `blocks` (barras desenhadas com
  caracteres de bloco Unicode ▁▂▃▄▅▆▇█, como o `cava` em terminal),
  `mirror`, `wave`, mais `off`. A chave `viz` (§6.9) vale ao mesmo tempo
  para o `cava` da home, do player e da tela cheia.
- `off`: o painel mostra só `viz off` em `faint` e a captura para de
  verdade — o `VisualizerGate` desliga a captura de PCM e a FFT
  (`VisualizerDisplay.enabled = false`), o ring buffer é esvaziado e nada
  assina o fluxo de barras; volta sozinho ao escolher outro estilo.
- Com "remover animações" ligado no sistema, o painel desenha um espectro
  estático no estilo escolhido e não assina o fluxo (sem captura).
- Ganho automático (`auto gain`).
- Gravidade/queda suave (decay visível na diferença de altura entre barras
  vizinhas nos mockups, sem corte abrupto).
- Compensação da latência de saída, sincronizado com o que se ouve (é uma
  estimativa fixa do aparelho; a `latency` do modo `7`, §6.7, é medida e
  não é a mesma conta).
- Processa PCM só enquanto está visível na tela, por bateria
  ([ADR 0005](adr/0005-defaults.md)).

## 8. Densidade e acessibilidade

- **Densidade**: `comfortable` padrão (texto 13sp, linhas ≥44dp), `compact`
  opcional (linhas de lista 36dp, espaços pela metade) — ambos escolhidos no
  modo `C` (seção 6.9), assim como o tamanho base da fonte
  ([ADR 0005](adr/0005-defaults.md)).
- **Alvos de toque**: ≥48dp sempre, mesmo quando a linha visual em modo
  `compact` é menor que isso — a área de toque extrapola a altura visível
  da linha (nos botões de período de `stats` em paisagem, por exemplo).
- **Contraste (WCAG AA)**, calculado dos tokens da seção 2 sobre `panel`
  (`#0f1419`):

  | Par | Contraste | AA texto normal (4.5:1) | AA texto grande (3:1) |
  |---|---|---|---|
  | `fg` sobre `panel` | 14.2:1 | ✅ | ✅ |
  | `dim` sobre `panel` | 6.5:1 | ✅ | ✅ |
  | `faint` sobre `panel` | 3.4:1 | ❌ | ✅ |
  | `accent`/`accent2` sobre `panel` | ~9.9–10.2:1 | ✅ | ✅ |
  | `ok`/`warn`/`err` sobre `panel` | 8.2–13.2:1 | ✅ | ✅ |
  | texto `#0f1419` sobre `selection` | 11.3:1 | ✅ | ✅ |

  **`faint` não passa AA para texto normal** — uso permitido só em texto
  grande (≥18pt, ou ≥14pt bold) ou em elementos puramente decorativos
  (pontuação de separador, como os pontinhos tênues vistos entre linhas
  nos mockups), nunca em texto de corpo ou rótulo lido como informação.
- **Fonte do sistema**: tamanhos em `sp`, nunca `dp`, para respeitar a
  escala de fonte do usuário (conferido em 1.0, 1.3 e 2.0, a partir de
  360×640dp). Nada é cortado sem `…`: o que não cabe some inteiro, do menos
  importante para o mais importante (`FirstThatFits`). Na modeline somem, nessa
  ordem, o usuário, o contexto, o ícone de reprodução e a playlist; na barra de
  abas, a bateria, o número do volume e o relógio. Painéis lado a lado (`track`
  e `output`, `playlists · git` e `mais puladas`) passam a ficar um sob o outro,
  e a library em retrato mostra só a coluna atual.
- **TalkBack**: todo painel e controle leva `contentDescription`
  (rótulo do painel + resumo do conteúdo, ex. "now playing, One More Time,
  Daft Punk, 1:12 de 5:20"); o eco de gesto na área de comando também é
  anunciado (ex. um swipe que ecoa `: next` anuncia "próxima faixa", não o
  texto cru do comando).

## 9. Logo e ícone

Fonte: [`docs/design/brand/`](design/brand/) — `ishell_icon_1024.png` (com
fundo) e `ishell_mark_1024.png` (só a marca: espiral de concha + três ondas,
fundo transparente). `scripts/gen-launcher-icon.sh` gera dela todos os PNGs
do app.

- **Ícone adaptativo**: `foreground` é a marca **inteira** (a espiral e as
  três ondas) num círculo de 62dp, dentro da zona segura de 66dp do quadro
  de 108dp; `background` é o `bg` do tema `ishell` (`#0a0f14`).
- **Versão monocromática** (ícones temáticos, Android 13+): a mesma
  silhueta numa cor só e opaca; as ondas não dependem de transparência.
- **Em ASCII**: `assets/ascii/ishell-small.txt` (32 colunas, home) e
  `ishell-large.txt` (40, `[sobre]`), feitos por `tools/ascii-logo/convert.py`.
  Marcadores `{1}`–`{4}` antes de cada trecho dizem a cor, sempre do tema
  atual: `accent` (espiral) e `accent2` a 100, 80 e 60% (ondas). É desenho,
  não texto: escala com a largura, não com o `font`, e o TalkBack ignora.
- **Licença**: a marca não é GPL. Os PNGs, o mark e os `.txt` levam
  `LicenseRef-ishell-trademark` (padrão REUSE: arquivo `.license` ao lado
  ou, em `res/`, onde o Android não o aceita, o `REUSE.toml`), e
  `scripts/check-spdx.sh` exige a marcação.

## 10. Fora da 1.0

Sem design aprovado no estilo final — só o escopo e a versão, de
[`docs/vision.md`](vision.md) e [`docs/roadmap.md`](roadmap.md):

- **`0` profile** (1.2): modo de identidade/conta — chave Ed25519 mestre e
  por dispositivo, backup por frase de recuperação, sync/streaming
  celular↔desktop.
- **circle** (2.0; precisa de outra tecla, porque o `9` é o radio): círculo social temporário por proximidade —
  fastdream, scrobbling descentralizado.
- **`J` jam** (2.x, efêmero): sincronização de controle (não áudio) entre
  participantes — ver [ADR 0004](adr/0004-audio-sharing.md). "Efêmero":
  diferente dos outros modos numerados, `jam` só existe enquanto há uma
  sessão ativa, sem ocupar um número fixo permanente na barra de abas
  fora dela.

## 11. Decisões tomadas na revisão

1. **`warn` vs `selection`**: `selection` é só para item selecionado;
   pendente/novo/em andamento/atenção (incl. o ponto de urgência `5•`) usa
   `warn` — os mockups usam `selection` nesses pontos, mas a implementação
   segue esta regra (seção 2).
2. **Sem identidade na 1.0**: não há cabeçalho de
   identidade nem link `0:profile ↗` (o `01-ishell.png` atual já é assim), e a barra de abas mostra só `1`–`8`
   (+`C` enquanto aberto); o cabeçalho entra na 1.2 junto com o modo
   `profile` (seção 6.1).
3. **Quarta opção do visualizador é `blocks`**: barras em caracteres de
   bloco Unicode (▁▂▃▄▅▆▇█), como o `cava` em terminal (seções 6.2, 6.9,
   7).
4. **Painel contextual de `playlist`/`commit` é diff**: título
   `diff · <atual>..<selecionada>` ou `commit <hash>`, linhas `+`/`−` em
   `ok`/`err`, linha final em `faint` com contexto; a playlist atual
   mostra `no changes vs itself` (seção 6.3).
5. **Wallpaper em duas chaves**: `mountains` em todos os modos, como nos
   mockups, menos no `player`, que tem a sua (`player_wallpaper`, `cava`). Já
   foi uma chave só, com padrão `none` (seções 2 e 6.9).

## 12. Perguntas em aberto

Dúvidas levantadas em revisões futuras entram aqui, uma por item, sem
resolver por invenção.

Nenhuma pendente no momento. `+ adicionar a…` para uma playlist sem checkout
feito (seção 6.4) e "criar vazia" em `+ nova playlist…` (seções 5.1, 6.3)
estavam listadas aqui enquanto o `ishell-core` não tinha `PlaylistSource::Empty`
nem `append_to_playlist`; resolvidas com o bump para `ishell-core` f26b905
(`2gab/ishell-core#5`) — ver `QueueController.appendToPlaylist`/`createEmptyPlaylist`.

## 13. Créditos das paletas

Só os valores hexadecimais das paletas foram usados (nenhum código ou
arquivo dos projetos abaixo entra no repositório); ver a tabela da §2.1.

- **Tokyo Night** — [folke/tokyonight.nvim](https://github.com/folke/tokyonight.nvim),
  estilo `night` (`lua/tokyonight/colors/night.lua`, que herda de
  `storm.lua`). Licença **Apache-2.0** (compatível com GPL-3.0).
- **Gruvbox** — [morhetz/gruvbox](https://github.com/morhetz/gruvbox), dark
  com contraste `hard` para o `bg`. Licença **MIT/X11** (README do projeto).
  `err` clareado (§2.1).
- **Catppuccin** — [catppuccin/palette](https://github.com/catppuccin/palette),
  sabor `mocha`. Licença **MIT**, © 2021 Catppuccin.
- **Nord** — [nordtheme/nord](https://github.com/nordtheme/nord), de Arctic
  Ice Studio & Sven Greb. Licença **MIT**. `faint`, `err` e `warn` clareados
  (§2.1).
- **Dracula** — [dracula/dracula-theme](https://github.com/dracula/dracula-theme),
  de Zeno Rocha / Dracula Theme. Licença **MIT**.
- **Matrix** — inspirado em
  [iruzo/matrix-nvim](https://github.com/iruzo/matrix-nvim) (**MIT**):
  `#00ff41`, `#008f11` e `#003b00` são de lá, o resto é do ishell.
- **Discovery** — a paleta `veridis-quo` do 2gab-themes, de 2gab. Licença
  **GPL-3.0-or-later**. `faint` e `err` clareados (§2.1).
