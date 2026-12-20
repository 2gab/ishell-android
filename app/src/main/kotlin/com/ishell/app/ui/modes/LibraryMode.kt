// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.ishell.app.library.LibraryLevel
import com.ishell.app.library.LibraryUiState
import com.ishell.app.library.PreviewPlays
import com.ishell.app.library.ScanState
import com.ishell.app.ui.components.FitText
import com.ishell.app.ui.components.Pane
import com.ishell.app.ui.components.PlayingIndicator
import com.ishell.app.ui.components.PlayingState
import com.ishell.app.ui.components.ScrollIndicator
import com.ishell.app.ui.components.TrackCover
import com.ishell.app.ui.components.backedOverPicture
import com.ishell.app.ui.components.charsWidth
import com.ishell.app.ui.components.lineHeightDp
import com.ishell.app.ui.components.textSizeDp
import com.ishell.app.ui.formatMs
import com.ishell.app.ui.formatPlaysLine
import com.ishell.app.ui.theme.IshellDensity
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.coreffi.IshellCore

/**
 * Mode `4` — `library` (docs/design.md §6.4, `04-library.png`): ranger-style
 * artists -> albums -> tracks browser. Portrait shows parent+current columns
 * with the `preview` pane below; landscape turns `preview` into a third
 * column (bigger cover) instead — `parent | current | preview`, the real
 * three-pane `ranger` layout.
 */
@Composable
fun LibraryMode(
    uiState: LibraryUiState,
    isPlaying: Boolean,
    onOpenArtist: (Int) -> Unit,
    onOpenAlbum: (Int) -> Unit,
    onPlayTrack: (Int) -> Unit,
    onQueueAddTrack: (Int) -> Unit,
    /** The preview pane's `+ adicionar a…` (docs/design.md §5.1/§6.4), for whichever track [LibraryUiState.previewTrack] currently is. */
    onOpenAddTo: () -> Unit,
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
        else -> BrowseLayout(uiState, isPlaying, onOpenArtist, onOpenAlbum, onPlayTrack, onQueueAddTrack, onOpenAddTo, onUp, loadCover, modifier)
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
                style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
            BasicText(
                text = "[ conceder permissão ]",
                modifier = Modifier
                    .padding(top = 12.dp)
                    .combinedClickable(onClick = onRequestPermission)
                    .semantics { contentDescription = "conceder permissão de áudio" },
                style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()),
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
        BasicText(text, style = TextStyle(color = tokens.warn, fontFamily = IshellFontFamily, fontSize = density.textSp()))
    }
}

@Composable
private fun EmptyLibraryState(modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    Pane(
        label = "library",
        modifier = modifier.padding(16.dp),
        contentDescription = "library vazia, use library add para adicionar uma pasta",
    ) {
        Column {
            BasicText("library vazia", style = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()))
            BasicText(
                text = "dica: : library add",
                modifier = Modifier.padding(top = 8.dp),
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        }
    }
}

@Composable
private fun BrowseLayout(
    uiState: LibraryUiState,
    isPlaying: Boolean,
    onOpenArtist: (Int) -> Unit,
    onOpenAlbum: (Int) -> Unit,
    onPlayTrack: (Int) -> Unit,
    onQueueAddTrack: (Int) -> Unit,
    onOpenAddTo: () -> Unit,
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
            .padding(top = density.space(16.dp), start = 8.dp, end = 8.dp, bottom = density.space(8.dp)),
    ) {
        Breadcrumb(uiState.level, onUp)

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
            val isWide = maxWidth > maxHeight
            // Too narrow for two columns: only the current one, since the path above already names the parent.
            val showParent = isWide || (maxWidth - 8.dp) / 2 - ROW_SIDES >= charsWidth(COLUMN_MIN_CHARS)
            // Panes are as tall as their rows, up to all the height there is; below a short list, the wallpaper.
            if (isWide) {
                Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BrowseColumns(uiState, isPlaying, onOpenArtist, onOpenAlbum, onPlayTrack, onQueueAddTrack, onUp, isWide = true, showParent = true)
                    // Only a track has a preview: at the root and in an artist, the lists take its place.
                    uiState.previewTrack?.let {
                        PreviewColumn(it, uiState.previewPlays, onOpenAddTo, loadCover, modifier = Modifier.weight(1f))
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BrowseColumns(uiState, isPlaying, onOpenArtist, onOpenAlbum, onPlayTrack, onQueueAddTrack, onUp, isWide = false, showParent = showParent)
                    }
                    uiState.previewTrack?.let {
                        PreviewPaneHorizontal(it, uiState.previewPlays, onOpenAddTo, loadCover, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    }
                }
            }
        }

        FitText(
            listOf("swipe → up a level · tap: open · hold: queue", "tap: open · hold: queue").map(::AnnotatedString),
            // Solid, as the bars: this line sits on the wallpaper, not in a pane.
            modifier = Modifier.padding(top = 6.dp).background(tokens.bar).padding(horizontal = 4.dp, vertical = 2.dp),
            style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
        )
    }
}

