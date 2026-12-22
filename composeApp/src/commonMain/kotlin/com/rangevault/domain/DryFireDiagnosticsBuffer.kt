package com.rangevault.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/**
 * Structured, numeric-only event captured in RAM during Dry-Fire timer sessions or the
 * optional 30-second Guided Click Report flow.
 *
 * ZERO audio is ever recorded, saved to disk, or uploaded.
 */
@Serializable
data class DryFireReportEvent(
    val offsetMs: Long,
    val kind: String, // GO_BEEP | PAR_BEEP | SPIKE | DROP_CREST
    val label: String = "unlabeled", // unlabeled | trigger_click | holster_noise | safety_noise
    val frequencyHz: Int? = null,
    val durationMs: Int? = null,
    val blankedMic: Boolean? = null,
    val classicAccepted: Boolean? = null,
    val classicReason: String? = null,
    val blockedByLockout: Boolean = false,
    val modelProb: Double? = null,
    val modelAccepted: Boolean? = null,
    val peak: Double? = null,
    val crestFactor: Double? = null,
    val centroidHz: Double? = null,
    val hiLoRatio: Double? = null,
    val pct10k: Double? = null,
    val pct12k: Double? = null,
    val abs10k: Double? = null,
    val abs12k: Double? = null,
    val dur20Ms: Int? = null,
    val e6: Double? = null,
    val e20: Double? = null,
    val tail: Double? = null,
    val bandSpectrum: List<Double> = emptyList()
)

@Serializable
data class DryFireReportPayload(
    val schemaVersion: Int = 2,
    val createdAt: String,
    val firearmName: String,
    val manufacturer: String = "",
    val model: String = "",
    val clickClass: String,
    val sensitivity: Double,
    val drawLockoutSec: Double,
    val platform: String,
    val deviceInfo: String = "",
    val appVersion: String = "",
    val sampleRate: Int = 48000,
    val detectorMode: String = DryFireDetectorMode.CLASSIC_RULES.storageKey,
    val modelVersion: String = DryFireClickModelWeights.MODEL_VERSION,
    val guidedClickCount: Int = 0,
    val guidedHolsterCount: Int = 0,
    val holsterSkipped: Boolean = false,
    val guidedSafetyCount: Int = 0,
    val safetySkipped: Boolean = false,
    val userNote: String = "",
    val events: List<DryFireReportEvent> = emptyList()
) {
    fun toJson(): String = DryFireDiagnosticsBuffer.json.encodeToString(this)

    fun formatShareSummary(): String = buildString {
        append("RangeVault Click Report ($firearmName • $clickClass • sens=${(sensitivity * 100.0).roundToInt()}% • lockout=${DryFireTimerEngine.formatSeconds(drawLockoutSec)}s)")
        append("\nDevice: $platform")
        if (deviceInfo.isNotBlank()) append(" • $deviceInfo")
        if (appVersion.isNotBlank()) append(" • v$appVersion")
        if (guidedClickCount > 0 || guidedHolsterCount > 0 || guidedSafetyCount > 0) {
            append("\nGuided labels: $guidedClickCount real clicks, ")
            if (holsterSkipped) append("holster skipped") else append("$guidedHolsterCount holster sounds")
            append(", ")
            if (safetySkipped) append("safety skipped") else append("$guidedSafetyCount safety clicks")
        }
        if (userNote.isNotBlank()) append("\nNote: $userNote")
        append("\nEvents (${events.size}):")
        for (ev in events) {
            append('\n')
            append(DryFireDiagnosticsBuffer.formatEventLine(ev))
        }
    }

    companion object {
        /** Builds a safe display/grouping label strictly from Manufacturer + Model (never personal nicknames). */
        fun publicFirearmLabel(manufacturer: String?, model: String?): String {
            val mfr = manufacturer?.trim().orEmpty()
            val mdl = model?.trim().orEmpty()
            return listOf(mfr, mdl).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Unspecified" }.take(120)
        }
    }
}

/**
 * In-memory-only numeric diagnostics ring buffer for the Dry-Fire Par Timer.
 * Stores ZERO audio data and never writes to disk or network unless the user
 * explicitly taps "Send Report".
 */
object DryFireDiagnosticsBuffer {
    const val MAX_EVENTS = 40

