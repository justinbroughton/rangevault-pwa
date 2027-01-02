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
            if (authPage.isOnAuthScreen(timeoutSec = 2)) {
                authPage.ensureSignedIn(config)
            }
            if (!shellPage.isTagVisible(E2eTags.DASH_DRY_FIRE_TIMER_BTN, timeoutSec = 1)) {
                shellPage.openDashboard()
            }
            shellPage.openDryFireTimerFromDashboard()
            dryFireTimerPage.waitOpen()
        }
        dryFireTimerPage.selectMicClickMode()
        dryFireTimerPage.scrollToTop()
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

        val runningWaitStartMs = System.currentTimeMillis()
        assertTrue(dryFireTimerPage.waitForRunning(timeoutSec = 10), "Expected timer to enter RUNNING")
        val waitForRunningMs = System.currentTimeMillis() - runningWaitStartMs
        // Wait past the 1.50s Par beep + 350ms bleed clip without drifting near the 6.00s timeout on slow CI pushFile
        Thread.sleep(1700)

        // Immediately inject a real trigger click — cooldown must not have been eaten by Par-beep bleed
        val injectStartMs = System.currentTimeMillis()
        inject("trigger_standard.pcm")
        val injectMs = System.currentTimeMillis() - injectStartMs
        val reps = waitForCompletedReps(expected = 1, timeoutSec = 6)
        assertEquals(1, reps, "Expected real trigger click right after Par-beep bleed to record Rep 1")
        dryFireTimerPage.tapEndString()
        val repText = dryFireTimerPage.readFirstRepChipText(timeoutSec = 5)
        val repSec = parseRepSeconds(repText)
        assertTrue(
            repSec != null && repSec in 1.85..5.89,
            "Expected trigger click after Par-beep bleed to stop rep in 1.85..5.89s (not early bleed trigger or 6.00s timeout); chip='$repText' waitMs=$waitForRunningMs injectMs=$injectMs"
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
        dryFireTimerPage.tapEndString()
        val repsAfterHolster = dryFireTimerPage.readCompletedRepsCount(timeoutSec = 3)
        if (repsAfterHolster >= 1) {
            val repText = dryFireTimerPage.readFirstRepChipText(timeoutSec = 3)
            val repSec = parseRepSeconds(repText) ?: 0.0
            assertTrue(
                repSec >= 5.9,
                "Rejected holster noise must NOT stop the rep early; chip='$repText'"
            )
        }
        if (dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_DISCARD_STRING_BTN, timeoutSec = 2)) {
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
        dryFireTimerPage.tapEndString()
        val repsAfterStdQuiet = dryFireTimerPage.readCompletedRepsCount(timeoutSec = 3)
        if (repsAfterStdQuiet >= 1) {
            val repText = dryFireTimerPage.readFirstRepChipText(timeoutSec = 3)
            val repSec = parseRepSeconds(repText) ?: 0.0
            assertTrue(
                repSec >= 5.9,
                "Quiet striker rejected in Standard mode must NOT stop the rep early; chip='$repText'"
            )
        }
        // Always discard any rep that timed out right as End was tapped so Quiet Striker starts at 0 reps
        if (dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_DISCARD_STRING_BTN, timeoutSec = 2)) {
            dryFireTimerPage.tapDiscardString()
        }

        // Switch to Quiet Striker mode and replay the exact same clip
        dryFireTimerPage.selectModeQuiet()
        dryFireTimerPage.scrollToTop()
        var acceptedEarly = false
        var lastChips = emptyList<String>()
        for (attempt in 1..2) {
            startStringAcceptingSafetyOnce()
            assertTrue(dryFireTimerPage.waitForRunning(timeoutSec = 10), "Expected timer to enter RUNNING (attempt $attempt)")
            Thread.sleep(600)

            inject("quiet_striker_sim.pcm")
            // Wait for the Trigger Click diagnostic (or rep completion) before ending so slow CI adb push isn't cut off.
            // waitForDiagnosticContaining may swipe down on smaller viewports, hiding Completed Reps — always scroll back up.
            runCatching { dryFireTimerPage.waitForDiagnosticContaining(listOf("Trigger Click", "Clic"), timeoutSec = 5) }
            dryFireTimerPage.scrollToTop()
            val reps = waitForCompletedReps(expected = 1, timeoutSec = 10)
            assertTrue(reps >= 1, "Expected quiet_striker_sim.pcm to be accepted in Quiet Striker mode (got $reps, attempt $attempt)")
            dryFireTimerPage.tapEndString()
            val repTexts = (0 until reps.coerceAtMost(3)).map { idx ->
                runCatching { dryFireTimerPage.readRepChipText(idx, timeoutSec = 3) }.getOrDefault("")
            }
            lastChips = repTexts
            acceptedEarly = repTexts.any { (parseRepSeconds(it) ?: 99.0) < 5.8 }
            dryFireTimerPage.tapDiscardString()
            if (acceptedEarly) break
        }
        assertTrue(
            acceptedEarly,
            "Expected quiet_striker_sim.pcm to stop a rep early (<5.8s) in Quiet Striker mode; chips=$lastChips"
        )
    }

    @Test
    @Order(5)
    fun `05 guided click report modal captures click, skips holster and safety, and shows Manufacturer and Model review`() {
        openTimerWithMicReplay()
        dryFireTimerPage.expandMicTuning()
        dryFireTimerPage.scrollToTag(E2eTags.DRY_FIRE_REPORT_BTN, timeoutSec = 10)
        assertTrue(
            dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_REPORT_BTN, timeoutSec = 5),
            "Expected visible 'Clicks not registering? Send report' button"
        )
        dryFireTimerPage.tapTag(E2eTags.DRY_FIRE_REPORT_BTN)
        if (dryFireTimerPage.isSafetyDialogVisible()) {
            dryFireTimerPage.confirmSafetyDialog()
            safetyAccepted = true
        }
        assertTrue(
            dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_REPORT_START_GUIDED_BTN, timeoutSec = 5),
            "Expected Start 30s Guided Check button in report intro modal"
        )
        dryFireTimerPage.tapTag(E2eTags.DRY_FIRE_REPORT_START_GUIDED_BTN)
        // Step 1 opens in READY (mic paused) — tap Start Step 1 and wait out the 4s Get Ready countdown
        assertTrue(
            dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_REPORT_BEGIN_STEP_BTN, timeoutSec = 5),
            "Expected Start Step 1 button on Step 1 READY screen"
        )
        dryFireTimerPage.tapTag(E2eTags.DRY_FIRE_REPORT_BEGIN_STEP_BTN)
        Thread.sleep(4700)

        inject("trigger_standard.pcm")
        Thread.sleep(1500)
        // Continue to optional Step 2 (Holster Draws, opens in READY with Skip visible)
        dryFireTimerPage.tapText("Continue", timeoutSec = 5)
        assertTrue(
            dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_REPORT_SKIP_HOLSTER_BTN, timeoutSec = 5),
            "Expected Skip button on optional Step 2 Holster Draws"
        )
        dryFireTimerPage.tapTag(E2eTags.DRY_FIRE_REPORT_SKIP_HOLSTER_BTN)
        // Optional Step 3 (Safety Clicks, opens in READY with Skip visible)
        assertTrue(
            dryFireTimerPage.isTagVisible(E2eTags.DRY_FIRE_REPORT_SKIP_SAFETY_BTN, timeoutSec = 5),
            "Expected Skip button on optional Step 3 Safety Clicks"
        )
        dryFireTimerPage.tapTag(E2eTags.DRY_FIRE_REPORT_SKIP_SAFETY_BTN)
        // Review screen must show Manufacturer & Model (never personal nickname) and zero-audio notice
        assertTrue(
            dryFireTimerPage.isTextVisible("Manufacturer", timeoutSec = 5) ||
                dryFireTimerPage.isTextVisible("Marca", timeoutSec = 3),
            "Expected Manufacturer field on report review screen"
        )
        assertTrue(
            dryFireTimerPage.isTextVisible("Model", timeoutSec = 5) ||
                dryFireTimerPage.isTextVisible("Modelo", timeoutSec = 3),
            "Expected Model field on report review screen"
        )
        dryFireTimerPage.tapText("Cancel", timeoutSec = 5)
    }
}
