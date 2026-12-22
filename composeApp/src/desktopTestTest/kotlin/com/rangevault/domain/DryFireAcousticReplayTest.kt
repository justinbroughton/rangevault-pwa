package com.rangevault.domain

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Layer A deterministic replay tests running the saved PCM audio fixtures from
 * `e2eAppium/src/test/resources/dryfire_audio/` through the exact production
 * [DryFireAudioChunkProcessor] (4th-order 6.5 kHz Butterworth HPF + deferred tail +
 * crest cooldown gate) and [DryFireAcousticEngine.evaluateUniversal].
 */
class DryFireAcousticReplayTest {

    private fun loadPcm16(name: String): ShortArray {
        val candidates = listOf(
            File("../e2eAppium/src/test/resources/dryfire_audio/$name"),
            File("e2eAppium/src/test/resources/dryfire_audio/$name")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("PCM fixture not found: $name (checked ${candidates.map { it.absolutePath }})")
        val bytes = file.readBytes()
        val count = bytes.size / 2
        val shorts = ShortArray(count)
        ByteBuffer.wrap(bytes, 0, count * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(shorts)
        return shorts
    }

    private fun replayThroughProcessor(
        pcm: ShortArray,
        sampleRate: Int = 44100,
        blankingUntilMs: Long = 0L,
        startOffsetMs: Int = 0,
        existingProcessor: DryFireAudioChunkProcessor? = null,
        spikesOut: MutableList<AcousticSpikeEvent> = mutableListOf()
    ): List<AcousticSpikeEvent> {
        val startMs = 10_000L
        var nowMs = startMs
        val proc = existingProcessor ?: DryFireAudioChunkProcessor(
            sampleRate = sampleRate,
            startedAtMs = startMs - 1_000L,
            onLevel = {},
            onSpike = { spikesOut.add(it) }
        )
        val chunkSize = 512
        val chunkMs = (chunkSize * 1000L) / sampleRate
        val chunk = ShortArray(chunkSize)
        var offset = ((startOffsetMs.toLong() * sampleRate) / 1000L).toInt().coerceIn(0, pcm.size)
        while (offset < pcm.size) {
            val count = minOf(chunkSize, pcm.size - offset)
            System.arraycopy(pcm, offset, chunk, 0, count)
            proc.processChunk(chunk, count, nowMs, blankingUntilMs)
            offset += count
            nowMs += chunkMs
        }
        return spikesOut
    }

    @Test
    fun parBeepBlankingRegressionDropsRealClickWhileUnblankedAcceptsIt() {
        val trigger = loadPcm16("trigger_standard.pcm")
        // Simulate the old v2.12.9 Android bug: Par beep sets blanking for ~400 ms across the click
        val blankedSpikes = replayThroughProcessor(
            pcm = trigger,
            blankingUntilMs = 10_400L,
            startOffsetMs = 150
        )
        assertTrue(blankedSpikes.isEmpty(), "Expected active blanking to drop the click, got $blankedSpikes")

        // Current fix: shouldBlankMicForTimerTone(750/1350) == false -> blankingUntilMs stays 0
        assertFalse(DryFireTimerEngine.shouldBlankMicForTimerTone(DryFireTimerEngine.DRY_FIRE_PAR_BEEP_HZ))
        assertFalse(DryFireTimerEngine.shouldBlankMicForTimerTone(1350))
        val unblankedSpikes = replayThroughProcessor(
            pcm = trigger,
            blankingUntilMs = 0L,
            startOffsetMs = 150
        )
        assertEquals(1, unblankedSpikes.size, "Expected exactly 1 spike when Par beep does not blank mic")
        val decision = DryFireAcousticEngine.evaluateUniversal(
            spike = unblankedSpikes.first(),
            sensitivity = 0.65f,
            clickClass = FirearmClickClass.STANDARD
        )
        assertTrue(decision.accepted, "Expected trigger_standard.pcm accepted, got $decision")
    }

    @Test
    fun parBeepBleedDoesNotTriggerOrStealCooldownFromRealClick() {
        val bleed = loadPcm16("par_beep_bleed.pcm")
        val trigger = loadPcm16("trigger_standard.pcm")
        val spikes = mutableListOf<AcousticSpikeEvent>()
        val proc = DryFireAudioChunkProcessor(
            sampleRate = 44100,
            startedAtMs = 9_000L,
            onLevel = {},
            onSpike = { spikes.add(it) }
        )

        replayThroughProcessor(pcm = bleed, existingProcessor = proc, spikesOut = spikes)
        assertTrue(spikes.isEmpty(), "Par-beep bleed must not emit any spike, got $spikes")

        // Immediately follow bleed with a real click — cooldown must not swallow it
        replayThroughProcessor(pcm = trigger, existingProcessor = proc, spikesOut = spikes)
        assertEquals(1, spikes.size, "Expected trigger click right after Par-beep bleed to emit")
        assertTrue(DryFireAcousticEngine.evaluateUniversal(spikes.first(), 0.65f, FirearmClickClass.STANDARD).accepted)
    }

    @Test
    fun holsterNoiseIsRejectedAsLowFreqHolster() {
        val holster = loadPcm16("holster_noise.pcm")
        val spikes = replayThroughProcessor(holster)
        assertTrue(spikes.isNotEmpty(), "Expected holster_noise.pcm to cross chunk gate so classifier rejection is exercised")
        for (s in spikes) {
            val dStd = DryFireAcousticEngine.evaluateUniversal(s, 0.65f, FirearmClickClass.STANDARD)
            val dQuiet = DryFireAcousticEngine.evaluateUniversal(s, 0.65f, FirearmClickClass.QUIET_STRIKER)
            assertFalse(dStd.accepted, "Expected holster rejected in STANDARD, got $dStd")
            assertEquals(SpikeRejectReason.LOW_FREQ_HOLSTER, dStd.reason)
            assertFalse(dQuiet.accepted, "Expected holster rejected in QUIET_STRIKER, got $dQuiet")
            assertEquals(SpikeRejectReason.LOW_FREQ_HOLSTER, dQuiet.reason)
        }
    }

    @Test
    fun distantTriggerAcceptedInBothModes() {
        val distant = loadPcm16("trigger_distant.pcm")
        val spikes = replayThroughProcessor(distant)
        assertEquals(1, spikes.size, "Expected 1 spike for trigger_distant.pcm, got $spikes")
        assertTrue(DryFireAcousticEngine.evaluateUniversal(spikes.first(), 0.65f, FirearmClickClass.STANDARD).accepted)
        assertTrue(DryFireAcousticEngine.evaluateUniversal(spikes.first(), 0.65f, FirearmClickClass.QUIET_STRIKER).accepted)
    }

    @Test
    fun quietStrikerSimAcceptedInQuietModeAndRejectedInStandardMode() {
        val quiet = loadPcm16("quiet_striker_sim.pcm")
        val spikes = replayThroughProcessor(quiet)
        assertEquals(1, spikes.size, "Expected 1 spike for quiet_striker_sim.pcm, got $spikes")
        val std = DryFireAcousticEngine.evaluateUniversal(spikes.first(), 0.65f, FirearmClickClass.STANDARD)
        val qs = DryFireAcousticEngine.evaluateUniversal(spikes.first(), 0.65f, FirearmClickClass.QUIET_STRIKER)
        assertFalse(std.accepted, "Expected quiet_striker_sim.pcm rejected in STANDARD at 0.65, got $std")
        assertEquals(SpikeRejectReason.TOO_QUIET, std.reason)
        assertTrue(qs.accepted, "Expected quiet_striker_sim.pcm accepted in QUIET_STRIKER at 0.65, got $qs")
    }

    @Test
    fun iosNativeHostPreservesSampleRateAndParBeepBlankingGuard() {
        val candidates = listOf(
            File("../iosApp/RangeVault/IosNativeHostImpl.swift"),
            File("iosApp/RangeVault/IosNativeHostImpl.swift")
        )
        val swiftFile = candidates.firstOrNull { it.exists() }
            ?: error("IosNativeHostImpl.swift not found")
        val src = swiftFile.readText()
        assertTrue(
            src.contains("setPreferredSampleRate(48000.0)"),
            "iOS AVAudioSession must request 48000 Hz sample rate so high-frequency trigger clicks are preserved"
        )
        val freqGuardMatches = Regex("""if\s+safeFreq\s*>=\s*2000""").findAll(src).count()
        assertTrue(
            freqGuardMatches >= 2,
            "Expected at least 2 `if safeFreq >= 2000` guards around toneBlankingUntil in IosNativeHostImpl.swift, found $freqGuardMatches"
        )
    }
}
