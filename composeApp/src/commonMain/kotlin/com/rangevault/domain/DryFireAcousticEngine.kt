package com.rangevault.domain

import com.rangevault.i18n.tr
import com.rangevault.model.DryFireClickProfile
import com.rangevault.model.Firearm
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

const val PREF_DRY_FIRE_LOCKOUT_SEC = "dry_fire_lockout_sec"
const val DRY_FIRE_DEFAULT_LOCKOUT_SEC = 0.80

@Serializable
data class AcousticSpikeEvent(
    val peak: Double,
    val crestFactor: Double,
    val centroidHz: Double,
    val hiLoRatio: Double,
    val pct10k: Double,
    val pct12k: Double,
    val abs10k: Double,
    val abs12k: Double,
    val dur20Ms: Int,
    val bandSpectrum: List<Double>,
    val impulseEnergy20Ms: Double = 0.0,
    val tailEnergyMs: Double = 0.0,
    val earlyEnergy6Ms: Double = 0.0
)

enum class FirearmClickClass {
    STANDARD,
    QUIET_STRIKER
}

enum class SpikeRejectReason {
    NONE,
    TOO_QUIET,
    LOW_FREQ_HOLSTER,
    LONG_SCRAPE,
    SPECTRAL_MISMATCH,
    BELOW_NOISE_MARGIN
}

data class SpikeDecision(
    val accepted: Boolean,
    val reason: SpikeRejectReason,
    val score: Double,
    val centroidHz: Double,
    val similarity: Double? = null,
    val dur20Ms: Int = 0
) {
    fun diagnosticLabel(isEs: Boolean): String {
        val khz = ((centroidHz / 100.0).roundToInt() / 10.0).toString()
        val simPct = similarity?.let { (it * 100.0).roundToInt() }
        return when (reason) {
            SpikeRejectReason.NONE -> {
                if (simPct != null) {
                    tr(isEs, "Trigger Click ($khz kHz • $simPct%)", "Clic del gatillo ($khz kHz • $simPct%)")
                } else {
                    tr(isEs, "Trigger Click ($khz kHz)", "Clic del gatillo ($khz kHz)")
                }
            }
            SpikeRejectReason.LOW_FREQ_HOLSTER ->
                tr(isEs, "Ignored: Holster / Low-Freq ($khz kHz)", "Ignorado: Funda / Baja frec. ($khz kHz)")
            SpikeRejectReason.LONG_SCRAPE ->
                tr(isEs, "Ignored: Scrape (${dur20Ms}ms)", "Ignorado: Roce (${dur20Ms}ms)")
            SpikeRejectReason.SPECTRAL_MISMATCH -> {
                if (simPct != null) {
                    tr(isEs, "Ignored: Non-Trigger ($khz kHz • $simPct%)", "Ignorado: No gatillo ($khz kHz • $simPct%)")
                } else {
                    tr(isEs, "Ignored: Non-Trigger ($khz kHz)", "Ignorado: No gatillo ($khz kHz)")
                }
            }
            SpikeRejectReason.BELOW_NOISE_MARGIN ->
                tr(isEs, "Ignored: False-Sound Margin ($khz kHz)", "Ignorado: Margen falso ($khz kHz)")
            SpikeRejectReason.TOO_QUIET ->
                tr(isEs, "Ignored: Soft Click ($khz kHz) — try higher sensitivity", "Ignorado: Clic suave ($khz kHz) — sube la sensibilidad")
        }
    }
}

object DryFireAcousticEngine {

    const val FFT_SIZE = 512
    const val BAND_COUNT = 16
    const val CALIBRATION_REQUIRED_CLICKS = 3
    const val CALIBRATION_MAX_NOISE_CLICKS = 5
    const val AUTO_CAL_RESET_LOCKOUT_MS = 4000L

    /** True while Auto-Set (3) is ignoring slide-rack / trigger-reset sounds after a captured click. */
    fun isWithinAutoCalResetLockout(
        elapsedSinceLastClickMs: Long,
        resetLockoutMs: Long = AUTO_CAL_RESET_LOCKOUT_MS
    ): Boolean = elapsedSinceLastClickMs < resetLockoutMs

