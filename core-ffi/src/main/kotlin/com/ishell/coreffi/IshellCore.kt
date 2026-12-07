// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.coreffi

import uniffi.ishell_core_ffi.CoreEvent
import uniffi.ishell_core_ffi.EventListener as UniffiEventListener
import uniffi.ishell_core_ffi.coreVersion as uniffiCoreVersion
import uniffi.ishell_core_ffi.ping as uniffiPing

/**
 * Thin Kotlin facade over the uniffi-generated `uniffi.ishell_core_ffi` bindings.
 *
 * Callers outside this module should go through here rather than importing
 * `uniffi.ishell_core_ffi.*` directly, so the generated package stays an
 * implementation detail of :core-ffi.
 */
object IshellCore {

    fun version(): String = uniffiCoreVersion()

    fun interface EventListener {
        fun onEvent(event: Event)
    }

    sealed interface Event {
        data class Pong(val nonce: Long, val atUnixMs: Long) : Event
    }

    /**
     * Synchronous; the core delivers the event on the calling thread before
     * `ping` returns, including when called from a non-main thread.
     */
    fun ping(nonce: Long, listener: EventListener) {
        uniffiPing(
            object : UniffiEventListener {
                override fun onEvent(event: CoreEvent) {
                    listener.onEvent(event.toPublic())
                }
            },
            nonce.toULong(),
        )
    }

    private fun CoreEvent.toPublic(): Event =
        when (this) {
            is CoreEvent.Pong -> Event.Pong(nonce = nonce.toLong(), atUnixMs = atUnixMs.toLong())
        }
}
