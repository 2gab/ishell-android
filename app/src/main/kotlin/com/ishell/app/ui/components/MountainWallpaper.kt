// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.ishell.app.config.IshellConfig
import com.ishell.app.modes.ModeRegistry
import com.ishell.app.ui.VisualizerCanvas
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.app.ui.theme.IshellTokens
import com.ishell.app.wallpaper.UserImage
import com.ishell.player.VizStyle
import kotlin.math.roundToInt

/**
 * Wallpaper options (docs/design.md §2, §6.9's `look` → `wallpaper` picker).
 * [None] is a solid `bg`, "estilo terminal"; [Mountains] is the stepped
 * skyline of the boards; [Cava] is the visualizer itself; [System] is the
 * phone's wallpaper, behind the window; [Image] is the user's picture.
 */
enum class WallpaperStyle { None, Mountains, Cava, System, Image }

/** How strong the `cava` wallpaper is: enough to be seen, not to compete with the text over it. */
private const val CAVA_ALPHA = 0.45f

/**
 * What's behind [mode]'s screen: the player has a key of its own, every
 * other mode shares `wallpaper`. With the visualizer off there is no `cava`
 * to draw, so it gives way to the mountains. A picture that can't be read
 * gives way to the key's default; until it is read, there is only `bg`.
 */
internal fun wallpaperFor(config: IshellConfig, mode: Int, image: UserImage<*> = UserImage.Pending): WallpaperStyle {
    fun chosen(from: IshellConfig) = if (mode == ModeRegistry.PLAYER) from.playerWallpaper else from.wallpaper
    val wanted = chosen(config).let { if (it == IshellConfig.Wallpaper.Image && image is UserImage.Unreadable) chosen(IshellConfig()) else it }
    return when (wanted) {
        IshellConfig.Wallpaper.Cava -> if (config.viz == VizStyle.Off) WallpaperStyle.Mountains else WallpaperStyle.Cava
        IshellConfig.Wallpaper.Mountains -> WallpaperStyle.Mountains
        IshellConfig.Wallpaper.System -> WallpaperStyle.System
        IshellConfig.Wallpaper.Image -> if (image is UserImage.Ready) WallpaperStyle.Image else WallpaperStyle.None
        IshellConfig.Wallpaper.None -> WallpaperStyle.None
    }
}

/** Whether either key wants the phone's wallpaper, so the window has to let it through. */
internal val IshellConfig.showsSystemWallpaper: Boolean
    get() = wallpaper == IshellConfig.Wallpaper.System || playerWallpaper == IshellConfig.Wallpaper.System

/** Whether a picture ([WallpaperStyle.System] or [WallpaperStyle.Image]) is behind the panes. It can have any color. */
val LocalPictureWallpaper = compositionLocalOf { false }

/** For text outside any pane: over a picture, the same solid backing the hints have, since no amount of dimming guarantees its contrast. */
@Composable
fun Modifier.backedOverPicture(): Modifier {
    if (!LocalPictureWallpaper.current) return this
    val color = IshellTheme.tokens.panelOpaque
    return drawBehind {
        val outset = 4.dp.toPx()
        drawRect(color, topLeft = Offset(-outset, 0f), size = Size(size.width + outset * 2, size.height))
    }
}

/** Dispatches to the current [WallpaperStyle]; [WallpaperStyle.None] draws nothing (the screen's own solid `bg` already shows). [setsBarCount] is `cava`'s, see [VisualizerCanvas]. */
@Composable
fun Wallpaper(
    style: WallpaperStyle,
    vizStyle: VizStyle,
    modifier: Modifier = Modifier,
    setsBarCount: Boolean = true,
    image: ImageBitmap? = null,
    dimPercent: Int = 0,
) {
    val dim = IshellTheme.tokens.bg.copy(alpha = dimPercent / 100f)
    when (style) {
        WallpaperStyle.None -> {}
        WallpaperStyle.Mountains -> MountainWallpaper(modifier)
        // A hole in everything drawn so far: what's behind the window shows through it.
        WallpaperStyle.System -> Canvas(modifier) {
            drawRect(Color.Transparent, blendMode = BlendMode.Clear)
            drawRect(dim)
        }
        WallpaperStyle.Image -> if (image != null) {
            Image(image, contentDescription = null, modifier = modifier.drawWithContent { drawContent(); drawRect(dim) }, contentScale = ContentScale.Crop)
        }
        WallpaperStyle.Cava -> VisualizerCanvas(vizStyle, modifier.alpha(CAVA_ALPHA).clearAndSetSemantics {}, setsBarCount)
    }
}

