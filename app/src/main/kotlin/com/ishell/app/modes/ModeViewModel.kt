// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.modes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val KEY_CURRENT_MODE = "current_mode"

/**
 * Holds only the current mode number — survives rotation and process death
 * via [SavedStateHandle] (docs/android.md §6, "Android — navegação e ciclo
 * de vida do modo"). Deliberately separate from [com.ishell.app.PlayerViewModel]:
 * switching modes never touches playback state.
 */
class ModeViewModel(private val savedStateHandle: SavedStateHandle) : ViewModel() {

    private val _currentMode = MutableStateFlow(savedStateHandle.get<Int>(KEY_CURRENT_MODE) ?: ModeRegistry.HOME)
    val currentMode: StateFlow<Int> = _currentMode

    /** Returns `false` (and does nothing) if [number] isn't an implemented mode. */
    fun switchTo(number: Int): Boolean {
        if (!ModeRegistry.exists(number)) return false
        _currentMode.value = number
        savedStateHandle[KEY_CURRENT_MODE] = number
        return true
    }

    fun goHome() {
        switchTo(ModeRegistry.HOME)
    }
}
