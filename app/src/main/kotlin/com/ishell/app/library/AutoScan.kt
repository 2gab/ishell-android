// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.library

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * When the library is read again without being asked to (docs/design.md
 * §6.4): the app came to the front, or Android said its media changed.
 * Copying an album is dozens of such notices, so they are gathered for
 * [settle] and answered by one [scan]; what arrives while it runs gets one
 * more, never two at a time.
 */
class AutoScan(scope: CoroutineScope, private val settle: Duration = SETTLE, private val scan: suspend () -> Unit) {
    private val requests = Channel<Duration>(Channel.CONFLATED)

    init {
        scope.launch {
            for (wait in requests) {
                delay(wait)
                requests.tryReceive()
                scan()
            }
        }
    }

    /** The app came to the front: there is nothing to wait for. */
    fun appOpened() {
        requests.trySend(Duration.ZERO)
    }

    fun mediaChanged() {
        requests.trySend(settle)
    }

    private companion object {
        /** Long enough for Android to have read the tags of a file that just arrived. */
        val SETTLE = 2.seconds
    }
}
