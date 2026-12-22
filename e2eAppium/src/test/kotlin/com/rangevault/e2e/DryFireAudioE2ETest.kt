package com.rangevault.e2e

import com.rangevault.e2e.pages.E2eTags
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestMethodOrder

/**
 * End-to-end Appium audio replay tests verifying the live Dry-Fire native audio pipeline
 * (tone blanking, 6.5 kHz 4th-order Butterworth HPF, cooldown, draw lockout, holster rejection,
 * and Quiet Striker vs Standard mode) on both Android and iOS using saved PCM fixtures.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class DryFireAudioE2ETest : BaseAppiumTest() {

    private var safetyAccepted = false

    @AfterAll
    fun cleanupReplayMode() {
        runCatching {
            dryFireTimerPage.disableDebugAudioReplay(config.androidAppPackage)
        }
    }

    private fun openTimerWithMicReplay() {
        authPage.ensureSignedIn(config)
        dryFireTimerPage.enableDebugAudioReplay(config.androidAppPackage, config.iosBundleId)
        if (dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_DISCARD_STRING_BTN, timeoutSec = 1)) {
            dryFireTimerPage.tapDiscardString()
        }
        if (!dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_START_BTN, timeoutSec = 2)) {
            shellPage.openDryFireTimerFromDashboard()
            dryFireTimerPage.waitOpen()
        }
    }

    private fun startStringAcceptingSafetyOnce() {
        dryFireTimerPage.tapStart()
        if (dryFireTimerPage.isSafetyDialogVisible()) {
            dryFireTimerPage.confirmSafetyDialog()
            safetyAccepted = true
        }
    }

    private fun inject(name: String, onNextParBeep: Boolean = false) {
        dryFireTimerPage.injectAudioClip(
            resourceName = name,
            androidPackage = config.androidAppPackage,
            iosBundleId = config.iosBundleId,
            onNextParBeep = onNextParBeep
        )
    }

    private fun waitForCompletedReps(expected: Int, timeoutSec: Long = 14): Int {
        val deadline = System.currentTimeMillis() + (timeoutSec * 1000L)
        while (System.currentTimeMillis() < deadline) {
            val count = dryFireTimerPage.readCompletedRepsCount(timeoutSec = 1)
            if (count >= expected) return count
            Thread.sleep(200)
        }
        return dryFireTimerPage.readCompletedRepsCount(timeoutSec = 1)
    }

    private fun parseRepSeconds(chipText: String): Double? =
        Regex("""(\d+\.\d+)\s*s""").find(chipText)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

    @Test
    @Order(1)
    fun `01 trigger click fired during Par beep is registered by mic`() {
        openTimerWithMicReplay()
        dryFireTimerPage.selectModeStandard()
        dryFireTimerPage.selectLockoutChip(E2eTags.DRY_FIRE_LOCKOUT_CHIP_80)
        dryFireTimerPage.scrollToTop()

        // Arm trigger_standard.pcm to fire 15 ms after the 1350 Hz Par beep begins
        inject("trigger_standard.pcm", onNextParBeep = true)
        startStringAcceptingSafetyOnce()

        val reps = waitForCompletedReps(expected = 1, timeoutSec = 14)
        assertTrue(reps >= 1, "Expected trigger click during 1350 Hz Par beep to record Rep 1, got $reps")
        dryFireTimerPage.tapEndString()

        val repText = dryFireTimerPage.readFirstRepChipText(timeoutSec = 5)
        val repSec = parseRepSeconds(repText)
        assertTrue(
            repSec != null && repSec < 3.0,
            "Expected mic-stopped rep near 1.50s Par beep (not 6.00s auto-timeout); chip='$repText'"
        )
        dryFireTimerPage.tapDiscardString()
    }

    @Test
    @Order(2)
    fun `02 Par beep speaker bleed does not false trigger or eat cooldown`() {
        openTimerWithMicReplay()
        dryFireTimerPage.selectModeStandard()
        dryFireTimerPage.scrollToTop()

        inject("par_beep_bleed.pcm", onNextParBeep = true)
        startStringAcceptingSafetyOnce()

        assertTrue(dryFireTimerPage.waitForRunning(timeoutSec = 10), "Expected timer to enter RUNNING")
        // Wait past the 1.50s Par beep + bleed clip without racing the 6.00s auto-timeout on slow CI emulators
        Thread.sleep(1400)
        assertEquals(
            0,
            dryFireTimerPage.readCompletedRepsCount(timeoutSec = 1),
            "Par-beep bleed must NOT falsely complete the rep"
        )

        // Immediately inject a real trigger click — cooldown must not have been eaten by Par-beep bleed
        inject("trigger_standard.pcm")
        val reps = waitForCompletedReps(expected = 1, timeoutSec = 6)
        assertEquals(1, reps, "Expected real trigger click right after Par-beep bleed to record Rep 1")
        dryFireTimerPage.tapEndString()
        val repText = dryFireTimerPage.readFirstRepChipText(timeoutSec = 5)
        val repSec = parseRepSeconds(repText)
        assertTrue(
            repSec != null && repSec < 5.9,
            "Expected real trigger click to stop the rep before 6.00s auto-timeout; chip='$repText'"
        )
        dryFireTimerPage.tapDiscardString()
    }

    @Test
    @Order(3)
    fun `03 holster noise after lockout is rejected with Holster diagnostic`() {
        openTimerWithMicReplay()
        dryFireTimerPage.selectModeStandard()
        dryFireTimerPage.selectLockoutChip(E2eTags.DRY_FIRE_LOCKOUT_CHIP_45)
        dryFireTimerPage.scrollToTop()

        startStringAcceptingSafetyOnce()
        assertTrue(dryFireTimerPage.waitForRunning(timeoutSec = 10), "Expected timer to enter RUNNING")
        Thread.sleep(600) // safely past 0.45s lockout

        inject("holster_noise.pcm")
        val diag = dryFireTimerPage.waitForDiagnosticContaining(
            listOf("Holster", "Funda"),
            timeoutSec = 5
        )
        assertTrue(
            diag.contains("Holster", ignoreCase = true) || diag.contains("Funda", ignoreCase = true),
            "Expected Holster / Low-Freq diagnostic, got '$diag'"
        )
        dryFireTimerPage.scrollToTop()
        assertTrue(
            dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 2) ||
                run {
                    val chips = dryFireTimerPage.readCompletedRepsCount(timeoutSec = 1)
                    chips == 1 && (parseRepSeconds(dryFireTimerPage.readFirstRepChipText(timeoutSec = 2)) ?: 0.0) >= 5.9
                },
            "Timer must remain running (or hit 6.00s auto-timeout on slow CI) after rejected holster noise"
        )
        dryFireTimerPage.tapEndString()
        if (dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_DISCARD_STRING_BTN, timeoutSec = 1)) {
            dryFireTimerPage.tapDiscardString()
        }
    }

    @Test
    @Order(4)
    fun `04 quiet striker click rejected in Standard mode and accepted in Quiet Striker mode`() {
        openTimerWithMicReplay()
        dryFireTimerPage.selectModeStandard()
        dryFireTimerPage.selectLockoutChip(E2eTags.DRY_FIRE_LOCKOUT_CHIP_45)
        dryFireTimerPage.scrollToTop()

        startStringAcceptingSafetyOnce()
        assertTrue(dryFireTimerPage.waitForRunning(timeoutSec = 10), "Expected timer to enter RUNNING")
        Thread.sleep(600)

        inject("quiet_striker_sim.pcm")
        val diagStd = dryFireTimerPage.waitForDiagnosticContaining(
            listOf("Soft Click", "Clic suave"),
            timeoutSec = 5
        )
        assertTrue(
            diagStd.contains("Soft Click", ignoreCase = true) || diagStd.contains("Clic suave", ignoreCase = true),
            "Expected Soft Click rejection in Standard mode, got '$diagStd'"
        )
        dryFireTimerPage.scrollToTop()
        assertTrue(
            dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_STOP_REP_BTN, timeoutSec = 2) ||
                run {
                    val chips = dryFireTimerPage.readCompletedRepsCount(timeoutSec = 1)
                    chips == 1 && (parseRepSeconds(dryFireTimerPage.readFirstRepChipText(timeoutSec = 2)) ?: 0.0) >= 5.9
                },
            "Timer must stay running (or hit 6.00s auto-timeout on slow CI) when quiet striker is rejected in Standard mode"
        )
        dryFireTimerPage.tapEndString()
        if (dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_DISCARD_STRING_BTN, timeoutSec = 1)) {
            dryFireTimerPage.tapDiscardString()
        }

        // Switch to Quiet Striker mode and replay the exact same clip
        dryFireTimerPage.selectModeQuiet()
        dryFireTimerPage.scrollToTop()
        startStringAcceptingSafetyOnce()
        assertTrue(dryFireTimerPage.waitForRunning(timeoutSec = 10), "Expected timer to enter RUNNING")
        Thread.sleep(600)

        inject("quiet_striker_sim.pcm")
        val reps = waitForCompletedReps(expected = 1, timeoutSec = 6)
        assertEquals(1, reps, "Expected quiet_striker_sim.pcm to be accepted in Quiet Striker mode")
        dryFireTimerPage.tapEndString()
        dryFireTimerPage.tapDiscardString()
    }
}
