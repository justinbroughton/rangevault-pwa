package com.rangevault.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DryFireClickModelTest {

    private val strongStaccatoClick = AcousticSpikeEvent(
        peak = 0.064,
        crestFactor = 4.04,
        centroidHz = 11220.0,
        hiLoRatio = 45.0,
        pct10k = 0.75,
        pct12k = 0.28,
        abs10k = 3.12,
        abs12k = 1.90,
        dur20Ms = 23,
        bandSpectrum = List(16) { 0.1 },
        impulseEnergy20Ms = 0.39,
        tailEnergyMs = 0.25,
        earlyEnergy6Ms = 0.22
    )

    private val holsterLowBump = AcousticSpikeEvent(
        peak = 0.014,
        crestFactor = 5.4,
        centroidHz = 5900.0,
        hiLoRatio = 4.0,
        pct10k = 0.12,
        pct12k = 0.04,
        abs10k = 0.15,
        abs12k = 0.05,
        dur20Ms = 11,
        bandSpectrum = List(16) { 0.0 },
        impulseEnergy20Ms = 0.04,
        tailEnergyMs = 0.02,
        earlyEnergy6Ms = 0.03
    )

    private val longScrape = strongStaccatoClick.copy(dur20Ms = 78)

    @Test
    fun sensitivityMapsMonotonicallyToSingleProbabilityCutoff() {
        val strict = DryFireClickModel.thresholdForSensitivity(0.0f)
        val balanced = DryFireClickModel.thresholdForSensitivity(0.65f)
        val permissive = DryFireClickModel.thresholdForSensitivity(1.0f)
        assertTrue(strict > balanced)
        assertTrue(balanced > permissive)
        assertEquals(0.92, strict, 1e-6)
        assertEquals(0.30, permissive, 1e-6)
    }

    @Test
    fun provisionalModelAcceptsStrongClickAndRejectsLowBumpAndScrape() {
        val clickPred = DryFireClickModel.predict(strongStaccatoClick, FirearmClickClass.STANDARD, 0.65f)
        val bumpPred = DryFireClickModel.predict(holsterLowBump, FirearmClickClass.STANDARD, 0.65f)
        val scrapePred = DryFireClickModel.predict(longScrape, FirearmClickClass.STANDARD, 0.65f)

        assertTrue(clickPred.accepted, "Expected strong Staccato click to be accepted (p=${clickPred.probability})")
        assertFalse(bumpPred.accepted, "Expected sub-6.5kHz holster bump to be rejected")
        assertFalse(scrapePred.accepted, "Expected 78ms scrape to be rejected")
    }

    @Test
    fun detectorModeParsesStorageKeysSafely() {
        assertEquals(DryFireDetectorMode.CLASSIC_RULES, DryFireDetectorMode.fromStorageKey(null))
        assertEquals(DryFireDetectorMode.CLASSIC_RULES, DryFireDetectorMode.fromStorageKey("unknown"))
        assertEquals(DryFireDetectorMode.SHADOW_COMPARE, DryFireDetectorMode.fromStorageKey("shadow"))
        assertEquals(DryFireDetectorMode.MODEL_LIVE, DryFireDetectorMode.fromStorageKey("model"))
    }

    @Test
    fun reportPayloadSerializesLabelsAndModelScoreWithoutAudio() {
        val pred = DryFireClickModel.predict(strongStaccatoClick, FirearmClickClass.STANDARD, 0.65f)
        val ev = DryFireDiagnosticsBuffer.buildSpikeEvent(
            kind = "SPIKE",
            spike = strongStaccatoClick,
            label = "trigger_click",
            classicAccepted = true,
            classicReason = "NONE",
            modelPrediction = pred,
            offsetMs = 1520L
        )
        val payload = DryFireReportPayload(
            createdAt = "2026-12-22T18:00:00Z",
            firearmName = DryFireReportPayload.publicFirearmLabel("Staccato", "HD P4"),
            manufacturer = "Staccato",
            model = "HD P4",
            clickClass = "STANDARD",
            sensitivity = 0.65,
            drawLockoutSec = 0.80,
            platform = "android",
            deviceInfo = "Google Pixel 9 • Android 17",
            appVersion = "2.12.16",
            guidedClickCount = 1,
            holsterSkipped = true,
            guidedSafetyCount = 0,
            safetySkipped = true,
            events = listOf(ev)
        )
        val json = payload.toJson()
        assertTrue(json.contains("\"label\":\"trigger_click\""))
        assertTrue(json.contains("\"manufacturer\":\"Staccato\""))
        assertTrue(json.contains("\"model\":\"HD P4\""))
        assertTrue(json.contains("\"holsterSkipped\":true"))
        assertTrue(json.contains("\"safetySkipped\":true"))
        assertTrue(json.contains("\"modelProb\":"))
        assertTrue(json.contains("\"bandSpectrum\":"))
        assertTrue(payload.formatShareSummary().contains("holster skipped"))
        assertTrue(payload.formatShareSummary().contains("safety skipped"))
        assertEquals("Unspecified", DryFireReportPayload.publicFirearmLabel("", "   "))
        assertEquals("Sig Sauer P365", DryFireReportPayload.publicFirearmLabel(" Sig Sauer ", "P365"))
    }
}