/** The artist/album/track columns for the current [LibraryUiState.level] — shared between the landscape and portrait layouts. */
@Composable
private fun RowScope.BrowseColumns(
    uiState: LibraryUiState,
    isPlaying: Boolean,
    onOpenArtist: (Int) -> Unit,
    onOpenAlbum: (Int) -> Unit,
    onPlayTrack: (Int) -> Unit,
    onQueueAddTrack: (Int) -> Unit,
    /** A tap anywhere on the parent column. */
    onUp: () -> Unit,
    isWide: Boolean,
    showParent: Boolean,
) {
    when (val level = uiState.level) {
        LibraryLevel.Artists -> {
            ArtistColumn(
                uiState.artists,
                selectedIndex = null,
                openAt = uiState.selectedIndex,
                playingArtist = uiState.playingArtist,
                onTap = onOpenArtist,
                // Landscape's root: two columns of names, instead of one list as wide as the screen.
                columns = if (isWide) 2 else 1,
                modifier = Modifier.weight(1f),
            )
        }
        is LibraryLevel.Albums -> {
            val parentIndex = uiState.artists.indexOfFirst { it.name == level.artist }.takeIf { it >= 0 }
            if (showParent) ArtistColumn(
                uiState.artists,
                selectedIndex = parentIndex,
                openAt = parentIndex ?: 0,
                playingArtist = uiState.playingArtist,
                onTap = { onUp() },
                modifier = Modifier.weight(1f),
            )
            AlbumColumn(
                uiState.albums,
                selectedIndex = null,
                openAt = uiState.selectedIndex,
                playingAlbum = uiState.playingAlbum,
                onTap = onOpenAlbum,
                modifier = Modifier.weight(1f),
            )
        }
        is LibraryLevel.Tracks -> {
            val parentIndex = uiState.albums.indexOfFirst { it.title == level.album }.takeIf { it >= 0 }
            if (showParent) AlbumColumn(
                uiState.albums,
                selectedIndex = parentIndex,
                openAt = parentIndex ?: 0,
                playingAlbum = uiState.playingAlbum,
                onTap = { onUp() },
                modifier = Modifier.weight(1f),
            )
            TrackColumn(
                uiState.tracks,
                selectedIndex = uiState.selectedIndex,
                playingTrackId = uiState.playingTrackId,
                isPlaying = isPlaying,
                onTap = onPlayTrack,
                onHold = onQueueAddTrack,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** A pane's padding and a row's, both sides, plus the mark before the name. */
private val ROW_SIDES = 34.dp

/** The least a column needs to show a name and what comes after it. */
private const val COLUMN_MIN_CHARS = 14

/** Mark, gap and `12 · 2024`. */
private const val ALBUM_TRAILING_CHARS = 11

/** The year goes away when the album's title would have less room than this. */
private const val ALBUM_TITLE_MIN_CHARS = 6

/** [row] opens with a couple of rows above it. */
private fun firstRowFor(row: Int): Int = (row - 2).coerceAtLeast(0)

/** The path to where the library is; tapping it goes up a level. */
@Composable
private fun Breadcrumb(level: LibraryLevel, onUp: () -> Unit) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val (prefix, rest) = when (level) {
        LibraryLevel.Artists -> "~/music" to ""
        is LibraryLevel.Albums -> "~/music/" to level.artist
        is LibraryLevel.Tracks -> "~/music/" to "${level.artist}/${level.album ?: "unknown album"}"
    }
    Row(
        modifier = Modifier
            .backedOverPicture()
            .clickable(enabled = level != LibraryLevel.Artists, onClickLabel = "subir um nível", onClick = onUp)
            .semantics { contentDescription = "caminho $prefix$rest" },
    ) {
        BasicText(prefix, style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()))
        if (rest.isNotEmpty()) {
            BasicText(rest, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistColumn(
    artists: List<IshellCore.ArtistRow>,
    selectedIndex: Int?,
    /** The row the list opens on: going up a level shows where you were. */
    openAt: Int,
    playingArtist: String?,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 1,
) {
    Pane(label = "artists", modifier = modifier, contentDescription = "artistas") {
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = firstRowFor(openAt / columns))
        Box {
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                // Reading order is across, then down, so a row is always whole but the last.
                items((artists.size + columns - 1) / columns, key = { artists[it * columns].name }) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(end = if (columns > 1) 8.dp else 0.dp)) {
                        repeat(columns) { column ->
                            val index = row * columns + column
                            val artist = artists.getOrNull(index)
                            Box(Modifier.weight(1f)) {
                                if (artist != null) {
                                    BrowseRow(
                                        text = artist.name,
                                        trailing = "${artist.albumCount} al",
                                        selected = index == selectedIndex,
                                        hasPlayingDescendant = artist.name == playingArtist,
                                        onTap = { onTap(index) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            ScrollIndicator(listState = listState, modifier = Modifier.matchParentSize().wrapContentWidth(Alignment.End))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumColumn(
    albums: List<IshellCore.AlbumRow>,
    selectedIndex: Int?,
    openAt: Int,
    playingAlbum: String?,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Pane(label = "albums", modifier = modifier, contentDescription = "álbuns") {
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = firstRowFor(openAt))
        BoxWithConstraints {
            val showYear = maxWidth - ROW_SIDES + 16.dp >= charsWidth(ALBUM_TITLE_MIN_CHARS + ALBUM_TRAILING_CHARS)
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                items(albums.size, key = { "${albums[it].title}-$it" }) { index ->
                    val album = albums[index]
                    val trailing = buildString {
                        append(album.trackCount)
                        if (showYear) album.year?.let { append(" · "); append(it) }
                    }
                    BrowseRow(
                        text = album.title ?: "unknown album",
                        trailing = trailing,
                        selected = index == selectedIndex,
                        hasPlayingDescendant = album.title != null && album.title == playingAlbum,
                        onTap = { onTap(index) },
                    )
                }
            }
            ScrollIndicator(listState = listState, modifier = Modifier.matchParentSize().wrapContentWidth(Alignment.End))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackColumn(
    tracks: List<IshellCore.TrackRow>,
    selectedIndex: Int?,
    playingTrackId: String?,
    isPlaying: Boolean,
    onTap: (Int) -> Unit,
    onHold: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Pane(label = "tracks", modifier = modifier, contentDescription = "faixas") {
        // Opens on the selected track: a track opened from elsewhere (mode 8's `top`) is in view.
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = firstRowFor(selectedIndex ?: 0))
        Box {
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                items(tracks.size, key = { tracks[it].id }) { index ->
                    val track = tracks[index]
                    BrowseRow(
                        text = track.title,
                        trailing = track.durationMs?.let { formatMs(it) },
                        selected = index == selectedIndex,
                        isCurrent = track.id == playingTrackId,
                        isPlaying = isPlaying,
                        onTap = { onTap(index) },
                        onHold = { onHold(index) },
                    )
                }
            }
            ScrollIndicator(listState = listState, modifier = Modifier.matchParentSize().wrapContentWidth(Alignment.End))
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
    /** Whether this exact row is the one Media3 has loaded — distinct from [isPlaying], the global playing/paused state (docs/design.md §5.1). */
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    hasPlayingDescendant: Boolean = false,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val background = if (selected) tokens.selection else Color.Transparent
    val foreground = if (selected) tokens.selectionText else tokens.fg

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.minLineHeightDp.dp)
            .background(background)
            .combinedClickable(onClick = onTap, onLongClick = onHold)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            when {
                isCurrent -> {
                    val playbackState = if (isPlaying) PlayingState.Playing else PlayingState.Paused
                    PlayingIndicator(state = playbackState, modifier = Modifier.size(width = 8.dp, height = textSizeDp(-3)))
                    BasicText(" ", style = TextStyle(fontFamily = IshellFontFamily, fontSize = density.textSp()))
                }
                hasPlayingDescendant -> {
                    BasicText(
                        "• ",
                        style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                    )
                }
                else -> {
                    BasicText("  ", style = TextStyle(fontFamily = IshellFontFamily, fontSize = density.textSp()))
                }
            }
            BasicText(
                text = text,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                style = TextStyle(color = foreground, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        }
        trailing?.let {
            BasicText(
                text = it,
                modifier = Modifier.padding(start = 8.dp),
                style = TextStyle(color = if (selected) foreground else tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        }
    }
}

/** Between the cover, the lines and the chip of [PreviewColumn]. */
private val PREVIEW_GAPS = 24.dp
private val PREVIEW_COVER_MIN = 40.dp

/** The landscape third column: same content as [PreviewPaneHorizontal], laid out vertically with a bigger cover. */
@Composable
private fun PreviewColumn(track: IshellCore.TrackRow?, plays: PreviewPlays?, onOpenAddTo: () -> Unit, loadCover: suspend (String) -> ByteArray?, modifier: Modifier = Modifier) {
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
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        } else {
            val cover by produceState<ByteArray?>(initialValue = null, track.uri) { value = loadCover(track.uri) }
            val titleStyle = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp())
            val measurer = rememberTextMeasurer()
            val lines = lineHeightDp(-1) * 2 + PREVIEW_GAPS + IshellDensity.MIN_TOUCH_DP.dp
            BoxWithConstraints {
                // The cover gives way to the text under it, and goes when there's only a strip left for it.
                val title = with(LocalDensity.current) { measurer.measure(track.title, titleStyle, constraints = Constraints(maxWidth = constraints.maxWidth)).size.height.toDp() }
                val coverHeight = (maxHeight - title - lines).coerceAtMost(160.dp)
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    if (coverHeight >= PREVIEW_COVER_MIN) {
                        TrackCover(coverArt = cover, seed = track.id.hashCode(), modifier = Modifier.padding(bottom = 12.dp).fillMaxWidth().height(coverHeight))
                    }
                    BasicText(text = track.title, style = titleStyle)
                    PreviewDetailLine(track, modifier = Modifier.padding(top = 2.dp))
                    PreviewPlaysLine(track, plays)
                    AddToChip(onOpenAddTo, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

/** The portrait bottom bar: small cover beside the text, same content as [PreviewColumn]. */
@Composable
private fun PreviewPaneHorizontal(track: IshellCore.TrackRow?, plays: PreviewPlays?, onOpenAddTo: () -> Unit, loadCover: suspend (String) -> ByteArray?, modifier: Modifier = Modifier) {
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
                style = TextStyle(color = tokens.dim, fontFamily = IshellFontFamily, fontSize = density.textSp()),
            )
        } else {
            val cover by produceState<ByteArray?>(initialValue = null, track.uri) { value = loadCover(track.uri) }
            Row {
                TrackCover(coverArt = cover, seed = track.id.hashCode(), modifier = Modifier.size(64.dp))
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    BasicText(track.title, style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()))
                    PreviewDetailLine(track, modifier = Modifier.padding(top = 2.dp))
                    PreviewPlaysLine(track, plays)
                    AddToChip(onOpenAddTo, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

/** `+ adicionar a…` (docs/design.md §5.1), reachable from the library preview the same way as from the queue's action row. */
@Composable
private fun AddToChip(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    BasicText(
        text = "[+ adicionar a…]",
        modifier = modifier
            .heightIn(min = 44.dp)
            .combinedClickable(onClick = onClick)
            .semantics { contentDescription = "adicionar a" },
        style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp(-1)),
    )
}

/** `plays 9 · last 2d` (docs/design.md §6.4) — nothing until [plays] is for [track], so a previous track's count never shows. */
@Composable
private fun PreviewPlaysLine(track: IshellCore.TrackRow, plays: PreviewPlays?, modifier: Modifier = Modifier) {
    if (plays == null || plays.recordingId != track.id) return
    PreviewLine(
        text = formatPlaysLine(plays.playCount, plays.lastPlayedAtUnixMs, System.currentTimeMillis()),
        modifier = modifier,
    )
}

/** `2:29 · mp3 · 2024`, without its last parts when they don't fit. */
@Composable
private fun PreviewLine(text: String, modifier: Modifier) {
    val parts = text.split(" · ")
    FitText(
        parts.indices.reversed().map { AnnotatedString(parts.take(it + 1).joinToString(" · ")) },
        TextStyle(color = IshellTheme.tokens.dim, fontFamily = IshellFontFamily, fontSize = IshellTheme.density.textSp(-1)),
        modifier,
    )
}

@Composable
private fun PreviewDetailLine(track: IshellCore.TrackRow, modifier: Modifier = Modifier) {
    val timeAndCodec = buildString {
        track.durationMs?.let { append(formatMs(it)) }
        track.codec?.let { if (isNotEmpty()) append(" · "); append(it) }
        track.year?.let { if (isNotEmpty()) append(" · "); append(it) }
    }
    if (timeAndCodec.isNotEmpty()) {
        PreviewLine(timeAndCodec, modifier)
    }
}
