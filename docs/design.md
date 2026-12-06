<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# ishell Android — especificação de design (v1.0)

Esta é a especificação visual que todas as etapas de implementação de UI do
app Android devem seguir. A fonte da verdade são os mockups em
[`docs/design/`](design/) (gerados num canvas de design, licença em
[`docs/design/README.md`](design/README.md)); este documento descreve o que
está neles e fixa os tokens/regras derivadas. Onde um mockup é ambíguo, a
dúvida é listada na seção 11 em vez de resolvida por invenção.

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

`ishell` é o tema padrão (ver [ADR 0005](adr/0005-defaults.md)). Todo tema
futuro (`tokyonight`, `gruvbox`, `catppuccin`, importação de `alacritty`/
`kitty`/`base16`/`wal` — vistos em [`09-config.png`](design/09-config.png))
define o mesmo conjunto de tokens abaixo, só com valores diferentes.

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
| `selection` | `#f5c26b` com texto `#0f1419` | Linha/item selecionado (ex. biblioteca estilo ranger) |
| `warn` | `#fb923c` | Reservado para estado de aviso (ver nota na seção 11 — não aparece usado nos mockups) |
| `ok` | `#86efac` | Estado positivo/concluído (ex. job `run`/`done`, match de acoustid) |
| `err` | `#fb7185` | Estado negativo/removido (ex. contagem `-1` de diff em playlist) |

Fonte: **JetBrains Mono** (OFL). Wallpaper padrão: montanhas em pixel art
atrás dos painéis — visível como uma silhueta de skyline em tons de `deep`
na metade inferior de cada mockup, sempre coberta por painéis translúcidos
(`panel` a 80%) por cima.

**Verificação de cor**: os 8 tokens cromáticos centrais (`panel`, `border`,
`dim`, `fg`, `accent`, `accent2`, `deep`, `selection`) foram conferidos
pixel a pixel contra a faixa de amostra do tema `ishell` em
[`09-config.png`](design/09-config.png) e batem exatamente com os valores
acima; `bg`, `ok` e `err` também foram conferidos em outros mockups e
batem. A única divergência encontrada está registrada na seção 11.

## 3. Estrutura de tela — a tríade

Toda tela tem, de cima para baixo: os painéis do modo atual, e no rodapé
uma tríade fixa de três linhas (visível em todos os mockups):

1. **Linha de status** — modos abertos como workspaces do i3 (`1 ISHELL
   2 3 4 ...`), modo atual destacado com fundo `accent`, indicador de
   reprodução à direita (`▶ 1:12 72%`).
2. **Linha de comando `:`** — campo de texto estilo terminal, mostrado nos
   mockups como o eco do último comando/gesto (ex. `: next ← swipe on
   cover`, `: lyrics offset +100 → +120 ms · tap a line: seek`, `: set
   viz=mirror · :w save · :q! discard`).
3. **Área de eco** — a própria linha de comando funciona como área de eco
   nestes mockups: gestos reconhecidos (swipe, tap, long-press) são
   ecoados ali como o comando `:` equivalente que eles disparam (ex. um
   swipe no player ecoa `: next`), não só comandos digitados.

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
| `5` | podcast | 1.0 |
| `6` | lyrics | 1.0 |
| `7` | monitor | 1.0 |
| `8` | stats | 1.0 |
| `C` | config (scratchpad) | 1.0 |
| `0` | profile | 1.5 |
| `9` | circle | 2.0 |
| `J` | jam | 2.5 (efêmero) |

A linha de status só mostra os modos que existem na versão instalada — por
isso [`07-monitor.png`](design/07-monitor.png) e
[`08-stats.png`](design/08-stats.png) terminam em `8`, e
[`09-config.png`](design/09-config.png) é o único que acrescenta `C` à
lista (modos combináveis entre si não mostram `C`, que é scratchpad). Um
modo com novidade ganha um ponto de urgência anexado ao número, visto em
[`04-library.png`](design/04-library.png) e
[`05-podcast.png`](design/05-podcast.png) como `5•` — o mesmo papel do
workspace urgente do i3.