    /**
     * Extracts an [AcousticSpikeEvent] from mono float PCM samples centered around [peakIndex].
     * Uses an unnormalized 512-sample Hann-windowed radix-2 FFT matching the iOS Swift extractor
     * so spectral ratios and `abs10k`/`abs12k` energies are directly comparable across platforms.
     */
    fun extractSpikeFromPcm(samples: FloatArray, sampleRate: Int, peakIndex: Int): AcousticSpikeEvent {
        if (samples.isEmpty() || sampleRate <= 0) {
            return AcousticSpikeEvent(
                peak = 0.0,
                crestFactor = 0.0,
                centroidHz = 0.0,
                hiLoRatio = 0.0,
                pct10k = 0.0,
                pct12k = 0.0,
                abs10k = 0.0,
                abs12k = 0.0,
                dur20Ms = 0,
                bandSpectrum = List(BAND_COUNT) { 0.0 }
            )
        }

        val safePeakIdx = peakIndex.coerceIn(0, samples.lastIndex)
        val wStart = (safePeakIdx - 64).coerceIn(0, (samples.size - FFT_SIZE).coerceAtLeast(0))
        val re = DoubleArray(FFT_SIZE)
        val im = DoubleArray(FFT_SIZE)

        var peak = 0.0
        var sumSq = 0.0
        for (i in 0 until FFT_SIZE) {
            val idx = wStart + i
            val s = if (idx in samples.indices) samples[idx].toDouble() else 0.0
            val a = abs(s)
            if (a > peak) peak = a
            sumSq += s * s
            val w = 0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))
            re[i] = s * w
        }
        val rms = sqrt(sumSq / FFT_SIZE).coerceAtLeast(1e-5)
        val crestFactor = peak / rms

        fftInPlace(re, im)

        val binHz = sampleRate.toDouble() / FFT_SIZE.toDouble()
        val half = FFT_SIZE / 2
        val bands = DoubleArray(BAND_COUNT)
        var totalE = 1e-12
        var lowE = 0.0
        var hi5E = 0.0
        var hi10E = 0.0
        var hi12E = 0.0
        var centNum = 0.0

        for (k in 1 until half) {
            val f = k * binHz
            val e = re[k] * re[k] + im[k] * im[k]
            totalE += e
            centNum += f * e
            val b = (f / 1000.0).toInt().coerceIn(0, BAND_COUNT - 1)
            bands[b] += e
            if (f < 2500.0) lowE += e
            if (f >= 5000.0) hi5E += e
            if (f >= 10000.0) hi10E += e
            if (f >= 12000.0) hi12E += e
        }

        val normBands = normalizeL2(bands.map { it / totalE })
        val centroidHz = centNum / totalE
        val hiLoRatio = hi5E / max(1e-9, lowE)

        // Envelope duration: count 1ms bins in [-60ms, +30ms] with local peak >= 20% of spike peak
        val binSamples = (sampleRate / 1000).coerceAtLeast(1)
        val thresh = peak * 0.20
        var dur20Ms = 0
        for (ms in -60..30) {
            val s0 = safePeakIdx + ms * binSamples
            var localPeak = 0.0
            for (k in 0 until binSamples) {
                val idx = s0 + k
                if (idx in samples.indices) {
                    val a = abs(samples[idx].toDouble())
                    if (a > localPeak) localPeak = a
                }
            }
            if (peak > 0.0 && localPeak >= thresh) dur20Ms++
        }

        // Mechanical impulse energy: early [-2ms, +4ms], full [-2ms, +18ms], and steel ring-down tail [+5ms, +25ms]
        val earlyStart = safePeakIdx - (sampleRate * 0.002).toInt()
        val earlyEnd = safePeakIdx + (sampleRate * 0.004).toInt()
        var earlySq = 0.0
        for (idx in earlyStart until earlyEnd) {
            if (idx in samples.indices) {
                val v = samples[idx].toDouble()
                earlySq += v * v
            }
        }
        val e20Start = safePeakIdx - (sampleRate * 0.002).toInt()
        val e20End = safePeakIdx + (sampleRate * 0.018).toInt()
        var e20Sq = 0.0
        for (idx in e20Start until e20End) {
            if (idx in samples.indices) {
                val v = samples[idx].toDouble()
                e20Sq += v * v
            }
        }
        val tailStart = safePeakIdx + (sampleRate * 0.005).toInt()
        val tailEnd = safePeakIdx + (sampleRate * 0.025).toInt()
        var tailSq = 0.0
        for (idx in tailStart until tailEnd) {
            if (idx in samples.indices) {
                val v = samples[idx].toDouble()
                tailSq += v * v
            }
        }

        return AcousticSpikeEvent(
            peak = peak,
            crestFactor = crestFactor,
            centroidHz = centroidHz,
            hiLoRatio = hiLoRatio,
            pct10k = hi10E / totalE,
            pct12k = hi12E / totalE,
            abs10k = sqrt(hi10E),
            abs12k = sqrt(hi12E),
            dur20Ms = dur20Ms,
            bandSpectrum = normBands,
            impulseEnergy20Ms = sqrt(e20Sq),
            tailEnergyMs = sqrt(tailSq),
            earlyEnergy6Ms = sqrt(earlySq)
        )
    }

    /**
     * In-place iterative Cooley-Tukey radix-2 FFT. [re] and [im] must have the same power-of-2 length.
     */
    fun fftInPlace(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wLenRe = cos(ang)
            val wLenIm = sin(ang)
            val halfLen = len / 2
            var i = 0
            while (i < n) {
                var wRe = 1.0
                var wIm = 0.0
                for (k in 0 until halfLen) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + halfLen] * wRe - im[i + k + halfLen] * wIm
                    val vIm = re[i + k + halfLen] * wIm + im[i + k + halfLen] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + halfLen] = uRe - vRe
                    im[i + k + halfLen] = uIm - vIm
                    val nextRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextRe
                }
                i += len
            }
            len = len shl 1
        }
    }

    fun normalizeL2(values: List<Double>): List<Double> {
        var sumSq = 0.0
        for (v in values) sumSq += v * v
        val norm = sqrt(sumSq)
        if (norm <= 1e-12) return values.map { 0.0 }
        return values.map { it / norm }
    }

    fun cosineSimilarity(a: List<Double>, b: List<Double>): Double {
        val len = minOf(a.size, b.size)
        if (len == 0) return 0.0
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in 0 until len) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        val denom = sqrt(na * nb)
        return if (denom <= 1e-12) 0.0 else (dot / denom).coerceIn(0.0, 1.0)
    }

    private val quietStrikerTokens = listOf(
        "p365", "hellcat", "shield", "bodyguard", "equalizer", "csx",
        "g42", "g43", "g48", "glock 42", "glock 43", "glock 48",
        "lcp", "max-9", "max 9", "ec9", "lc9", "mc9", "reflex",
        "gx4", "g3c", "g2c", "mako", "masada slim", "cc9",
        "p-32", "p3at", "pf9"
    )

    fun classifyFirearm(firearm: Firearm?): FirearmClickClass {
        if (firearm == null) return FirearmClickClass.STANDARD
        val haystack = "${firearm.manufacturer.orEmpty()} ${firearm.model.orEmpty()} ${firearm.name}".lowercase()
        return if (quietStrikerTokens.any { it in haystack }) {
            FirearmClickClass.QUIET_STRIKER
        } else {
            FirearmClickClass.STANDARD
        }
    }

    fun evaluateUniversal(
        spike: AcousticSpikeEvent,
        sensitivity: Float,
        clickClass: FirearmClickClass = FirearmClickClass.STANDARD,
        inParTailWindow: Boolean = false
    ): SpikeDecision {
        val metalScore = spike.abs10k * (0.4 + spike.pct10k)
        val minCentroidHz = if (inParTailWindow) 8500.0 else 8600.0
        if (spike.hiLoRatio < 1.8 || spike.centroidHz < minCentroidHz) {
            return SpikeDecision(
                accepted = false,
                reason = SpikeRejectReason.LOW_FREQ_HOLSTER,
                score = if (spike.centroidHz < 4200.0) 0.0 else metalScore,
                centroidHz = spike.centroidHz,
                dur20Ms = spike.dur20Ms
            )
        }
        // Default 0.65 -> 1.00x (exact Pixel 9 calibration); 1.00 -> 0.45x (+7 dB); 0.00 -> 1.45x (-3.2 dB)
        val ampScale = ampScaleForSensitivity(sensitivity)
        // Allow razor-sharp high-frequency QUIET_STRIKER clicks through LONG_SCRAPE when a recent
        // Par-beep tail inflates the [-60ms, +30ms] dur20Ms lookback window to 49-91ms.
        val parOverlapSteelRing = clickClass == FirearmClickClass.QUIET_STRIKER &&
            spike.dur20Ms >= 45 &&
            spike.crestFactor >= 3.3 &&
            spike.centroidHz >= 9600.0 &&
            spike.pct10k >= 0.35 &&
            spike.pct12k >= 0.14 &&
            spike.abs10k >= 0.45 * ampScale &&
            spike.impulseEnergy20Ms >= 0.085 * ampScale &&
            spike.tailEnergyMs >= 0.065 * ampScale
        // During the Par-beep tail window (0..450ms after PAR_BEEP), speaker decay inflates dur20Ms
        // to ~85-95ms and drags centroid down into ~8.5-9.5 kHz, so score directly on crest + >=10 kHz energy.
        val parTailQuietClick = inParTailWindow &&
            clickClass == FirearmClickClass.QUIET_STRIKER &&
            spike.crestFactor >= 3.3 &&
            spike.centroidHz >= 8500.0 &&
            spike.pct10k >= 0.23 &&
            spike.pct12k >= 0.12 &&
            spike.abs10k >= 0.42 * ampScale &&
            spike.impulseEnergy20Ms >= 0.085 * ampScale &&
            spike.tailEnergyMs >= 0.065 * ampScale
        if (spike.dur20Ms > 58 && !inParTailWindow && !parOverlapSteelRing) {
            return SpikeDecision(
                accepted = false,
                reason = SpikeRejectReason.LONG_SCRAPE,
                score = 0.0,
                centroidHz = spike.centroidHz,
                dur20Ms = spike.dur20Ms
            )
        }
        // Lowered from 0.25 -> 0.23 so iPhone bottom-port 10-12 kHz notch passes to Quiet Striker Branch B2
        if (spike.pct10k < 0.23 || spike.pct12k < 0.12) {
            return SpikeDecision(
                accepted = false,
                reason = SpikeRejectReason.SPECTRAL_MISMATCH,
                score = metalScore,
                centroidHz = spike.centroidHz,
                dur20Ms = spike.dur20Ms
            )
        }
        // Synthetic unit-test vectors without PCM ring-down energy
        if (spike.impulseEnergy20Ms <= 0.0) {
            val accepted = spike.abs10k >= 2.20 * ampScale && spike.dur20Ms <= 45
            return SpikeDecision(
                accepted = accepted,
                reason = if (accepted) SpikeRejectReason.NONE else SpikeRejectReason.TOO_QUIET,
                score = metalScore,
                centroidHz = spike.centroidHz,
                dur20Ms = spike.dur20Ms
            )
        }
        // Reject steady beep harmonics (crest < 2.8)
        if (spike.crestFactor < 2.8) {
            return SpikeDecision(
                accepted = false,
                reason = SpikeRejectReason.TOO_QUIET,
                score = metalScore,
                centroidHz = spike.centroidHz,
                dur20Ms = spike.dur20Ms
            )
        }
        // Path A: Standard / loud steel & full-size striker breaks (Staccato, HK VP9, etc.)
        // Rebalanced e20 (0.34 -> 0.30) and tail (0.18 -> 0.16) so slightly quieter mics don't miss
        // clicks that already clear abs10k >= 2.20 while still rejecting reset/holster sounds.
        val loudSteel = spike.abs10k >= 2.20 * ampScale &&
            spike.impulseEnergy20Ms >= 0.30 * ampScale &&
            spike.tailEnergyMs >= 0.16 * ampScale &&
            (spike.dur20Ms <= 45 || inParTailWindow)
        // Path B: Quiet micro-compact polymer strikers (Sig P365, etc.) — enabled ONLY for QUIET_STRIKER
        val tailOverE20 = spike.tailEnergyMs / spike.impulseEnergy20Ms.coerceAtLeast(1e-5)
        val tailOverEarly = spike.tailEnergyMs / spike.earlyEnergy6Ms.coerceAtLeast(1e-5)
        // Branch B1: Flat high-freq mics (Pixel 9 UNPROCESSED, etc.)
        val quietSpectralFlat = spike.centroidHz >= 9500.0 && spike.pct10k >= 0.50 && spike.pct12k >= 0.14
        val sustainedStrikerFlat = clickClass == FirearmClickClass.QUIET_STRIKER &&
            quietSpectralFlat &&
            spike.peak >= 0.008 * ampScale &&
            spike.abs10k >= 0.40 * ampScale &&
            spike.impulseEnergy20Ms >= 0.075 * ampScale &&
            spike.tailEnergyMs >= 0.058 * ampScale &&
            tailOverE20 >= 0.71 &&
            tailOverEarly >= 0.96 &&
            spike.dur20Ms >= 14
        // Branch B1b: Mid-duration flat-mic P365 rings (15-34ms) where mic decays slightly faster
        // while staying cleanly separated from holster snaps (<=10ms, t/e20<=0.47, t/e6<=0.54) and 36ms+ bumps.
        val quietSpectralFlatMid = spike.centroidHz >= 9500.0 && spike.pct10k >= 0.28 && spike.pct12k >= 0.12
        val sustainedStrikerFlatMid = clickClass == FirearmClickClass.QUIET_STRIKER &&
            quietSpectralFlatMid &&
            spike.peak >= 0.008 * ampScale &&
            spike.abs10k >= 0.32 * ampScale &&
            spike.impulseEnergy20Ms >= 0.062 * ampScale &&
            spike.tailEnergyMs >= 0.042 * ampScale &&
            tailOverE20 >= 0.54 &&
            tailOverEarly >= 0.65 &&
            spike.dur20Ms in 15..34
        // Branch B1c: Sustained high-tail mid-duration P365 rings (16-32ms) where p10k dips
        // into 0.38-0.48 while >=12kHz steel energy and tail ratios stay clearly above holster noise.
        val quietSpectralFlatRing = spike.centroidHz >= 9500.0 && spike.pct10k >= 0.38 && spike.pct12k >= 0.175
        val sustainedStrikerFlatRing = clickClass == FirearmClickClass.QUIET_STRIKER &&
            quietSpectralFlatRing &&
            spike.peak >= 0.008 * ampScale &&
            spike.abs10k >= 0.32 * ampScale &&
            spike.impulseEnergy20Ms >= 0.062 * ampScale &&
            spike.tailEnergyMs >= 0.045 * ampScale &&
            tailOverE20 >= 0.70 &&
            tailOverEarly >= 0.95 &&
            spike.dur20Ms in 16..32
        // Branch B2: Notched bottom-port mics (iPhone Measurement mode: 10-12 kHz dip with strong >=12 kHz steel ring)
        val quietSpectralNotch = spike.centroidHz >= 8750.0 && spike.pct10k >= 0.24 && spike.pct12k >= 0.185
        val tailRatioOkNotch = tailOverE20 >= 0.67 || (tailOverE20 >= 0.62 && spike.dur20Ms >= 16)
        val sustainedStrikerNotch = clickClass == FirearmClickClass.QUIET_STRIKER &&
            quietSpectralNotch &&
            spike.peak >= 0.015 * ampScale &&
            spike.abs10k >= 0.34 * ampScale &&
            spike.impulseEnergy20Ms >= 0.100 * ampScale &&
            spike.tailEnergyMs >= 0.078 * ampScale &&
            tailRatioOkNotch &&
            tailOverEarly >= 0.86 &&
            spike.dur20Ms >= 12
        val quietSpectralOk = quietSpectralFlat || quietSpectralFlatMid || quietSpectralFlatRing || quietSpectralNotch
        // Branch B3: Strong/crisp quiet-striker breaks (close or on-axis) where sharp initial snap
        // lowers dur20Ms / tail ratios while absolute energy is 2.5-3x above any false sound
        val strongStriker = clickClass == FirearmClickClass.QUIET_STRIKER &&
            quietSpectralOk &&
            spike.abs10k >= 0.65 * ampScale &&
            spike.impulseEnergy20Ms >= 0.20 * ampScale &&
            spike.tailEnergyMs >= 0.13 * ampScale &&
            spike.dur20Ms <= 45
        val sustainedStriker = sustainedStrikerFlat || sustainedStrikerFlatMid || sustainedStrikerFlatRing || sustainedStrikerNotch || strongStriker || parOverlapSteelRing || parTailQuietClick
        val accepted = loudSteel || sustainedStriker
        val reason = when {
            accepted -> SpikeRejectReason.NONE
            clickClass == FirearmClickClass.QUIET_STRIKER && !quietSpectralOk -> SpikeRejectReason.SPECTRAL_MISMATCH
            else -> SpikeRejectReason.TOO_QUIET
        }
        return SpikeDecision(
            accepted = accepted,
            reason = reason,
            score = metalScore,
            centroidHz = spike.centroidHz,
            dur20Ms = spike.dur20Ms
        )
    }

    /**
     * Converts a `[0, 1]` sensitivity slider value to the threshold multiplier used by [evaluateUniversal].
     * `0.65 -> 1.00x` (baseline), `1.00 -> 0.45x` (+7 dB), `0.00 -> 1.45x` (-3.2 dB).
     */
    fun ampScaleForSensitivity(sensitivity: Float): Double {
        val sens = sensitivity.coerceIn(0f, 1f).toDouble()
        return if (sens >= 0.65) {
            1.0 - ((sens - 0.65) / 0.35) * 0.55
        } else {
            1.0 + ((0.65 - sens) / 0.65) * 0.45
        }
    }

    /** Exact inverse of [ampScaleForSensitivity], clamped to `[0.25f, 0.98f]` and rounded to 1%. */
    fun sensitivityForAmpScale(targetAmpScale: Double): Float {
        val raw = if (targetAmpScale <= 1.0) {
            0.65 + ((1.0 - targetAmpScale) / 0.55) * 0.35
        } else {
            0.65 - ((targetAmpScale - 1.0) / 0.45) * 0.65
        }
        val pct = (raw.coerceIn(0.25, 0.98) * 100.0).roundToInt()
        return pct / 100f
    }

    /** True if [spike] passes the non-amplitude spectral/crest/duration gates suitable for Auto-Set calibration. */
    fun isValidCalibrationClick(spike: AcousticSpikeEvent): Boolean =
        spike.hiLoRatio >= 1.8 &&
            spike.centroidHz >= 8600.0 &&
            spike.dur20Ms <= 58 &&
            spike.pct10k >= 0.23 &&
            spike.pct12k >= 0.12 &&
            spike.crestFactor >= 2.8

    /**
     * Computes a recommended sensitivity setting from 1+ real dry-fire clicks so the weakest click
     * clears the active mode's amplitude thresholds with ~25% headroom (`marginFactor = 0.75`).
     */
    fun recommendedSensitivityForClicks(
        clicks: List<AcousticSpikeEvent>,
        clickClass: FirearmClickClass
    ): Float? {
        val valid = clicks.filter { isValidCalibrationClick(it) }
        if (valid.isEmpty()) return null
        val marginFactor = 0.75
        val perClickMaxScale = valid.map { spike ->
            if (spike.impulseEnergy20Ms <= 0.0) {
                spike.abs10k / 2.20
            } else {
                val loudMax = minOf(
                    spike.abs10k / 2.20,
                    spike.impulseEnergy20Ms / 0.30,
                    spike.tailEnergyMs / 0.16
                )
                if (clickClass == FirearmClickClass.STANDARD) {
                    loudMax
                } else {
                    val tOverE20 = spike.tailEnergyMs / spike.impulseEnergy20Ms.coerceAtLeast(1e-5)
                    val tOverEarly = spike.tailEnergyMs / spike.earlyEnergy6Ms.coerceAtLeast(1e-5)
                    val qFlat = spike.centroidHz >= 9500.0 && spike.pct10k >= 0.50 && spike.pct12k >= 0.14
                    val qFlatMid = spike.centroidHz >= 9500.0 && spike.pct10k >= 0.28 && spike.pct12k >= 0.12
                    val qFlatRing = spike.centroidHz >= 9500.0 && spike.pct10k >= 0.38 && spike.pct12k >= 0.175
                    val qNotch = spike.centroidHz >= 8750.0 && spike.pct10k >= 0.24 && spike.pct12k >= 0.185
                    val b1Max = if (qFlat && tOverE20 >= 0.71 && tOverEarly >= 0.96 && spike.dur20Ms >= 14) {
                        minOf(spike.peak / 0.008, spike.abs10k / 0.40, spike.impulseEnergy20Ms / 0.075, spike.tailEnergyMs / 0.058)
                    } else 0.0
                    val b1bMax = if (qFlatMid && tOverE20 >= 0.54 && tOverEarly >= 0.65 && spike.dur20Ms in 15..34) {
                        minOf(spike.peak / 0.008, spike.abs10k / 0.32, spike.impulseEnergy20Ms / 0.062, spike.tailEnergyMs / 0.042)
                    } else 0.0
                    val b1cMax = if (qFlatRing && tOverE20 >= 0.70 && tOverEarly >= 0.95 && spike.dur20Ms in 16..32) {
                        minOf(spike.peak / 0.008, spike.abs10k / 0.32, spike.impulseEnergy20Ms / 0.062, spike.tailEnergyMs / 0.045)
                    } else 0.0
                    val tailRatioOkNotch = tOverE20 >= 0.67 || (tOverE20 >= 0.62 && spike.dur20Ms >= 16)
                    val b2Max = if (qNotch && tailRatioOkNotch && tOverEarly >= 0.86 && spike.dur20Ms >= 12) {
                        minOf(spike.peak / 0.015, spike.abs10k / 0.34, spike.impulseEnergy20Ms / 0.100, spike.tailEnergyMs / 0.078)
                    } else 0.0
                    val b3Max = if ((qFlat || qFlatMid || qFlatRing || qNotch) && spike.dur20Ms <= 45) {
                        minOf(spike.abs10k / 0.65, spike.impulseEnergy20Ms / 0.20, spike.tailEnergyMs / 0.13)
                    } else 0.0
                    maxOf(loudMax, b1Max, b1bMax, b1cMax, b2Max, b3Max)
                }
            }
        }
        val minScale = perClickMaxScale.minOrNull() ?: return null
        if (minScale <= 0.0) return null
        return sensitivityForAmpScale(minScale * marginFactor)
    }

    private fun coarse4Spectrum(bandSpectrum: List<Double>): List<Double> {
        val g = DoubleArray(4)
        for (i in bandSpectrum.indices) {
            val v = bandSpectrum[i]
            when {
                i < 3 -> g[0] += v
                i < 6 -> g[1] += v
                i < 10 -> g[2] += v
                else -> g[3] += v
            }
        }
        return normalizeL2(g.toList())
    }

    fun evaluateWithProfile(
        spike: AcousticSpikeEvent,
        profile: DryFireClickProfile,
        sensitivity: Float
    ): SpikeDecision {
        if (spike.hiLoRatio < 1.5 || spike.centroidHz < 3500.0) {
            return SpikeDecision(
                accepted = false,
                reason = SpikeRejectReason.LOW_FREQ_HOLSTER,
                score = 0.0,
                centroidHz = spike.centroidHz,
                dur20Ms = spike.dur20Ms
            )
        }
        if (spike.dur20Ms > 32) {
            return SpikeDecision(
                accepted = false,
                reason = SpikeRejectReason.LONG_SCRAPE,
                score = 0.0,
                centroidHz = spike.centroidHz,
                dur20Ms = spike.dur20Ms
            )
        }
        val simFine = cosineSimilarity(spike.bandSpectrum, profile.bandSpectrum)
        val simCoarse = cosineSimilarity(coarse4Spectrum(spike.bandSpectrum), coarse4Spectrum(profile.bandSpectrum))
        val sim = 0.45 * simFine + 0.55 * simCoarse
        val relAbs10k = spike.abs10k / profile.avgAbs10k.coerceAtLeast(0.5)
        val relPct10k = spike.pct10k / profile.avgPct10k.coerceAtLeast(0.10)
        val sens = sensitivity.coerceIn(0f, 1f).toDouble()

        val minSim = (0.74 - (sens - 0.5) * 0.28).coerceIn(0.55, 0.84)
        val minRelPct10k = (0.72 - (sens - 0.5) * 0.24).coerceIn(0.58, 0.82)
        val minRelAbs10k = (0.22 - (sens - 0.5) * 0.24).coerceIn(0.08, 0.45)

        val noiseMaxPct = profile.noiseMaxPct10k
        if (noiseMaxPct != null && profile.avgPct10k > noiseMaxPct + 0.06) {
            val pctFloor = noiseMaxPct + (profile.avgPct10k - noiseMaxPct) * 0.35
            if (spike.pct10k < pctFloor) {
                return SpikeDecision(
                    accepted = false,
                    reason = SpikeRejectReason.BELOW_NOISE_MARGIN,
                    score = relPct10k,
                    centroidHz = spike.centroidHz,
                    similarity = sim,
                    dur20Ms = spike.dur20Ms
                )
            }
        }
        if (sim < minSim || relPct10k < minRelPct10k) {
            return SpikeDecision(
                accepted = false,
                reason = SpikeRejectReason.SPECTRAL_MISMATCH,
                score = sim,
                centroidHz = spike.centroidHz,
                similarity = sim,
                dur20Ms = spike.dur20Ms
            )
        }
        if (relAbs10k < minRelAbs10k) {
            return SpikeDecision(
                accepted = false,
                reason = SpikeRejectReason.TOO_QUIET,
                score = relAbs10k,
                centroidHz = spike.centroidHz,
                similarity = sim,
                dur20Ms = spike.dur20Ms
            )
        }
        return SpikeDecision(
            accepted = true,
            reason = SpikeRejectReason.NONE,
            score = sim,
            centroidHz = spike.centroidHz,
            similarity = sim,
            dur20Ms = spike.dur20Ms
        )
    }

    fun evaluate(
        spike: AcousticSpikeEvent,
        profile: DryFireClickProfile?,
        sensitivity: Float
    ): SpikeDecision =
        if (profile != null && profile.bandSpectrum.isNotEmpty()) {
            evaluateWithProfile(spike, profile, sensitivity)
        } else {
            evaluateUniversal(spike, sensitivity)
        }

    fun isValidCalibrationTriggerCandidate(spike: AcousticSpikeEvent): Boolean =
        spike.peak >= 0.020 &&
            spike.hiLoRatio >= 1.2 &&
            spike.centroidHz >= 3000.0 &&
            spike.dur20Ms <= 38

    fun buildProfile(
        triggerSpikes: List<AcousticSpikeEvent>,
        noiseSpikes: List<AcousticSpikeEvent>,
        calibratedAt: String
    ): DryFireClickProfile {
        require(triggerSpikes.isNotEmpty()) { "At least one trigger spike is required." }
        val maxBands = triggerSpikes.maxOfOrNull { it.bandSpectrum.size } ?: BAND_COUNT
        val avgBandsRaw = MutableList(maxBands) { 0.0 }
        for (spike in triggerSpikes) {
            for (i in 0 until minOf(maxBands, spike.bandSpectrum.size)) {
                avgBandsRaw[i] += spike.bandSpectrum[i]
            }
        }
        val avgBands = normalizeL2(avgBandsRaw.map { it / triggerSpikes.size })
        val noiseMaxAbs10k = noiseSpikes.maxOfOrNull { it.abs10k }
        val noiseMaxLinSim = noiseSpikes.maxOfOrNull { cosineSimilarity(it.bandSpectrum, avgBands) }
        val noiseMaxPct10k = noiseSpikes.maxOfOrNull { it.pct10k }

        return DryFireClickProfile(
            bandSpectrum = avgBands,
            avgAbs10k = triggerSpikes.map { it.abs10k }.average(),
            avgPct10k = triggerSpikes.map { it.pct10k }.average(),
            avgPct12k = triggerSpikes.map { it.pct12k }.average(),
            avgCentroidHz = triggerSpikes.map { it.centroidHz }.average(),
            avgPeak = triggerSpikes.map { it.peak }.average(),
            noiseMaxAbs10k = noiseMaxAbs10k,
            noiseMaxLinSim = noiseMaxLinSim,
            noiseMaxPct10k = noiseMaxPct10k,
            sampleCount = triggerSpikes.size,
            noiseSampleCount = noiseSpikes.size,
            calibratedAt = calibratedAt
        )
    }
}
