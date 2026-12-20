// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.lock

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the app ignores touches (docs/design.md §3.2). App-wide, not in a
 * screen: turning the screen off can lock it with no Activity on, and a
 * rotation must not unlock it. Never saved: the app always starts unlocked.
 */
class TouchLock {
    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    fun lock() {
        _locked.value = true
    }

    fun unlock() {
        _locked.value = false
    }

    /** The screen went off; locks only with [enabled] (`lock_on_screen_off`). */
    fun onScreenOff(enabled: Boolean) {
        if (enabled) lock()
    }

    companion object {
        /** How long the padlock is held to unlock. */
        const val HOLD_MS = 1_000L
    }
}
