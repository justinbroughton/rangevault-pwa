package com.rangevault.domain

import com.rangevault.model.Firearm
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DryFireAcousticEngineTest {

    // Exact acoustic fingerprints measured from real 44.1 kHz dry-fire recording
    private val safetyOff = AcousticSpikeEvent(peak = 0.5147, crestFactor = 6.28, centroidHz = 8928.4, hiLoRatio = 17.31, pct10k = 0.3008, pct12k = 0.1125, abs10k = 5.254, abs12k = 3.213, dur20Ms = 5, bandSpectrum = listOf(0.0148, 0.1003, 0.0514, 0.0196, 0.0103, 0.0539, 0.1384, 0.0399, 0.7989, 0.4279, 0.3039, 0.1419, 0.1451, 0.0856, 0.0103, 0.0253))
    private val trigger1 = AcousticSpikeEvent(peak = 0.7369, crestFactor = 5.95, centroidHz = 11351.0, hiLoRatio = 29.41, pct10k = 0.6952, pct12k = 0.6329, abs10k = 18.115, abs12k = 17.284, dur20Ms = 9, bandSpectrum = listOf(0.0102, 0.0438, 0.0393, 0.1719, 0.1961, 0.06, 0.057, 0.0875, 0.1241, 0.0464, 0.0511, 0.1199, 0.5669, 0.3308, 0.2, 0.6392))
    private val holster1 = AcousticSpikeEvent(peak = 0.0908, crestFactor = 3.76, centroidHz = 2621.2, hiLoRatio = 0.10, pct10k = 0.0016, pct12k = 0.0014, abs10k = 0.193, abs12k = 0.181, dur20Ms = 25, bandSpectrum = listOf(0.0096, 0.2751, 0.9475, 0.156, 0.0314, 0.0348, 0.0004, 0.0009, 0.0007, 0.0003, 0.0002, 0.0001, 0.0002, 0.0008, 0.0005, 0.0005))
    private val holster2 = AcousticSpikeEvent(peak = 0.5747, crestFactor = 4.97, centroidHz = 2431.4, hiLoRatio = 0.11, pct10k = 0.0216, pct12k = 0.0140, abs10k = 2.428, abs12k = 1.952, dur20Ms = 20, bandSpectrum = listOf(0.1023, 0.9236, 0.2004, 0.2565, 0.1681, 0.0201, 0.0353, 0.0122, 0.0104, 0.0049, 0.0035, 0.01, 0.0108, 0.0062, 0.0015, 0.0062))
    private val holster3 = AcousticSpikeEvent(peak = 0.1595, crestFactor = 4.57, centroidHz = 2785.8, hiLoRatio = 0.14, pct10k = 0.0203, pct12k = 0.0172, abs10k = 0.824, abs12k = 0.757, dur20Ms = 32, bandSpectrum = listOf(0.1537, 0.7874, 0.2519, 0.5027, 0.1865, 0.0622, 0.0331, 0.0056, 0.0025, 0.0021, 0.0039, 0.0025, 0.0042, 0.0139, 0.0125, 0.0044))
    private val unholster1 = AcousticSpikeEvent(peak = 0.5140, crestFactor = 8.64, centroidHz = 7747.3, hiLoRatio = 23.21, pct10k = 0.3229, pct12k = 0.2530, abs10k = 5.024, abs12k = 4.446, dur20Ms = 4, bandSpectrum = listOf(0.0321, 0.0281, 0.0623, 0.5917, 0.358, 0.5588, 0.0819, 0.039, 0.0416, 0.1353, 0.1438, 0.0555, 0.0781, 0.2297, 0.2679, 0.1448))
    private val unholster2 = AcousticSpikeEvent(peak = 0.8257, crestFactor = 6.57, centroidHz = 9161.0, hiLoRatio = 14.43, pct10k = 0.3337, pct12k = 0.2534, abs10k = 10.235, abs12k = 8.918, dur20Ms = 7, bandSpectrum = listOf(0.0297, 0.1126, 0.0561, 0.0654, 0.3472, 0.1019, 0.0739, 0.3275, 0.5757, 0.4277, 0.101, 0.1543, 0.0905, 0.182, 0.31, 0.2227))
    private val hammer1 = AcousticSpikeEvent(peak = 0.8837, crestFactor = 7.63, centroidHz = 8849.8, hiLoRatio = 36.86, pct10k = 0.3173, pct12k = 0.2041, abs10k = 7.276, abs12k = 5.837, dur20Ms = 5, bandSpectrum = listOf(0.0168, 0.0494, 0.0366, 0.0499, 0.1485, 0.1849, 0.508, 0.443, 0.3479, 0.3959, 0.1334, 0.228, 0.1963, 0.2854, 0.0641, 0.1063))
    private val hammer2 = AcousticSpikeEvent(peak = 0.2799, crestFactor = 5.50, centroidHz = 8770.8, hiLoRatio = 24.34, pct10k = 0.1924, pct12k = 0.0275, abs10k = 3.546, abs12k = 1.341, dur20Ms = 10, bandSpectrum = listOf(0.0101, 0.0601, 0.0124, 0.0117, 0.0279, 0.0411, 0.1663, 0.0702, 0.3254, 0.8687, 0.3152, 0.0103, 0.0266, 0.016, 0.0067, 0.005))
    private val trigger2 = AcousticSpikeEvent(peak = 0.8808, crestFactor = 6.06, centroidHz = 10306.2, hiLoRatio = 28.36, pct10k = 0.5350, pct12k = 0.4318, abs10k = 18.435, abs12k = 16.562, dur20Ms = 18, bandSpectrum = listOf(0.0052, 0.0818, 0.0351, 0.1047, 0.1402, 0.2569, 0.3161, 0.2214, 0.2496, 0.1458, 0.1436, 0.2017, 0.2384, 0.5822, 0.2399, 0.3851))

    // Exact acoustic fingerprints measured from 2nd real 44.1 kHz dry-fire recording (farther stance)
    private val r2Trigger1 = AcousticSpikeEvent(peak = 0.2207, crestFactor = 4.30, centroidHz = 10835.4, hiLoRatio = 168.18, pct10k = 0.6854, pct12k = 0.3937, abs10k = 9.164, abs12k = 6.945, dur20Ms = 18, bandSpectrum = listOf(0.0002, 0.0139, 0.0047, 0.0143, 0.0275, 0.0922, 0.113, 0.0933, 0.1754, 0.285, 0.3622, 0.3974, 0.7304, 0.1305, 0.0397, 0.1249))
    private val r2Hammer1 = AcousticSpikeEvent(peak = 0.1079, crestFactor = 4.87, centroidHz = 9340.5, hiLoRatio = 1415.22, pct10k = 0.2950, pct12k = 0.0783, abs10k = 2.494, abs12k = 1.285, dur20Ms = 35, bandSpectrum = listOf(0.0001, 0.0007, 0.0014, 0.0097, 0.0383, 0.0228, 0.1788, 0.2079, 0.5059, 0.7145, 0.1859, 0.3306, 0.0968, 0.0262, 0.0177, 0.0459))
    private val r2Trigger2 = AcousticSpikeEvent(peak = 0.1728, crestFactor = 3.60, centroidHz = 10339.8, hiLoRatio = 220.93, pct10k = 0.5419, pct12k = 0.2786, abs10k = 8.277, abs12k = 5.935, dur20Ms = 24, bandSpectrum = listOf(0.0002, 0.01, 0.0044, 0.0042, 0.0416, 0.1258, 0.175, 0.1997, 0.2252, 0.5702, 0.475, 0.3045, 0.3698, 0.2343, 0.0828, 0.1381))
    private val r2Hammer2 = AcousticSpikeEvent(peak = 0.0631, crestFactor = 4.20, centroidHz = 9308.2, hiLoRatio = 2493.81, pct10k = 0.2289, pct12k = 0.0791, abs10k = 1.757, abs12k = 1.033, dur20Ms = 41, bandSpectrum = listOf(0.0001, 0.0004, 0.0005, 0.0151, 0.0049, 0.1082, 0.1056, 0.086, 0.4681, 0.8312, 0.1911, 0.1236, 0.0563, 0.0287, 0.0552, 0.0259))
    private val r2Trigger3 = AcousticSpikeEvent(peak = 0.1494, crestFactor = 3.69, centroidHz = 9995.6, hiLoRatio = 319.68, pct10k = 0.4924, pct12k = 0.2232, abs10k = 5.746, abs12k = 3.869, dur20Ms = 24, bandSpectrum = listOf(0.0003, 0.0051, 0.0063, 0.0291, 0.0325, 0.0274, 0.4711, 0.2493, 0.1843, 0.4802, 0.3342, 0.4539, 0.2844, 0.1459, 0.0678, 0.1553))
    private val r2Hammer3 = AcousticSpikeEvent(peak = 0.1056, crestFactor = 5.42, centroidHz = 9120.8, hiLoRatio = 3340.85, pct10k = 0.2181, pct12k = 0.0312, abs10k = 1.452, abs12k = 0.549, dur20Ms = 16, bandSpectrum = listOf(0.0001, 0.0003, 0.0004, 0.0211, 0.0102, 0.055, 0.06, 0.2204, 0.5649, 0.7283, 0.2833, 0.1136, 0.0316, 0.0174, 0.0106, 0.0066))

    @Test
    fun fftExtractsAccurateCentroidForLowAndHighSines() {
        val sr = 44100
        val low = FloatArray(1024) { i -> (0.5 * sin(2.0 * PI * 1000.0 * i / sr)).toFloat() }
        val high = FloatArray(1024) { i -> (0.5 * sin(2.0 * PI * 12000.0 * i / sr)).toFloat() }

        val lowEv = DryFireAcousticEngine.extractSpikeFromPcm(low, sr, 256)
        val highEv = DryFireAcousticEngine.extractSpikeFromPcm(high, sr, 256)

        assertTrue(abs(lowEv.centroidHz - 1000.0) < 120.0, "Expected ~1000 Hz, got ${lowEv.centroidHz}")
        assertTrue(abs(highEv.centroidHz - 12000.0) < 180.0, "Expected ~12000 Hz, got ${highEv.centroidHz}")
        assertTrue(lowEv.hiLoRatio < 0.05)
        assertTrue(highEv.pct10k > 0.95)
    }

    @Test
    fun layer1UniversalRejectsAllHolsterEventsAndRanksTriggersHighest() {
        val holsterEvents = listOf(holster1, holster2, holster3)
        for (h in holsterEvents) {
            val d = DryFireAcousticEngine.evaluateUniversal(h, sensitivity = 0.65f)
            assertFalse(d.accepted, "Expected holster event to be rejected")
            assertEquals(SpikeRejectReason.LOW_FREQ_HOLSTER, d.reason)
        }

        val t1Score = DryFireAcousticEngine.evaluateUniversal(trigger1, 0.65f).score
        val t2Score = DryFireAcousticEngine.evaluateUniversal(trigger2, 0.65f).score
        val maxFalseScore = listOf(safetyOff, unholster1, unholster2, hammer1, hammer2)
            .maxOf { DryFireAcousticEngine.evaluateUniversal(it, 0.65f).score }

        assertTrue(t1Score > maxFalseScore * 2.0, "Expected trigger1 ($t1Score) > 2x max false ($maxFalseScore)")
        assertTrue(t2Score > maxFalseScore * 2.0, "Expected trigger2 ($t2Score) > 2x max false ($maxFalseScore)")
    }

    @Test
    fun layer2CalibratedFromTrigger1AcceptsTrigger2AndRejectsAllFalseSounds() {
        val profile = DryFireAcousticEngine.buildProfile(
            triggerSpikes = listOf(trigger1),
            noiseSpikes = emptyList(),
            calibratedAt = "2026-12-18T18:00:00Z"
        )

        val dTrig1 = DryFireAcousticEngine.evaluateWithProfile(trigger1, profile, sensitivity = 0.65f)
        val dTrig2 = DryFireAcousticEngine.evaluateWithProfile(trigger2, profile, sensitivity = 0.65f)
        assertTrue(dTrig1.accepted, "Trigger #1 must match its own profile")
        assertTrue(dTrig2.accepted, "Trigger #2 must match Trigger #1 profile (reason=${dTrig2.reason}, sim=${dTrig2.similarity})")

        val falseSounds = listOf(
            "safetyOff" to safetyOff,
            "holster1" to holster1,
            "holster2" to holster2,
            "holster3" to holster3,
            "unholster1" to unholster1,
            "unholster2" to unholster2,
            "hammer1" to hammer1,
            "hammer2" to hammer2
        )
        for ((name, ev) in falseSounds) {
            val d = DryFireAcousticEngine.evaluateWithProfile(ev, profile, sensitivity = 0.65f)
            assertFalse(d.accepted, "Expected $name to be rejected, got accepted=$d")
        }
    }

    @Test
    fun layer2NoiseSamplesEnforceBelowNoiseMargin() {
        val profile = DryFireAcousticEngine.buildProfile(
            triggerSpikes = listOf(trigger1),
            noiseSpikes = listOf(unholster2), // loud false sound abs10k=10.235
            calibratedAt = "2026-12-18T18:00:00Z"
        )
        assertNotNull(profile.noiseMaxAbs10k)
        assertNotNull(profile.noiseMaxPct10k)
        assertEquals(1, profile.noiseSampleCount)

        val dFalse = DryFireAcousticEngine.evaluateWithProfile(unholster2, profile, sensitivity = 0.90f)
        assertFalse(dFalse.accepted)
        assertEquals(SpikeRejectReason.BELOW_NOISE_MARGIN, dFalse.reason)

        val dTrigger = DryFireAcousticEngine.evaluateWithProfile(trigger2, profile, sensitivity = 0.65f)
        assertTrue(dTrigger.accepted)
    }

    @Test
    fun firearmJsonBackwardCompatibilityAndCalibrationCandidateFilter() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val legacyJson = """{"id":"g1","name":"Legacy Gun","caliber":"9mm"}"""
        val legacy = json.decodeFromString<Firearm>(legacyJson)
        assertNull(legacy.dryFireClickProfile)

        val profile = DryFireAcousticEngine.buildProfile(listOf(trigger1, trigger2), listOf(safetyOff), "2026-12-18")
        val updated = legacy.copy(dryFireClickProfile = profile)
        val roundTripped = json.decodeFromString<Firearm>(json.encodeToString(updated))
        val savedProfile = assertNotNull(roundTripped.dryFireClickProfile)
        assertEquals(2, savedProfile.sampleCount)
        assertEquals(1, savedProfile.noiseSampleCount)

        assertTrue(DryFireAcousticEngine.isValidCalibrationTriggerCandidate(trigger1))
        assertFalse(DryFireAcousticEngine.isValidCalibrationTriggerCandidate(holster1))
        assertFalse(DryFireAcousticEngine.isValidCalibrationTriggerCandidate(holster2))
    }

    @Test
    fun crossDistanceCalibrationAcceptsAllTriggersAndRejectsAllFalseSounds() {
        val allTriggers = listOf(
            "trigger1" to trigger1,
            "trigger2" to trigger2,
            "r2Trigger1" to r2Trigger1,
            "r2Trigger2" to r2Trigger2,
            "r2Trigger3" to r2Trigger3
        )
        val allFalse = listOf(
            "safetyOff" to safetyOff,
            "holster1" to holster1,
            "holster2" to holster2,
            "holster3" to holster3,
            "unholster1" to unholster1,
            "unholster2" to unholster2,
            "hammer1" to hammer1,
            "hammer2" to hammer2,
            "r2Hammer1" to r2Hammer1,
            "r2Hammer2" to r2Hammer2,
            "r2Hammer3" to r2Hammer3
        )

        val scenarios = listOf(
            "R1 close w/ noise" to DryFireAcousticEngine.buildProfile(
                triggerSpikes = listOf(trigger1, trigger2),
                noiseSpikes = listOf(safetyOff, unholster1, unholster2, hammer1),
                calibratedAt = "2026-12-18T21:00:00Z"
            ),
            "R1 close no noise" to DryFireAcousticEngine.buildProfile(
                triggerSpikes = listOf(trigger1, trigger2),
                noiseSpikes = emptyList(),
                calibratedAt = "2026-12-18T21:00:00Z"
            ),
            "R2 far no noise" to DryFireAcousticEngine.buildProfile(
                triggerSpikes = listOf(r2Trigger1, r2Trigger2, r2Trigger3),
                noiseSpikes = emptyList(),
                calibratedAt = "2026-12-18T21:00:00Z"
            )
        )

        for ((label, profile) in scenarios) {
            for ((name, ev) in allTriggers) {
                val d = DryFireAcousticEngine.evaluateWithProfile(ev, profile, sensitivity = 0.75f)
                assertTrue(d.accepted, "[$label] expected trigger $name to be ACCEPTED, got $d")
            }
            for ((name, ev) in allFalse) {
                val d = DryFireAcousticEngine.evaluateWithProfile(ev, profile, sensitivity = 0.75f)
                assertFalse(d.accepted, "[$label] expected false sound $name to be REJECTED, got $d")
            }
        }
    }

    @Test
    fun classifyFirearmMapsStandardAndQuietStrikers() {
        assertEquals(
            FirearmClickClass.STANDARD,
            DryFireAcousticEngine.classifyFirearm(Firearm(id = "1", name = "Staccato HD P4"))
        )
        assertEquals(
            FirearmClickClass.STANDARD,
            DryFireAcousticEngine.classifyFirearm(Firearm(id = "2", name = "HK VP9", manufacturer = "HK", model = "VP9"))
        )
        assertEquals(
            FirearmClickClass.QUIET_STRIKER,
            DryFireAcousticEngine.classifyFirearm(Firearm(id = "3", name = "Sig Sauer P365", manufacturer = "Sig Sauer", model = "P365"))
        )
        assertEquals(
            FirearmClickClass.QUIET_STRIKER,
            DryFireAcousticEngine.classifyFirearm(Firearm(id = "4", name = "Glock 43X MOS", manufacturer = "Glock", model = "G43X"))
        )
        assertEquals(
            FirearmClickClass.STANDARD,
            DryFireAcousticEngine.classifyFirearm(null)
        )
    }

    @Test
    fun standardModeAcceptsVp9LowPct10kTriggerAndRejectsHolsterDraw() {
        val vp9Rep9Trigger = AcousticSpikeEvent(
            peak = 0.0723,
            crestFactor = 3.57,
            centroidHz = 10800.0,
            hiLoRatio = 15000.0,
            pct10k = 0.33,
            pct12k = 0.25,
            abs10k = 2.593,
            abs12k = 2.25,
            dur20Ms = 26,
            bandSpectrum = List(16) { 0.0 },
            impulseEnergy20Ms = 0.522,
            tailEnergyMs = 0.405,
            earlyEnergy6Ms = 0.34
        )
        val triggerDecision = DryFireAcousticEngine.evaluateUniversal(
            spike = vp9Rep9Trigger,
            sensitivity = 0.75f,
            clickClass = FirearmClickClass.STANDARD
        )
        assertTrue(triggerDecision.accepted, "Expected VP9 rep 9 trigger to be ACCEPTED in STANDARD mode, got $triggerDecision")

        val vp9Rep3Draw = AcousticSpikeEvent(
            peak = 0.0242,
            crestFactor = 3.90,
            centroidHz = 10900.0,
            hiLoRatio = 12000.0,
            pct10k = 0.53,
            pct12k = 0.16,
            abs10k = 1.019,
            abs12k = 0.56,
            dur20Ms = 28,
            bandSpectrum = List(16) { 0.0 },
            impulseEnergy20Ms = 0.171,
            tailEnergyMs = 0.151,
            earlyEnergy6Ms = 0.078
        )
        val drawDecision = DryFireAcousticEngine.evaluateUniversal(
            spike = vp9Rep3Draw,
            sensitivity = 0.75f,
            clickClass = FirearmClickClass.STANDARD
        )
        assertFalse(drawDecision.accepted, "Expected VP9 rep 3 holster draw to be REJECTED in STANDARD mode, got $drawDecision")
    }

    @Test
    fun quietStrikerModeAcceptsP365Room2Trigger() {
        val p365Rep1 = AcousticSpikeEvent(
            peak = 0.0134,
            crestFactor = 4.35,
            centroidHz = 11718.8,
            hiLoRatio = 15036.53,
            pct10k = 0.8051,
            pct12k = 0.5129,
            abs10k = 0.499,
            abs12k = 0.398,
            dur20Ms = 22,
            bandSpectrum = List(16) { 0.0 },
            impulseEnergy20Ms = 0.085,
            tailEnergyMs = 0.069,
            earlyEnergy6Ms = 0.058
        )
        val quietDecision = DryFireAcousticEngine.evaluateUniversal(
            spike = p365Rep1,
            sensitivity = 0.75f,
            clickClass = FirearmClickClass.QUIET_STRIKER
        )
        assertTrue(quietDecision.accepted, "Expected P365 rep 1 trigger to be ACCEPTED in QUIET_STRIKER mode, got $quietDecision")

        val standardDecision = DryFireAcousticEngine.evaluateUniversal(
            spike = p365Rep1,
            sensitivity = 0.75f,
            clickClass = FirearmClickClass.STANDARD
        )
        assertFalse(standardDecision.accepted, "Expected quiet P365 rep 1 to be REJECTED in STANDARD mode, got $standardDecision")
    }

    @Test
    fun defaultLockoutSecMatchesDrillPreset() {
        assertEquals(0.80, DRY_FIRE_DEFAULT_LOCKOUT_SEC)
        assertEquals(0.80, DryFireTimerEngine.defaultLockoutSecForDrill("Draw to First Shot"))
        assertEquals(0.80, DryFireTimerEngine.defaultLockoutSecForDrill("Reload Drill"))
        assertEquals(0.45, DryFireTimerEngine.defaultLockoutSecForDrill("Presentation from Ready"))
        assertEquals(0.45, DryFireTimerEngine.defaultLockoutSecForDrill("Target Transition"))
        assertEquals(0.25, DryFireTimerEngine.defaultLockoutSecForDrill("Trigger Press (Wall Drill)"))
        assertEquals(0.80, DryFireTimerEngine.defaultLockoutSecForDrill("Desenfunde al primer tiro"))
        assertEquals(0.45, DryFireTimerEngine.defaultLockoutSecForDrill("Presentación desde guardia"))
        assertEquals(0.25, DryFireTimerEngine.defaultLockoutSecForDrill("Control de gatillo (pared)"))
    }

    @Test
    fun drawLockoutBlocksOnlyInitialDrawWindowAndNeverPostParShots() {
        assertTrue(DryFireTimerEngine.isWithinDrawLockout(0.79, 0.80))
        assertFalse(DryFireTimerEngine.isWithinDrawLockout(0.80, 0.80))
        assertFalse(DryFireTimerEngine.isWithinDrawLockout(1.50, 0.80))
        assertFalse(DryFireTimerEngine.isWithinDrawLockout(1.76, 0.80))
        assertFalse(DryFireTimerEngine.isWithinDrawLockout(2.05, 0.80))
        assertTrue(DryFireTimerEngine.isWithinDrawLockout(0.24, 0.25))
        assertFalse(DryFireTimerEngine.isWithinDrawLockout(0.26, 0.25))
    }

    @Test
    fun sensitivitySliderScalesAmplitudeThresholdsInEvaluateUniversal() {
        val softerSteelClick = AcousticSpikeEvent(
            peak = 0.055,
            crestFactor = 4.2,
            centroidHz = 11200.0,
            hiLoRatio = 12000.0,
            pct10k = 0.58,
            pct12k = 0.32,
            abs10k = 1.40,
            abs12k = 1.05,
            dur20Ms = 18,
            bandSpectrum = List(16) { if (it == 11) 1.0 else 0.0 },
            impulseEnergy20Ms = 0.22,
            tailEnergyMs = 0.13,
            earlyEnergy6Ms = 0.16
        )

        val defaultDecision = DryFireAcousticEngine.evaluateUniversal(
            spike = softerSteelClick,
            sensitivity = 0.65f,
            clickClass = FirearmClickClass.STANDARD
        )
        assertFalse(defaultDecision.accepted, "Expected softer click rejected at 0.65, got $defaultDecision")
        assertEquals(SpikeRejectReason.TOO_QUIET, defaultDecision.reason)

        val highSensDecision = DryFireAcousticEngine.evaluateUniversal(
            spike = softerSteelClick,
            sensitivity = 0.95f,
            clickClass = FirearmClickClass.STANDARD
        )
        assertTrue(highSensDecision.accepted, "Expected softer click accepted at 0.95, got $highSensDecision")
        assertEquals(SpikeRejectReason.NONE, highSensDecision.reason)

        val holsterAtMax = DryFireAcousticEngine.evaluateUniversal(
            spike = holster1,
            sensitivity = 1.00f,
            clickClass = FirearmClickClass.STANDARD
        )
        assertFalse(holsterAtMax.accepted, "Expected holster rejected even at max sensitivity")
        assertEquals(SpikeRejectReason.LOW_FREQ_HOLSTER, holsterAtMax.reason)
    }

    @Test
    fun quietStrikerModeAcceptsIphoneNotchedMicP365ClicksAndRejectsHolster() {
        val iphoneTriggers = listOf(
            "IMG_0022" to AcousticSpikeEvent(
                peak = 0.039, crestFactor = 6.79, centroidHz = 8981.0, hiLoRatio = 19494.8,
                pct10k = 0.29, pct12k = 0.23, abs10k = 0.49, abs12k = 0.43, dur20Ms = 13,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.146, tailEnergyMs = 0.100, earlyEnergy6Ms = 0.113
            ),
            "IMG_0023" to AcousticSpikeEvent(
                peak = 0.021, crestFactor = 3.98, centroidHz = 9041.0, hiLoRatio = 5627.1,
                pct10k = 0.29, pct12k = 0.24, abs10k = 0.46, abs12k = 0.41, dur20Ms = 20,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.136, tailEnergyMs = 0.097, earlyEnergy6Ms = 0.099
            ),
            "IMG_0024" to AcousticSpikeEvent(
                peak = 0.028, crestFactor = 5.53, centroidHz = 9467.0, hiLoRatio = 6640.4,
                pct10k = 0.35, pct12k = 0.28, abs10k = 0.48, abs12k = 0.42, dur20Ms = 18,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.129, tailEnergyMs = 0.089, earlyEnergy6Ms = 0.099
            ),
            "IMG_0026" to AcousticSpikeEvent(
                peak = 0.023, crestFactor = 5.57, centroidHz = 9704.0, hiLoRatio = 2452.0,
                pct10k = 0.35, pct12k = 0.30, abs10k = 0.37, abs12k = 0.34, dur20Ms = 22,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.109, tailEnergyMs = 0.085, earlyEnergy6Ms = 0.076
            )
        )

        for ((label, spike) in iphoneTriggers) {
            val quietDecision = DryFireAcousticEngine.evaluateUniversal(
                spike = spike,
                sensitivity = 0.65f,
                clickClass = FirearmClickClass.QUIET_STRIKER
            )
            assertTrue(quietDecision.accepted, "Expected $label accepted in QUIET_STRIKER at 0.65, got $quietDecision")

            val stdDecision = DryFireAcousticEngine.evaluateUniversal(
                spike = spike,
                sensitivity = 0.65f,
                clickClass = FirearmClickClass.STANDARD
            )
            assertFalse(stdDecision.accepted, "Expected $label rejected in STANDARD at 0.65, got $stdDecision")
        }

        val iphoneHolster = AcousticSpikeEvent(
            peak = 0.016, crestFactor = 3.94, centroidHz = 8664.0, hiLoRatio = 7690.5,
            pct10k = 0.28, pct12k = 0.18, abs10k = 0.39, abs12k = 0.31, dur20Ms = 30,
            bandSpectrum = List(16) { 0.0 },
            impulseEnergy20Ms = 0.107, tailEnergyMs = 0.083, earlyEnergy6Ms = 0.074
        )
        for (sens in listOf(0.65f, 0.75f)) {
            val d = DryFireAcousticEngine.evaluateUniversal(
                spike = iphoneHolster,
                sensitivity = sens,
                clickClass = FirearmClickClass.QUIET_STRIKER
            )
            assertFalse(d.accepted, "Expected iPhone holster rejected at $sens, got $d")
            assertEquals(SpikeRejectReason.SPECTRAL_MISMATCH, d.reason)
        }

        val androidPreShotBump = AcousticSpikeEvent(
            peak = 0.0137, crestFactor = 3.97, centroidHz = 11015.3, hiLoRatio = 1741.5,
            pct10k = 0.7463, pct12k = 0.3018, abs10k = 0.606, abs12k = 0.38, dur20Ms = 36,
            bandSpectrum = List(16) { 0.0 },
            impulseEnergy20Ms = 0.086, tailEnergyMs = 0.061, earlyEnergy6Ms = 0.060
        )
        val bumpDecision = DryFireAcousticEngine.evaluateUniversal(
            spike = androidPreShotBump,
            sensitivity = 0.65f,
            clickClass = FirearmClickClass.QUIET_STRIKER
        )
        assertFalse(bumpDecision.accepted, "Expected Android P365 rep-5 pre-shot bump rejected at 0.65, got $bumpDecision")
    }

    @Test
    fun quietStrikerModeAcceptsStrongCrispIphoneP365Clicks() {
        val crispClicks = listOf(
            Triple("IMG_0029", 0.50f, AcousticSpikeEvent(
                peak = 0.113, crestFactor = 8.02, centroidHz = 10585.0, hiLoRatio = 5056.4,
                pct10k = 0.46, pct12k = 0.39, abs10k = 1.17, abs12k = 1.07, dur20Ms = 6,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.352, tailEnergyMs = 0.207, earlyEnergy6Ms = 0.294
            )),
            Triple("IMG_0035", 0.47f, AcousticSpikeEvent(
                peak = 0.063, crestFactor = 6.11, centroidHz = 9789.0, hiLoRatio = 17097.9,
                pct10k = 0.38, pct12k = 0.28, abs10k = 0.91, abs12k = 0.78, dur20Ms = 11,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.272, tailEnergyMs = 0.195, earlyEnergy6Ms = 0.208
            )),
            Triple("IMG_0036", 0.47f, AcousticSpikeEvent(
                peak = 0.088, crestFactor = 7.51, centroidHz = 9703.0, hiLoRatio = 14986.2,
                pct10k = 0.35, pct12k = 0.30, abs10k = 0.86, abs12k = 0.79, dur20Ms = 7,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.296, tailEnergyMs = 0.189, earlyEnergy6Ms = 0.239
            )),
            Triple("IMG_0037", 0.73f, AcousticSpikeEvent(
                peak = 0.087, crestFactor = 7.56, centroidHz = 10465.0, hiLoRatio = 36290.0,
                pct10k = 0.45, pct12k = 0.38, abs10k = 1.04, abs12k = 0.96, dur20Ms = 7,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.289, tailEnergyMs = 0.187, earlyEnergy6Ms = 0.233
            ))
        )

        for ((label, sens, spike) in crispClicks) {
            val d = DryFireAcousticEngine.evaluateUniversal(
                spike = spike,
                sensitivity = sens,
                clickClass = FirearmClickClass.QUIET_STRIKER
            )
            assertTrue(d.accepted, "Expected $label accepted in QUIET_STRIKER at $sens, got $d")
        }

        val img0037 = crispClicks.last().third
        val stdDecision = DryFireAcousticEngine.evaluateUniversal(
            spike = img0037,
            sensitivity = 0.65f,
            clickClass = FirearmClickClass.STANDARD
        )
        assertFalse(stdDecision.accepted, "Expected IMG_0037 rejected in STANDARD at 0.65, got $stdDecision")
    }

    @Test
    fun quietStrikerModeAcceptsLowCentroidIphoneP365ClicksAndStaccatoRespectsLowSensitivity() {
        val lowCentroidP365 = listOf(
            "IMG_0038" to AcousticSpikeEvent(
                peak = 0.024, crestFactor = 4.34, centroidHz = 8812.0, hiLoRatio = 19014.7,
                pct10k = 0.25, pct12k = 0.21, abs10k = 0.52, abs12k = 0.46, dur20Ms = 29,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.148, tailEnergyMs = 0.120, earlyEnergy6Ms = 0.098
            ),
            "IMG_0039" to AcousticSpikeEvent(
                peak = 0.025, crestFactor = 4.11, centroidHz = 8853.0, hiLoRatio = 23891.6,
                pct10k = 0.25, pct12k = 0.21, abs10k = 0.51, abs12k = 0.45, dur20Ms = 26,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.158, tailEnergyMs = 0.122, earlyEnergy6Ms = 0.106
            )
        )
        for ((label, spike) in lowCentroidP365) {
            for (sens in listOf(0.40f, 0.65f)) {
                val d = DryFireAcousticEngine.evaluateUniversal(
                    spike = spike,
                    sensitivity = sens,
                    clickClass = FirearmClickClass.QUIET_STRIKER
                )
                assertTrue(d.accepted, "Expected $label accepted in QUIET_STRIKER at $sens, got $d")
            }
        }

        val staccatoImg0040 = AcousticSpikeEvent(
            peak = 0.090, crestFactor = 4.38, centroidHz = 10383.0, hiLoRatio = 217129.8,
            pct10k = 0.40, pct12k = 0.35, abs10k = 2.40, abs12k = 2.25, dur20Ms = 19,
            bandSpectrum = List(16) { 0.0 },
            impulseEnergy20Ms = 0.541, tailEnergyMs = 0.331, earlyEnergy6Ms = 0.425
        )
        assertTrue(
            DryFireAcousticEngine.evaluateUniversal(
                spike = staccatoImg0040,
                sensitivity = 0.65f,
                clickClass = FirearmClickClass.STANDARD
            ).accepted,
            "Expected IMG_0040 Staccato accepted in STANDARD at 0.65"
        )
        val staccatoLowSens = DryFireAcousticEngine.evaluateUniversal(
            spike = staccatoImg0040,
            sensitivity = 0.25f,
            clickClass = FirearmClickClass.STANDARD
        )
        assertFalse(staccatoLowSens.accepted, "Expected IMG_0040 Staccato rejected at 0.25, got $staccatoLowSens")
        assertEquals(SpikeRejectReason.TOO_QUIET, staccatoLowSens.reason)

        val p365Img0041 = AcousticSpikeEvent(
            peak = 0.017, crestFactor = 4.00, centroidHz = 9321.0, hiLoRatio = 11786.1,
            pct10k = 0.34, pct12k = 0.27, abs10k = 0.55, abs12k = 0.49, dur20Ms = 27,
            bandSpectrum = List(16) { 0.0 },
            impulseEnergy20Ms = 0.127, tailEnergyMs = 0.091, earlyEnergy6Ms = 0.087
        )
        assertTrue(
            DryFireAcousticEngine.evaluateUniversal(
                spike = p365Img0041,
                sensitivity = 0.65f,
                clickClass = FirearmClickClass.QUIET_STRIKER
            ).accepted,
            "Expected IMG_0041 P365 accepted in QUIET_STRIKER at 0.65"
        )
        val p365Img0041Low = DryFireAcousticEngine.evaluateUniversal(
            spike = p365Img0041,
            sensitivity = 0.42f,
            clickClass = FirearmClickClass.QUIET_STRIKER
        )
        assertFalse(p365Img0041Low.accepted, "Expected IMG_0041 P365 rejected at 0.42, got $p365Img0041Low")
        assertEquals(SpikeRejectReason.TOO_QUIET, p365Img0041Low.reason)

        val p365Img0042 = AcousticSpikeEvent(
            peak = 0.021, crestFactor = 4.09, centroidHz = 8798.0, hiLoRatio = 6121.4,
            pct10k = 0.25, pct12k = 0.19, abs10k = 0.45, abs12k = 0.39, dur20Ms = 28,
            bandSpectrum = List(16) { 0.0 },
            impulseEnergy20Ms = 0.138, tailEnergyMs = 0.110, earlyEnergy6Ms = 0.091
        )
        for (sens in listOf(0.64f, 0.65f)) {
            assertTrue(
                DryFireAcousticEngine.evaluateUniversal(
                    spike = p365Img0042,
                    sensitivity = sens,
                    clickClass = FirearmClickClass.QUIET_STRIKER
                ).accepted,
                "Expected IMG_0042 P365 accepted in QUIET_STRIKER at $sens"
            )
        }
    }

    @Test
    fun parBeepDoesNotBlankMicWhileGoBeepDoes() {
        assertTrue(DryFireTimerEngine.shouldBlankMicForTimerTone(DryFireTimerEngine.DRY_FIRE_GO_BEEP_HZ))
        assertFalse(DryFireTimerEngine.shouldBlankMicForTimerTone(DryFireTimerEngine.DRY_FIRE_PAR_BEEP_HZ))
        assertFalse(DryFireTimerEngine.shouldBlankMicForTimerTone(1350))
        assertTrue(DryFireTimerEngine.shouldBlankMicForTimerTone(2000))
        assertFalse(DryFireTimerEngine.shouldBlankMicForTimerTone(1999))
        assertTrue(DryFireTimerEngine.isWithinParTailWindow(0L))
        assertTrue(DryFireTimerEngine.isWithinParTailWindow(450L))
        assertFalse(DryFireTimerEngine.isWithinParTailWindow(-1L))
        assertFalse(DryFireTimerEngine.isWithinParTailWindow(451L))
    }

    @Test
    fun parTailWindowAcceptsReport11P365ClicksAndRejectsBleeds() {
        // Real v2.12.21 Pixel 11 Pro Fold P365 clicks fired 20-170ms after the Par beep ended
        val parOverlapClicks = listOf(
            "R11 +1840ms" to AcousticSpikeEvent(
                peak = 0.0166, crestFactor = 3.56, centroidHz = 8633.0, hiLoRatio = 5000.0,
                pct10k = 0.291, pct12k = 0.193, abs10k = 0.551, abs12k = 0.449, dur20Ms = 91,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.127, tailEnergyMs = 0.113, earlyEnergy6Ms = 0.074
            ),
            "R11 +1903ms" to AcousticSpikeEvent(
                peak = 0.0134, crestFactor = 3.61, centroidHz = 8899.0, hiLoRatio = 5000.0,
                pct10k = 0.340, pct12k = 0.148, abs10k = 0.485, abs12k = 0.320, dur20Ms = 91,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.106, tailEnergyMs = 0.091, earlyEnergy6Ms = 0.070
            ),
            "R11 +1983ms" to AcousticSpikeEvent(
                peak = 0.0145, crestFactor = 3.44, centroidHz = 9436.0, hiLoRatio = 5000.0,
                pct10k = 0.432, pct12k = 0.213, abs10k = 0.634, abs12k = 0.445, dur20Ms = 86,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.119, tailEnergyMs = 0.102, earlyEnergy6Ms = 0.067
            )
        )
        for ((label, spike) in parOverlapClicks) {
            val acceptedInTail = DryFireAcousticEngine.evaluateUniversal(
                spike = spike,
                sensitivity = 0.65f,
                clickClass = FirearmClickClass.QUIET_STRIKER,
                inParTailWindow = true
            )
            assertTrue(acceptedInTail.accepted, "Expected $label accepted during Par tail window, got $acceptedInTail")

            val rejectedOutsideTail = DryFireAcousticEngine.evaluateUniversal(
                spike = spike,
                sensitivity = 0.65f,
                clickClass = FirearmClickClass.QUIET_STRIKER,
                inParTailWindow = false
            )
            assertFalse(rejectedOutsideTail.accepted, "Expected $label rejected outside Par tail window, got $rejectedOutsideTail")
        }

        // Pure Par-beep bleeds from Report #10 (+1977ms) and Report #11 (+1986ms) must still be rejected
        val pureBleeds = listOf(
            "R11 +1986ms bleed" to AcousticSpikeEvent(
                peak = 0.0061, crestFactor = 3.54, centroidHz = 7114.0, hiLoRatio = 500.0,
                pct10k = 0.118, pct12k = 0.042, abs10k = 0.112, abs12k = 0.066, dur20Ms = 65,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.041, tailEnergyMs = 0.004, earlyEnergy6Ms = 0.041
            ),
            "R10 +1977ms bleed" to AcousticSpikeEvent(
                peak = 0.0064, crestFactor = 3.91, centroidHz = 8554.0, hiLoRatio = 500.0,
                pct10k = 0.250, pct12k = 0.130, abs10k = 0.188, abs12k = 0.120, dur20Ms = 67,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.045, tailEnergyMs = 0.025, earlyEnergy6Ms = 0.040
            )
        )
        for ((label, bleed) in pureBleeds) {
            val dec = DryFireAcousticEngine.evaluateUniversal(
                spike = bleed,
                sensitivity = 0.65f,
                clickClass = FirearmClickClass.QUIET_STRIKER,
                inParTailWindow = true
            )
            assertFalse(dec.accepted, "Expected $label rejected even during Par tail window, got $dec")
        }
    }

    @Test
    fun rebalancedStandardAcceptsPersonalPhoneStaccatoMissesAndRejectsFalseSounds() {
        // Real personal-phone Staccato HD P4 diagnostics at sens=71% (v2.12.11 Copy Diagnostics log)
        val missedShots = listOf(
            "SPIKE #12" to AcousticSpikeEvent(
                peak = 0.045, crestFactor = 3.84, centroidHz = 11050.0, hiLoRatio = 5000.0,
                pct10k = 0.73, pct12k = 0.24, abs10k = 2.04, abs12k = 1.15, dur20Ms = 27,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.29, tailEnergyMs = 0.19, earlyEnergy6Ms = 0.20
            ),
            "SPIKE #16" to AcousticSpikeEvent(
                peak = 0.068, crestFactor = 4.93, centroidHz = 11188.0, hiLoRatio = 5000.0,
                pct10k = 0.73, pct12k = 0.24, abs10k = 2.11, abs12k = 1.20, dur20Ms = 21,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.34, tailEnergyMs = 0.16, earlyEnergy6Ms = 0.27
            ),
            "SPIKE #19" to AcousticSpikeEvent(
                peak = 0.052, crestFactor = 4.42, centroidHz = 11579.0, hiLoRatio = 5000.0,
                pct10k = 0.76, pct12k = 0.47, abs10k = 2.18, abs12k = 1.71, dur20Ms = 26,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.30, tailEnergyMs = 0.19, earlyEnergy6Ms = 0.22
            )
        )
        for ((label, spike) in missedShots) {
            val d = DryFireAcousticEngine.evaluateUniversal(spike, sensitivity = 0.71f, clickClass = FirearmClickClass.STANDARD)
            assertTrue(d.accepted, "Expected $label accepted in STANDARD at 0.71, got $d")
        }

        val falseSounds = listOf(
            "SPIKE #13" to AcousticSpikeEvent(
                peak = 0.027, crestFactor = 4.44, centroidHz = 9743.0, hiLoRatio = 5000.0,
                pct10k = 0.44, pct12k = 0.12, abs10k = 0.81, abs12k = 0.42, dur20Ms = 77,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.15, tailEnergyMs = 0.10, earlyEnergy6Ms = 0.10
            ),
            "SPIKE #14" to AcousticSpikeEvent(
                peak = 0.051, crestFactor = 4.93, centroidHz = 11135.0, hiLoRatio = 5000.0,
                pct10k = 0.65, pct12k = 0.37, abs10k = 1.64, abs12k = 1.24, dur20Ms = 15,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.25, tailEnergyMs = 0.16, earlyEnergy6Ms = 0.19
            ),
            "SPIKE #17" to AcousticSpikeEvent(
                peak = 0.033, crestFactor = 3.72, centroidHz = 10212.0, hiLoRatio = 5000.0,
                pct10k = 0.42, pct12k = 0.28, abs10k = 1.25, abs12k = 1.02, dur20Ms = 21,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.21, tailEnergyMs = 0.16, earlyEnergy6Ms = 0.14
            ),
            "SPIKE #20" to AcousticSpikeEvent(
                peak = 0.031, crestFactor = 4.01, centroidHz = 10344.0, hiLoRatio = 5000.0,
                pct10k = 0.56, pct12k = 0.27, abs10k = 1.25, abs12k = 0.87, dur20Ms = 21,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.19, tailEnergyMs = 0.12, earlyEnergy6Ms = 0.14
            )
        )
        for ((label, spike) in falseSounds) {
            val d = DryFireAcousticEngine.evaluateUniversal(spike, sensitivity = 0.71f, clickClass = FirearmClickClass.STANDARD)
            assertFalse(d.accepted, "Expected $label rejected in STANDARD at 0.71, got $d")
        }

        // Auto-Set (3 clicks) inverse check & real click recommendation
        val recStd = DryFireAcousticEngine.recommendedSensitivityForClicks(
            clicks = missedShots.map { it.second },
            clickClass = FirearmClickClass.STANDARD
        )
        assertNotNull(recStd)
        assertTrue(recStd in 0.75f..0.90f, "Expected Auto-Set around 0.75-0.90 for quieter Staccato clicks, got $recStd")
        for ((label, spike) in missedShots) {
            assertTrue(
                DryFireAcousticEngine.evaluateUniversal(spike, recStd, FirearmClickClass.STANDARD).accepted,
                "Auto-Set sensitivity $recStd must accept calibration click $label"
            )
        }
        // Invalid holster event must be ignored by Auto-Set
        assertNull(DryFireAcousticEngine.recommendedSensitivityForClicks(listOf(holster1), FirearmClickClass.STANDARD))

        // Auto-Set 4s reset lockout must block slide-rack / trigger-reset clicks
        assertTrue(DryFireAcousticEngine.isWithinAutoCalResetLockout(0L))
        assertTrue(DryFireAcousticEngine.isWithinAutoCalResetLockout(1500L))
        assertTrue(DryFireAcousticEngine.isWithinAutoCalResetLockout(3999L))
        assertFalse(DryFireAcousticEngine.isWithinAutoCalResetLockout(4000L))
        assertFalse(DryFireAcousticEngine.isWithinAutoCalResetLockout(5200L))
    }

    @Test
    fun branchB2LongRingAcceptsIosP365Spike24AndRejectsPostLockoutDrawNoise() {
        // From real iOS v2.12.13 P365 Copy Diagnostics log at sens=82% (Auto-Set)
        val spike24 = AcousticSpikeEvent(
            peak = 0.020, crestFactor = 4.57, centroidHz = 9414.0, hiLoRatio = 5000.0,
            pct10k = 0.36, pct12k = 0.24, abs10k = 0.56, abs12k = 0.45, dur20Ms = 29,
            bandSpectrum = List(16) { 0.0 },
            impulseEnergy20Ms = 0.110, tailEnergyMs = 0.070, earlyEnergy6Ms = 0.075
        )
        assertTrue(
            DryFireAcousticEngine.evaluateUniversal(spike24, 0.82f, FirearmClickClass.QUIET_STRIKER).accepted,
            "Expected iOS P365 SPIKE #24 accepted in QUIET_STRIKER at 0.82"
        )

        val drawNoises = listOf(
            "SPIKE #23" to AcousticSpikeEvent(
                peak = 0.018, crestFactor = 4.26, centroidHz = 12201.0, hiLoRatio = 5000.0,
                pct10k = 0.62, pct12k = 0.51, abs10k = 0.61, abs12k = 0.55, dur20Ms = 14,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.100, tailEnergyMs = 0.060, earlyEnergy6Ms = 0.075
            ),
            "SPIKE #25" to AcousticSpikeEvent(
                peak = 0.033, crestFactor = 6.18, centroidHz = 10468.0, hiLoRatio = 5000.0,
                pct10k = 0.39, pct12k = 0.33, abs10k = 0.40, abs12k = 0.36, dur20Ms = 5,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.130, tailEnergyMs = 0.050, earlyEnergy6Ms = 0.115
            ),
            "SPIKE #28" to AcousticSpikeEvent(
                peak = 0.017, crestFactor = 5.58, centroidHz = 10755.0, hiLoRatio = 5000.0,
                pct10k = 0.35, pct12k = 0.32, abs10k = 0.27, abs12k = 0.25, dur20Ms = 9,
                bandSpectrum = List(16) { 0.0 },
                impulseEnergy20Ms = 0.070, tailEnergyMs = 0.040, earlyEnergy6Ms = 0.055
            )
        )
        for ((label, spike) in drawNoises) {
            assertFalse(
                DryFireAcousticEngine.evaluateUniversal(spike, 0.82f, FirearmClickClass.QUIET_STRIKER).accepted,
                "Expected post-lockout draw noise $label rejected in QUIET_STRIKER at 0.82"
            )
        }
    }

    @Test
    fun branchB1bAcceptsPixel11FoldP365ClicksAndRejectsHolsterDraws() {
        // Real Google Pixel 11 Pro Fold v2.12.16 Firestore dry_fire_reports (Reports #3, #4, #5 at sens=72%)
        val foldRealClicks = listOf(
            "R3_+4824" to AcousticSpikeEvent(0.0178, 4.82, 10205.0, 5000.0, 0.546, 0.165, 0.569, 0.312, 21, List(16) { 0.0 }, 0.097, 0.068, 0.072),
            "R3_+2928" to AcousticSpikeEvent(0.0173, 5.29, 10746.0, 5000.0, 0.490, 0.315, 0.442, 0.354, 20, List(16) { 0.0 }, 0.088, 0.072, 0.053),
            "R3_+2597" to AcousticSpikeEvent(0.0150, 4.82, 10578.0, 5000.0, 0.639, 0.234, 0.566, 0.342, 22, List(16) { 0.0 }, 0.078, 0.051, 0.059),
            "R4_1" to AcousticSpikeEvent(0.0148, 4.78, 10685.0, 5000.0, 0.647, 0.214, 0.496, 0.285, 25, List(16) { 0.0 }, 0.076, 0.050, 0.059),
            "R4_2" to AcousticSpikeEvent(0.0211, 5.02, 10252.0, 5000.0, 0.496, 0.154, 0.603, 0.336, 18, List(16) { 0.0 }, 0.105, 0.073, 0.074),
            "R4_3" to AcousticSpikeEvent(0.0160, 4.10, 10626.0, 5000.0, 0.594, 0.234, 0.590, 0.370, 22, List(16) { 0.0 }, 0.098, 0.066, 0.073),
            "R4_4" to AcousticSpikeEvent(0.0189, 4.39, 10492.0, 5000.0, 0.573, 0.236, 0.657, 0.421, 18, List(16) { 0.0 }, 0.105, 0.067, 0.078),
            "R4_5" to AcousticSpikeEvent(0.0183, 4.35, 10088.0, 5000.0, 0.521, 0.182, 0.615, 0.364, 22, List(16) { 0.0 }, 0.105, 0.071, 0.078),
            "R5_2" to AcousticSpikeEvent(0.0135, 4.13, 10198.0, 5000.0, 0.485, 0.205, 0.473, 0.307, 29, List(16) { 0.0 }, 0.081, 0.050, 0.060)
        )
        for ((label, spike) in foldRealClicks) {
            val d = DryFireAcousticEngine.evaluateUniversal(spike, 0.72f, FirearmClickClass.QUIET_STRIKER)
            assertTrue(d.accepted, "Expected Pixel 11 Pro Fold P365 click $label accepted at 0.72, got $d")
        }

        val foldHolsterDraws = listOf(
            "R5_H1" to AcousticSpikeEvent(0.0197, 5.67, 11907.0, 5000.0, 0.653, 0.583, 0.235, 0.222, 3, List(16) { 0.0 }, 0.079, 0.021, 0.076),
            "R5_H2" to AcousticSpikeEvent(0.0179, 5.13, 12348.0, 5000.0, 0.691, 0.616, 0.311, 0.294, 3, List(16) { 0.0 }, 0.080, 0.024, 0.077),
            "R5_H3" to AcousticSpikeEvent(0.0356, 6.07, 12564.0, 5000.0, 0.793, 0.714, 0.425, 0.404, 3, List(16) { 0.0 }, 0.134, 0.033, 0.130)
        )
        for ((label, spike) in foldHolsterDraws) {
            val d = DryFireAcousticEngine.evaluateUniversal(spike, 0.85f, FirearmClickClass.QUIET_STRIKER)
            assertFalse(d.accepted, "Expected Pixel 11 Pro Fold holster draw $label rejected even at 0.85, got $d")
        }

        // Report #7 (v2.12.18, sens=73%): 3 real P365 shots with p10k=0.40-0.46 and strong tail ratios
        val r7MissedClicks = listOf(
            "R7_+1920" to AcousticSpikeEvent(0.0190, 5.45, 9760.0, 5000.0, 0.400, 0.180, 0.437, 0.290, 19, List(16) { 0.0 }, 0.087, 0.064, 0.062),
            "R7_+2147" to AcousticSpikeEvent(0.0149, 4.49, 10324.0, 5000.0, 0.462, 0.264, 0.464, 0.340, 23, List(16) { 0.0 }, 0.084, 0.064, 0.056),
            "R7_+2065" to AcousticSpikeEvent(0.0134, 4.16, 10195.0, 5000.0, 0.426, 0.249, 0.483, 0.350, 26, List(16) { 0.0 }, 0.082, 0.068, 0.050)
        )
        for ((label, spike) in r7MissedClicks) {
            val d = DryFireAcousticEngine.evaluateUniversal(spike, 0.73f, FirearmClickClass.QUIET_STRIKER)
            assertTrue(d.accepted, "Expected Report #7 P365 click $label accepted at 0.73, got $d")
        }

        // Reports #9 & #10 (v2.12.20, sens=73%): sub-0.012 clicks + Par-beep tail inflating dur20Ms to 49-91ms
        val r9And10Clicks = listOf(
            "R9_+2656" to AcousticSpikeEvent(0.0099, 3.69, 11131.0, 5000.0, 0.677, 0.277, 0.422, 0.270, 32, List(16) { 0.0 }, 0.074, 0.061, 0.046),
            "R9_+2424" to AcousticSpikeEvent(0.0115, 4.10, 10982.0, 5000.0, 0.603, 0.336, 0.492, 0.360, 29, List(16) { 0.0 }, 0.070, 0.048, 0.048),
            "R10_+1885" to AcousticSpikeEvent(0.0154, 4.16, 10214.0, 5000.0, 0.517, 0.293, 0.519, 0.390, 91, List(16) { 0.0 }, 0.095, 0.073, 0.070),
            "R10_+1795" to AcousticSpikeEvent(0.0173, 4.08, 9687.0, 5000.0, 0.366, 0.149, 0.555, 0.350, 49, List(16) { 0.0 }, 0.115, 0.099, 0.076),
            "R10_+1906" to AcousticSpikeEvent(0.0125, 3.46, 10928.0, 5000.0, 0.700, 0.447, 0.662, 0.530, 91, List(16) { 0.0 }, 0.099, 0.088, 0.057)
        )
        for ((label, spike) in r9And10Clicks) {
            val d = DryFireAcousticEngine.evaluateUniversal(spike, 0.73f, FirearmClickClass.QUIET_STRIKER)
            assertTrue(d.accepted, "Expected Report #9/#10 P365 click $label accepted at 0.73, got $d")
        }
    }
}
