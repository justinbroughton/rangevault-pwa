package com.rangevault.domain

import kotlin.math.roundToInt
import kotlin.time.TimeSource

const val PREF_DRY_FIRE_DIAG_UNLOCKED = "dry_fire_diag_unlocked"

/**
 * Opt-in, in-memory-only numeric diagnostics ring buffer for the Dry-Fire Par Timer.
 * Stores ZERO audio data and records nothing unless unlocked via the hidden 7-tap header gesture.
 */
object DryFireDiagnosticsBuffer {
    const val MAX_EVENTS = 40

    private val entries = ArrayDeque<String>(MAX_EVENTS)
    private var enabled: Boolean = false
    private var originMark: TimeSource.Monotonic.ValueTimeMark? = null
    private var spikeSeq: Int = 0
    private var versionListener: ((Int) -> Unit)? = null
    private var versionCounter: Int = 0

    val isEnabled: Boolean
        get() = enabled

    val eventCount: Int
        get() = entries.size

    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        if (!value) {
            clear()
        }
    }

    fun setChangeListener(listener: ((Int) -> Unit)?) {
        versionListener = listener
    }

    fun clear() {
        entries.clear()
        originMark = null
        spikeSeq = 0
        bumpVersion()
    }

    fun recordGoBeep(frequencyHz: Int, durationMs: Int, blankedMic: Boolean) {
        if (!enabled) return
        originMark = TimeSource.Monotonic.markNow()
        append("+0ms GO_BEEP ${frequencyHz}Hz ${durationMs}ms blank=$blankedMic")
    }

    fun recordParBeep(frequencyHz: Int, durationMs: Int, blankedMic: Boolean) {
        if (!enabled) return
        val ms = elapsedMs()
        append("+${ms}ms PAR_BEEP ${frequencyHz}Hz ${durationMs}ms blank=$blankedMic")
    }

    fun recordSpike(
        spike: AcousticSpikeEvent,
        decision: SpikeDecision,
        blockedByLockout: Boolean = false
    ) {
        if (!enabled) return
        val ms = elapsedMs()
        val seq = ++spikeSeq
        val outcome = when {
            blockedByLockout -> "LOCKOUT"
            decision.accepted -> "ACC (${decision.reason.name})"
            else -> "REJ (${decision.reason.name})"
        }
        append("+${ms}ms SPIKE #$seq ${formatMetrics(spike)} -> $outcome")
    }

    fun recordDroppedCrest(spike: AcousticSpikeEvent) {
        if (!enabled) return
        val ms = elapsedMs()
        val seq = ++spikeSeq
        append("+${ms}ms SPIKE #$seq ${formatMetrics(spike)} -> DROP_CREST")
    }

    fun formatReport(
        firearmName: String,
        clickClass: FirearmClickClass,
        sensitivity: Float,
        drawLockoutSec: Double
    ): String {
        val sensPct = (sensitivity.coerceIn(0f, 1f) * 100f).roundToInt()
        val lockoutStr = DryFireTimerEngine.formatSeconds(drawLockoutSec)
        val header = "RangeVault Dry-Fire Diagnostics ($firearmName • ${clickClass.name} • sens=${sensPct}% • lockout=${lockoutStr}s)"
        return if (entries.isEmpty()) {
            "$header\n(no events recorded yet)"
        } else {
            buildString {
                append(header)
                for (line in entries) {
                    append('\n')
                    append(line)
                }
            }
        }
    }

    private fun elapsedMs(): Long =
        originMark?.elapsedNow()?.inWholeMilliseconds ?: -1L

    private fun append(line: String) {
        if (entries.size >= MAX_EVENTS) {
            entries.removeFirst()
        }
        entries.addLast(line)
        bumpVersion()
    }

    private fun bumpVersion() {
        versionCounter++
        versionListener?.invoke(versionCounter)
    }

    private fun formatMetrics(s: AcousticSpikeEvent): String =
        "pk=${fmt(s.peak, 3)} cr=${fmt(s.crestFactor, 2)} cent=${s.centroidHz.roundToInt()} " +
            "p10=${fmt(s.pct10k, 2)} p12=${fmt(s.pct12k, 2)} a10=${fmt(s.abs10k, 2)} " +
            "e6=${fmt(s.earlyEnergy6Ms, 3)} e20=${fmt(s.impulseEnergy20Ms, 3)} tail=${fmt(s.tailEnergyMs, 3)} dur=${s.dur20Ms}"

    private fun fmt(v: Double, decimals: Int): String {
        val factor = when (decimals) {
            2 -> 100.0
            3 -> 1000.0
            else -> 10.0
        }
        val scaled = (v * factor).roundToInt()
        val sign = if (scaled < 0) "-" else ""
        val absVal = if (scaled < 0) -scaled else scaled
        val whole = absVal / factor.toInt()
        val frac = (absVal % factor.toInt()).toString().padStart(decimals, '0')
        return "$sign$whole.$frac"
    }
}
