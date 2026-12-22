package com.rangevault.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared stateful 4th-order 6.5 kHz Butterworth high-pass filter, deferred-tail spike detector,
 * and cooldown gate used by the live Android microphone loop, debug PCM replay, and unit tests.
 */
class DryFireAudioChunkProcessor(
    val sampleRate: Int,
    private val startedAtMs: Long,
    private val onLevel: (Float) -> Unit,
    private val onSpike: (AcousticSpikeEvent) -> Unit,
    private val onDebugSpike: ((spike: AcousticSpikeEvent, passedCrestGate: Boolean) -> Unit)? = null
) {
    private val ringSize = 8192
    private val ring = FloatArray(ringSize)
    private var ringPos = 0L
    private var lastSpikeEmitAtMs = 0L
    private var lastLevelAtMs = 0L
    private var displayPeak = 0f

    // Deferred tail capture so post-peak decay is included in the 512-sample FFT window
    private var pendingSpike = false
    private var pendingPeakAbsPos = 0L
    private var pendingPeakVal = 0f
    private var pendingChunksLeft = 0
    private var pendingTotalChunks = 0

    // 4th-order (two cascaded 2nd-order sections) Butterworth 6.5 kHz high-pass filter
    private val hpfB0: Double
    private val hpfB1: Double
    private val hpfB2: Double
    private val hpfA1: Double
    private val hpfA2: Double
    private var hpf1X1 = 0.0
    private var hpf1X2 = 0.0
    private var hpf1Y1 = 0.0
    private var hpf1Y2 = 0.0
    private var hpf2X1 = 0.0
    private var hpf2X2 = 0.0
    private var hpf2Y1 = 0.0
    private var hpf2Y2 = 0.0

    init {
        val hpfFc = 6500.0
        val hpfQ = 0.70710678
        val hpfW0 = 2.0 * PI * hpfFc / sampleRate.toDouble()
        val hpfCosW = cos(hpfW0)
        val hpfAlpha = sin(hpfW0) / (2.0 * hpfQ)
        val hpfA0 = 1.0 + hpfAlpha
        hpfB0 = ((1.0 + hpfCosW) / 2.0) / hpfA0
        hpfB1 = -(1.0 + hpfCosW) / hpfA0
        hpfB2 = ((1.0 + hpfCosW) / 2.0) / hpfA0
        hpfA1 = (-2.0 * hpfCosW) / hpfA0
        hpfA2 = (1.0 - hpfAlpha) / hpfA0
    }

    /**
     * Processes one PCM chunk (typically 512 samples) in place, advancing the continuous HPF state
     * even during active speaker tone blanking so there is no filter pop when blanking ends.
     */
    fun processChunk(
        pcm: ShortArray,
        count: Int,
        nowMs: Long,
        blankingUntilMs: Long
    ) {
        if (count <= 0) return
        var chunkPeak = 0f
        var chunkPeakRel = 0
        var sumSq = 0.0
        for (i in 0 until count) {
            val s = pcm[i] / 32768.0
            val stage1 = hpfB0 * s + hpfB1 * hpf1X1 + hpfB2 * hpf1X2 - hpfA1 * hpf1Y1 - hpfA2 * hpf1Y2
            hpf1X2 = hpf1X1
            hpf1X1 = s
            hpf1Y2 = hpf1Y1
            hpf1Y1 = stage1
            val hpDouble = hpfB0 * stage1 + hpfB1 * hpf2X1 + hpfB2 * hpf2X2 - hpfA1 * hpf2Y1 - hpfA2 * hpf2Y2
            hpf2X2 = hpf2X1
            hpf2X1 = stage1
            hpf2Y2 = hpf2Y1
            hpf2Y1 = hpDouble
            val hp = hpDouble.toFloat()
            val writeIdx = ((ringPos + i) % ringSize).toInt()
            ring[writeIdx] = hp
            val a = abs(hp)
            if (a > chunkPeak) {
                chunkPeak = a
                chunkPeakRel = i
            }
            sumSq += hpDouble * hpDouble
        }
        val chunkStartPos = ringPos
        ringPos += count

        val rms = sqrt(sumSq / count).toFloat().coerceAtLeast(1e-5f)
        val crestFactor = chunkPeak / rms
        if (nowMs < blankingUntilMs) {
            pendingSpike = false
            return
        }

        // Smooth 200ms peak-hold decay for meter visibility on short/distant UNPROCESSED clicks
        val rawLvl = (chunkPeak / 0.28f).coerceIn(0f, 1f)
        displayPeak = if (rawLvl >= displayPeak) rawLvl else max(rawLvl, displayPeak * 0.88f)

        if (pendingSpike) {
            pendingTotalChunks++
            if (chunkPeak > pendingPeakVal) {
                pendingPeakVal = chunkPeak
                pendingPeakAbsPos = chunkStartPos + chunkPeakRel
                if (pendingTotalChunks < 6) {
                    pendingChunksLeft = maxOf(pendingChunksLeft, 3)
                }
            }
            pendingChunksLeft--
            if (pendingChunksLeft <= 0) {
                pendingSpike = false
                val available = minOf(ringSize.toLong(), ringPos).toInt()
                val linearStartPos = ringPos - available
                val linear = FloatArray(available)
                for (i in 0 until available) {
                    val idx = ((linearStartPos + i) % ringSize).toInt()
                    linear[i] = ring[idx]
                }
                val localPeakIdx = (pendingPeakAbsPos - linearStartPos).toInt().coerceIn(0, available - 1)
                val spike = DryFireAcousticEngine.extractSpikeFromPcm(linear, sampleRate, localPeakIdx)
                val passedCrestGate = spike.crestFactor >= 2.8
                onDebugSpike?.invoke(spike, passedCrestGate)
                if (passedCrestGate) {
                    lastSpikeEmitAtMs = nowMs
                    onSpike(spike)
                }
            }
        } else if (nowMs - startedAtMs > 200L &&
            nowMs - lastSpikeEmitAtMs >= 105L &&
            chunkPeak >= 0.012f &&
            crestFactor >= 2.5f
        ) {
            pendingSpike = true
            pendingPeakVal = chunkPeak
            pendingPeakAbsPos = chunkStartPos + chunkPeakRel
            pendingChunksLeft = 3 // ~35ms post-peak tail covering [+5ms, +25ms]
            pendingTotalChunks = 0
        }

        if (nowMs - lastLevelAtMs >= 40L) {
            lastLevelAtMs = nowMs
            onLevel(displayPeak)
        }
    }
}
