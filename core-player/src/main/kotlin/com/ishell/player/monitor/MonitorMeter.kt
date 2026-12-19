// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player.monitor

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue

/** What mode 7's `levels` and `waveform` draw; [levels] is `null` with no audio to measure. */
data class MeterFrame(val levels: StereoLevels? = null, val waveform: List<Float> = emptyList())

/**
 * Process-wide latest [MeterFrame], as `VisualizerDisplay` is for the bars.
 * Observing [frame] *is* what turns the measuring on ([isCapturing]), so it
 * must be collected lifecycle-aware and only by mode 7. It doesn't depend on
 * `viz`: with `viz = off` mode 7 still measures, and the FFT stays off.
 */
object MonitorMeterDisplay {
    private val _frame = MutableStateFlow(MeterFrame())
    val frame: StateFlow<MeterFrame> = _frame.asStateFlow()

    internal val subscriberCount: StateFlow<Int> = _frame.subscriptionCount
    val isCapturing: Boolean get() = subscriberCount.value > 0

    internal fun publish(frame: MeterFrame) {
        _frame.value = frame
    }
}

/**
 * Feeds [MonitorMeterDisplay] from the visualizer's own PCM tee: [onPcm] on
 * the playback thread sums levels into ~100 ms blocks (nothing at all while
 * mode 7 is off screen), and a background loop publishes one frame every
 * [FRAME_INTERVAL_MS].
 *
 * The sink is fed in bursts, ahead of what's heard, so the loop takes one
 * block per tick from a queue instead of everything that arrived: the meters
 * move evenly and stay close to the audible position.
 */
class MonitorMeter(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val queue = ConcurrentLinkedQueue<LevelBlock>()
    private val blocks = LevelBlocks(queue::add)
    private val recent = ArrayDeque<LevelBlock>()
    private val waveform = WaveformWindow()

    private val isPlaying = MutableStateFlow(false)
    private var loop: Job? = null
    private var lastActiveMs = Long.MIN_VALUE / 2

    private val coordinator = scope.launch {
        combine(isPlaying, MonitorMeterDisplay.subscriberCount) { playing, subscribers -> playing to (subscribers > 0) }
            .distinctUntilChanged()
            .collect { (playing, watched) ->
                stopLoop()
                // Playing unseen: from here on the window has a hole in it.
                if (playing && !watched) pausedOnScreen = false
                if (playing && watched) startLoop()
                // Paused in front of the user: the bars empty, the waveform stays where it stopped.
                if (!playing && watched) MonitorMeterDisplay.publish(MonitorMeterDisplay.frame.value.copy(levels = null))
            }
    }

    fun setPlaying(playing: Boolean) {
        isPlaying.value = playing
    }

    fun onPcm(buffer: ByteBuffer, encoding: Int, channelCount: Int, sampleRateHz: Int) {
        if (!MonitorMeterDisplay.isCapturing) return
        blocks.add(buffer, encoding, channelCount, sampleRateHz)
    }

    /** Seek or new stream (playback thread): what was buffered is no longer about to be heard. */
    fun onFlush() {
        blocks.reset()
        queue.clear()
    }

    fun shutdown() {
        coordinator.cancel()
        loop?.cancel()
        MonitorMeterDisplay.publish(MeterFrame())
    }

    private fun startLoop() {
        loop = scope.launch(dispatcher) {
            var emptyTicks = 0
            recent.clear()
            // Off screen for longer than a rotation takes: the old window isn't "the last 30 s" anymore.
            if (!pausedOnScreen && nowMs() - lastActiveMs > KEEP_WINDOW_MS) waveform.clear()
            pausedOnScreen = false
            while (isActive) {
                var block = queue.poll()
                // Catch up after a burst bigger than the sink's normal lead.
                while (block != null && queue.size > MAX_LEAD_BLOCKS) {
                    waveform.add(block.peak)
                    block = queue.poll()
                }
                if (block != null) {
                    emptyTicks = 0
                    waveform.add(block.peak)
                    recent.addLast(block)
                    while (recent.size > LEVEL_BLOCKS) recent.removeFirst()
                } else if (++emptyTicks > MAX_EMPTY_TICKS) {
                    recent.clear()
                }
                MonitorMeterDisplay.publish(MeterFrame(StereoLevels.of(recent), waveform.snapshot()))
                delay(FRAME_INTERVAL_MS)
            }
        }
    }

    /** The last stop was a pause with mode 7 still visible: no unseen audio, so the waveform goes on from there. */
    @Volatile private var pausedOnScreen = false

    private suspend fun stopLoop() {
        val running = loop ?: return
        if (!running.isActive) return
        running.cancelAndJoin()
        lastActiveMs = nowMs()
        pausedOnScreen = MonitorMeterDisplay.isCapturing
        queue.clear()
    }

    private companion object {
        const val FRAME_INTERVAL_MS = 100L

        /** `levels` averages this many blocks (300 ms), like a VU meter: readable, still quick. */
        const val LEVEL_BLOCKS = 3
        const val MAX_LEAD_BLOCKS = 15
        const val MAX_EMPTY_TICKS = 10
        const val KEEP_WINDOW_MS = 3_000L
    }
}
