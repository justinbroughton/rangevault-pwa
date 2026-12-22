package com.rangevault.domain

import kotlin.math.exp
import kotlin.math.roundToInt

const val PREF_DRY_FIRE_DETECTOR_MODE = "dry_fire_detector_mode"

/**
 * Detector runtime mode.
 * Regular users always remain on [CLASSIC_RULES].
 * [SHADOW_COMPARE] and [MODEL_LIVE] are only surfaced when the owner sets
 * `dryFireModelBeta = true` on their own `users/{uid}` Firestore document.
 */
enum class DryFireDetectorMode(val storageKey: String) {
    CLASSIC_RULES("classic"),
    SHADOW_COMPARE("shadow"),
    MODEL_LIVE("model");

    companion object {
        fun fromStorageKey(raw: String?): DryFireDetectorMode =
            entries.firstOrNull { it.storageKey.equals(raw?.trim(), ignoreCase = true) } ?: CLASSIC_RULES
    }
}

data class ModelPrediction(
    val probability: Double,
    val accepted: Boolean,
    val threshold: Double,
    val modelVersion: String = DryFireClickModelWeights.MODEL_VERSION
) {
    val confidencePercent: Int
        get() = (probability.coerceIn(0.0, 1.0) * 100.0).roundToInt()

    val thresholdPercent: Int
        get() = (threshold.coerceIn(0.0, 1.0) * 100.0).roundToInt()

    fun toSpikeDecision(centroidHz: Double, dur20Ms: Int): SpikeDecision =
        SpikeDecision(
            accepted = accepted,
            reason = if (accepted) SpikeRejectReason.NONE else SpikeRejectReason.TOO_QUIET,
            score = probability * 10.0,
            centroidHz = centroidHz,
            similarity = probability,
            dur20Ms = dur20Ms
        )
}

/**
 * Lightweight, zero-dependency on-device scorer shared identically by Android, iOS, and Web.
 * Stage 1 ([DryFireAudioChunkProcessor]) stays unchanged; this replaces Stage 2 thresholds
 * with a single 0%–100% probability cutoff controlled by the Sensitivity slider.
 */
object DryFireClickModel {

    const val FEATURE_COUNT = 31

    val FEATURE_NAMES: List<String> = listOf(
        "peak",
        "crest_factor",
        "centroid_khz",
        "hi_lo_ratio",
        "pct_10k",
        "pct_12k",
        "abs_10k",
        "abs_12k",
        "dur20_ms",
        "e20",
        "tail",
        "e6",
        "tail_over_e20",
        "tail_over_early",
        "is_quiet_striker"
    ) + List(16) { idx -> "band_$idx" }

    /**
     * Maps Sensitivity slider (0.0 strict .. 1.0 permissive) to one clean probability cutoff.
     *   0.00 -> 0.92 (only count >= 92% sure)
     *   0.65 -> 0.52 (default balanced)
     *   1.00 -> 0.30 (count >= 30% sure)
     */
    fun thresholdForSensitivity(sensitivity: Float): Double =
        (0.92 - 0.62 * sensitivity.coerceIn(0f, 1f).toDouble()).coerceIn(0.30, 0.92)

    fun extractFeatures(spike: AcousticSpikeEvent, clickClass: FirearmClickClass): DoubleArray {
        val e20 = spike.impulseEnergy20Ms
        val e6 = spike.earlyEnergy6Ms
        val tail = spike.tailEnergyMs
        val tailOverE20 = if (e20 > 1e-6) (tail / e20).coerceIn(0.0, 2.0) else 0.0
        val tailOverEarly = if (e6 > 1e-6) (tail / e6).coerceIn(0.0, 4.0) else 0.0
        val out = DoubleArray(FEATURE_COUNT)
        out[0] = spike.peak.coerceIn(0.0, 1.0)
        out[1] = spike.crestFactor.coerceIn(0.0, 20.0)
        out[2] = (spike.centroidHz / 1000.0).coerceIn(0.0, 24.0)
        out[3] = spike.hiLoRatio.coerceIn(0.0, 60.0)
        out[4] = spike.pct10k.coerceIn(0.0, 1.0)
        out[5] = spike.pct12k.coerceIn(0.0, 1.0)
        out[6] = spike.abs10k.coerceIn(0.0, 25.0)
        out[7] = spike.abs12k.coerceIn(0.0, 25.0)
        out[8] = spike.dur20Ms.toDouble().coerceIn(0.0, 120.0)
        out[9] = e20.coerceIn(0.0, 5.0)
        out[10] = tail.coerceIn(0.0, 5.0)
        out[11] = e6.coerceIn(0.0, 5.0)
        out[12] = tailOverE20
        out[13] = tailOverEarly
        out[14] = if (clickClass == FirearmClickClass.QUIET_STRIKER) 1.0 else 0.0
        for (i in 0 until 16) {
            out[15 + i] = spike.bandSpectrum.getOrNull(i)?.coerceIn(0.0, 10.0) ?: 0.0
        }
        return out
    }

    fun predict(
        spike: AcousticSpikeEvent,
        clickClass: FirearmClickClass,
        sensitivity: Float
    ): ModelPrediction {
        val threshold = thresholdForSensitivity(sensitivity)
        // Hard safety guardrails for blatantly invalid non-clicks (long scrapes / sub-6kHz bumps)
        if (spike.dur20Ms > 58 || spike.centroidHz < 6500.0) {
            return ModelPrediction(
                probability = 0.01,
                accepted = false,
                threshold = threshold
            )
        }
        val features = extractFeatures(spike, clickClass)
        val useQuiet = clickClass == FirearmClickClass.QUIET_STRIKER
        val means = if (useQuiet) DryFireClickModelWeights.QUIET_MEANS else DryFireClickModelWeights.STANDARD_MEANS
        val stds = if (useQuiet) DryFireClickModelWeights.QUIET_STDS else DryFireClickModelWeights.STANDARD_STDS
        val weights = if (useQuiet) DryFireClickModelWeights.QUIET_WEIGHTS else DryFireClickModelWeights.STANDARD_WEIGHTS
        var logit = if (useQuiet) DryFireClickModelWeights.QUIET_INTERCEPT else DryFireClickModelWeights.STANDARD_INTERCEPT
        for (i in 0 until FEATURE_COUNT) {
            val std = if (i < stds.size && stds[i] > 1e-9) stds[i] else 1.0
            val mean = if (i < means.size) means[i] else 0.0
            val w = if (i < weights.size) weights[i] else 0.0
            logit += ((features[i] - mean) / std) * w
        }
        val prob = sigmoid(logit)
        return ModelPrediction(
            probability = prob,
            accepted = prob >= threshold,
            threshold = threshold
        )
    }

    private fun sigmoid(x: Double): Double = when {
        x >= 35.0 -> 1.0
        x <= -35.0 -> 0.0
        else -> 1.0 / (1.0 + exp(-x))
    }
}
