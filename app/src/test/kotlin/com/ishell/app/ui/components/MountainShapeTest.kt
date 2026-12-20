// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The staircases, written out as polygon points, are the approved board's. */
class MountainShapeTest {

    private fun points(steps: List<Pair<Int, Int>>): String {
        val corners = steps.flatMapIndexed { index, (x, y) -> listOf(x to y, (steps.getOrNull(index + 1)?.first ?: 390) to y) }
        return (corners + listOf(390 to 844, 0 to 844)).joinToString(" ") { (x, y) -> "$x,$y" }
    }

    @Test
    fun `each layer is the board's polygon`() {
        assertEquals(
            "0,560 30,560 30,540 60,540 60,520 90,520 90,500 120,500 120,520 150,520 150,480 180,480 180,460 210,460 " +
                "210,490 240,490 240,470 270,470 270,440 300,440 300,470 330,470 330,500 360,500 360,520 390,520 390,844 0,844",
            points(MountainShape.far),
        )
        assertEquals(
            "0,640 40,640 40,610 80,610 80,590 110,590 110,620 150,620 150,600 190,600 190,570 220,570 220,600 260,600 " +
                "260,580 300,580 300,610 340,610 340,590 390,590 390,844 0,844",
            points(MountainShape.middle),
        )
        assertEquals(
            "0,720 50,720 50,700 100,700 100,690 160,690 160,710 210,710 210,680 270,680 270,700 330,700 330,690 390,690 390,844 0,844",
            points(MountainShape.near),
        )
    }

    @Test
    fun `layers stack from far to near`() {
        assertTrue(MountainShape.far.maxOf { it.second } < MountainShape.middle.minOf { it.second })
        assertTrue(MountainShape.middle.maxOf { it.second } < MountainShape.near.minOf { it.second })
    }
}