Navegação: botão/gesto de voltar sempre leva ao modo `1`; a partir do modo
`1`, voltar sai do app ([ADR 0005](adr/0005-defaults.md)).

## 5. Painéis

Cada painel é uma caixa com borda de 1px (`border`) e um rótulo no estilo
i3, sempre no canto superior esquerdo da própria borda, em `dim` minúsculo
(`cava`, `up next`, `lyrics`, `monitor`, `preview`, `theme`, `look`, `jobs`,
`output`, `levels`, `waveform` — um por painel, em todos os mockups).

Cada painel tem **um só destino**:

- **↗** — abre o modo correspondente aquele painel resume. Visto em
  [`06-lyrics.png`](design/06-lyrics.png) (mini now-playing com `2 ↗` para
  voltar ao player) e no cabeçalho de identidade de
  [`01-ishell.png`](design/01-ishell.png) (`0:profile ↗` — ver dúvida na
  seção 11). Pelo mesmo princípio, tocar na capa/álbum no modo `ishell`
  abre o modo `player`.
- **⤢** — dá zoom no próprio painel em tela cheia, sem trocar de modo.
  Visto no canto do painel `cava` em [`02-player.png`](design/02-player.png)
  (abre [`02b-viz.png`](design/02b-viz.png)) e, de volta, como `↙` no canto
  do visualizador em tela cheia.

## 6. Modos

### 6.1 `ishell` (home)

Mockup: [`01-ishell.png`](design/01-ishell.png). Painel "agora": só o que está acontecendo no momento, para não poluir a
home com os outros sete modos (que aparecem só via ponto de urgência na
linha de status). De cima para baixo:

- Cabeçalho de identidade: glifo de avatar, `@gab·7f3a`, estado de backup
  (`backup pending`, em `selection`), link `0:profile ↗` à direita.
- Painel "now playing": capa (pixel art), título, `artist`/`album`/`time`/
  `codec`/`queue`, barra de nível/progresso em gradiente `deep → accent →
  accent2 → selection`.
- Lado a lado: painel `cava` (visualizador compacto) e painel `up next`
  (fila curta, faixa atual marcada com `▶` em `accent`, contagem/tempo
  restante no rodapé do painel).
- Lado a lado: painel `lyrics` (linha atual em destaque `accent`/bold) e
  painel `monitor` (barras `fp`/`dl`/`buf` — fingerprint, download, buffer
  — mais contadores do dia).
- Wallpaper de montanhas visível por trás, sob todos os painéis.
- Tríade no rodapé: linha de status com o mode `1 ISHELL` destacado (com o
  glifo da marca dentro do próprio destaque — ver seção 9), eco
  `: tap a pane to zoom · swipe ↑ for commands`.

### 6.2 `player`

Mockups: [`02-player.png`](design/02-player.png) e [`02b-viz.png`](design/02b-viz.png).

**Sem paleta de cores extraída da capa** (decisão de design aprovada — a
capa pixelada é decorativa, não alimenta o tema da tela). De cima para
baixo: capa em destaque (painel próprio, com dica de gesto `↕ vol · ← →
skip` no canto), bloco de metadados (`artist`/`album`+ano/`track`+contagem
de plays/`codec`), barra de progresso com tempos nas pontas, painel `cava`
(com alvo `⤢`), linha "próxima faixa" + modo repeat/shuffle/volume,
transporte (prev/pause/next).

[`02b-viz.png`](design/02b-viz.png) é o visualizador em tela cheia (via
`⤢`): cabeçalho com título/artista/tempo e alvo `↙` de volta; dentro do
painel, rótulo de estado (`viz · mirror · auto gain`) e faixa de frequência
(`30 Hz – 16 kHz · log`); seletor de estilo (`bars`, um ícone sem rótulo —
ver seção 11 —, `mirror` selecionado, `wave`); dica de rodapé `rotate for
landscape · ← → skip · ↕ sensitivity`.