    internal val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val entries = ArrayDeque<DryFireReportEvent>(MAX_EVENTS)
    private var enabled: Boolean = true
    private var originMark: TimeSource.Monotonic.ValueTimeMark? = null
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
        bumpVersion()
    }

    fun snapshotEvents(): List<DryFireReportEvent> = entries.toList()

    fun recordGoBeep(frequencyHz: Int, durationMs: Int, blankedMic: Boolean) {
        if (!enabled) return
        originMark = TimeSource.Monotonic.markNow()
        append(
            DryFireReportEvent(
                offsetMs = 0L,
                kind = "GO_BEEP",
                frequencyHz = frequencyHz,
                durationMs = durationMs,
                blankedMic = blankedMic
            )
        )
    }

    fun recordParBeep(frequencyHz: Int, durationMs: Int, blankedMic: Boolean) {
        if (!enabled) return
        append(
            DryFireReportEvent(
                offsetMs = elapsedMs(),
                kind = "PAR_BEEP",
                frequencyHz = frequencyHz,
                durationMs = durationMs,
                blankedMic = blankedMic
            )
        )
    }

    fun recordSpike(
        spike: AcousticSpikeEvent,
        decision: SpikeDecision,
        blockedByLockout: Boolean = false,
        label: String = "unlabeled",
        modelPrediction: ModelPrediction? = null
    ) {
        if (!enabled) return
        append(
            buildSpikeEvent(
                kind = "SPIKE",
                spike = spike,
                label = label,
                classicAccepted = decision.accepted,
                classicReason = decision.reason.name,
                blockedByLockout = blockedByLockout,
                modelPrediction = modelPrediction
            )
        )
    }

    fun recordDroppedCrest(spike: AcousticSpikeEvent) {
        if (!enabled) return
        append(
            buildSpikeEvent(
                kind = "DROP_CREST",
                spike = spike,
                label = "unlabeled",
                classicAccepted = false,
                classicReason = "DROP_CREST",
                blockedByLockout = false,
                modelPrediction = null
            )
        )
    }

    fun buildSpikeEvent(
        kind: String,
        spike: AcousticSpikeEvent,
        label: String = "unlabeled",
        classicAccepted: Boolean? = null,
        classicReason: String? = null,
        blockedByLockout: Boolean = false,
        modelPrediction: ModelPrediction? = null,
        offsetMs: Long = elapsedMs()
    ): DryFireReportEvent = DryFireReportEvent(
        offsetMs = offsetMs,
        kind = kind,
        label = label,
        classicAccepted = classicAccepted,
        classicReason = classicReason,
        blockedByLockout = blockedByLockout,
        modelProb = modelPrediction?.probability?.roundTo(4),
        modelAccepted = modelPrediction?.accepted,
        peak = spike.peak.roundTo(4),
        crestFactor = spike.crestFactor.roundTo(2),
        centroidHz = spike.centroidHz.roundToInt().toDouble(),
        hiLoRatio = spike.hiLoRatio.roundTo(2),
        pct10k = spike.pct10k.roundTo(3),
        pct12k = spike.pct12k.roundTo(3),
        abs10k = spike.abs10k.roundTo(3),
        abs12k = spike.abs12k.roundTo(3),
        dur20Ms = spike.dur20Ms,
        e6 = spike.earlyEnergy6Ms.roundTo(3),
        e20 = spike.impulseEnergy20Ms.roundTo(3),
        tail = spike.tailEnergyMs.roundTo(3),
        bandSpectrum = spike.bandSpectrum.take(16).map { it.roundTo(4) }
    )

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
                for (ev in entries) {
                    append('\n')
                    append(formatEventLine(ev))
                }
            }
        }
    }

    fun formatEventLine(ev: DryFireReportEvent): String = when (ev.kind) {
        "GO_BEEP", "PAR_BEEP" ->
            "+${ev.offsetMs}ms ${ev.kind} ${ev.frequencyHz ?: 0}Hz ${ev.durationMs ?: 0}ms blank=${ev.blankedMic ?: false}"
        else -> {
            val outcome = when {
                ev.kind == "DROP_CREST" -> "DROP_CREST"
                ev.blockedByLockout -> "LOCKOUT"
                ev.classicAccepted == true -> "ACC (${ev.classicReason ?: "NONE"})"
                else -> "REJ (${ev.classicReason ?: "UNKNOWN"})"
            }
            val modelSuffix = ev.modelProb?.let { p ->
                val pct = (p * 100.0).roundToInt()
                " | model=${pct}%:${if (ev.modelAccepted == true) "ACC" else "REJ"}"
            } ?: ""
            val labelSuffix = if (ev.label != "unlabeled") " [${ev.label}]" else ""
            "+${ev.offsetMs}ms ${ev.kind} pk=${fmt(ev.peak, 3)} cr=${fmt(ev.crestFactor, 2)} " +
                "cent=${ev.centroidHz?.roundToInt() ?: 0} p10=${fmt(ev.pct10k, 2)} p12=${fmt(ev.pct12k, 2)} " +
                "a10=${fmt(ev.abs10k, 2)} e6=${fmt(ev.e6, 3)} e20=${fmt(ev.e20, 3)} tail=${fmt(ev.tail, 3)} " +
                "dur=${ev.dur20Ms ?: 0} -> $outcome$modelSuffix$labelSuffix"
        }
    }

    private fun elapsedMs(): Long =
        originMark?.elapsedNow()?.inWholeMilliseconds ?: -1L

    private fun append(event: DryFireReportEvent) {
        if (entries.size >= MAX_EVENTS) {
            entries.removeFirst()
        }
        entries.addLast(event)
        bumpVersion()
    }

    private fun bumpVersion() {
        versionCounter++
        versionListener?.invoke(versionCounter)
    }

    private fun fmt(value: Double?, decimals: Int): String = fmtDec(value ?: 0.0, decimals)

    private fun Double.roundTo(decimals: Int): Double {
        var mult = 1.0
        repeat(decimals) { mult *= 10.0 }
        return (this * mult).roundToInt() / mult
    }

    private fun fmtDec(value: Double, decimals: Int): String {
        var mult = 1.0
        repeat(decimals) { mult *= 10.0 }
        val scaled = (value * mult).roundToInt()
        val sign = if (scaled < 0) "-" else ""
        val absScaled = if (scaled < 0) -scaled else scaled
        val intPart = absScaled / mult.toInt()
        val fracPart = (absScaled % mult.toInt()).toString().padStart(decimals, '0')
        return "$sign$intPart.$fracPart"
    }
}
