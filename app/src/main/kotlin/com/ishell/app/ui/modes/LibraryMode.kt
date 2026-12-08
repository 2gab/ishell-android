// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ishell.app.library.LibraryLevel
import com.ishell.app.library.LibraryUiState
import com.ishell.app.library.ScanState
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.TrackCover
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.coreffi.IshellCore

/**
 * Mode `4` — `library` (docs/design.md §6.4, `04-library.png`): ranger-style
 * artists -> albums -> tracks browser. Portrait shows parent+current columns;
 * landscape adds a third "next" peek column, same lazy-one-level-ahead shape
 * `ranger` itself uses (see [LibraryUiState]'s own KDoc). The bottom `preview`
 * pane and the gesture hint line are always present.
 */
@Composable
fun LibraryMode(
    uiState: LibraryUiState,
    onOpenArtist: (Int) -> Unit,
    onOpenAlbum: (Int) -> Unit,
    onPlayTrack: (Int) -> Unit,
    onQueueAddTrack: (Int) -> Unit,
    onUp: () -> Unit,
    onRequestPermission: () -> Unit,
    loadCover: suspend (String) -> ByteArray?,
    modifier: Modifier = Modifier,
) {
    when {
        !uiState.permissionGranted -> PermissionEmptyState(onRequestPermission, modifier)
        uiState.scanState is ScanState.Scanning && uiState.artists.isEmpty() ->
            ScanningEmptyState(uiState.scanState, modifier)
        uiState.isLibraryEmpty -> EmptyLibraryState(modifier)
        else -> BrowseLayout(uiState, onOpenArtist, onOpenAlbum, onPlayTrack, onQueueAddTrack, onUp, loadCover, modifier)
    }
}

@Composable
private fun PermissionEmptyState(onRequestPermission: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Pane(
        label = "library",
        modifier = modifier.padding(16.dp),
        contentDescription = "library, sem permissão para ler o áudio do aparelho",
    ) {
        Column {
            BasicText(
                text = "sem permissão para ler sua música",
                style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
            )
            BasicText(
                text = "[ conceder permissão ]",
                modifier = Modifier
                    .padding(top = 12.dp)
                    .combinedClickable(onClick = onRequestPermission)
                    .semantics { contentDescription = "conceder permissão de áudio" },
                style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
            )
        }
    }
}