/**
 * The skyline's geometry, on a 390×844dp board: each layer is a staircase of
 * (x where a step starts, y of its top), closed down to the bottom edge.
 */
internal object MountainShape {
    const val WIDTH = 390f
    const val HEIGHT = 844f

    val far = listOf(
        0 to 560, 30 to 540, 60 to 520, 90 to 500, 120 to 520, 150 to 480, 180 to 460,
        210 to 490, 240 to 470, 270 to 440, 300 to 470, 330 to 500, 360 to 520,
    )
    val middle = listOf(
        0 to 640, 40 to 610, 80 to 590, 110 to 620, 150 to 600, 190 to 570,
        220 to 600, 260 to 580, 300 to 610, 340 to 590,
    )
    val near = listOf(0 to 720, 50 to 700, 100 to 690, 160 to 710, 210 to 680, 270 to 700, 330 to 690)

    /** Top-left corners; each star is [STAR_SIZE] wide. They hang from the top, the layers stand on the bottom. */
    val stars = listOf(38 to 60, 120 to 140, 300 to 90, 350 to 300, 70 to 420, 250 to 380)
    const val STAR_SIZE = 2f
}

/** The layers' colors, from the theme's own: the two far ones are `bg` tinted with `deepDark`, the near one `deepDark` itself, translucent. */
internal data class MountainColors(val far: Color, val middle: Color, val near: Color, val star: Color) {
    companion object {
        fun of(tokens: IshellTokens) = MountainColors(
            far = tokens.deepDark.copy(alpha = 0.18f).compositeOver(tokens.bg),
            middle = tokens.deepDark.copy(alpha = 0.35f).compositeOver(tokens.bg),
            near = tokens.deepDark.copy(alpha = 0.55f),
            star = tokens.deep.copy(alpha = 0.5f),
        )
    }
}

/**
 * Three dark stepped layers and a few stars ([MountainShape]): x scales to
 * the width, the layers keep their height and stand on the bottom of the
 * *screen*, as on the board, so the bars below this area hide their feet
 * instead of pushing them up.
 */
@Composable
fun MountainWallpaper(modifier: Modifier = Modifier) {
    val colors = MountainColors.of(IshellTheme.tokens)
    var above by remember { mutableIntStateOf(0) }
    var below by remember { mutableIntStateOf(0) }
    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { area ->
                above = area.positionInRoot().y.roundToInt()
                below = area.findRootCoordinates().size.height - above - area.size.height
            }
            .clipToBounds()
            .drawWithCache {
                val scaleX = size.width / MountainShape.WIDTH
                val bottom = size.height + below
                fun staircase(steps: List<Pair<Int, Int>>) = Path().apply {
                    moveTo(0f, bottom)
                    steps.forEachIndexed { index, (x, y) ->
                        val top = bottom - (MountainShape.HEIGHT - y).dp.toPx()
                        lineTo(x * scaleX, top)
                        lineTo((steps.getOrNull(index + 1)?.first?.toFloat() ?: MountainShape.WIDTH) * scaleX, top)
                    }
                    lineTo(size.width, bottom)
                    close()
                }
                val layers = listOf(
                    staircase(MountainShape.far) to colors.far,
                    staircase(MountainShape.middle) to colors.middle,
                    staircase(MountainShape.near) to colors.near,
                )
                val star = MountainShape.STAR_SIZE.dp.toPx()
                onDrawBehind {
                    MountainShape.stars.forEach { (x, y) -> drawRect(colors.star, Offset(x * scaleX, y.dp.toPx() - above), Size(star, star)) }
                    layers.forEach { (path, color) -> drawPath(path, color) }
                }
            },
    )
}
