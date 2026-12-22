package com.rangevault.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DryFireDiagnosticsBufferTest {

    private val sampleSpike = AcousticSpikeEvent(
        peak = 0.093,
        crestFactor = 4.27,
        centroidHz = 11312.0,
        hiLoRatio = 50.0,
        pct10k = 0.74,
        pct12k = 0.33,
        abs10k = 3.26,
        abs12k = 2.10,
        dur20Ms = 14,
        bandSpectrum = List(16) { 0.0 },
        impulseEnergy20Ms = 0.55,
        tailEnergyMs = 0.29,
        earlyEnergy6Ms = 0.41
    )

    @Test
    fun disabledBufferRecordsNothing() {
        DryFireDiagnosticsBuffer.setEnabled(false)
        DryFireDiagnosticsBuffer.clear()
        DryFireDiagnosticsBuffer.recordGoBeep(2400, 120, blankedMic = true)
        DryFireDiagnosticsBuffer.recordParBeep(DryFireTimerEngine.DRY_FIRE_PAR_BEEP_HZ, 220, blankedMic = false)
        DryFireDiagnosticsBuffer.recordDroppedCrest(sampleSpike)
        assertEquals(0, DryFireDiagnosticsBuffer.eventCount)
    }

    @Test
    fun enabledBufferLogsFifoAndFormatsReport() {
        DryFireDiagnosticsBuffer.setEnabled(true)
        DryFireDiagnosticsBuffer.clear()
        DryFireDiagnosticsBuffer.recordGoBeep(2400, 120, blankedMic = true)
        DryFireDiagnosticsBuffer.recordParBeep(DryFireTimerEngine.DRY_FIRE_PAR_BEEP_HZ, 220, blankedMic = false)
        DryFireDiagnosticsBuffer.recordSpike(
            spike = sampleSpike,
            decision = SpikeDecision(true, SpikeRejectReason.NONE, 4.0, sampleSpike.centroidHz, dur20Ms = 14)
        )
        DryFireDiagnosticsBuffer.recordDroppedCrest(sampleSpike.copy(crestFactor = 2.61))

        val report = DryFireDiagnosticsBuffer.formatReport(
            firearmName = "Staccato HD P4",
            clickClass = FirearmClickClass.STANDARD,
            sensitivity = 0.65f,
            drawLockoutSec = 0.80
        )
        assertTrue(report.contains("Staccato HD P4"))
        assertTrue(report.contains("STANDARD"))
        assertTrue(report.contains("GO_BEEP 2400Hz"))
        assertTrue(report.contains("PAR_BEEP 750Hz"))
        assertTrue(report.contains("ACC (NONE)"))
        assertTrue(report.contains("DROP_CREST"))

        // Verify FIFO cap at MAX_EVENTS
        repeat(DryFireDiagnosticsBuffer.MAX_EVENTS + 10) {
            DryFireDiagnosticsBuffer.recordDroppedCrest(sampleSpike)
        }
        assertEquals(DryFireDiagnosticsBuffer.MAX_EVENTS, DryFireDiagnosticsBuffer.eventCount)

        DryFireDiagnosticsBuffer.setEnabled(false)
        assertFalse(DryFireDiagnosticsBuffer.isEnabled)
        assertEquals(0, DryFireDiagnosticsBuffer.eventCount)
    }
}