@Composable
private fun ScanningEmptyState(scanState: ScanState.Scanning, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val text = if (scanState.total > 0) "scan ${scanState.scanned}/${scanState.total}" else "scan em andamento"
    Pane(label = "library", modifier = modifier.padding(16.dp), contentDescription = "library, $text") {
        BasicText(text, style = TextStyle(color = tokens.warn, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
    }
}

@Composable
private fun EmptyLibraryState(modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Pane(
        label = "library",
        modifier = modifier.padding(16.dp),
        contentDescription = "library vazia, use add-folder para adicionar uma pasta",
    ) {
        Column {
            BasicText("library vazia", style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
            BasicText(
                text = "dica: : add-folder",
                modifier = Modifier.padding(top = 8.dp),
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
            )
        }
    }
}

@Composable
private fun BrowseLayout(
    uiState: LibraryUiState,
    onOpenArtist: (Int) -> Unit,
    onOpenAlbum: (Int) -> Unit,
    onPlayTrack: (Int) -> Unit,
    onQueueAddTrack: (Int) -> Unit,
    onUp: () -> Unit,
    loadCover: suspend (String) -> ByteArray?,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density

    Column(
        modifier = modifier
            .pointerInput(onUp) {
                detectHorizontalDragGestures { change, dragAmount ->
                    if (dragAmount > 24f) {
                        onUp()
                        change.consume()
                    }
                }
            }
            .padding(top = 16.dp, start = 8.dp, end = 8.dp, bottom = 8.dp),
    ) {
        Breadcrumb(uiState.level)

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
            val isWide = maxWidth > maxHeight
            Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (val level = uiState.level) {
                    LibraryLevel.Artists -> {
                        ArtistColumn(uiState.artists, selectedIndex = null, onTap = onOpenArtist, modifier = Modifier.weight(1f))
                        if (isWide) {
                            AlbumColumn(uiState.albums, selectedIndex = null, onTap = {}, modifier = Modifier.weight(1f))
                        }
                    }
                    is LibraryLevel.Albums -> {
                        val parentIndex = uiState.artists.indexOfFirst { it.name == level.artist }.takeIf { it >= 0 }
                        ArtistColumn(uiState.artists, selectedIndex = parentIndex, onTap = onOpenArtist, modifier = Modifier.weight(1f))
                        AlbumColumn(uiState.albums, selectedIndex = null, onTap = onOpenAlbum, modifier = Modifier.weight(1f))
                        if (isWide) {
                            TrackColumn(uiState.tracks, selectedIndex = null, onTap = {}, onHold = {}, modifier = Modifier.weight(1f))
                        }
                    }
                    is LibraryLevel.Tracks -> {
                        val parentIndex = uiState.albums.indexOfFirst { it.title == level.album }.takeIf { it >= 0 }
                        AlbumColumn(uiState.albums, selectedIndex = parentIndex, onTap = onOpenAlbum, modifier = Modifier.weight(1f))
                        TrackColumn(
                            uiState.tracks,
                            selectedIndex = uiState.selectedIndex,
                            onTap = onPlayTrack,
                            onHold = onQueueAddTrack,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        PreviewPane(uiState.previewTrack, loadCover, modifier = Modifier.fillMaxWidth().height(96.dp).padding(top = 8.dp))

        BasicText(
            text = "swipe → up a level · tap: open · hold: queue",
            modifier = Modifier.padding(top = 6.dp),
            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp),
        )
    }
}

@Composable
private fun Breadcrumb(level: LibraryLevel) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val (prefix, rest) = when (level) {
        LibraryLevel.Artists -> "~/music" to ""
        is LibraryLevel.Albums -> "~/music/" to level.artist
        is LibraryLevel.Tracks -> "~/music/" to "${level.artist}/${level.album ?: "unknown album"}"
    }
    Row(modifier = Modifier.semantics { contentDescription = "caminho $prefix$rest" }) {
        BasicText(prefix, style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
        if (rest.isNotEmpty()) {
            BasicText(rest, style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistColumn(
    artists: List<IshellCore.ArtistRow>,
    selectedIndex: Int?,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Pane(label = "artists", modifier = modifier, contentDescription = "artistas") {
        LazyColumn {
            items(artists.size, key = { artists[it].name }) { index ->
                BrowseRow(
                    text = artists[index].name,
                    selected = index == selectedIndex,
                    onTap = { onTap(index) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumColumn(
    albums: List<IshellCore.AlbumRow>,
    selectedIndex: Int?,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Pane(label = "albums", modifier = modifier, contentDescription = "álbuns") {
        LazyColumn {
            items(albums.size, key = { "${albums[it].title}-$it" }) { index ->
                BrowseRow(
                    text = albums[index].title ?: "unknown album",
                    selected = index == selectedIndex,
                    onTap = { onTap(index) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackColumn(
    tracks: List<IshellCore.TrackRow>,
    selectedIndex: Int?,
    onTap: (Int) -> Unit,
    onHold: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Pane(label = "tracks", modifier = modifier, contentDescription = "faixas") {
        LazyColumn {
            items(tracks.size, key = { tracks[it].id }) { index ->
                val track = tracks[index]
                BrowseRow(
                    text = track.title,
                    trailing = track.durationMs?.let { formatMs(it) },
                    selected = index == selectedIndex,
                    onTap = { onTap(index) },
                    onHold = { onHold(index) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowseRow(
    text: String,
    selected: Boolean,
    onTap: () -> Unit,
    trailing: String? = null,
    onHold: (() -> Unit)? = null,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val background = if (selected) tokens.selection else androidx.compose.ui.graphics.Color.Transparent
    val foreground = if (selected) tokens.selectionText else tokens.fg

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinHeightFor(density.minLineHeightDp)
            .background(background)
            .combinedClickable(onClick = onTap, onLongClick = onHold)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = text,
            modifier = Modifier.weight(1f),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            style = TextStyle(color = foreground, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
        )
        trailing?.let {
            BasicText(it, style = TextStyle(color = if (selected) foreground else tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
        }
    }
}

private fun Modifier.defaultMinHeightFor(minDp: Int): Modifier = this.then(Modifier.height(minDp.dp))

@Composable
private fun PreviewPane(track: IshellCore.TrackRow?, loadCover: suspend (String) -> ByteArray?, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density

    Pane(
        label = "preview",
        modifier = modifier,
        contentDescription = if (track != null) "preview, ${track.title}" else "preview, nenhuma faixa selecionada",
    ) {
        if (track == null) {
            BasicText(
                text = "selecione uma faixa",
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp),
            )
        } else {
            val cover by produceState<ByteArray?>(initialValue = null, track.uri) { value = loadCover(track.uri) }
            Row {
                TrackCover(coverArt = cover, seed = track.id.hashCode(), modifier = Modifier.size(64.dp))
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    BasicText(track.title, style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.bodyTextSp.sp))
                    val timeAndCodec = buildString {
                        track.durationMs?.let { append(formatMs(it)) }
                        track.codec?.let { if (isNotEmpty()) append(" · "); append(it) }
                        track.year?.let { if (isNotEmpty()) append(" · "); append(it) }
                    }
                    if (timeAndCodec.isNotEmpty()) {
                        BasicText(
                            text = timeAndCodec,
                            modifier = Modifier.padding(top = 2.dp),
                            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = (density.bodyTextSp - 1).sp),
                        )
                    }
                }
            }
        }
    }
}
