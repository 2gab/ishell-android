// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.queue

import com.ishell.app.command.Echo
import com.ishell.coreffi.IshellCore

/**
 * Maps a core [IshellCore.PlaylistError] to the vim/git-style eco the echo line
 * shows (docs/design.md §3, §6.3). `isWriteCommand` only changes
 * [IshellCore.PlaylistError.DetachedWorktree]'s text: `:w` with a detached
 * ("solta") worktree gets the specific E32-like message the spec calls for;
 * every other caller (e.g. a checkout that can't normally hit this case) gets
 * a plain one.
 */
fun IshellCore.PlaylistError.toEcho(isWriteCommand: Boolean = false): Echo = when (this) {
    is IshellCore.PlaylistError.DirtyWorktree -> Echo(
        commandText = "E37: No write since last change (add ! to override)",
        announcement = "fila com alterações não salvas",
        isError = true,
    )
    is IshellCore.PlaylistError.DetachedWorktree -> if (isWriteCommand) {
        Echo(
            commandText = "E32: sem playlist ativa — use :branch <nome>",
            announcement = "sem playlist ativa, use branch",
            isError = true,
        )
    } else {
        Echo(commandText = "sem playlist ativa", announcement = "sem playlist ativa", isError = true)
    }
    is IshellCore.PlaylistError.NoChanges ->
        Echo(commandText = "nada para commitar", announcement = "nada para commitar", isError = true)
    is IshellCore.PlaylistError.UnknownPlaylist ->
        Echo(commandText = "playlist desconhecida", announcement = "playlist desconhecida", isError = true)
    is IshellCore.PlaylistError.UnknownCommit ->
        Echo(commandText = "commit desconhecido", announcement = "commit desconhecido", isError = true)
    is IshellCore.PlaylistError.UnknownItem ->
        Echo(commandText = "item desconhecido", announcement = "item desconhecido", isError = true)
    is IshellCore.PlaylistError.UnknownRecording ->
        Echo(commandText = "faixa desconhecida", announcement = "faixa desconhecida", isError = true)
    is IshellCore.PlaylistError.DuplicateName -> Echo(
        commandText = "já existe uma playlist com esse nome",
        announcement = "já existe uma playlist com esse nome",
        isError = true,
    )
    is IshellCore.PlaylistError.Database ->
        Echo(commandText = "erro de banco de dados: $detail", announcement = "erro de banco de dados", isError = true)
    is IshellCore.PlaylistError.PlaylistCheckedOut -> Echo(
        commandText = "playlist com checkout feito — use a fila",
        announcement = "playlist com checkout feito, use a fila",
        isError = true,
    )
    is IshellCore.PlaylistError.InvalidRange ->
        Echo(commandText = "intervalo inválido", announcement = "intervalo inválido", isError = true)
}
