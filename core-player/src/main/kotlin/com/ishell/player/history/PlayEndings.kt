// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.history

/** How the player got to another queue entry: Media3's `MEDIA_ITEM_TRANSITION_REASON_*`, without depending on it. */
enum class ItemTransition { Auto, Repeat, Seek, QueueChanged }

/**
 * Decides the [PlayEndReason] of the play that just ended (docs/design.md
 * §6.8). The core's `most_skipped` counts [PlayEndReason.Skipped], so that
 * one is only for the user skipping: next, previous, or choosing another
 * track. A queue that changes under the track (the track removed, another
 * playlist checked out) stops it, and says nothing about liking it.
 */
class PlayEndings {
    private var current: TrackedItem? = null
    private var lastPickId: Long? = null

    /** The player is now on [next]; `null` when it's still the same queue entry, so the play goes on. */
    fun onTransition(next: TrackedItem?, transition: ItemTransition): PlayEndReason? {
        val previous = current
        if (transition == ItemTransition.QueueChanged && next != null && next.itemKey == previous?.itemKey) return null
        // The id stays on the entry while it's in the queue: it only means a pick the first time. The entry's
        // key can't tell: the core keeps it when the same track is picked again from the same album.
        val justPicked = next?.pickId != null && next.pickId != lastPickId
        if (justPicked) lastPickId = next.pickId
        current = next
        return when (transition) {
            ItemTransition.Auto, ItemTransition.Repeat -> PlayEndReason.Completed
            ItemTransition.Seek -> PlayEndReason.Skipped
            ItemTransition.QueueChanged ->
                // Picking the track that's already playing restarts it; that isn't skipping it.
                if (justPicked && next.recordingId != previous?.recordingId) PlayEndReason.Skipped else PlayEndReason.Stopped
        }
    }

    /** The last track of the queue played to its end, with repeat off. */
    fun onQueueEnded(): PlayEndReason = PlayEndReason.Completed

    /** The player stopped before the track's end: the user stopped it, or it failed. */
    fun onPlayerStopped(failed: Boolean): PlayEndReason = if (failed) PlayEndReason.Error else PlayEndReason.Stopped
}