### 6.3 `playlist`

Mockup: [`03-playlist.png`](design/03-playlist.png). Estilo `lazygit`, com os painéis numerados `[1]`–`[4]`:

- `[1]` cabeçalho: playlist atual (`daft-mix *`) e referência remota
  (`↓2 @ana/road-trip`).
- `[2]` **fila = working tree**: linhas com prefixo `+`/`-` para
  adicionado/removido (cor `ok`/`err`), contagem de diff no canto (`+2
  -1`), faixa tocando marcada com `▶`.
- `[3]` **playlists = branches**: playlist atual marcada com `*`, contagem
  de faixas à direita.
- `[4]` **histórico = commits**: hash curto em `selection`, mensagem,
  tempo relativo.
- Painel contextual inferior, que muda com a seleção: no estado capturado
  pelo mockup, uma faixa está selecionada e o painel mostra **preview**
  (capa + metadados + `state: added, not committed`). O painel equivalente
  para seleção de playlist/commit (**diff**) não está capturado em nenhum
  mockup — ver seção 11.

### 6.4 `library`

Mockup: [`04-library.png`](design/04-library.png). Estilo `ranger`: colunas de navegação (breadcrumb `~/music/Daft Punk/
Discovery` no topo; coluna da esquerda = álbuns do artista atual, coluna da
direita = faixas do álbum selecionado). Seleção usa o token `selection`
(`#f5c26b`, texto `#0f1419`) — visto na faixa `Digital Love`. Painel
`preview` inferior com capa, duração/codec, contagem e data de plays, e
status de identidade (`mbid ✓`). Rodapé: `swipe → up a level · tap: open ·
hold: queue`.

### 6.5 `podcast`

Mockup: [`05-podcast.png`](design/05-podcast.png). Abas de assinatura no topo (`[podcast A] 3`, `[podcast B] 1`, `[podcast
C]`, `...`), contagem = não lidos. Painel de episódios com legenda de
estado por glifo: `●` novo (`selection`), `↓` salvo, `◐` iniciado, `✓`
concluído (`dim`, linha esmaecida). Painel de detalhe do episódio
selecionado: data, duração+tamanho, barra de progresso de download
(`selection`), velocidade de reprodução e toggle `skip silence`, link
`[show notes]`. Linha de ações (`play`/`queue`/velocidade). Eco mostra o
progresso de download ao vivo (`↓ ep.42 38% · 4.1 MB/s · eta 0:12`).

### 6.6 `lyrics`

Mockup: [`06-lyrics.png`](design/06-lyrics.png). Mini now-playing no topo com link `2 ↗` de volta ao player. Painel `lyrics
· synced` com fonte da letra (`lrc · local`) à direita. Linhas com
timestamp: já cantadas em `dim`, linha atual em `accent` bold, próximas em
`fg`. Ajuste fino de sincronismo: `-100 ms` / offset atual (`+120`,
destacado) / `+100 ms`.

### 6.7 `monitor`

Mockup: [`07-monitor.png`](design/07-monitor.png). Resolve o gap de
`docs/roadmap.md` (nota atualizada na seção 6 de `roadmap.md` para apontar
aqui). Painéis: `track`/`codec`/`fmt`/`size` +
status de identidade (`mbid ✓ matched`, `acoustid 0.97`); `levels` (barras
L/R + `rms`) e `waveform` (30s) lado a lado; `output` (cadeia
`media3 → audiotrack → speaker`, `latency 82ms compensated`, barra de
`buffer`, `cpu%`, drenagem de bateria `%/h`); `jobs` (tabela `pid`/`job`/
`state`/`%`, com `state` colorido — `run` em `ok`, `wait` em `selection`,
`done` em `dim` — e dica `hold: kill`).

### 6.8 `stats`

