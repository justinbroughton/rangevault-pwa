package com.rangevault.domain

import com.rangevault.i18n.AppLocale
import com.rangevault.model.TargetMetrics
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.RangeVaultViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HandednessAndDryFireTest {

    @Test
    fun handednessStorageKeyRoundTripsAndDefaultsToRight() {
        assertEquals(ShooterHandedness.RIGHT, ShooterHandedness.fromStorageKey(null))
        assertEquals(ShooterHandedness.RIGHT, ShooterHandedness.fromStorageKey("right"))
        assertEquals(ShooterHandedness.LEFT, ShooterHandedness.fromStorageKey("left"))
        assertEquals(ShooterHandedness.LEFT, ShooterHandedness.fromStorageKey("LH"))
    }

    @Test
    fun poiCoachingMirrorsLowLeftAndLowRightByHandedness() {
        val lowLeft = TargetMetrics(poiOffsetXIn = -1.8, poiOffsetYIn = -1.6, poiOffsetXMoa = -6.9, poiOffsetYMoa = -6.1)
        val lowRight = TargetMetrics(poiOffsetXIn = 1.8, poiOffsetYIn = -1.6, poiOffsetXMoa = 6.9, poiOffsetYMoa = -6.1)

        val rhLowLeft = TargetAnalyzer.diagnosePoiCoaching(lowLeft, ShooterHandedness.RIGHT, locale = AppLocale.EN)
        val lhLowRight = TargetAnalyzer.diagnosePoiCoaching(lowRight, ShooterHandedness.LEFT, locale = AppLocale.EN)

        assertFalse(rhLowLeft.isOnCenter)
        assertFalse(lhLowRight.isOnCenter)
        assertTrue(rhLowLeft.title.contains("Anticipation", ignoreCase = true))
        assertTrue(lhLowRight.title.contains("Anticipation", ignoreCase = true))
        assertTrue(rhLowLeft.detail.contains("low-left", ignoreCase = true))
        assertTrue(lhLowRight.detail.contains("low-right", ignoreCase = true))

        // Spanish localization check
        val lhLowRightEs = TargetAnalyzer.diagnosePoiCoaching(lowRight, ShooterHandedness.LEFT, locale = AppLocale.ES)
        assertTrue(lhLowRightEs.detail.contains("abajo-derecha", ignoreCase = true))
        assertTrue(lhLowRightEs.detail.contains("zurdo", ignoreCase = true))
    }

    @Test
    fun poiCoachingRecognizesCenteredGroup() {
        val centered = TargetMetrics(poiOffsetXIn = 0.12, poiOffsetYIn = -0.10, poiOffsetXMoa = 0.5, poiOffsetYMoa = -0.4)
        val hint = TargetAnalyzer.diagnosePoiCoaching(centered, ShooterHandedness.LEFT)
        assertTrue(hint.isOnCenter)
    }

    @Test
    fun dryFireTimerSummarizesRepsAndParPassCount() {
        val reps = listOf(
            DryFireRepResult(1, 1.42, beatPar = true, stoppedByMic = true),
            DryFireRepResult(2, 1.65, beatPar = false, stoppedByMic = true),
            DryFireRepResult(3, 1.18, beatPar = true, stoppedByMic = true)
        )
        val summary = DryFireTimerEngine.summarizeReps(reps, parTimeSec = 1.50)
        assertEquals(3, summary.repCount)
        assertEquals(1.18, summary.bestSec)
        assertEquals(1.65, summary.worstSec)
        assertEquals(1.42, summary.averageSec)
        assertEquals(2, summary.beatParCount)
        assertEquals("1.05", DryFireTimerEngine.formatSeconds(1.05))
        assertEquals("0.00", DryFireTimerEngine.formatSeconds(-0.2))
    }

    @Test
    fun dryFireSessionDurationIgnoresBriefVisitsRoundsAndCapsAtOneHour() {
        assertEquals(0, DryFireTimerEngine.computeSessionDurationMinutes(0))
        assertEquals(0, DryFireTimerEngine.computeSessionDurationMinutes(29))
        assertEquals(1, DryFireTimerEngine.computeSessionDurationMinutes(30))
        assertEquals(1, DryFireTimerEngine.computeSessionDurationMinutes(89))
        assertEquals(2, DryFireTimerEngine.computeSessionDurationMinutes(90))
        assertEquals(15, DryFireTimerEngine.computeSessionDurationMinutes(15 * 60 + 10))
        assertEquals(60, DryFireTimerEngine.computeSessionDurationMinutes(60 * 60))
        assertEquals(60, DryFireTimerEngine.computeSessionDurationMinutes(5 * 60 * 60))

        assertEquals("00:00", DryFireTimerEngine.formatElapsedClock(0))
        assertEquals("04:09", DryFireTimerEngine.formatElapsedClock(249))
        assertEquals("60:00", DryFireTimerEngine.formatElapsedClock(7200))
    }

    @Test
    fun viewModelPersistsHandednessLocallyAcrossRestarts() = runTest(UnconfinedTestDispatcher()) {
        PlatformBridge.setLocalStringPref(PREF_SHOOTER_HANDEDNESS, ShooterHandedness.RIGHT.storageKey)
        try {
            val vm1 = RangeVaultViewModel(scope = backgroundScope)
            assertEquals(ShooterHandedness.RIGHT, vm1.uiState.value.shooterHandedness)

            vm1.setShooterHandedness(ShooterHandedness.LEFT)
            assertEquals(ShooterHandedness.LEFT, vm1.uiState.value.shooterHandedness)
            assertEquals("left", PlatformBridge.getLocalStringPref(PREF_SHOOTER_HANDEDNESS, ""))

            // Simulates fresh app launch with new ViewModel instance
            val vm2 = RangeVaultViewModel(scope = backgroundScope)
            assertEquals(ShooterHandedness.LEFT, vm2.uiState.value.shooterHandedness)
        } finally {
            PlatformBridge.setLocalStringPref(PREF_SHOOTER_HANDEDNESS, ShooterHandedness.RIGHT.storageKey)
        }
    }

    @Test
    fun cloudUserPreferencesSyncShooterHandednessToSubscribers() {
        val uid = "handedness-test-user"
        val received = mutableListOf<String>()
        val unsub = PlatformBridge.subscribeUserPreferences(uid) { hand, _ -> received.add(hand) }
        try {
            assertEquals(listOf(""), received)
            PlatformBridge.saveShooterHandednessPref(uid, ShooterHandedness.LEFT.storageKey, "2026-12-23T15:30:00Z")
            assertEquals(listOf("", "left"), received)

            // New subscriber receives persisted value immediately
            var latestOnSecondDevice = ""
            val unsub2 = PlatformBridge.subscribeUserPreferences(uid) { hand, _ -> latestOnSecondDevice = hand }
            unsub2()
            assertEquals("left", latestOnSecondDevice)
        } finally {
            unsub()
        }
    }
}
