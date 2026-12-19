// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.monitor

import com.ishell.app.codecLabel
import com.ishell.app.command.Echo
import com.ishell.app.jobs.JobRow
import com.ishell.app.jobs.JobState
import com.ishell.app.ui.theme.IshellTokens
import com.ishell.player.monitor.TrackTech
import androidx.compose.ui.graphics.Color
import java.util.Locale
import kotlin.math.roundToInt

/** Every value mode 7 prints (docs/design.md §6.7), pure; whatever isn't known is `—`, never a guess. */
object MonitorFormat {
    const val UNKNOWN = "—"
    const val TAGGED = "✓ tag"
    private const val MINUS = "−"

    /** `mp3 cbr`; the second word only when [mode] was read from the file. */
    fun codec(sampleMimeType: String?, mode: BitrateMode?): String {
        val codec = codecLabel(sampleMimeType) ?: return UNKNOWN
        return if (mode == null) codec else "$codec ${mode.token}"
    }

    /** `320 kbps` as declared by the format, else `~256 kbps`: the file's average. */
    fun rate(bitrateBps: Int?, sizeBytes: Long?, durationMs: Long): String = when {
        bitrateBps != null && bitrateBps > 0 -> "${(bitrateBps / 1000.0).roundToInt()} kbps"
        sizeBytes != null && sizeBytes > 0 && durationMs > 0 -> "~${(sizeBytes * 8.0 / durationMs).roundToInt()} kbps"
        else -> UNKNOWN
    }

    /** `44.1k 16b st`. */
    fun fmt(sampleRateHz: Int?, bitsPerSample: Int?, channelCount: Int?): String {
        val parts = listOfNotNull(
            sampleRateHz?.let { "${(it / 1000.0).toString().removeSuffix(".0")}k" },
            bitsPerSample?.let { "${it}b" },
            when (channelCount) {
                null -> null
                1 -> "mono"
                2 -> "st"
                else -> "${channelCount}ch"
            },
        )
        return if (parts.isEmpty()) UNKNOWN else parts.joinToString(" ")
    }

    /** `12.3 MB` (decimal megabytes). */
    fun size(bytes: Long?): String = when {
        bytes == null || bytes <= 0 -> UNKNOWN
        bytes < 1_000_000 -> "${(bytes / 1000.0).roundToInt().coerceAtLeast(1)} kB"
        else -> "${oneDecimal(bytes / 1_000_000.0)} MB"
    }

    fun tag(present: Boolean): String = if (present) TAGGED else UNKNOWN

    /** `rms −14.2 dB`. */
    fun rms(db: Float?): String = if (db == null) "rms $UNKNOWN" else "rms ${signed(db.toDouble())} dB"

    fun latency(ms: Int?): String = if (ms == null) UNKNOWN else "~$ms ms"

    fun percent(value: Int?): String = if (value == null) UNKNOWN else "$value%"

    fun cpu(percent: Double?): String = if (percent == null) UNKNOWN else "${oneDecimal(percent)}%"

    /** `−2%/h`, `−0.4%/h` under 1, `+` while charging. */
    fun battery(reading: BatteryReading): String = when (reading) {
        BatteryReading.Unknown -> UNKNOWN
        BatteryReading.Charging -> "+"
        is BatteryReading.Drain -> {
            val value = if (reading.percentPerHour < 0.95) oneDecimal(reading.percentPerHour) else reading.percentPerHour.roundToInt().toString()
            "$MINUS$value%/h"
        }
    }

    /** How many of the buffer bar's [BUFFER_BLOCKS] are lit. */
    fun bufferBlocks(percent: Int?): Int = ((percent ?: 0) * BUFFER_BLOCKS / 100.0).roundToInt().coerceIn(0, BUFFER_BLOCKS)

    /** The echo on entering the mode: `: jobs · 1 run · 3 done`, with `wait` only when something waits. */
    fun jobsEcho(jobs: List<JobRow>): Echo {
        val run = jobs.count { it.state == JobState.Run }
        val wait = jobs.count { it.state == JobState.Wait }
        val done = jobs.count { it.state == JobState.Done }
        val parts = listOfNotNull("$run run", "$wait wait".takeIf { wait > 0 }, "$done done")
        return Echo(
            commandText = ": jobs · ${parts.joinToString(" · ")}",
            announcement = "jobs: $run rodando, $wait esperando, $done concluídos",
        )
    }

    /** `wait` is `warn`, never the `selection` yellow the board drew (docs/design.md §2). */
    fun stateColor(state: JobState, tokens: IshellTokens): Color = when (state) {
        JobState.Run -> tokens.ok
        JobState.Wait -> tokens.warn
        JobState.Done -> tokens.dim
    }

    private fun oneDecimal(value: Double): String = "%.1f".format(Locale.ROOT, value)

    private fun signed(value: Double): String {
        val text = oneDecimal(kotlin.math.abs(value))
        return if (value < 0 && text != "0.0") "$MINUS$text" else text
    }

    const val BUFFER_BLOCKS = 8
}

/** The `track` pane's six values. */
data class TrackFields(
    val codec: String = MonitorFormat.UNKNOWN,
    val rate: String = MonitorFormat.UNKNOWN,
    val fmt: String = MonitorFormat.UNKNOWN,
    val size: String = MonitorFormat.UNKNOWN,
    val hasMbid: Boolean = false,
    val hasAcoustId: Boolean = false,
) {
    companion object {
        fun of(tech: TrackTech, file: AudioFileFacts, durationMs: Long) = TrackFields(
            codec = MonitorFormat.codec(tech.sampleMimeType, file.bitrateMode),
            rate = MonitorFormat.rate(tech.bitrateBps, file.sizeBytes, durationMs),
            fmt = MonitorFormat.fmt(tech.sampleRateHz, tech.bitsPerSample, tech.channelCount),
            size = MonitorFormat.size(file.sizeBytes),
            hasMbid = tech.hasMusicBrainzId,
            hasAcoustId = tech.hasAcoustId,
        )
    }
}