Mockup: [`08-stats.png`](design/08-stats.png). Resolve o segundo gap de
`docs/roadmap.md`. Seletor de período (`week`/
`month`/`2026` selecionado/`all`). Mapa de calor semanal (~26 semanas,
estilo contribution graph, intensidade em gradiente `deep → accent`) com
rótulos de mês. Totais (`time`, `streak`+melhor sequência, `plays`,
`new` faixas). Top artistas (barra horizontal proporcional). Distribuição
por hora do dia (`0h`–`23h`).

### 6.9 `config` (`C`, scratchpad)

Mockup: [`09-config.png`](design/09-config.png). Cabeçalho com caminho do arquivo (`~/.config/ishell/config.toml`) e atalho
de edição raw (`[+]`). Painel `theme`: lista de temas, cada um renderizado
como uma faixa de 8 swatches (os tokens centrais da seção 2); tema atual
marcado com `●`; linha `+ import alacritty / kitty / base16 / wal`. Painel
`look`: grupos de opção single-select — `layout` (`rice`/`tiles`),
`wallpaper` (`mountains`/`image`/`none`), `density` (`comfortable`/
`compact`), `viz` (`bars`/ícone sem rótulo — mesma dúvida da seção 6.2 —/
`mirror`/`wave`), `cover` (`pixel`/`ansi`/`full` — `full` é a capa real sem
filtro, "pixel"/"ansi" são os filtros deliberados descritos em
[`docs/android.md`, seção 6](android.md#6-design-traduzindo-a-estética-terminalricing-para-compose));
linha de resumo de fonte/tamanho/opacidade de painel. Atalhos para
sub-telas não detalhadas no mockup: `statusline`, `gestures`, `modes`,
`playback`, `storage`.

## 7. Visualizador

Painel reutilizável (aparece no modo `1`, no modo `2` e em tela cheia via
`⤢` a partir de qualquer um dos dois — não tem estado próprio por modo).
Estilo `cava`:

- Bandas logarítmicas, faixa de frequência `30 Hz – 16 kHz` (rótulo visto
  em [`02b-viz.png`](design/02b-viz.png)).
- Ganho automático (`auto gain`).
- Gravidade/queda suave (decay visível na diferença de altura entre barras
  vizinhas nos mockups, sem corte abrupto).
- Compensação da latência de saída, sincronizado com o que se ouve (ver
  `latency 82ms compensated` em [`07-monitor.png`](design/07-monitor.png)).
- Processa PCM só enquanto está visível na tela, por bateria
  ([ADR 0005](adr/0005-defaults.md)).

## 8. Densidade e acessibilidade

- **Densidade**: `comfortable` padrão (texto 13sp, linhas ≥44dp), `compact`
  opcional ([ADR 0005](adr/0005-defaults.md)).
- **Alvos de toque**: ≥48dp sempre, mesmo quando a linha visual em modo
  `compact` é menor que isso — a área de toque extrapola a altura visível
  da linha.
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
  escala de fonte do usuário.
- **TalkBack**: todo painel e controle leva `contentDescription`
  (rótulo do painel + resumo do conteúdo, ex. "now playing, One More Time,
  Daft Punk, 1:12 de 5:20"); o eco de gesto na área de comando também é
  anunciado (ex. um swipe que ecoa `: next` anuncia "próxima faixa", não o
  texto cru do comando).

## 9. Logo e ícone

Fonte: [`docs/design/brand/`](design/brand/) — `ishell_icon_1024.png` (com
fundo) e `ishell_mark_1024.png` (só a marca: espiral de concha + três
ondas, traço branco, fundo transparente). **Este documento não gera o
ícone final** — isso é trabalho da etapa 2; aqui só a especificação:

- **Ícone adaptativo**: `foreground` = marca (`ishell_mark_1024.png`)
  posicionada dentro da zona segura de 66/108dp do adaptive icon;
  `background` = token `bg` (`#0a0f14`) sólido, igual ao usado em
  `ishell_icon_1024.png`.
- **Versão monocromática**: necessária para ícones temáticos (Android 13+
  themed icons) — mesma marca, um único tom, sem o gradiente
  `accent → accent2 → deep` das ondas.
- **Uso na linha de status**: visto em
  [`01-ishell.png`](design/01-ishell.png), o glifo da marca aparece dentro
  do destaque do modo `1 ISHELL` quando esse é o modo atual — não aparece
  dentro do destaque de nenhum outro modo atual nos demais mockups. Function:
  marcador de "home"/identidade do app embutido no indicador de workspace,
  não um ornamento repetido em cada pílula de modo.

## 10. Fora da 1.0

Sem design aprovado no estilo final — só o escopo e a versão, de
[`docs/vision.md`](vision.md) e [`docs/roadmap.md`](roadmap.md):

- **`0` profile** (1.5): modo de identidade/conta — chave Ed25519 mestre e
  por dispositivo, backup por frase de recuperação, sync/streaming
  celular↔desktop.
- **`9` circle** (2.0): círculo social temporário por proximidade —
  fastdream, scrobbling descentralizado.
- **`J` jam** (2.5, efêmero): sincronização de controle (não áudio) entre
  participantes — ver [ADR 0004](adr/0004-audio-sharing.md). "Efêmero":
  diferente dos outros modos numerados, `jam` só existe enquanto há uma
  sessão ativa, sem ocupar um número fixo permanente na linha de status
  fora dela.

## 11. Perguntas em aberto

1. **Token `warn` (`#fb923c`) não aparece usado em nenhum mockup.** Todo
   indicador de "pendente/novo/atenção" conferido pixel a pixel — `backup
   pending` em [`01-ishell.png`](design/01-ishell.png), o glifo de episódio
   novo (`●`) em [`05-podcast.png`](design/05-podcast.png), a barra de
   progresso de download salvo no mesmo mockup, e o estado `wait` da
   tabela de jobs em [`07-monitor.png`](design/07-monitor.png) — usa
   exatamente `selection` (`#f5c26b`), não `warn`. Não mudei o token (regra
   da tarefa); fica em aberto se `warn` tem algum uso futuro distinto de
   `selection` ou se é redundante.
2. **`01-ishell.png` mostra modos fora do escopo da 1.0.** O cabeçalho de
   identidade tem um link `0:profile ↗`, e a linha de status desse mockup
   lista modos até `9` e `0` (`1 ISHELL 2 3 4 5 6 7 8 9 0`) — mas
   `docs/roadmap.md` só inclui modos `1`–`8` e `C` na 1.0 (`0`/profile é
   1.5, `9`/circle é 2.0). Todos os outros oito mockups de modo param em
   `8` (ou acrescentam só `C`, nunca `9`/`0`). Não ficou claro se
   `01-ishell.png` é um estado mais antigo do mockup (anterior ao corte de
   escopo da 1.0) ou se o cabeçalho de identidade/link de profile deveria,
   de fato, entrar já na 1.0 como item somente-leitura.
3. **Estilo de visualizador sem rótulo.** Em
   [`02b-viz.png`](design/02b-viz.png) e em
   [`09-config.png`](design/09-config.png), o seletor de estilo do
   visualizador mostra 4 opções; 3 têm rótulo de texto (`bars`, `mirror`,
   `wave`) e uma mostra só um ícone (barras curtas em degrau) sem nome.
   Não decidi um nome para essa quarta opção.
4. **Painel contextual de `playlist` para seleção de playlist/commit.**
   [`03-playlist.png`](design/03-playlist.png) só captura o estado do
   painel contextual quando uma **faixa** está selecionada (preview).
   Nenhum mockup mostra o painel equivalente para quando uma **playlist**
   ou um **commit** está selecionado (diff) — a seção 6.3 descreve essa
   interação a partir da intenção de produto (estilo `lazygit`), não de um
   mockup visto.
