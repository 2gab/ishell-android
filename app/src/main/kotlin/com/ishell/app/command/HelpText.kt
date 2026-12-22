// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.command

/** One line of `:help`: the command as it's typed, and what it does. */
data class HelpLine(val command: String, val description: String)

/** What `:help` lists (docs/design.md §3). */
object HelpText {
    val lines: List<HelpLine> = listOf(
        HelpLine(":1 … :8, :c", "troca de modo; tocar no nome do modo, na modeline, mostra todos"),
        HelpLine(":home :player :playlist :library", "o mesmo, pelo nome; curtos: :list :lib"),
        HelpLine(":lyrics :monitor :stats :config", "o mesmo; curtos: :lyr :mon :stat :cfg"),
        HelpLine(":q", "volta para a home"),
        HelpLine(":play :pause :next :prev", "controla a reprodução; o modo play é :player ou :2"),
        HelpLine(":seek 1:20", "vai para um ponto da faixa"),
        HelpLine(":vol 70", "volume de mídia, de 0 a 100"),
        HelpLine(":repeat, :shuffle", "muda a repetição e o embaralhar"),
        HelpLine(":queue add", "põe a faixa selecionada na fila"),
        HelpLine(":w [mensagem]", "commita a playlist"),
        HelpLine(":branch nome", "salva a fila numa playlist nova"),
        HelpLine(":co nome, :checkout nome", "muda de playlist; com ! descarta o que não foi salvo"),
        HelpLine(":diff nome, :log", "compara playlists, mostra os commits"),
        HelpLine(":scan", "procura músicas agora; ao abrir o app e quando chega música nova, é automático"),
        HelpLine(":library add", "adiciona uma pasta à biblioteca, do aparelho ou do cartão"),
        HelpLine(":library ls, :library rm 2", "lista as raízes da biblioteca, tira uma"),
        HelpLine(":relink", "faixas sumidas das playlists e do histórico: escolha o arquivo de cada uma"),
        HelpLine(":export", "salva playlists, histórico e config num arquivo, sem senha"),
        HelpLine(":import!", "troca playlists, histórico e config pelos do arquivo; o app reabre"),
        HelpLine(":messages", "arquivos que não puderam ser lidos"),
        HelpLine(":lock", "trava o toque, como tocar no cadeado"),
        HelpLine(":unlock", "destrava; travado, só por teclado físico (bluetooth, DeX, Chromebook). No toque, segure o cadeado por 1 s"),
        HelpLine(":set lock_on_screen_off=on", "trava ao apagar a tela"),
        HelpLine(":lyrics offset +100", "adianta a letra, em ms"),
        HelpLine(":stats month", "estatísticas do período"),
        HelpLine(":kill 3", "para um job do monitor"),
        HelpLine(":set chave=valor", "muda uma configuração; :set chave? mostra"),
        HelpLine(":set nick=2gab", "seu nome na modeline; vazio esconde"),
        HelpLine(":set wallpaper=mountains", "fundo de todos os modos menos o player: cava, mountains, system, image ou none"),
        HelpLine(":set player_wallpaper=cava", "fundo do player, com as mesmas opções"),
        HelpLine(":set player_cava=on", "o cava por cima do fundo do player, seja ele qual for"),
        HelpLine(":wallpaper pick, :wallpaper pick player", "escolhe a imagem do fundo; cada um tem a sua"),
        HelpLine(":set wallpaper_dim=40", "escurece o fundo system ou image, de 0 a 90%"),
        HelpLine(":set fullscreen=off", "mostra a barra do sistema"),
        HelpLine(":theme, :viz", "escolhe o tema, o visualizador"),
        HelpLine(":viz full", "visualizador em tela cheia, em qualquer modo; voltar fecha"),
        HelpLine(":about", "versão e licença"),
    )
}
