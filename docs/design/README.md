<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# Ativos de design — licença

Os arquivos PNG deste diretório (telas de referência da versão 1.0) são
originais do projeto ishell e estão sob **GPL-3.0-or-later**, a mesma
licença do restante do repositório. Imagens não levam cabeçalho SPDX
embutido (não é um formato de texto); a licença delas é esta nota, conforme
`CLAUDE.md`.

**A logo não é GPL.** Os arquivos de `brand/`, o ASCII em
`app/src/main/assets/ascii/` e os ícones gerados dela em `app/src/main/res/`
são `LicenseRef-ishell-trademark`, marcados no padrão
[REUSE](https://reuse.software/): um arquivo `.license` ao lado de cada um
ou, em `res/` (onde o AAPT não aceita outro tipo de arquivo), o
`REUSE.toml` da raiz.

- `01-ishell.png`, `02-player.png`, `02b-viz.png`, `03-playlist.png`,
  `04-library.png`, `05-podcast.png`, `06-lyrics.png`, `07-monitor.png`,
  `08-stats.png`, `09-config.png`: mockups de referência de cada modo,
  gerados num canvas de design — fonte da verdade visual para
  [`../design.md`](../design.md).
- `01c-ishell-bars.png`, `02c-player-bars.png`: a home e o player com a barra de
  abas e a modeline (etapa P1b). Valem mais que `01-ishell.png` e `02-player.png`
  onde diferem; no player, o volume ficou só na barra de abas
  ([`../design.md`](../design.md), seções 3.1, 4 e 6.2).
- `06a-lyrics-cursor.png`, `06b-lyrics-typewriter.png`: os dois estilos
  da linha atual do modo `6` (`cursor`, o padrão, e `typewriter`). Fonte
  substituta e linha de status antiga; valem layout e cores
  ([`../design.md`](../design.md), seção 6.6). As letras neles são
  inventadas.
- `c1-config.png`, `c2-config-theme.png`, `c3-config-viz.png`,
  `c4-config-reset.png`: modo `C` (config) — tela, picker de tema, picker
  do visualizador e confirmação de restaurar padrões. Usam fonte
  substituta e a linha de status antiga; valem layout e cores
  ([`../design.md`](../design.md), seção 6.9).
- `c5-config-about.png`: a seção `[sobre]` do modo `C`. Ela aparece no topo
  só para destaque; no app continua sendo a última seção.
- `brand/ishell_icon_1024.png`: logo com fundo (token `bg`).
- `brand/ishell_mark_1024.png`: só a marca, fundo transparente.

A fonte usada nos mockups, **JetBrains Mono**, é licenciada sob a
[SIL Open Font License 1.1](https://openfontlicense.org/) pela JetBrains;
não é redistribuída neste repositório (nem como arquivo de fonte, nem
embutida nos PNGs além do uso visual de referência). A OFL permite
redistribuição: o app vai empacotar a fonte no APK (com o `OFL.txt` junto),
não depender da fonte do sistema — isso é trabalho da etapa 2, não deste
diretório.

Imagens de referência de terceiros (moodboards, prints de outros apps)
não entram neste diretório nem em nenhum outro lugar do repositório.
